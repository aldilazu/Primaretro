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
 * Interactive 3-variant PSP handheld skin (Ceramic White, Piano Black, Classic Gray)
 * modeled on the GBA V17 skin principles: recessed pressed depth, directional D-pad tilt,
 * 360-degree sliding PSP analog nub, mode-aware haptics, and long-press Fast-Forward skin picker.
 */
class PrimaretroPspSkinView(
    context: Context,
    private val sink: Sink,
) : View(context) {
    interface Sink {
        fun button(code: Int, down: Boolean)
        fun dpad(x: Float, y: Float)
        fun analog(x: Float, y: Float)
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
        val variants = arrayOf("pianoblack", "classicgray", "mysticsilver", "ffpearl", "valkyria", "seventhdragon", "fftype0")
        val names = arrayOf(
            "Smoke Black · Translucent Obsidian",
            "Classic Gray · 30th Anniversary",
            "Mystic Silver · Brushed Titanium",
            "Final Fantasy · Crystal Pearl",
            "Valkyria Chronicles III · The Nameless",
            "7th Dragon 2020 · Cyber Obsidian",
            "Final Fantasy Type-0 · Suzaku Dark",
        )

        fun viewport(landscape: Boolean): RectF =
            if (landscape) {
                RectF(0.225083056f, 0.137037037f, 0.789867110f, 0.845370370f)
            } else {
                RectF(0.046296296f, 0.051495017f, 0.953703704f, 0.280315615f)
            }

        private val keyCodes = mapOf(
            "l" to KeyEvent.KEYCODE_BUTTON_L1,
            "r" to KeyEvent.KEYCODE_BUTTON_R1,
            "triangle" to KeyEvent.KEYCODE_BUTTON_X,
            "circle" to KeyEvent.KEYCODE_BUTTON_A,
            "cross" to KeyEvent.KEYCODE_BUTTON_B,
            "square" to KeyEvent.KEYCODE_BUTTON_Y,
            "select" to KeyEvent.KEYCODE_BUTTON_SELECT,
            "start" to KeyEvent.KEYCODE_BUTTON_START,
        )

        private val faceNames = setOf("triangle", "circle", "cross", "square")

        private fun controls(landscape: Boolean): List<Control> =
            if (landscape) {
                listOf(
                    Control("l", 0.096345515f, 0.094444444f, 0.151993355f, 0.116666667f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("r", 0.903654485f, 0.094444444f, 0.151993355f, 0.116666667f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("dpad", 0.096345515f, 0.379629630f, 0.160299003f, 0.357407407f),
                    Control("analog", 0.096345515f, 0.757407407f, 0.093023256f, 0.207407407f),
                    Control("triangle", 0.903654485f, 0.348148148f, 0.059800664f, 0.133333333f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("circle", 0.961794020f, 0.475925926f, 0.059800664f, 0.133333333f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("cross", 0.903654485f, 0.605555556f, 0.059800664f, 0.133333333f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("square", 0.845514950f, 0.475925926f, 0.059800664f, 0.133333333f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("menu", 0.252491694f, 0.885185185f, 0.058139535f, 0.057407407f),
                    Control("fast", 0.320598007f, 0.885185185f, 0.058139535f, 0.057407407f),
                    Control("select", 0.678571429f, 0.885185185f, 0.058139535f, 0.057407407f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("start", 0.746677741f, 0.885185185f, 0.058139535f, 0.057407407f, KeyEvent.KEYCODE_BUTTON_START),
                )
            } else {
                listOf(
                    Control("l", 0.166666667f, 0.442691030f, 0.274074074f, 0.051495017f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("r", 0.833333333f, 0.442691030f, 0.274074074f, 0.051495017f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("dpad", 0.252777778f, 0.599252492f, 0.387037037f, 0.173588040f),
                    Control("analog", 0.252777778f, 0.789451827f, 0.229629630f, 0.102990033f),
                    Control("triangle", 0.742592593f, 0.538205980f, 0.146296296f, 0.065614618f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("circle", 0.892592593f, 0.600083056f, 0.146296296f, 0.065614618f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("cross", 0.742592593f, 0.661960133f, 0.146296296f, 0.065614618f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("square", 0.592592593f, 0.600083056f, 0.146296296f, 0.065614618f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("select", 0.657407407f, 0.789867110f, 0.162962963f, 0.034053156f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("start", 0.856481481f, 0.789867110f, 0.162962963f, 0.034053156f, KeyEvent.KEYCODE_BUTTON_START),
                    Control("menu", 0.401851852f, 0.923588040f, 0.157407407f, 0.033222591f),
                    Control("fast", 0.598148148f, 0.923588040f, 0.157407407f, 0.033222591f),
                )
            }
    }

    private val prefs = context.getSharedPreferences("primaretro_psp_skin", Context.MODE_PRIVATE)
    private var variant = prefs.getString("variant", "pianoblack")?.takeIf { it in variants } ?: "pianoblack"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val recessPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
        alpha = 215
    }
    private val depressedPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            floatArrayOf(
                0.80f, 0f, 0f, 0f, 0f,
                0f, 0.80f, 0f, 0f, 0f,
                0f, 0f, 0.80f, 0f, 0f,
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
    private var controls = controls(false)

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
    private var analogX = 0f
    private var analogY = 0f
    private var fastLong = false
    private val dpadClipPath = Path()
    private val dpadOval = RectF()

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
        context.assets.open("primaretro_skin/psp/$variant/${orientation()}/$file").use {
            BitmapFactory.decodeStream(it) ?: error("Bad PSP skin asset: $variant/${orientation()}/$file")
        }

    private fun sprite(name: String): Bitmap = sprites.getOrPut(name) { loadBitmap("$name.png") }

    private fun loadVariantControls(): List<Control> {
        return runCatching {
            val raw = context.assets.open("primaretro_skin/psp/$variant/layout.json").bufferedReader().use { it.readText() }
            val obj = JSONObject(raw).getJSONObject(orientation()).getJSONObject("controls")
            val order = listOf("l", "r", "dpad", "analog", "triangle", "circle", "cross", "square", "menu", "fast", "select", "start")
            order.mapNotNull { name ->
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
        }.getOrElse { controls(landscape) }
    }

    private fun reload() {
        sprites.clear()
        controls = loadVariantControls()
        background = loadBitmap("background.jpg")
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        releaseAll()
        landscape = w > h
        controls = controls(landscape)
        reload()
    }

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
            val dst = RectF(
                (c.x - c.w / 2f) * width,
                (c.y - c.h / 2f) * height,
                (c.x + c.w / 2f) * width,
                (c.y + c.h / 2f) * height,
            )
            val bmp = sprite(c.name)
            when (c.name) {
                "analog" -> {
                    val engaged = "analog" in active
                    val shifted = RectF(dst)
                    if (engaged) {
                        shifted.inset(dst.width() * 0.025f, dst.height() * 0.025f)
                        shifted.offset(analogX * dst.width() * 0.18f, analogY * dst.height() * 0.18f)
                        canvas.drawBitmap(bmp, null, shifted, depressedPaint)
                    } else {
                        canvas.drawBitmap(bmp, null, dst, paint)
                    }
                }
                "dpad" -> {
                    canvas.drawBitmap(bmp, null, dst, paint)
                    if (dpadY < 0) drawDpadSegment(canvas, bmp, dst, -135f, 0, -1)
                    if (dpadX > 0) drawDpadSegment(canvas, bmp, dst, -45f, 1, 0)
                    if (dpadY > 0) drawDpadSegment(canvas, bmp, dst, 45f, 0, 1)
                    if (dpadX < 0) drawDpadSegment(canvas, bmp, dst, 135f, -1, 0)
                }
                else -> {
                    if (c.name in active) {
                        canvas.drawBitmap(bmp, null, dst, recessPaint)
                        val inner = RectF(dst)
                        inner.inset(dst.width() * 0.048f, dst.height() * 0.048f)
                        inner.offset(0f, dst.height() * 0.022f)
                        canvas.drawBitmap(bmp, null, inner, depressedPaint)
                    } else {
                        canvas.drawBitmap(bmp, null, dst, paint)
                    }
                }
            }
        }
    }

    private fun drawDpadSegment(
        canvas: Canvas,
        bmp: Bitmap,
        dst: RectF,
        startAngle: Float,
        dirX: Int,
        dirY: Int,
    ) {
        val cx = dst.centerX()
        val cy = dst.centerY()
        val r = min(dst.width(), dst.height()) * 0.425f
        dpadOval.set(cx - r, cy - r, cx + r, cy + r)
        dpadClipPath.reset()
        dpadClipPath.moveTo(cx, cy)
        dpadClipPath.arcTo(dpadOval, startAngle, 90f, false)
        dpadClipPath.close()

        val saved = canvas.save()
        canvas.clipPath(dpadClipPath)
        canvas.drawBitmap(bmp, null, dst, recessPaint)
        val capCx = cx + dirX * dst.width() * 0.27f
        val capCy = cy + dirY * dst.height() * 0.27f
        canvas.translate(0f, dst.height() * 0.016f)
        canvas.scale(0.91f, 0.91f, capCx, capCy)
        canvas.drawBitmap(bmp, null, dst, depressedPaint)
        canvas.restoreToCount(saved)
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
            "analog" -> {
                var dx = (x - c.x) / (c.w * 0.32f)
                var dy = (y - c.y) / (c.h * 0.32f)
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

        val a = fingers.values.firstOrNull { it.control.name == "analog" }
        val nax = a?.ax ?: 0f
        val nay = a?.ay ?: 0f
        val analogChanged = abs(nax - analogX) > 0.005f || abs(nay - analogY) > 0.005f

        if (haptics) {
            val btnDown = (next - active).any { it != "dpad" && it != "analog" } || (dpadChanged && (nx != 0 || ny != 0))
            val btnUp = (active - next).any { it != "dpad" && it != "analog" } || (dpadChanged && nx == 0 && ny == 0)
            if (btnDown) pulse(true) else if (btnUp) pulse(false)
        }

        if (dpadChanged) {
            dpadX = nx
            dpadY = ny
            sink.dpad(nx.toFloat(), ny.toFloat())
        }
        if (analogChanged) {
            analogX = nax
            analogY = nay
            sink.analog(nax, nay)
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
                        old.control.name == "dpad" || old.control.name == "analog" -> {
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
        background = null
        sprites.clear()
        super.onDetachedFromWindow()
    }

    private fun pickSkin() {
        AlertDialog.Builder(context)
            .setTitle("PSP Gameplay Skin")
            .setSingleChoiceItems(names, variants.indexOf(variant).coerceAtLeast(0)) { dialog, index ->
                variant = variants[index]
                prefs.edit().putString("variant", variant).apply()
                reload()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
