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
 * PrimaRetro V21.29 Interactive 5-Variant NDS Handheld Skin (Landscape Hybrid + Portrait Dual-Screen):
 * - Dual-screen cutout clipping (Main + Sub in Landscape, Top + Bottom in Portrait)
 * - Native DS stylus/touchscreen pass-through (non-button touches fall through to GLRetroView)
 * - Exact GBA V17 press depth (0.865x scale, +2.9% drop, 0.625x luminance, deep socket shadow)
 * - Mode-aware dual-phase press/release haptics (28ms debounce)
 * - Tap FAST for Fast Forward, long-press FAST (650ms) for 5-skin live picker
 */
class PrimaretroNdsSkinView(
    context: Context,
    private val sink: Sink,
) : View(context) {
    interface Sink {
        fun button(code: Int, down: Boolean)
        fun dpad(x: Float, y: Float)
        fun menu(down: Boolean)
        fun fastForward()
        fun swapScreens()
        fun pointer(x: Float, y: Float)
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
        val variants = arrayOf("obsidian", "cobalt", "smoke", "chrono", "emerald")
        val names = arrayOf(
            "Matte Obsidian Carbon · New 3DS XL",
            "DS Lite Metallic Cobalt · Onyx",
            "Translucent Smoke Crystal · PCB",
            "JRPG Chrono · Astral Clockwork",
            "JRPG Emerald · Dragon Relic",
        )

        // Exact MelonDS Hybrid (772x384 -> 1801x896) in Landscape & Top/Bottom (256x384 -> 960x1440) in Portrait
        fun viewport(landscape: Boolean): RectF =
            if (landscape) {
                RectF(572f / 2408f, 36f / 1080f, 2373f / 2408f, 932f / 1080f)
            } else {
                RectF(60f / 1080f, 44f / 2408f, 1020f / 1080f, 1484f / 2408f)
            }

        private val landScreens = listOf(
            RectF(572f / 2408f, 36f / 1080f, 1766f / 2408f, 932f / 1080f),
            RectF(1776f / 2408f, 36f / 1080f, 2373f / 2408f, 484f / 1080f),
        )
        private val portScreens = listOf(
            RectF(60f / 1080f, 44f / 2408f, 1020f / 1080f, 1484f / 2408f),
        )

        private val keyCodes = mapOf(
            "l" to KeyEvent.KEYCODE_BUTTON_L1,
            "r" to KeyEvent.KEYCODE_BUTTON_R1,
            "x" to KeyEvent.KEYCODE_BUTTON_X,
            "y" to KeyEvent.KEYCODE_BUTTON_Y,
            "a" to KeyEvent.KEYCODE_BUTTON_A,
            "b" to KeyEvent.KEYCODE_BUTTON_B,
            "select" to KeyEvent.KEYCODE_BUTTON_SELECT,
            "start" to KeyEvent.KEYCODE_BUTTON_START,
        )

        private val faceNames = setOf("x", "y", "a", "b")
        private val smallNames = setOf("menu", "fast", "swap", "select", "start", "home")
        private val drawOrder = listOf("l", "r", "dpad", "x", "y", "a", "b", "menu", "fast", "swap", "select", "start", "home")

        private fun defaultControls(landscape: Boolean): List<Control> =
            if (landscape) {
                listOf(
                    Control("menu", 302f / 2408f, 118f / 1080f, 86f / 2408f, 86f / 1080f),
                    Control("fast", 302f / 2408f, 244f / 1080f, 86f / 2408f, 86f / 1080f),
                    Control("swap", 302f / 2408f, 370f / 1080f, 86f / 2408f, 86f / 1080f),
                    Control("l", 84f / 2408f, 502f / 1080f, 168f / 2408f, 124f / 1080f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("dpad", 306f / 2408f, 756f / 1080f, 424f / 2408f, 424f / 1080f),
                    Control("r", 2324f / 2408f, 548f / 1080f, 168f / 2408f, 116f / 1080f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("x", 2104f / 2408f, 650f / 1080f, 152f / 2408f, 152f / 1080f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("y", 1964f / 2408f, 790f / 1080f, 152f / 2408f, 152f / 1080f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("a", 2244f / 2408f, 790f / 1080f, 152f / 2408f, 152f / 1080f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("b", 2104f / 2408f, 930f / 1080f, 152f / 2408f, 152f / 1080f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("select", 904f / 2408f, 1022f / 1080f, 72f / 2408f, 72f / 1080f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("home", 1169f / 2408f, 1030f / 1080f, 192f / 2408f, 84f / 1080f),
                    Control("start", 1434f / 2408f, 1022f / 1080f, 72f / 2408f, 72f / 1080f, KeyEvent.KEYCODE_BUTTON_START),
                )
            } else {
                listOf(
                    Control("l", 102f / 1080f, 1648f / 2408f, 204f / 1080f, 108f / 2408f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("r", 978f / 1080f, 1648f / 2408f, 204f / 1080f, 108f / 2408f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("swap", 456f / 1080f, 1732f / 2408f, 84f / 1080f, 84f / 2408f),
                    Control("fast", 596f / 1080f, 1732f / 2408f, 84f / 1080f, 84f / 2408f),
                    Control("dpad", 250f / 1080f, 1986f / 2408f, 420f / 1080f, 420f / 2408f),
                    Control("x", 802f / 1080f, 1830f / 2408f, 152f / 1080f, 152f / 2408f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("y", 646f / 1080f, 1986f / 2408f, 152f / 1080f, 152f / 2408f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("a", 962f / 1080f, 1986f / 2408f, 152f / 1080f, 152f / 2408f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("b", 802f / 1080f, 2142f / 2408f, 152f / 1080f, 152f / 2408f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("select", 452f / 1080f, 2222f / 2408f, 56f / 1080f, 56f / 2408f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("start", 628f / 1080f, 2222f / 2408f, 56f / 1080f, 56f / 2408f, KeyEvent.KEYCODE_BUTTON_START),
                    Control("menu", 540f / 1080f, 2362f / 2408f, 174f / 1080f, 78f / 2408f),
                )
            }
    }

    private val prefs = context.getSharedPreferences("primaretro_nds_skin", Context.MODE_PRIVATE)
    private var variant = prefs.getString("variant", "obsidian")?.takeIf { it in variants } ?: "obsidian"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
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
    private var activeControls: List<Control> = defaultControls(false)

    private data class Finger(val control: Control, val dx: Int = 0, val dy: Int = 0)
    private val fingers = HashMap<Int, Finger>()
    private var active = emptySet<String>()
    private var ndsSwapped = false
    private var stylusPointerId = -1
    private var dpadX = 0
    private var dpadY = 0
    private var fastLong = false

    private val dstRect = RectF()
    private val innerRect = RectF()
    private val openRect = RectF()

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
        context.assets.open("primaretro_skin/nds/$variant/${orientation()}/$file").use {
            BitmapFactory.decodeStream(it) ?: error("Bad NDS skin asset: $variant/${orientation()}/$file")
        }

    private fun sprite(name: String): Bitmap = sprites.getOrPut(name) { loadBitmap("$name.png") }

    private fun loadVariantControls(): List<Control> {
        return runCatching {
            val raw = context.assets.open("primaretro_skin/nds/$variant/layout.json").bufferedReader().use { it.readText() }
            val obj = JSONObject(raw).getJSONObject(orientation()).getJSONObject("controls")
            drawOrder.mapNotNull { name ->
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
        }.getOrElse { defaultControls(landscape) }
    }

    private fun reload() {
        sprites.clear()
        activeControls = loadVariantControls()
        background = loadBitmap("background.jpg")
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        releaseAll()
        landscape = w > h
        reload()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        background?.let { bg ->
            val saved = canvas.save()
            val rects = if (landscape) landScreens else portScreens
            for (r in rects) {
                openRect.set(r.left * width, r.top * height, r.right * width, r.bottom * height)
                if (Build.VERSION.SDK_INT >= 26) {
                    canvas.clipOutRect(openRect)
                } else {
                    @Suppress("DEPRECATION")
                    canvas.clipRect(openRect, Region.Op.DIFFERENCE)
                }
            }
            dstRect.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(bg, null, dstRect, paint)
            canvas.restoreToCount(saved)
        }

        for (c in activeControls) {
            dstRect.set(
                (c.x - c.w / 2f) * width,
                (c.y - c.h / 2f) * height,
                (c.x + c.w / 2f) * width,
                (c.y + c.h / 2f) * height,
            )
            val bmp = sprite(c.name)
            val pressed = if (c.name == "dpad") (dpadX != 0 || dpadY != 0) else (c.name in active)
            if (pressed) {
                canvas.drawBitmap(bmp, null, dstRect, recessPaint)
                innerRect.set(dstRect)
                if (c.name == "dpad") {
                    innerRect.inset(dstRect.width() * 0.045f, dstRect.height() * 0.045f)
                    innerRect.offset(dpadX * dstRect.width() * 0.018f, dpadY * dstRect.height() * 0.018f)
                } else {
                    innerRect.inset(dstRect.width() * 0.0675f, dstRect.height() * 0.0675f)
                    innerRect.offset(0f, dstRect.height() * 0.029f)
                }
                canvas.drawBitmap(bmp, null, innerRect, depressedPaint)
            } else {
                canvas.drawBitmap(bmp, null, dstRect, paint)
            }
        }
    }

    private fun hit(x: Float, y: Float): Control? =
        activeControls
            .filter {
                val hw = if (it.name in smallNames) max(it.w * 0.85f, if (landscape) 0.036f else 0.080f) else it.w * 0.62f
                val hh = if (it.name in smallNames) max(it.h * 0.85f, if (landscape) 0.065f else 0.035f) else it.h * 0.62f
                abs(x - it.x) <= hw && abs(y - it.y) <= hh
            }
            .minByOrNull { ((x - it.x) / it.w).pow(2) + ((y - it.y) / it.h).pow(2) }

    private fun makeFinger(c: Control, x: Float, y: Float): Finger {
        if (c.name != "dpad") return Finger(c)
        val dx = (x - c.x) / (c.w / 2f)
        val dy = (y - c.y) / (c.h / 2f)
        if (max(abs(dx), abs(dy)) < 0.20f) return Finger(c)
        val ix = if (abs(dx) >= abs(dy) * 0.55f) dx.sign.toInt() else 0
        val iy = if (abs(dy) >= abs(dx) * 0.55f) dy.sign.toInt() else 0
        return Finger(c, dx = ix, dy = iy)
    }

    private fun isMenuActive(set: Set<String>): Boolean = ("menu" in set) || ("home" in set)

    private fun sync(haptics: Boolean = true) {
        val next = fingers.values.map { it.control.name }.toSet()
        for (c in activeControls) {
            if (c.code != 0 && (c.name in active) != (c.name in next)) {
                sink.button(c.code, c.name in next)
            }
        }
        if (isMenuActive(active) != isMenuActive(next)) {
            sink.menu(isMenuActive(next))
        }
        if ("fast" !in active && "fast" in next) {
            fastLong = false
            postDelayed(openPicker, 650)
        }
        if ("fast" in active && "fast" !in next) {
            removeCallbacks(openPicker)
            if (!fastLong) sink.fastForward()
        }
        if ("swap" in active && "swap" !in next) {
            ndsSwapped = !ndsSwapped
            sink.swapScreens()
        }

        val d = fingers.values.firstOrNull { it.control.name == "dpad" }
        val nx = d?.dx ?: 0
        val ny = d?.dy ?: 0
        val dpadChanged = nx != dpadX || ny != dpadY

        if (haptics) {
            val btnDown = (next - active).any { it != "dpad" } || (dpadChanged && (nx != 0 || ny != 0))
            val btnUp = (active - next).any { it != "dpad" } || (dpadChanged && nx == 0 && ny == 0)
            if (btnDown) pulse(true) else if (btnUp) pulse(false)
        }

        if (dpadChanged) {
            dpadX = nx
            dpadY = ny
            sink.dpad(nx.toFloat(), ny.toFloat())
        }
        active = next
        invalidate()
    }

    private fun mapStylusToBuffer(nx: Float, ny: Float): Pair<Float, Float>? {
        return if (landscape) {
            // In Landscape normal: bottom touch screen is on TOP-RIGHT sub screen (landScreens[1])
            // In Landscape swapped: bottom touch screen is on LEFT BIG main screen (landScreens[0])
            val r = if (ndsSwapped) landScreens[0] else landScreens[1]
            if (nx in r.left..r.right && ny in r.top..r.bottom) {
                val u = ((nx - r.left) / r.width()).coerceIn(0f, 1f)
                val v = ((ny - r.top) / r.height()).coerceIn(0f, 1f)
                // Always map onto the bottom half of the raw 256x384 Top/Bottom frame
                u to (0.5f + v * 0.5f)
            } else null
        } else {
            // In Portrait normal: bottom touch screen is bottom half [60..1020, 764..1484]
            // In Portrait swapped: bottom touch screen is top half [60..1020, 44..764]
            val f = portScreens[0]
            val topY = if (ndsSwapped) f.top else (f.top + f.height() * 0.5f)
            val botY = if (ndsSwapped) (f.top + f.height() * 0.5f) else f.bottom
            if (nx in f.left..f.right && ny in topY..botY) {
                val u = ((nx - f.left) / f.width()).coerceIn(0f, 1f)
                val v = ((ny - topY) / (botY - topY)).coerceIn(0f, 1f)
                u to (0.5f + v * 0.5f)
            } else null
        }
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
                if (c != null) {
                    fingers[id] = makeFinger(c, x, y)
                } else {
                    val pt = mapStylusToBuffer(x, y)
                    if (pt != null) {
                        stylusPointerId = id
                        sink.pointer(pt.first, pt.second)
                    } else if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                        return false
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (j in 0 until e.pointerCount) {
                    val p = e.getPointerId(j)
                    val x = e.getX(j) / width
                    val y = e.getY(j) / height
                    if (p == stylusPointerId) {
                        val pt = mapStylusToBuffer(x, y)
                        if (pt != null) sink.pointer(pt.first, pt.second)
                        continue
                    }
                    val old = fingers[p] ?: continue
                    when {
                        old.control.name == "dpad" -> fingers[p] = makeFinger(old.control, x, y)
                        old.control.name in faceNames -> {
                            val c = hit(x, y)
                            if (c != null && c.name in faceNames) fingers[p] = makeFinger(c, x, y)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (id == stylusPointerId) {
                    stylusPointerId = -1
                    sink.pointer(-1f, -1f)
                }
                fingers.remove(id)
            }
            MotionEvent.ACTION_CANCEL -> {
                if (stylusPointerId != -1) {
                    stylusPointerId = -1
                    sink.pointer(-1f, -1f)
                }
                releaseAll()
                return true
            }
        }
        sync()
        return true
    }

    fun releaseAll() {
        fastLong = true
        removeCallbacks(openPicker)
        fingers.clear()
        sync(false)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) releaseAll()
    }

    override fun onDetachedFromWindow() {
        releaseAll()
        super.onDetachedFromWindow()
    }

    private fun pickSkin() {
        val current = variants.indexOf(variant).coerceAtLeast(0)
        AlertDialog.Builder(context)
            .setTitle("PrimaRetro NDS Skin")
            .setSingleChoiceItems(names, current) { d, which ->
                variant = variants[which]
                prefs.edit().putString("variant", variant).apply()
                reload()
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
