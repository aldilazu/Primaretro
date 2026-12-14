package com.swordfish.lemuroid.app.shared.game.view

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.PointF
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.libretrodroid.Controller
import com.omnidroid.libretrodroid.DetachedVirtualFile
import com.omnidroid.libretrodroid.GLRetroShader
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroViewData
import com.omnidroid.libretrodroid.LibretroDroid
import com.omnidroid.libretrodroid.RetroException
import com.omnidroid.libretrodroid.RumbleEvent
import com.omnidroid.libretrodroid.ShaderConfig
import com.omnidroid.libretrodroid.Variable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native Vulkan SurfaceView renderer powered by omni-libretrodroid (RETRO_HW_CONTEXT_VULKAN).
 * Includes persistent Vulkan pipeline caching and async non-blocking Vulkan presentation
 * for smooth 60 FPS PSP emulation on Adreno/Snapdragon GPUs.
 */
class PrimaVulkanRetroView(
    context: Context,
    private val data: GLRetroViewData,
) : SurfaceView(context),
    SurfaceHolder.Callback,
    DefaultLifecycleObserver,
    PrimaGameView,
    ComponentCallbacks2 {

    private val retroEventsSubject = MutableSharedFlow<GLRetroView.GLRetroEvents>(extraBufferCapacity = 64)
    private val errorsSubject = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    private val rumbleEventsSubject = MutableSharedFlow<RumbleEvent>(extraBufferCapacity = 64)

    private var emulationThread: EmulationThread? = null
    private val pendingVariables = ConcurrentLinkedQueue<Variable>()

    private val isEmulationReady = AtomicBoolean(false)
    private val isGameLoaded = AtomicBoolean(false)
    private val isResumed = AtomicBoolean(false)
    private var isInitializationFailed = false

    private var pendingSurfaceWidth = 0
    private var pendingSurfaceHeight = 0

    override var audioEnabled: Boolean = true
        set(value) {
            field = value
            runCatching { LibretroDroid.setAudioEnabled(value) }
        }

    override var frameSpeed: Float = 1f
        set(value) {
            field = value
            runCatching { LibretroDroid.setFrameSpeed(value) }
        }

    override var viewport: RectF = RectF(0f, 0f, 1f, 1f)
        set(value) {
            field = value
            val apply = {
                runCatching {
                    LibretroDroid.setViewport(value.left, value.top, value.width(), value.height())
                }
                Unit
            }
            emulationThread?.postAction(apply) ?: apply()
        }

    init {
        holder.addCallback(this)
        isFocusable = false
        isFocusableInTouchMode = false
        keepScreenOn = true
    }

    override fun asView(): View = this

    override fun asSurfaceView(): SurfaceView = this

    override fun lifecycleObserver(): LifecycleObserver = this

    override fun disableTouchEvents() {
        setOnTouchListener { _, _ -> true }
    }

    override fun queueEvent(runnable: Runnable) {
        val thread = emulationThread
        if (thread != null && thread.isAlive) {
            thread.postAction { runnable.run() }
        } else {
            runCatching { runnable.run() }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.registerComponentCallbacks(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        runCatching { context.unregisterComponentCallbacks(this) }
    }

    override fun onTrimMemory(level: Int) {
        val thread = emulationThread
        if (thread != null) {
            thread.postAction { runCatching { LibretroDroid.onTrimMemory(level) } }
        } else {
            runCatching { LibretroDroid.onTrimMemory(level) }
        }
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        Timber.i("PrimaVulkanRetroView: surfaceCreated")
        if (isInitializationFailed) return
        if (!stopEmulationThread()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                holder.surface.setFrameRate(60.0f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                holder.surface.setFrameRate(60.0f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
            }
        }
        LibretroDroid.setSurface(holder.surface)
        startEmulationThread(holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Timber.i("PrimaVulkanRetroView: surfaceChanged ${width}x$height")
        pendingSurfaceWidth = width
        pendingSurfaceHeight = height
        emulationThread?.onSurfaceChanged(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Timber.i("PrimaVulkanRetroView: surfaceDestroyed")
        if (!stopEmulationThread()) return
        runCatching { LibretroDroid.onSurfaceDestroyed() }
    }

    private fun startEmulationThread(surface: Surface) {
        val thread = EmulationThread(surface)
        emulationThread = thread
        thread.start()
    }

    private fun stopEmulationThread(): Boolean {
        val thread = emulationThread ?: return true
        thread.requestStop()
        try {
            thread.join(1000)
        } catch (e: InterruptedException) {
            Timber.w(e, "Interrupted waiting for Vulkan emulation thread")
        }
        if (thread.isAlive) {
            Timber.e("PrimaVulkanEmulationThread did not stop within 1s")
            return false
        }
        emulationThread = null
        return true
    }

    private fun getDefaultRefreshRate(): Float {
        val raw =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.refreshRate ?: 60f
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.refreshRate
            }
        // PSP games run at 60 Hz; clamping 120 Hz panels to 60 Hz avoids FPSSync software-pacing jitter
        return if (raw > 65f) 60f else raw
    }

    private fun buildShader(config: ShaderConfig): GLRetroShader {
        return when (config) {
            is ShaderConfig.Default -> GLRetroShader(LibretroDroid.SHADER_DEFAULT)
            is ShaderConfig.CRT -> GLRetroShader(LibretroDroid.SHADER_CRT)
            is ShaderConfig.LCD -> GLRetroShader(LibretroDroid.SHADER_LCD)
            is ShaderConfig.Sharp -> GLRetroShader(LibretroDroid.SHADER_SHARP)
            else -> GLRetroShader(LibretroDroid.SHADER_DEFAULT)
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        val refreshRate = getDefaultRefreshRate()
        val language = Locale.getDefault().language

        try {
            context.cacheDir?.absolutePath?.let { cachePath ->
                LibretroDroid.setCacheDirectory(cachePath)
            }
            LibretroDroid.create(
                LibretroDroid.GLES_VERSION_VULKAN,
                data.coreFilePath,
                data.systemDirectory,
                data.savesDirectory,
                data.variables,
                buildShader(data.shader),
                refreshRate,
                data.preferLowLatencyAudio,
                data.gameVirtualFiles.isNotEmpty(),
                data.enableMicrophone,
                data.skipDuplicateFrames,
                data.allowFrameCatchUp,
                null, // Disable hidden 4-pass Immersive blur behind solid PSP skin
                language,
            )
            LibretroDroid.setRumbleEnabled(data.rumbleEventsEnabled)
            LibretroDroid.setNonBlockingVulkanPresent(data.nonBlockingVulkanPresent)
            LibretroDroid.setAsyncVulkanPresentation(data.asyncVulkanPresentation)
            LibretroDroid.setViewportAlignment(data.viewportAlignment.value)
        } catch (e: RetroException) {
            Timber.e(e, "RetroException in PrimaVulkanRetroView onCreate (code=${e.errorCode})")
            isInitializationFailed = true
            errorsSubject.tryEmit(e.errorCode)
        } catch (t: Throwable) {
            Timber.e(t, "Failed to create LibretroDroid in PrimaVulkanRetroView")
            isInitializationFailed = true
            errorsSubject.tryEmit(LibretroDroid.ERROR_LOAD_LIBRARY)
        }
    }

    override fun onResume(owner: LifecycleOwner) {
        isResumed.set(true)
        if (isGameLoaded.get()) {
            emulationThread?.resumeEmulation()
        }
    }

    override fun onPause(owner: LifecycleOwner) {
        isResumed.set(false)
        if (isGameLoaded.get()) {
            emulationThread?.pauseEmulation()
        }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        runCatching { context.unregisterComponentCallbacks(this) }
        if (!stopEmulationThread()) return
        if (isGameLoaded.get()) {
            runCatching { LibretroDroid.destroy() }
        }
    }

    override fun sendKeyEvent(action: Int, keyCode: Int, port: Int) {
        runCatching { LibretroDroid.onKeyEvent(port, action, keyCode) }
    }

    override fun sendMotionEvent(source: Int, xAxis: Float, yAxis: Float, port: Int) {
        runCatching { LibretroDroid.onMotionEvent(port, source, xAxis, yAxis) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val position = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val w = width.toFloat().coerceAtLeast(1f)
                val h = height.toFloat().coerceAtLeast(1f)
                PointF(
                    (2f * event.x / w - 1f).coerceIn(-1f, 1f),
                    (2f * event.y / h - 1f).coerceIn(-1f, 1f),
                )
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> PointF(-10f, 10f)
            else -> null
        }
        if (position != null) {
            emulationThread?.postAction { LibretroDroid.onTouchEvent(position.x, position.y) }
        }
        return true
    }

    override fun serializeState(useEmulationThread: Boolean): ByteArray =
        runOnEmulationThread(useEmulationThread) { LibretroDroid.serializeState() } ?: ByteArray(0)

    override fun unserializeState(data: ByteArray, useEmulationThread: Boolean): Boolean =
        runOnEmulationThread(useEmulationThread) { LibretroDroid.unserializeState(data) } ?: false

    override fun serializeSRAM(useEmulationThread: Boolean): ByteArray =
        runOnEmulationThread(useEmulationThread) { LibretroDroid.serializeSRAM() } ?: ByteArray(0)

    override fun unserializeSRAM(data: ByteArray, useEmulationThread: Boolean): Boolean =
        runOnEmulationThread(useEmulationThread) { LibretroDroid.unserializeSRAM(data) } ?: false

    override fun reset(useEmulationThread: Boolean) {
        runOnEmulationThread(useEmulationThread) { LibretroDroid.reset() }
    }

    override fun setCheat(index: Int, enable: Boolean, code: String, useEmulationThread: Boolean) {
        runOnEmulationThread(useEmulationThread) { LibretroDroid.setCheat(index, enable, code) }
    }

    override fun resetCheats(useEmulationThread: Boolean) {
        runOnEmulationThread(useEmulationThread) { LibretroDroid.resetCheat() }
    }

    override fun getVariables(): Array<Variable> =
        runCatching { LibretroDroid.getVariables() }.getOrNull() ?: emptyArray()

    override fun updateVariables(vararg variables: Variable) {
        variables.forEach { pendingVariables.add(it) }
    }

    override fun getAvailableDisks(useEmulationThread: Boolean): Int =
        runOnEmulationThread(useEmulationThread) { LibretroDroid.availableDisks() } ?: 0

    override fun getCurrentDisk(useEmulationThread: Boolean): Int =
        runOnEmulationThread(useEmulationThread) { LibretroDroid.currentDisk() } ?: 0

    override fun changeDisk(index: Int, useEmulationThread: Boolean) {
        runOnEmulationThread(useEmulationThread) { LibretroDroid.changeDisk(index) }
    }

    override fun getControllers(): Array<Array<Controller>> =
        runCatching { LibretroDroid.getControllers() }.getOrNull() ?: emptyArray()

    override fun setControllerType(port: Int, type: Int) {
        runCatching { LibretroDroid.setControllerType(port, type) }
    }

    override fun getGLRetroEvents(): Flow<GLRetroView.GLRetroEvents> = retroEventsSubject

    override fun getGLRetroErrors(): Flow<Int> = errorsSubject

    override fun getRumbleEvents(): Flow<RumbleEvent> = rumbleEventsSubject

    private fun <T> runOnEmulationThread(useEmulationThread: Boolean, action: () -> T): T? {
        val thread = emulationThread
        if (!useEmulationThread || Thread.currentThread() == thread || thread == null || !thread.isAlive) {
            return runCatching(action).getOrNull()
        }
        var result: Result<T>? = null
        val cancelled = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        thread.postAction {
            try {
                if (!cancelled.get()) result = runCatching(action)
            } finally {
                latch.countDown()
            }
        }
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                Timber.w("PrimaVulkanEmulationThread timed out waiting for action")
                return null
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        } finally {
            cancelled.set(true)
        }
        return result?.getOrNull()
    }

    private inner class EmulationThread(
        private val surface: Surface,
    ) : Thread("PrimaVulkanEmulationThread") {
        private val isRunning = AtomicBoolean(true)
        private val isPaused = AtomicBoolean(true)
        private val pendingActions = ConcurrentLinkedQueue<() -> Unit>()

        fun requestStop() {
            isRunning.set(false)
            interrupt()
        }

        fun pauseEmulation() {
            isPaused.set(true)
            postAction { runCatching { LibretroDroid.pause() } }
        }

        fun resumeEmulation() {
            postAction {
                runCatching { LibretroDroid.resume() }
                isPaused.set(false)
            }
        }

        fun onSurfaceChanged(width: Int, height: Int) {
            postAction { runCatching { LibretroDroid.onSurfaceChanged(width, height) } }
        }

        fun postAction(action: () -> Unit) {
            pendingActions.add(action)
            interrupt()
        }

        override fun run() {
            Timber.i("PrimaVulkanEmulationThread: starting")
            try {
                priority = MAX_PRIORITY
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY)

                LibretroDroid.setSurface(surface)

                if (!isGameLoaded.get()) {
                    val gameFilePath = data.gameFilePath
                    val gameVirtualFiles = data.gameVirtualFiles
                    val gameFileBytes = data.gameFileBytes

                    when {
                        gameFilePath != null -> LibretroDroid.loadGameFromPath(gameFilePath)
                        gameVirtualFiles.isNotEmpty() -> {
                            val detached = gameVirtualFiles.map {
                                DetachedVirtualFile(it.virtualPath, it.fileDescriptor.detachFd())
                            }
                            LibretroDroid.loadGameFromVirtualFiles(detached)
                        }
                        gameFileBytes != null -> LibretroDroid.loadGameFromBytes(gameFileBytes)
                    }

                    data.saveRAMState?.let { sram ->
                        LibretroDroid.unserializeSRAM(sram)
                    }
                    isGameLoaded.set(true)
                }

                LibretroDroid.onSurfaceCreated()
                if (pendingSurfaceWidth > 0 && pendingSurfaceHeight > 0) {
                    runCatching {
                        LibretroDroid.onSurfaceChanged(pendingSurfaceWidth, pendingSurfaceHeight)
                    }
                }
                LibretroDroid.setViewport(
                    viewport.left,
                    viewport.top,
                    viewport.width(),
                    viewport.height(),
                )

                if (isResumed.get()) {
                    LibretroDroid.resume()
                    isPaused.set(false)
                } else {
                    LibretroDroid.pause()
                    isPaused.set(true)
                }
                isEmulationReady.set(true)
                retroEventsSubject.tryEmit(GLRetroView.GLRetroEvents.SurfaceCreated)
            } catch (t: Throwable) {
                Timber.e(t, "Failed to initialize Vulkan LibretroDroid")
                errorsSubject.tryEmit(LibretroDroid.ERROR_LOAD_GAME)
                return
            }

            while (isRunning.get()) {
                while (true) {
                    val action = pendingActions.poll() ?: break
                    runCatching { action() }
                }
                while (true) {
                    val variable = pendingVariables.poll() ?: break
                    runCatching { LibretroDroid.updateVariable(variable) }
                }
                if (!isPaused.get()) {
                    try {
                        LibretroDroid.step(null)
                        retroEventsSubject.tryEmit(GLRetroView.GLRetroEvents.FrameRendered)
                    } catch (t: Throwable) {
                        Timber.e(t, "Error in Vulkan LibretroDroid step")
                    }
                } else {
                    try {
                        sleep(10)
                    } catch (e: InterruptedException) {
                        if (!isRunning.get()) break
                    }
                }
            }
            Timber.i("PrimaVulkanEmulationThread: exited")
        }
    }
}
