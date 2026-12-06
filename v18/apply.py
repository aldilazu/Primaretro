from pathlib import Path
import shutil
root=Path("lemuroid-app/src/main/java/com/swordfish/lemuroid/app")
game=root/"mobile/feature/game"
menu=root/"mobile/feature/gamemenu"
src=Path(__file__).resolve().parent
def edit(p,old,new):
    s=p.read_text()
    assert s.count(old)==1,(str(p),old[:100],s.count(old))
    p.write_text(s.replace(old,new,1))
# Stronger directional tilt: fixed socket, perspective-like mesh, not uniform shrink.
p=game/"PrimaretroSkinView.kt"
old='''                if(c.name=="cross") {
                    inner.offset(axisX*dst.width()*.018f,axisY*dst.height()*.018f)
                } else inner.offset(0f,dst.height()*.021f)
                canvas.drawBitmap(sprite(name),null,inner,depressedPaint)'''
new='''                if(c.name=="cross") {
                    val dx=axisX.toFloat()
                    val dy=axisY.toFloat()
                    val magnitude=kotlin.math.sqrt(dx*dx+dy*dy).coerceAtLeast(1f)
                    val ux=dx/magnitude
                    val uy=dy/magnitude
                    // Pivot at center. The pressed arm shortens, and the opposite
                    // arm lifts; displacement is bounded inside the original socket.
                    val mesh=FloatArray(18)
                    var i=0
                    for(row in 0..2) for(col in 0..2) {
                        val x=col-1f
                        val y=row-1f
                        val projection=x*ux+y*uy
                        val depth=(projection+1f)*.5f
                        val scale=1f-.19f*depth.coerceIn(0f,1f)
                        mesh[i++]=dst.centerX()+x*dst.width()*.47f*scale+ux*dst.width()*.063f
                        mesh[i++]=dst.centerY()+y*dst.height()*.47f*scale+uy*dst.height()*.063f
                    }
                    canvas.drawBitmapMesh(sprite(name),2,2,mesh,0,null,0,depressedPaint)
                    // Directional shadow on the lowered edge, confined to the cap silhouette.
                    val edge=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        colorFilter=PorterDuffColorFilter(Color.BLACK,PorterDuff.Mode.SRC_IN)
                        alpha=140
                    }
                    val saved=canvas.save()
                    val cx=dst.centerX();val cy=dst.centerY()
                    if(kotlin.math.abs(ux)>kotlin.math.abs(uy)) {
                        if(ux>0)canvas.clipRect(cx+dst.width()*.24f,dst.top,dst.right,dst.bottom)
                        else canvas.clipRect(dst.left,dst.top,cx-dst.width()*.24f,dst.bottom)
                    } else {
                        if(uy>0)canvas.clipRect(dst.left,cy+dst.height()*.24f,dst.right,dst.bottom)
                        else canvas.clipRect(dst.left,dst.top,dst.right,cy-dst.height()*.24f)
                    }
                    canvas.drawBitmapMesh(sprite(name),2,2,mesh,0,null,0,edge)
                    canvas.restoreToCount(saved)
                } else {
                    inner.offset(0f,dst.height()*.021f)
                    canvas.drawBitmap(sprite(name),null,inner,depressedPaint)
                }'''
edit(p,old,new)
shutil.copy2(src/"PrimaretroCheatDialog.kt",menu/"PrimaretroCheatDialog.kt")
p=menu/"GameMenuHomeScreen.kt"
edit(p,'import androidx.compose.runtime.Composable','''import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import android.app.Activity''')
edit(p,'    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {','''    var showCheats by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val activeCheats = remember {
        (context as? Activity)?.intent?.getStringArrayListExtra("PRIMA_ACTIVE_CHEATS")?.toList().orEmpty()
    }
    if (showCheats) PrimaretroCheatDialog(
        gameMenuRequest, activeCheats, { showCheats=false },
        { codes -> showCheats=false; onResult { putStringArrayListExtra("PRIMA_APPLY_CHEATS", ArrayList(codes)) } },
    )
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        LemuroidSettingsMenuLink(
            title = { Text("Cheats") },
            subtitle = { Text("Offline database · "+activeCheats.size+" active") },
            onClick = { showCheats=true },
        )''')
p=root/"shared/game/BaseGameActivity.kt"
edit(p,'    private var finishTriggered = false','''    private var finishTriggered = false
    private var primaActiveCheats: List<String> = emptyList()''')
edit(p,'                this.putExtra(GameMenuContract.EXTRA_GAME, game)','''                this.putExtra(GameMenuContract.EXTRA_GAME, game)
                this.putStringArrayListExtra("PRIMA_ACTIVE_CHEATS", ArrayList(primaActiveCheats))''')
edit(p,'            Timber.i("Game menu dialog response: \${data?.extras.dump()}")'.replace('\\$','$'),'''            Timber.i("Game menu dialog response: \${data?.extras.dump()}")
            val requestedCheats = data?.getStringArrayListExtra("PRIMA_APPLY_CHEATS")
            if (requestedCheats != null) {
                val codes = requestedCheats.distinct().filter { it.isNotBlank() && it.length <= 4096 }.take(32)
                val view = baseGameScreenViewModel.retroGameView.retroGameView
                if (view != null && codes.sumOf { it.length } <= 48000) {
                    // Queue on the emulation thread, rather than block the UI while
                    // the game activity is paused by the menu.
                    view.queueEvent {
                        try {
                            com.swordfish.libretrodroid.LibretroDroid.resetCheat()
                            codes.forEachIndexed { index, code ->
                                view.setCheat(index, true, code, false)
                            }
                            runOnUiThread { primaActiveCheats = codes }
                        } catch (e: Exception) {
                            Timber.e(e, "Failed to submit cheats")
                            runOnUiThread { displayToast("Cheat application failed") }
                        }
                    }
                }
            }'''.replace('\\$','$'))
print("V18 directional D-pad and offline cheat menu wired to native LibretroDroid API")
