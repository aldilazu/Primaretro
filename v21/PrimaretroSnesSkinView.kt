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
 * Interactive 6-variant SNES handheld skin (Super Famicom Classic, SNES US Lavender,
 * Smoke Black Translucent, FF VI Magitek, Dragon Quest Zenithia, Mana & Terranigma)
 * tailored for 20:9 displays with 4:3 bounded game viewport, responsive press feedback,
 * mode-aware haptics, and long-press Fast-Forward skin picker.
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
                    Control("l", 302f / 2408f, 118f / 1080f, 470f / 2408f, 134f / 1080f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("r", 2106f / 2408f, 118f / 1080f, 470f / 2408f, 134f / 1080f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("dpad", 302f / 2408f, 520f / 1080f, 556f / 2408f, 556f / 1080f),
                    Control("x", 2106f / 2408f, 358f / 1080f, 196f / 2408f, 196f / 1080f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("b", 2106f / 2408f, 682f / 1080f, 196f / 2408f, 196f / 1080f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("y", 1944f / 2408f, 520f / 1080f, 196f / 2408f, 196f / 1080f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("a", 2268f / 2408f, 520f / 1080f, 196f / 2408f, 196f / 1080f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("select", 185f / 2408f, 956f / 1080f, 196f / 2408f, 84f / 1080f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("menu", 415f / 2408f, 956f / 1080f, 174f / 2408f, 84f / 1080f),
                    Control("fast", 1993f / 2408f, 956f / 1080f, 174f / 2408f, 84f / 1080f),
                    Control("start", 2223f / 2408f, 956f / 1080f, 196f / 2408f, 84f / 1080f, KeyEvent.KEYCODE_BUTTON_START),
                )
            } else {
                listOf(
                    Control("l", 168f / 1080f, 1055f / 2408f, 270f / 1080f, 108f / 2408f, KeyEvent.KEYCODE_BUTTON_L1),
                    Control("menu", 435f / 1080f, 1055f / 2408f, 168f / 1080f, 92f / 2408f),
                    Control("fast", 645f / 1080f, 1055f / 2408f, 168f / 1080f, 92f / 2408f),
                    Control("r", 912f / 1080f, 1055f / 2408f, 270f / 1080f, 108f / 2408f, KeyEvent.KEYCODE_BUTTON_R1),
                    Control("dpad", 268f / 1080f, 1480f / 2408f, 512f / 1080f, 512f / 2408f),
                    Control("x", 812f / 1080f, 1332f / 2408f, 178f / 1080f, 178f / 2408f, KeyEvent.KEYCODE_BUTTON_X),
                    Control("b", 812f / 1080f, 1628f / 2408f, 178f / 1080f, 178f / 2408f, KeyEvent.KEYCODE_BUTTON_B),
                    Control("y", 664f / 1080f, 1480f / 2408f, 178f / 1080f, 178f / 2408f, KeyEvent.KEYCODE_BUTTON_Y),
                    Control("a", 960f / 1080f, 1480f / 2408f, 178f / 1080f, 178f / 2408f, KeyEvent.KEYCODE_BUTTON_A),
                    Control("select", 415f / 1080f, 1895f / 2408f, 206f / 1080f, 92f / 2408f, KeyEvent.KEYCODE_BUTTON_SELECT),
                    Control("start", 665f / 1080f, 1895f / 2408f, 206f / 1080f, 92f / 2408f, KeyEvent.KEYCODE_BUTTON_START),
                )
            }
    }

    private val prefs = context.getSharedPreferences("primaretro_snes_skin", Context.MODE_PRIVATE)
    private var variant = prefs.getString("variant", "sfc_classic")?.takeIf { it in variants } ?: "sfc_classic"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pressFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val pressRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private var landscape = true
    private var loadedVariant = ""
    private var loadedLandscape: Boolean? = null
    private var background: Bitmap? = null
    private var activeControls: List<Control> = controls(true)

    private var hapticMode = HapticFeedbackMode.NONE
    private var lastHapticMs = 0L

    private data class Finger(val control: Control, val nx: Float, val ny: Float)
    private val fingers = LinkedHashMap<Int, Finger>()
    private var active = emptySet<String>()
    private var dpadX = 0f
    private var dpadY = 0f
    private var fastDown = false
    private var fastLong = false

    private val openPicker = Runnable {
        if (fastDown) {
            fastLong = true
            buzz(true)
            pickSkin()
        }
    }

    init {
        isClickable = true
        isFocusable = true
    }

    fun setTouchHaptics(mode: HapticFeedbackMode) {
        hapticMode = mode
    }

    private fun buzz(strong: Boolean = false) {
        if (hapticMode == HapticFeedbackMode.NONE) return
        val now = SystemClock.uptimeMillis()
        if (!strong && now - lastHapticMs < 18L) return
        lastHapticMs = now
        if (hapticMode == HapticFeedbackMode.PRESS) {
            performHapticFeedback(
                if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
            )
            return
        }
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(if (strong) 22L else 10L, if (strong) 180 else 95))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(if (strong) 22L else 10L)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        landscape = w >= h
        activeControls = controls(landscape)
        reload()
    }

    private fun reload() {
        if (loadedVariant == variant && loadedLandscape == landscape && background != null) return
        loadedVariant = variant
        loadedLandscape = landscape
        background?.recycle()
        background = null
        val ori = if (landscape) "landscape" else "portrait"
        val assetPath = "primaretro_skin/snes/$variant/$ori/background.png"
        background = runCatching {
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
        invalidate()
    }

    private val dstRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        background?.let { bmp ->
            dstRect.set(0f, 0f, w, h)
            canvas.drawBitmap(bmp, null, dstRect, paint)
        }

        // Tactile visual press feedback overlays
        for (c in activeControls) {
            if (c.name == "dpad") {
                if (dpadX != 0f || dpadY != 0f) {
                    val cx = c.x * w + dpadX * (c.w * w * 0.28f)
                    val cy = c.y * h + dpadY * (c.h * h * 0.28f)
                    val r = min(c.w * w, c.h * h) * 0.17f
                    canvas.drawCircle(cx, cy, r, pressFillPaint)
                    canvas.drawCircle(cx, cy, r, pressRingPaint)
                }
            } else if (c.name in active) {
                val cx = c.x * w
                val cy = c.y * h
                if (c.name in faceNames) {
                    val r = min(c.w * w, c.h * h) * 0.44f
                    canvas.drawCircle(cx, cy, r, pressFillPaint)
                    canvas.drawCircle(cx, cy, r, pressRingPaint)
                } else {
                    val hw = c.w * w * 0.46f
                    val hh = c.h * h * 0.42f
                    dstRect.set(cx - hw, cy - hh, cx + hw, cy + hh)
                    canvas.drawRoundRect(dstRect, hh, hh, pressFillPaint)
                    canvas.drawRoundRect(dstRect, hh, hh, pressRingPaint)
                }
            }
        }
    }

    private fun hit(nx: Float, ny: Float): Control? {
        var best: Control? = null
        var bestDist = Float.MAX_VALUE
        for (c in activeControls) {
            val dx = (nx - c.x) / (c.w * 0.56f)
            val dy = (ny - c.y) / (c.h * 0.56f)
            val d2 = dx * dx + dy * dy
            if (c.name in faceNames || c.name == "dpad") {
                if (d2 <= 1.15f && d2 < bestDist) {
                    best = c
                    bestDist = d2
                }
            } else {
                if (abs(dx) <= 1.08f && abs(dy) <= 1.15f && d2 < bestDist) {
                    best = c
                    bestDist = d2
                }
            }
        }
        return best
    }

    private fun makeFinger(c: Control, nx: Float, ny: Float) = Finger(c, nx, ny)

    private fun sync(allowHaptics: Boolean = true) {
        val next = LinkedHashSet<String>()
        var ndx = 0f
        var ndy = 0f
        for (f in fingers.values) {
            if (f.control.name == "dpad") {
                val dx = (f.nx - f.control.x) / (f.control.w * 0.5f)
                val dy = (f.ny - f.control.y) / (f.control.h * 0.5f)
                val mag = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (mag > 0.16f) {
                    val angle = atan2(dy.toDouble(), dx.toDouble())
                    val sector = ((angle + Math.PI) / (Math.PI / 4.0) + 0.5).toInt() and 7
                    when (sector) {
                        0 -> { ndx = -1f; ndy = 0f }
                        1 -> { ndx = -1f; ndy = -1f }
                        2 -> { ndx = 0f; ndy = -1f }
                        3 -> { ndx = 1f; ndy = -1f }
                        4 -> { ndx = 1f; ndy = 0f }
                        5 -> { ndx = 1f; ndy = 1f }
                        6 -> { ndx = 0f; ndy = 1f }
                        7 -> { ndx = -1f; ndy = 1f }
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
                    if (now && allowHaptics) buzz(false)
                    sink.button(c.code, now)
                }
            }
        }

        val wasMenu = "menu" in active
        val nowMenu = "menu" in next
        if (wasMenu != nowMenu) {
            if (nowMenu && allowHaptics) buzz(false)
            sink.menu(nowMenu)
        }

        val nowFast = "fast" in next
        if (!fastDown && nowFast) {
            fastDown = true
            fastLong = false
            if (allowHaptics) buzz(false)
            postDelayed(openPicker, 500L)
        } else if (fastDown && !nowFast) {
            fastDown = false
            removeCallbacks(openPicker)
            if (!fastLong) sink.fastForward()
        }

        if (ndx != dpadX || ndy != dpadY) {
            if ((ndx != 0f || ndy != 0f) && allowHaptics) buzz(false)
            dpadX = ndx
            dpadY = ndy
            sink.dpad(ndx, ndy)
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
