package com.swordfish.lemuroid.app.shared.game.view

import android.graphics.RectF
import android.view.SurfaceView
import android.view.View
import androidx.lifecycle.LifecycleObserver
import com.omnidroid.libretrodroid.Controller
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.RumbleEvent
import com.omnidroid.libretrodroid.Variable
import kotlinx.coroutines.flow.Flow

/**
 * Common abstraction over OpenGL ES ([PrimaGLRetroView]) and native Vulkan ([PrimaVulkanRetroView])
 * so all game ViewModels, saves, touch controls, and cheat dialogs work seamlessly with either backend.
 */
interface PrimaGameView {
    var audioEnabled: Boolean
    var frameSpeed: Float
    var viewport: RectF

    fun asView(): View
    fun asSurfaceView(): SurfaceView
    fun lifecycleObserver(): LifecycleObserver
    fun disableTouchEvents()
    fun queueEvent(runnable: Runnable)

    fun sendKeyEvent(action: Int, keyCode: Int, port: Int = 0)
    fun sendMotionEvent(source: Int, xAxis: Float, yAxis: Float, port: Int = 0)

    fun serializeState(useEmulationThread: Boolean = true): ByteArray
    fun unserializeState(data: ByteArray, useEmulationThread: Boolean = true): Boolean
    fun serializeSRAM(useEmulationThread: Boolean = true): ByteArray
    fun unserializeSRAM(data: ByteArray, useEmulationThread: Boolean = true): Boolean
    fun reset(useEmulationThread: Boolean = true)

    fun setCheat(index: Int, enable: Boolean, code: String, useEmulationThread: Boolean = true)
    fun resetCheats(useEmulationThread: Boolean = true)

    fun getVariables(): Array<Variable>
    fun updateVariables(vararg variables: Variable)

    fun getAvailableDisks(useEmulationThread: Boolean = true): Int
    fun getCurrentDisk(useEmulationThread: Boolean = true): Int
    fun changeDisk(index: Int, useEmulationThread: Boolean = true)

    fun getControllers(): Array<Array<Controller>>
    fun setControllerType(port: Int, type: Int)

    fun getGLRetroEvents(): Flow<GLRetroView.GLRetroEvents>
    fun getGLRetroErrors(): Flow<Int>
    fun getRumbleEvents(): Flow<RumbleEvent>
}

class PrimaGLRetroView(
    private val glView: GLRetroView,
) : PrimaGameView {
    override var audioEnabled: Boolean
        get() = glView.audioEnabled
        set(value) {
            glView.audioEnabled = value
        }

    override var frameSpeed: Float
        get() = glView.frameSpeed
        set(value) {
            glView.frameSpeed = value
        }

    override var viewport: RectF
        get() = glView.viewport
        set(value) {
            glView.viewport = value
        }

    override fun asView(): View = glView

    override fun asSurfaceView(): SurfaceView = glView

    override fun lifecycleObserver(): LifecycleObserver = glView

    override fun disableTouchEvents() {
        glView.setOnTouchListener { _, _ -> true }
    }

    override fun queueEvent(runnable: Runnable) {
        glView.queueEvent(runnable)
    }

    override fun sendKeyEvent(action: Int, keyCode: Int, port: Int) {
        glView.sendKeyEvent(action, keyCode, port)
    }

    override fun sendMotionEvent(source: Int, xAxis: Float, yAxis: Float, port: Int) {
        glView.sendMotionEvent(source, xAxis, yAxis, port)
    }

    override fun serializeState(useEmulationThread: Boolean): ByteArray =
        glView.serializeState(useEmulationThread) ?: ByteArray(0)

    override fun unserializeState(data: ByteArray, useEmulationThread: Boolean): Boolean =
        glView.unserializeState(data, useEmulationThread)

    override fun serializeSRAM(useEmulationThread: Boolean): ByteArray =
        glView.serializeSRAM(useEmulationThread) ?: ByteArray(0)

    override fun unserializeSRAM(data: ByteArray, useEmulationThread: Boolean): Boolean =
        glView.unserializeSRAM(data, useEmulationThread)

    override fun reset(useEmulationThread: Boolean) {
        glView.reset(useEmulationThread)
    }

    override fun setCheat(index: Int, enable: Boolean, code: String, useEmulationThread: Boolean) {
        glView.setCheat(index, enable, code, useEmulationThread)
    }

    override fun resetCheats(useEmulationThread: Boolean) {
        glView.resetCheats(useEmulationThread)
    }

    override fun getVariables(): Array<Variable> = glView.getVariables()

    override fun updateVariables(vararg variables: Variable) {
        glView.updateVariables(*variables)
    }

    override fun getAvailableDisks(useEmulationThread: Boolean): Int =
        glView.getAvailableDisks(useEmulationThread)

    override fun getCurrentDisk(useEmulationThread: Boolean): Int =
        glView.getCurrentDisk(useEmulationThread)

    override fun changeDisk(index: Int, useEmulationThread: Boolean) {
        glView.changeDisk(index, useEmulationThread)
    }

    override fun getControllers(): Array<Array<Controller>> = glView.getControllers()

    override fun setControllerType(port: Int, type: Int) {
        glView.setControllerType(port, type)
    }

    override fun getGLRetroEvents(): Flow<GLRetroView.GLRetroEvents> = glView.getGLRetroEvents()

    override fun getGLRetroErrors(): Flow<Int> = glView.getGLRetroErrors()

    override fun getRumbleEvents(): Flow<RumbleEvent> = glView.getRumbleEvents()
}
