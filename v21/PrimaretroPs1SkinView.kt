package com.swordfish.lemuroid.app.mobile.feature.game

import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.swordfish.lemuroid.app.shared.settings.HapticFeedbackMode
import org.json.JSONObject
import kotlin.math.*

/**
 * Interactive 5-variant PS1 DualShock handheld skin
 * (Classic Retro ABS, Stealth Obsidian Carbon, Translucent Smoke Crystal,
 *  JRPG Mako Reactor, JRPG Astral Relic)
 * with GBA V17 measured press depth, 4 independent D-pad arrow caps,
 * full multi-touch 360-degree dual analog sticks, mode-aware haptics,
 * and long-press Fast-Forward skin picker.
 */
class PrimaretroPs1SkinView(
    context: Context,
    private val sink: Sink,
) : View(context) {
    interface Sink {
        fun button(code: Int, down: Boolean)
        fun dpad(x: Float, y: Float)
        fun analogLeft(x: Float, y: Float)
        fun analogRight(x: Float, y: Float)
        fun menu(down: Boolean)
        fun fastForward()
    }

    data class Control(
        val name: String,
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val code: Int = 0,
    )

    companion object {
        val variants = arrayOf("classic", "obsidian", "smoke", "mako", "astral")
        val names = arrayOf(
            "PS1 Classic · Retro Gray ABS",
            "Stealth Obsidian · Carbon Titanium",
            "Translucent Smoke · Internal PCB",
            "JRPG Mako Reactor · Forged Steel",
            "JRPG Astral Relic · Royal Filigree",
        )

        fun viewport(landscape: Boolean): RectF =
            if (landscape) {
                RectF(614f / 2408f, 62f / 1080f, 1794f / 2408f, 947f / 1080f)
            } else {
                RectF(48f / 1080f, 164f / 2408f, 1032f / 1080f, 902f / 2408f)
            }

        private val keyCodes = mapOf(
            "l1" to KeyEvent.KEYCODE_BUTTON_L1,
            "l2" to KeyEvent.KEYCODE_BUTTON_L2,
            "r1" to KeyEvent.KEYCODE_BUTTON_R1,
            "r2" to KeyEvent.KEYCODE_BUTTON_R2,
            "triangle" to KeyEvent.KEYCODE_BUTTON_X,
            "circle" to KeyEvent.KEYCODE_BUTTON_A,
            "cross" to KeyEvent.KEYCODE_BUTTON_B,
            "square" to KeyEvent.KEYCODE_BUTTON_Y,
            "select" to KeyEvent.KEYCODE_BUTTON_SELECT,
            "start" to KeyEvent.KEYCODE_BUTTON_START,
        )

        private val faceNames = setOf("triangle", "circle", "cross", "square")
        private val dpadCapNames = setOf("dpad_u", "dpad_r", "dpad_d", "dpad_l")
        private val hitOrder = listOf(
            "l1", "l2", "r1", "r2",
            "dpad",
            "triangle", "circle", "cross", "square",
            "analog_l", "analog_r",
            "menu", "select", "start", "fast",
        )
    }

    private val prefs = context.getSharedPreferences("primaretro_ps1_skin", Context.MODE_PRIVATE)
    private var variant = prefs.getString("variant", "classic")?.takeIf { it in variants } ?: "classic"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // Exact GBA V17 measured press depth (0.865x scale, +2.9% drop, 0.625x brightness, deep socket shadow)
    private val recessPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
        alpha = 248
    }
    private val depressedPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            floatArrayOf(
                0.625f, 0f, 0f, 0f, 0f,
                0f, 0.625f, 0f, 0f, 0f,
                0f, 0f, 0.625f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
    }

    @Suppress("DEPRECATION")
    private val vibrator by lazy { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    private var hapticMode = HapticFeedbackMode.NONE
    private var lastHaptic = -1000L

    fun setTouchHaptics(mode: HapticFeedbackMode) {
        hapticMode = mode
    }

    @Suppress("DEPRECATION")
    private fun pulse(down: Boolean) {
        if (hapticMode == HapticFeedbackMode.NONE || (!down && hapticMode != HapticFeedbackMode.PRESS_RELEASE)) return
        val now = SystemClock.uptimeMillis()
        if (now - lastHaptic < 28L) return
        lastHaptic = now
        val v = vibrator
        val ms = if (down) 19L else 10L
        val ok = runCatching {
            if (v == null || !v.hasVibrator()) {
                false
            } else {
                if (Build.VERSION.SDK_INT >= 26) {
                    val amp = if (v.hasAmplitudeControl()) (if (down) 190 else 105) else VibrationEffect.DEFAULT_AMPLITUDE
                    v.vibrate(VibrationEffect.createOneShot(ms, amp))
                } else {
                    v.vibrate(ms)
                }
                true
            }
        }.getOrDefault(false)
        if (!ok) {
            performHapticFeedback(
                if (down || Build.VERSION.SDK_INT < 27) HapticFeedbackConstants.KEYBOARD_TAP else HapticFeedbackConstants.KEYBOARD_RELEASE
            )
        }
    }

    private val sprites = HashMap<String, Bitmap>()
    private var background: Bitmap? = null
    private var landscape = false
    private var controls: List<Control> = emptyList()
    private var dpadCaps: Map<String, Control> = emptyMap()

    private data class Finger(
        val control: Control,
        val dx: Int = 0,
        val dy: Int = 0,
        val ax: Float = 0f,
        val ay: Float = 0f,
    )

    private val fingers = HashMap<Int, Finger>()
    private var active = emptySet<String>()
    private var dpadX = 0
    private var dpadY = 0
    private var analogLX = 0f
    private var analogLY = 0f
    private var analogRX = 0f
    private var analogRY = 0f
    private var fastLong = false

    private val openPicker = Runnable {
        if ("fast" in active) {
            fastLong = true
            releaseAll()
            pickSkin()
        }
    }

    init {
        isClickable = true
        isFocusable = false
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    private fun orientation(): String = if (landscape) "landscape" else "portrait"

    private fun loadBitmap(file: String): Bitmap =
        context.assets.open("primaretro_skin/ps1/$variant/${orientation()}/$file").use {
            BitmapFactory.decodeStream(it) ?: error("Bad PS1 skin asset: $variant/${orientation()}/$file")
        }

    private fun sprite(name: String): Bitmap = sprites.getOrPut(name) { loadBitmap("$name.png") }

    private fun loadVariantControls() {
        val raw = context.assets.open("primaretro_skin/ps1/$variant/layout.json").bufferedReader().use { it.readText() }
        val obj = JSONObject(raw).getJSONObject(orientation()).getJSONObject("controls")
        controls = hitOrder.mapNotNull { name ->
            if (!obj.has(name)) return@mapNotNull null
            val a = obj.getJSONArray(name)
            Control(
                name = name,
                x = a.getDouble(0).toFloat(),
                y = a.getDouble(1).toFloat(),
                w = a.getDouble(2).toFloat(),
                h = a.getDouble(3).toFloat(),
                code = keyCodes[name] ?: 0,
            )
        }
        val caps = HashMap<String, Control>()
        for (name in dpadCapNames) {
            if (obj.has(name)) {
                val a = obj.getJSONArray(name)
                caps[name] = Control(
                    name = name,
                    x = a.getDouble(0).toFloat(),
                    y = a.getDouble(1).toFloat(),
                    w = a.getDouble(2).toFloat(),
                    h = a.getDouble(3).toFloat(),
                )
            }
        }
        dpadCaps = caps
    }

    private fun reload() {
        sprites.clear()
        loadVariantControls()
        background = loadBitmap("background.jpg")
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        releaseAll()
        landscape = w > h
        reload()
    }

    private fun rectFor(c: Control): RectF = RectF(
        (c.x - c.w / 2f) * width,
        (c.y - c.h / 2f) * height,
        (c.x + c.w / 2f) * width,
        (c.y + c.h / 2f) * height,
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        background?.let { bg ->
            val v = viewport(landscape)
            val opening = RectF(v.left * width, v.top * height, v.right * width, v.bottom * height)
            val saved = canvas.save()
            if (Build.VERSION.SDK_INT >= 26) {
                canvas.clipOutRect(opening)
            } else {
                @Suppress("DEPRECATION")
                canvas.clipRect(opening, Region.Op.DIFFERENCE)
            }
            canvas.drawBitmap(bg, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
            canvas.restoreToCount(saved)
        }

        for (c in controls) {
            when (c.name) {
                "dpad" -> {
                    drawDpadCap(canvas, "dpad_u", 0, -1, dpadY < 0)
                    drawDpadCap(canvas, "dpad_r", 1, 0, dpadX > 0)
                    drawDpadCap(canvas, "dpad_d", 0, 1, dpadY > 0)
                    drawDpadCap(canvas, "dpad_l", -1, 0, dpadX < 0)
                }
                "analog_l" -> drawAnalog(canvas, c, "analog_l" in active, analogLX, analogLY)
                "analog_r" -> drawAnalog(canvas, c, "analog_r" in active, analogRX, analogRY)
                else -> {
                    val dst = rectFor(c)
                    val bmp = sprite(c.name)
                    if (c.name in active) {
                        canvas.drawBitmap(bmp, null, dst, recessPaint)
                        val inner = RectF(dst)
                        inner.inset(dst.width() * 0.0675f, dst.height() * 0.0675f)
                        inner.offset(0f, dst.height() * 0.029f)
                        canvas.drawBitmap(bmp, null, inner, depressedPaint)
                    } else {
                        canvas.drawBitmap(bmp, null, dst, paint)
                    }
                }
            }
        }
    }

    private fun drawAnalog(canvas: Canvas, c: Control, engaged: Boolean, ax: Float, ay: Float) {
        val dst = rectFor(c)
        val bmp = sprite(c.name)
        if (engaged) {
            val shifted = RectF(dst)
            shifted.inset(dst.width() * 0.025f, dst.height() * 0.025f)
            shifted.offset(ax * dst.width() * 0.18f, ay * dst.height() * 0.18f)
            canvas.drawBitmap(bmp, null, shifted, depressedPaint)
        } else {
            canvas.drawBitmap(bmp, null, dst, paint)
        }
    }

    private fun drawDpadCap(
        canvas: Canvas,
        capKey: String,
        dirX: Int,
        dirY: Int,
        pressed: Boolean,
    ) {
        val capCtrl = dpadCaps[capKey] ?: return
        val dst = rectFor(capCtrl)
        val capBmp = sprite(capKey)
        if (!pressed) {
            canvas.drawBitmap(capBmp, null, dst, paint)
            return
        }
        canvas.drawBitmap(capBmp, null, dst, recessPaint)
        val inner = RectF(dst)
        inner.inset(dst.width() * 0.0675f, dst.height() * 0.0675f)
        inner.offset(dirX * dst.width() * 0.025f, dirY * dst.height() * 0.025f + dst.height() * 0.018f)
        canvas.drawBitmap(capBmp, null, inner, depressedPaint)
    }

    private fun hit(x: Float, y: Float): Control? =
        controls
            .filter { abs(x - it.x) <= it.w * 0.64f && abs(y - it.y) <= it.h * 0.64f }
            .minByOrNull { ((x - it.x) / it.w).pow(2) + ((y - it.y) / it.h).pow(2) }

    private fun makeFinger(c: Control, x: Float, y: Float): Finger {
        return when (c.name) {
            "dpad" -> {
                val dx = (x - c.x) / (c.w / 2f)
                val dy = (y - c.y) / (c.h / 2f)
                if (max(abs(dx), abs(dy)) < 0.20f) {
                    Finger(c)
                } else {
                    val ix = if (abs(dx) >= abs(dy) * 0.55f) dx.sign.toInt() else 0
                    val iy = if (abs(dy) >= abs(dx) * 0.55f) dy.sign.toInt() else 0
                    Finger(c, dx = ix, dy = iy)
                }
            }
            "analog_l", "analog_r" -> {
                var dx = (x - c.x) / (c.w * 0.34f)
                var dy = (y - c.y) / (c.h * 0.34f)
                val mag = hypot(dx, dy)
                if (mag > 1f) {
                    dx /= mag
                    dy /= mag
                }
                if (mag < 0.05f) {
                    dx = 0f
                    dy = 0f
                }
                Finger(c, ax = dx, ay = dy)
            }
            else -> Finger(c)
        }
    }

    private fun sync(haptics: Boolean = true) {
        val next = fingers.values.map { it.control.name }.toSet()
        for (c in controls) {
            if (c.code != 0 && (c.name in active) != (c.name in next)) {
                sink.button(c.code, c.name in next)
            }
        }
        if (("menu" in active) != ("menu" in next)) {
            sink.menu("menu" in next)
        }
        if ("fast" !in active && "fast" in next) {
            fastLong = false
            postDelayed(openPicker, 650)
        }
        if ("fast" in active && "fast" !in next) {
            removeCallbacks(openPicker)
            if (!fastLong) sink.fastForward()
        }

        val d = fingers.values.firstOrNull { it.control.name == "dpad" }
        val nx = d?.dx ?: 0
        val ny = d?.dy ?: 0
        val dpadChanged = nx != dpadX || ny != dpadY

        val al = fingers.values.firstOrNull { it.control.name == "analog_l" }
        val nalx = al?.ax ?: 0f
        val naly = al?.ay ?: 0f
        val alChanged = abs(nalx - analogLX) > 0.005f || abs(naly - analogLY) > 0.005f

        val ar = fingers.values.firstOrNull { it.control.name == "analog_r" }
        val narx = ar?.ax ?: 0f
        val nary = ar?.ay ?: 0f
        val arChanged = abs(narx - analogRX) > 0.005f || abs(nary - analogRY) > 0.005f

        if (haptics) {
            val isAnalog = setOf("dpad", "analog_l", "analog_r")
            val btnDown = (next - active).any { it !in isAnalog } || (dpadChanged && (nx != 0 || ny != 0))
            val btnUp = (active - next).any { it !in isAnalog } || (dpadChanged && nx == 0 && ny == 0)
            if (btnDown) pulse(true) else if (btnUp) pulse(false)
        }

        if (dpadChanged) {
            dpadX = nx
            dpadY = ny
            sink.dpad(nx.toFloat(), ny.toFloat())
        }
        if (alChanged) {
            analogLX = nalx
            analogLY = naly
            sink.analogLeft(nalx, naly)
        }
        if (arChanged) {
            analogRX = narx
            analogRY = nary
            sink.analogRight(narx, nary)
        }
        active = next
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (width == 0 || height == 0) return false
        val i = e.actionIndex
        val id = e.getPointerId(i)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(i) / width
                val y = e.getY(i) / height
                val c = hit(x, y)
                if (c == null && e.actionMasked == MotionEvent.ACTION_DOWN) return false
                if (c != null) fingers[id] = makeFinger(c, x, y)
            }
            MotionEvent.ACTION_MOVE -> {
                for (j in 0 until e.pointerCount) {
                    val p = e.getPointerId(j)
                    val old = fingers[p] ?: continue
                    val x = e.getX(j) / width
                    val y = e.getY(j) / height
                    when {
                        old.control.name == "dpad" || old.control.name == "analog_l" || old.control.name == "analog_r" -> {
                            fingers[p] = makeFinger(old.control, x, y)
                        }
                        old.control.name in faceNames -> {
                            val c = hit(x, y)
                            if (c != null && c.name in faceNames) {
                                fingers[p] = makeFinger(c, x, y)
                            }
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> fingers.remove(id)
            MotionEvent.ACTION_CANCEL -> {
                releaseAll()
                return true
            }
        }
        sync()
        return true
    }

    private fun releaseAll() {
        removeCallbacks(openPicker)
        fingers.clear()
        sync(haptics = false)
    }

    private fun pickSkin() {
        val current = variants.indexOf(variant).coerceAtLeast(0)
        AlertDialog.Builder(context)
            .setTitle("PrimaRetro PS1 Skin")
            .setSingleChoiceItems(names, current) { dialog, which ->
                variant = variants[which]
                prefs.edit().putString("variant", variant).apply()
                reload()
                dialog.dismiss()
            }
            .show()
    }

    override fun onDetachedFromWindow() {
        releaseAll()
        sprites.clear()
        background = null
        super.onDetachedFromWindow()
    }
}
