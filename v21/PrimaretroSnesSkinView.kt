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
import kotlin.math.*

/**
 * Interactive 6-variant SNES handheld skin with true 3D physical button sockets:
 * - Extracts crisp per-button sprites and carves dark physical sockets into the chassis bitmap,
 *   so pressed buttons physically shrink & sink into their dark socket with zero double-edge ghosting
 * - Per-quadrant D-Pad tilt & depression (idle quadrants stay raised; pressed quadrants sink inward)
 * - Dual-phase press/release haptics + long-press Fast-Forward skin picker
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

        private val faceNames = setOf("x", "y", "a", "b")

        private fun controls(landscape: Boolean): List<Control> =
            if (landscape) {
                listOf(
                    Control("l", 302f / 2408f, 118f / 1080f, 454f / 2408f, 118f / 1080f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("r", 2106f / 2408f, 118f / 1080f, 454f / 2408f, 118f / 1080f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("dpad", 302f / 2408f, 520f / 1080f, 460f / 2408f, 460f / 1080f),
                    Control("x", 2106f / 2408f, 358f / 1080f, 178f / 2408f, 178f / 1080f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("b", 2106f / 2408f, 682f / 1080f, 178f / 2408f, 178f / 1080f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("y", 1944f / 2408f, 520f / 1080f, 178f / 2408f, 178f / 1080f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("a", 2268f / 2408f, 520f / 1080f, 178f / 2408f, 178f / 1080f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("select", 185f / 2408f, 956f / 1080f, 176f / 2408f, 60f / 1080f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("menu", 415f / 2408f, 956f / 1080f, 154f / 2408f, 60f / 1080f),
                    Control("fast", 1993f / 2408f, 956f / 1080f, 154f / 2408f, 60f / 1080f),
                    Control("start", 2223f / 2408f, 956f / 1080f, 176f / 2408f, 60f / 1080f, KeyEvent.KEYCODE_BUTTON_START),
                )
            } else {
                listOf(
                    Control("l", 168f / 1080f, 1055f / 2408f, 254f / 1080f, 86f / 2408f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("menu", 435f / 1080f, 1055f / 2408f, 150f / 1080f, 62f / 2408f),
                    Control("fast", 645f / 1080f, 1055f / 2408f, 150f / 1080f, 62f / 2408f),
                    Control("r", 912f / 1080f, 1055f / 2408f, 254f / 1080f, 86f / 2408f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("dpad", 268f / 1080f, 1480f / 2408f, 430f / 1080f, 430f / 2408f),
                    Control("x", 812f / 1080f, 1332f / 2408f, 162f / 1080f, 162f / 2408f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("b", 812f / 1080f, 1628f / 2408f, 162f / 1080f, 162f / 2408f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("y", 664f / 1080f, 1480f / 2408f, 162f / 1080f, 162f / 2408f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("a", 960f / 1080f, 1480f / 2408f, 162f / 1080f, 162f / 2408f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("select", 415f / 1080f, 1895f / 2408f, 188f / 1080f, 66f / 2408f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("start", 665f / 1080f, 1895f / 2408f, 188f / 1080f, 66f / 2408f, KeyEvent.KEYCODE_BUTTON_START),
                )
            }
    }

    private val prefs = context.getSharedPreferences("primaretro_snes_skin", Context.MODE_PRIVATE)
    private var variant = prefs.getString("variant", "sfc_classic")?.takeIf { it in variants } ?: "sfc_classic"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val socketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(16, 18, 22)
        style = Paint.Style.FILL
    }
    private val depressedPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            floatArrayOf(
                0.72f, 0f, 0f, 0f, -10f,
                0f, 0.72f, 0f, 0f, -10f,
                0f, 0f, 0.72f, 0f, -10f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
    }

    private var landscape = true
    private var loadedVariant = ""
    private var loadedLandscape: Boolean? = null
    private var background: Bitmap? = null
    private val sprites = HashMap<String, Bitmap>()
    private var activeControls: List<Control> = controls(true)

    private var hapticMode = HapticFeedbackMode.NONE
    private var lastHapticMs = 0L

    private data class Finger(val control: Control, val nx: Float, val ny: Float)
    private val fingers = LinkedHashMap<Int, Finger>()
    private var active = emptySet<String>()
    private var dpadX = 0
    private var dpadY = 0
    private var fastLong = false

    private val dpadClipPath = Path()
    private val dpadOval = RectF()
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

    private fun buzz(down: Boolean) {
        if (hapticMode == HapticFeedbackMode.NONE) return
        val now = SystemClock.uptimeMillis()
        if (now - lastHapticMs < 14L) return
        lastHapticMs = now
        if (hapticMode == HapticFeedbackMode.PRESS) {
            performHapticFeedback(
                if (down || Build.VERSION.SDK_INT < 27) HapticFeedbackConstants.KEYBOARD_TAP else HapticFeedbackConstants.KEYBOARD_RELEASE,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
            )
            return
        }
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!v.hasVibrator()) return
        val ms = if (down) 16L else 8L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val amp = if (v.hasAmplitudeControl()) (if (down) 190 else 105) else VibrationEffect.DEFAULT_AMPLITUDE
            v.vibrate(VibrationEffect.createOneShot(ms, amp))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(ms)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        releaseAll()
        landscape = w >= h
        activeControls = controls(landscape)
        reload()
    }

    private fun extractControlSpriteAndCarveSocket(bgCanvas: Canvas, bg: Bitmap, c: Control): Bitmap {
        val bw = bg.width
        val bh = bg.height
        val left = ((c.x - c.w / 2f) * bw).roundToInt().coerceIn(0, bw - 2)
        val top = ((c.y - c.h / 2f) * bh).roundToInt().coerceIn(0, bh - 2)
        val right = ((c.x + c.w / 2f) * bw).roundToInt().coerceIn(left + 2, bw)
        val bottom = ((c.y + c.h / 2f) * bh).roundToInt().coerceIn(top + 2, bh)
        val cw = right - left
        val ch = bottom - top

        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val spriteCanvas = Canvas(out)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val shapeRect = RectF(0f, 0f, cw.toFloat(), ch.toFloat())
        val rad = min(cw, ch) * 0.48f
        if (c.name in faceNames || c.name == "dpad") {
            spriteCanvas.drawOval(shapeRect, maskPaint)
        } else {
            spriteCanvas.drawRoundRect(shapeRect, rad, rad, maskPaint)
        }
        val srcPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        spriteCanvas.drawBitmap(bg, Rect(left, top, right, bottom), shapeRect, srcPaint)

        val socketRect = RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        if (c.name == "dpad") {
            socketRect.inset(cw * 0.08f, ch * 0.08f)
            bgCanvas.drawOval(socketRect, socketPaint)
        } else if (c.name in faceNames) {
            socketRect.inset(cw * 0.03f, ch * 0.03f)
            bgCanvas.drawOval(socketRect, socketPaint)
        } else {
            socketRect.inset(cw * 0.02f, ch * 0.03f)
            bgCanvas.drawRoundRect(socketRect, rad, rad, socketPaint)
        }

        return out
    }

    private fun reload() {
        if (loadedVariant == variant && loadedLandscape == landscape && background != null) return
        loadedVariant = variant
        loadedLandscape = landscape
        sprites.values.forEach { it.recycle() }
        sprites.clear()
        background?.recycle()
        background = null

        val ori = if (landscape) "landscape" else "portrait"
        val assetPath = "primaretro_skin/snes/$variant/$ori/background.png"
        val rawBg = runCatching {
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return

        val mutableBg = rawBg.copy(Bitmap.Config.ARGB_8888, true)
        val bgCanvas = Canvas(mutableBg)
        for (c in activeControls) {
            sprites[c.name] = extractControlSpriteAndCarveSocket(bgCanvas, rawBg, c)
        }
        rawBg.recycle()
        background = mutableBg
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
            val bmp = sprites[c.name] ?: continue
            val dst = RectF(
                (c.x - c.w / 2f) * w,
                (c.y - c.h / 2f) * h,
                (c.x + c.w / 2f) * w,
                (c.y + c.h / 2f) * h,
            )
            when (c.name) {
                "dpad" -> {
                    drawDpadQuadrant(canvas, bmp, dst, -135f, 0, -1, dpadY < 0)
                    drawDpadQuadrant(canvas, bmp, dst, -45f, 1, 0, dpadX > 0)
                    drawDpadQuadrant(canvas, bmp, dst, 45f, 0, 1, dpadY > 0)
                    drawDpadQuadrant(canvas, bmp, dst, 135f, -1, 0, dpadX < 0)
                }
                else -> {
                    if (c.name in active) {
                        val inner = RectF(dst)
                        inner.inset(dst.width() * 0.068f, dst.height() * 0.068f)
                        inner.offset(0f, dst.height() * 0.030f)
                        canvas.drawBitmap(bmp, null, inner, depressedPaint)
                    } else {
                        canvas.drawBitmap(bmp, null, dst, paint)
                    }
                }
            }
        }
    }

    private fun drawDpadQuadrant(
        canvas: Canvas,
        bmp: Bitmap,
        dst: RectF,
        startAngle: Float,
        dirX: Int,
        dirY: Int,
        pressed: Boolean,
    ) {
        val cx = dst.centerX()
        val cy = dst.centerY()
        val r = min(dst.width(), dst.height()) * 0.52f
        dpadOval.set(cx - r, cy - r, cx + r, cy + r)
        dpadClipPath.reset()
        dpadClipPath.moveTo(cx, cy)
        dpadClipPath.arcTo(dpadOval, startAngle, 90f, false)
        dpadClipPath.close()

        val saved = canvas.save()
        canvas.clipPath(dpadClipPath)
        if (pressed) {
            val capCx = cx + dirX * dst.width() * 0.27f
            val capCy = cy + dirY * dst.height() * 0.27f
            canvas.translate(0f, dst.height() * 0.022f)
            canvas.scale(0.89f, 0.89f, capCx, capCy)
            canvas.drawBitmap(bmp, null, dst, depressedPaint)
        } else {
            canvas.drawBitmap(bmp, null, dst, paint)
        }
        canvas.restoreToCount(saved)
    }

    private fun hit(x: Float, y: Float): Control? =
        activeControls
            .filter { abs(x - it.x) <= it.w * 0.68f && abs(y - it.y) <= it.h * 0.68f }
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
                    if (allowHaptics) buzz(now)
                    sink.button(c.code, now)
                }
            }
        }

        val wasMenu = "menu" in active
        val nowMenu = "menu" in next
        if (wasMenu != nowMenu) {
            if (allowHaptics) buzz(nowMenu)
            sink.menu(nowMenu)
        }

        val wasFast = "fast" in active
        val nowFast = "fast" in next
        if (!wasFast && nowFast) {
            fastLong = false
            if (allowHaptics) buzz(true)
            postDelayed(openPicker, 500L)
        } else if (wasFast && !nowFast) {
            removeCallbacks(openPicker)
            if (allowHaptics) buzz(false)
            if (!fastLong) sink.fastForward()
        }

        if (ndx != dpadX || ndy != dpadY) {
            if (allowHaptics && (ndx != 0 || ndy != 0)) buzz(true)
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
        sprites.values.forEach { it.recycle() }
        sprites.clear()
        background?.recycle()
        background = null
        super.onDetachedFromWindow()
    }

    private fun pickSkin() {
        AlertDialog.Builder(context)
            .setTitle("SNES Gameplay Skin")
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
