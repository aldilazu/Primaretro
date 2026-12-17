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
 * Interactive 6-variant SNES handheld skin built on the exact GBA V17 / PSP layered sprite engine:
 * - Clean buttonless chassis background + individual pixel-perfect transparent PNG button sprites
 * - Per-variant layout.json coordinates calibrated to each skin's exact cap geometry
 * - Exact GBA V17 recessed silhouette shadow (recessPaint) + depressed cap inset/offset (depressedPaint)
 * - Mode-aware dual-phase press/release haptics + long-press Fast-Forward skin picker
 */
class PrimaretroSnesSkinView(
    context: Context,
    private val sink: Sink,
) : View(context) {
    interface Sink {
        fun button(code: Int, down: Boolean)
        fun dpad(x: Float, y: Float)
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
        val variants = arrayOf(
            "sfc_classic",
            "snes_lavender",
            "smoke_black",
            "ff6_magitek",
            "dq_zenithia",
            "mana_tree",
        )
        val names = arrayOf(
            "Super Famicom Classic",
            "SNES US Lavender",
            "Smoke Black Translucent",
            "FF VI: Magitek Collector",
            "Dragon Quest: Zenithia",
            "Mana & Terranigma",
        )

        fun viewport(landscape: Boolean): RectF =
            if (landscape) {
                RectF(604f / 2408f, 74f / 1080f, 1804f / 2408f, 974f / 1080f)
            } else {
                RectF(40f / 1080f, 110f / 2408f, 1040f / 1080f, 860f / 2408f)
            }

        private val keyCodes = mapOf(
            "l" to KeyEvent.KEYCODE_BUTTON_L1,
            "r" to KeyEvent.KEYCODE_BUTTON_R1,
            "x" to KeyEvent.KEYCODE_BUTTON_X,
            "b" to KeyEvent.KEYCODE_BUTTON_B,
            "y" to KeyEvent.KEYCODE_BUTTON_Y,
            "a" to KeyEvent.KEYCODE_BUTTON_A,
            "select" to KeyEvent.KEYCODE_BUTTON_SELECT,
            "start" to KeyEvent.KEYCODE_BUTTON_START,
        )

        private val controlOrder = listOf(
            "l", "r", "dpad", "x", "b", "y", "a", "select", "start", "menu", "fast"
        )

        private val faceNames = setOf("x", "y", "a", "b")

        private fun defaultControls(landscape: Boolean): List<Control> =
            if (landscape) {
                listOf(
                    Control("l", 302f / 2408f, 118f / 1080f, 450f / 2408f, 114f / 1080f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("r", 2106f / 2408f, 118f / 1080f, 450f / 2408f, 114f / 1080f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("dpad", 302f / 2408f, 520f / 1080f, 480f / 2408f, 480f / 1080f),
                    Control("x", 2106f / 2408f, 358f / 1080f, 180f / 2408f, 180f / 1080f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("b", 2106f / 2408f, 682f / 1080f, 180f / 2408f, 180f / 1080f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("y", 1944f / 2408f, 520f / 1080f, 180f / 2408f, 180f / 1080f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("a", 2268f / 2408f, 520f / 1080f, 180f / 2408f, 180f / 1080f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("menu", 185f / 2408f, 956f / 1080f, 168f / 2408f, 56f / 1080f),
                    Control("select", 415f / 2408f, 956f / 1080f, 168f / 2408f, 56f / 1080f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("start", 1993f / 2408f, 956f / 1080f, 168f / 2408f, 56f / 1080f, KeyEvent.KEYCODE_BUTTON_START),
                    Control("fast", 2223f / 2408f, 956f / 1080f, 168f / 2408f, 56f / 1080f),
                )
            } else {
                listOf(
                    Control("l", 168f / 1080f, 1055f / 2408f, 250f / 1080f, 82f / 2408f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("menu", 435f / 1080f, 1055f / 2408f, 146f / 1080f, 58f / 2408f),
                    Control("fast", 645f / 1080f, 1055f / 2408f, 146f / 1080f, 58f / 2408f),
                    Control("r", 912f / 1080f, 1055f / 2408f, 250f / 1080f, 82f / 2408f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("dpad", 268f / 1080f, 1480f / 2408f, 456f / 1080f, 456f / 2408f),
                    Control("x", 812f / 1080f, 1332f / 2408f, 164f / 1080f, 164f / 2408f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("b", 812f / 1080f, 1628f / 2408f, 164f / 1080f, 164f / 2408f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("y", 664f / 1080f, 1480f / 2408f, 164f / 1080f, 164f / 2408f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("a", 960f / 1080f, 1480f / 2408f, 164f / 1080f, 164f / 2408f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("select", 415f / 1080f, 1895f / 2408f, 184f / 1080f, 62f / 2408f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("start", 665f / 1080f, 1895f / 2408f, 184f / 1080f, 62f / 2408f, KeyEvent.KEYCODE_BUTTON_START),
                )
            }
    }

    private val prefs = context.getSharedPreferences("primaretro_snes_skin", Context.MODE_PRIVATE)
    private var variant = prefs.getString("variant", "sfc_classic")?.takeIf { it in variants } ?: "sfc_classic"

    // Exact GBA V17 press rendering paints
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

    private var landscape = true
    private var loadedVariant = ""
    private var loadedLandscape: Boolean? = null
    private var background: Bitmap? = null
    private val sprites = HashMap<String, Bitmap>()
    private var activeControls: List<Control> = defaultControls(true)

    private data class Finger(val control: Control, val nx: Float, val ny: Float)
    private val fingers = LinkedHashMap<Int, Finger>()
    private var active = emptySet<String>()
    private var dpadX = 0
    private var dpadY = 0
    private var fastLong = false

    private val dstRect = RectF()
    private val openingRect = RectF()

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

    fun setTouchHaptics(mode: HapticFeedbackMode) {
        hapticMode = mode
    }

    // Exact GBA V17 dual-phase haptic pulse
    @Suppress("DEPRECATION")
    private fun pulse(down: Boolean) {
        if (hapticMode == HapticFeedbackMode.NONE ||
            (!down && hapticMode != HapticFeedbackMode.PRESS_RELEASE)
        ) {
            return
        }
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
                if (down || Build.VERSION.SDK_INT < 27) HapticFeedbackConstants.KEYBOARD_TAP else HapticFeedbackConstants.KEYBOARD_RELEASE,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
            )
        }
    }

    private fun orientation(): String = if (landscape) "landscape" else "portrait"

    private fun loadBitmapOrNull(file: String): Bitmap? =
        runCatching {
            context.assets.open("primaretro_skin/snes/$variant/${orientation()}/$file").use {
                BitmapFactory.decodeStream(it)
            }
        }.getOrNull()

    private fun sprite(name: String): Bitmap? =
        sprites[name] ?: loadBitmapOrNull("$name.png")?.also { sprites[name] = it }

    private fun loadVariantControls(): List<Control> {
        return runCatching {
            val raw = context.assets.open("primaretro_skin/snes/$variant/layout.json").bufferedReader().use { it.readText() }
            val obj = JSONObject(raw).getJSONObject(orientation()).getJSONObject("controls")
            controlOrder.mapNotNull { name ->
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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        releaseAll()
        landscape = w >= h
        reload()
    }

    private fun reload() {
        if (loadedVariant == variant && loadedLandscape == landscape && background != null) return
        loadedVariant = variant
        loadedLandscape = landscape
        sprites.values.forEach { it.recycle() }
        sprites.clear()
        background?.recycle()
        background = null

        activeControls = loadVariantControls()
        background = loadBitmapOrNull("background.png")
        for (c in activeControls) {
            sprite(c.name)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        background?.let { bg ->
            val v = viewport(landscape)
            openingRect.set(v.left * w, v.top * h, v.right * w, v.bottom * h)
            val saved = canvas.save()
            if (Build.VERSION.SDK_INT >= 26) {
                canvas.clipOutRect(openingRect)
            } else {
                @Suppress("DEPRECATION")
                canvas.clipRect(openingRect, Region.Op.DIFFERENCE)
            }
            dstRect.set(0f, 0f, w, h)
            canvas.drawBitmap(bg, null, dstRect, paint)
            canvas.restoreToCount(saved)
        }

        for (c in activeControls) {
            val bmp = sprite(c.name) ?: continue
            val dst = RectF(
                (c.x - c.w / 2f) * w,
                (c.y - c.h / 2f) * h,
                (c.x + c.w / 2f) * w,
                (c.y + c.h / 2f) * h,
            )
            val down = if (c.name == "dpad") (dpadX != 0 || dpadY != 0) else (c.name in active)
            if (down) {
                // Exact GBA V17 tactile depression:
                // 1) Pixel-perfect dark recessed silhouette in the original socket
                canvas.drawBitmap(bmp, null, dst, recessPaint)
                // 2) Slightly smaller shaded cap shifted deeper into the socket
                val inset = if (c.name == "dpad") 0.052f else 0.0675f
                val inner = RectF(dst)
                inner.inset(dst.width() * inset, dst.height() * inset)
                if (c.name == "dpad") {
                    inner.offset(dpadX * dst.width() * 0.022f, dpadY * dst.height() * 0.022f)
                } else {
                    inner.offset(0f, dst.height() * 0.029f)
                }
                canvas.drawBitmap(bmp, null, inner, depressedPaint)
            } else {
                canvas.drawBitmap(bmp, null, dst, paint)
            }
        }
    }

    private fun hit(x: Float, y: Float): Control? =
        activeControls
            .filter { abs(x - it.x) <= it.w * 0.72f && abs(y - it.y) <= it.h * 0.72f }
            .minByOrNull { ((x - it.x) / it.w).pow(2) + ((y - it.y) / it.h).pow(2) }

    private fun makeFinger(c: Control, x: Float, y: Float): Finger = Finger(c, x, y)

    private fun sync(allowHaptics: Boolean = true) {
        val next = LinkedHashSet<String>()
        var ndx = 0
        var ndy = 0
        for (f in fingers.values) {
            if (f.control.name == "dpad") {
                val dx = (f.nx - f.control.x) / (f.control.w * 0.5f)
                val dy = (f.ny - f.control.y) / (f.control.h * 0.5f)
                val mag = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (mag > 0.16f) {
                    val angle = atan2(dy.toDouble(), dx.toDouble())
                    val sector = ((angle + Math.PI) / (Math.PI / 4.0) + 0.5).toInt() and 7
                    when (sector) {
                        0 -> { ndx = -1; ndy = 0 }
                        1 -> { ndx = -1; ndy = -1 }
                        2 -> { ndx = 0; ndy = -1 }
                        3 -> { ndx = 1; ndy = -1 }
                        4 -> { ndx = 1; ndy = 0 }
                        5 -> { ndx = 1; ndy = 1 }
                        6 -> { ndx = 0; ndy = 1 }
                        7 -> { ndx = -1; ndy = 1 }
                    }
                }
            } else {
                next.add(f.control.name)
            }
        }

        for (c in activeControls) {
            if (c.code != 0) {
                val was = c.name in active
                val now = c.name in next
                if (was != now) {
                    sink.button(c.code, now)
                }
            }
        }

        val wasMenu = "menu" in active
        val nowMenu = "menu" in next
        if (wasMenu != nowMenu) {
            sink.menu(nowMenu)
        }

        val wasFast = "fast" in active
        val nowFast = "fast" in next
        if (!wasFast && nowFast) {
            fastLong = false
            postDelayed(openPicker, 550L)
        } else if (wasFast && !nowFast) {
            removeCallbacks(openPicker)
            if (!fastLong) sink.fastForward()
        }

        val directionChanged = ndx != dpadX || ndy != dpadY
        if (allowHaptics) {
            val down = (next - active).any { it != "dpad" } || (directionChanged && (ndx != 0 || ndy != 0))
            val up = (active - next).any { it != "dpad" } || (directionChanged && ndx == 0 && ndy == 0)
            if (down) pulse(true) else if (up) pulse(false)
        }

        if (directionChanged) {
            dpadX = ndx
            dpadY = ndy
            sink.dpad(ndx.toFloat(), ndy.toFloat())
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
                        old.control.name == "dpad" -> {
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
            else -> return true
        }
        sync(true)
        return true
    }

    private fun releaseAll() {
        removeCallbacks(openPicker)
        fingers.clear()
        sync(false)
    }

    private fun pickSkin() {
        val currentIdx = variants.indexOf(variant).coerceAtLeast(0)
        AlertDialog.Builder(context)
            .setTitle("Pilih Skin SNES PrimaRetro")
            .setSingleChoiceItems(names, currentIdx) { dlg, which ->
                val chosen = variants.getOrNull(which) ?: return@setSingleChoiceItems
                if (chosen != variant) {
                    variant = chosen
                    prefs.edit().putString("variant", variant).apply()
                    reload()
                }
                dlg.dismiss()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        releaseAll()
        sprites.values.forEach { it.recycle() }
        sprites.clear()
        background?.recycle()
        background = null
    }
}
