from pathlib import Path
from PIL import Image
import math

root = Path("lemuroid-app/src/main")
game = root / "java/com/swordfish/lemuroid/app/mobile/feature/game"
assets = root / "assets/primaretro_skin/v16"

def edit(p, old, new):
    s = p.read_text()
    assert s.count(old) == 1, (str(p), old, s.count(old))
    p.write_text(s.replace(old, new, 1))

# Widen the upper bezel only. All button sockets, sprites, touch coordinates,
# and the lower shell stay untouched. A taper preserves the outer shell.
def amount(y):
    return max(0.0, min(1.0, (y-.025)/.035, (.447-y)/.035))

for folder in sorted(assets.iterdir()):
    if not folder.is_dir():
        continue
    p = folder / "portrait/background.png"
    with Image.open(p) as src:
        src = src.convert("RGBA")
        w,h = src.size
        assert (w,h)==(1080,2408)
        top = round(.447*h)
        xs = [0, round(.03*w), round(.97*w), w]
        def sx(i, y):
            a=amount(y/h)
            if i==1: return xs[i]+a*(.069444444*w-xs[i])
            if i==2: return xs[i]+a*(.933333333*w-xs[i])
            return xs[i]
        mesh=[]
        for y in range(0,top,8):
            yy=min(y+8,top)
            for i in range(3):
                mesh.append(((xs[i],y,xs[i+1],yy),
                    (sx(i,y),y,sx(i,yy),yy,sx(i+1,yy),yy,sx(i+1,y),y)))
        out=src.copy()
        warped=src.transform((w,top),Image.Transform.MESH,mesh,Image.Resampling.BICUBIC)
        out.paste(warped,(0,0))
        out.save(p)
        assert out.crop((0,top,w,h)).tobytes()==src.crop((0,top,w,h)).tobytes()
print("Widened all six portrait bezels; lower shells and control coordinates unchanged")

p=game/"PrimaretroSkinView.kt"
s=p.read_text()
old='''        fun viewport(landscape: Boolean): RectF =
            if (landscape) RectF(0.240552326f, 0.095370370f, 0.759447674f, 0.866666667f) else RectF(0.069444444f, 0.107973422f, 0.933333333f, 0.366279070f)'''
new='''        fun viewport(landscape: Boolean, aspect: Float): RectF {
            if (landscape) return RectF(0.240552326f, 0.095370370f, 0.759447674f, 0.866666667f)
            // Fit the native 240:160 framebuffer to the actual device dimensions.
            val centerY = .237126f
            val span = .94f
            val height = minOf(span * aspect / 1.5f, .33f)
            val width = minOf(span, height * 1.5f / aspect.coerceAtLeast(.01f))
            return RectF(.5f-width/2, centerY-height/2, .5f+width/2, centerY+height/2)
        }'''
assert s.count(old)==1
s=s.replace(old,new)
s=s.replace('import android.content.Context','''import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.os.VibrationEffect
import android.os.SystemClock
import com.swordfish.lemuroid.app.shared.settings.HapticFeedbackMode''',1)
old='    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)'
new='''    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val recessPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter=PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
        alpha=218
    }
    private val depressedPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter=ColorMatrixColorFilter(floatArrayOf(
            .83f,0f,0f,0f,0f, 0f,.83f,0f,0f,0f,
            0f,0f,.83f,0f,0f, 0f,0f,0f,1f,0f))
    }
    private val vibrator by lazy { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    private var hapticMode = HapticFeedbackMode.NONE
    private var lastHaptic = -1000L
    fun setTouchHaptics(mode: HapticFeedbackMode) { hapticMode = mode }
    @Suppress("DEPRECATION")
    private fun pulse(down: Boolean) {
        if (hapticMode == HapticFeedbackMode.NONE ||
            (!down && hapticMode != HapticFeedbackMode.PRESS_RELEASE)) return
        val now=SystemClock.uptimeMillis()
        if (now-lastHaptic < 28L) return
        lastHaptic=now
        val v=vibrator
        val ms=if(down) 19L else 10L
        val ok=runCatching {
            if(v==null || !v.hasVibrator()) false
            else {
                if(Build.VERSION.SDK_INT>=26) {
                    val amplitude=if(v.hasAmplitudeControl()) (if(down) 190 else 105) else VibrationEffect.DEFAULT_AMPLITUDE
                    v.vibrate(VibrationEffect.createOneShot(ms,amplitude))
                } else v.vibrate(ms)
                true
            }
        }.getOrDefault(false)
        if(!ok) performHapticFeedback(if(down || Build.VERSION.SDK_INT<27) HapticFeedbackConstants.KEYBOARD_TAP else HapticFeedbackConstants.KEYBOARD_RELEASE)
    }'''
assert s.count(old)==1
s=s.replace(old,new)
s=s.replace('val v = viewport(landscape)','val v = viewport(landscape, width.toFloat()/height.coerceAtLeast(1))')
old='''            canvas.drawBitmap(sprite(name),null,dst,paint)'''
new='''            val down = if(c.name=="cross") axisX!=0 || axisY!=0 else c.name in active
            if (down) {
                // Draw a dark recessed silhouette in the original socket,
                // then a smaller cap deeper inside it. Input and hitboxes do not move.
                canvas.drawBitmap(sprite(c.name), null, dst, recessPaint)
                val inset = if(c.name=="cross") .035f else .045f
                val inner=RectF(dst)
                inner.inset(dst.width()*inset,dst.height()*inset)
                if(c.name=="cross") {
                    inner.offset(axisX*dst.width()*.018f,axisY*dst.height()*.018f)
                } else inner.offset(0f,dst.height()*.021f)
                canvas.drawBitmap(sprite(name),null,inner,depressedPaint)
            } else canvas.drawBitmap(sprite(name),null,dst,paint)'''
assert s.count(old)==1
s=s.replace(old,new)
s=s.replace('    private fun sync() {','    private fun sync(haptics: Boolean = true) {',1)
old='''        if(nx!=axisX || ny!=axisY){axisX=nx;axisY=ny;sink.direction(nx.toFloat(),ny.toFloat())}
        active=next;invalidate()'''
new='''        val directionChanged = nx!=axisX || ny!=axisY
        if (haptics) {
            val down = (next-active).any { it!="cross" } || (directionChanged && (nx!=0 || ny!=0))
            val up = (active-next).any { it!="cross" } || (directionChanged && nx==0 && ny==0)
            if(down) pulse(true) else if(up) pulse(false)
        }
        if(directionChanged){axisX=nx;axisY=ny;sink.direction(nx.toFloat(),ny.toFloat())}
        active=next;invalidate()'''
assert s.count(old)==1
s=s.replace(old,new)
s=s.replace('fingers.clear();sync()}','fingers.clear();sync(false)}')
p.write_text(s)

p=game/"MobileGameScreen.kt"
edit(p,'val rect = PrimaretroSkinView.viewport(isLandscape)','val rect = PrimaretroSkinView.viewport(isLandscape, maxWidth.value / maxHeight.value.coerceAtLeast(1f))')
edit(p,'}, update = { it.refreshSkin(skinRevision, skinProfile) })','''}, update = {
                        it.setTouchHaptics(hapticFeedbackMode.value)
                        it.refreshSkin(skinRevision, skinProfile)
                    })''')

p=game/"GameActivity.kt"
edit(p,'import androidx.compose.runtime.Composable','''import android.os.Bundle
import android.os.Build
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.Composable''')
edit(p,'class GameActivity : BaseGameActivity() {','''class GameActivity : BaseGameActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyGameplayFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyGameplayFullscreen()
    }

    private fun applyGameplayFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            val attrs = window.attributes
            if (attrs.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = attrs
            }
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
''')
assert 'android.permission.VIBRATE' in (root/"AndroidManifest.xml").read_text()
print("V17: 94% portrait viewport, edge-to-edge, deeper press rendering and mode-aware haptics")
