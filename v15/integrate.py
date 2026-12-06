from pathlib import Path
root=Path("lemuroid-app/src/main/java/com/swordfish/lemuroid/app/mobile/feature")
game=root/"game"

def edit(path, old, new):
    s=path.read_text()
    assert s.count(old)==1, (str(path), old, s.count(old))
    path.write_text(s.replace(old,new,1))

p=game/"MobileGameScreen.kt"
edit(p, '                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {\n                    val rect = PrimaretroSkinView.viewport(isLandscape)', '''                val skinRevision = skinProfile.revision.intValue
                val editGbaSkin = viewModel.isEditControlShown().collectAsState(false)
                if (editGbaSkin.value) ConsoleSkinEditor(skinProfile) { viewModel.showEditControls(false) }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val rect = PrimaretroSkinView.viewport(isLandscape)''')
edit(p, '                            override fun fastForward() { viewModel.toggleFastForward() }\n                        })\n                    })', '''                            override fun fastForward() { viewModel.toggleFastForward() }
                        }, skinProfile)
                    }, update = { it.refreshSkin(skinRevision) })''')
p.with_suffix(".kt.orig").unlink(missing_ok=True)

p=game/"PrimaretroSkinView.kt"
edit(p, 'import kotlin.math.*','''import kotlin.math.*
import com.swordfish.touchinput.radial.ConsoleSkinProfile''')
edit(p,'class PrimaretroSkinView(context: Context, private val sink: Sink) : View(context) {','class PrimaretroSkinView(context: Context, private val sink: Sink, private val profile: ConsoleSkinProfile? = null) : View(context) {')
edit(p,'    private fun sprite(name:String)=sprites.getOrPut(name){load(name)}\n    private fun reload() { background=load(variant+if(landscape) "_landscape" else "_portrait"); invalidate() }','''    private val crossNames = listOf("cross", "cross_u", "cross_d", "cross_l", "cross_r", "cross_ul", "cross_ur", "cross_dl", "cross_dr")
    private var lastRevision = -1
    private fun custom(slot: String): Bitmap? = runCatching {
        val f = profile?.asset(slot) ?: return null
        if (!f.isFile) null else BitmapFactory.decodeFile(f.path)
    }.getOrNull()
    private fun sprite(name: String): Bitmap = sprites.getOrPut(name) { load(name) }
    fun refreshSkin(revision: Int) {
        val selected = prefs.getString("variant", "original")?.takeIf { it in variants } ?: "original"
        if (revision == lastRevision && selected == variant) return
        lastRevision = revision
        variant = selected
        if (width > 0 && height > 0) reload()
    }
    private fun reload() {
        sprites.clear()
        background = custom("panel_full") ?: load(variant + if (landscape) "_landscape" else "_portrait")
        for (c in controls.filter { it.name != "cross" }) {
            val n = custom("button_${c.name}_normal")
            val d = custom("button_${c.name}_pressed")
            if (n != null && d != null) {
                sprites[c.name] = n
                sprites[c.name + "_pressed"] = d
            } else {
                n?.recycle()
                d?.recycle()
                sprite(c.name)
                sprite(c.name + "_pressed")
            }
        }
        val cross = crossNames.map { name -> custom(if (name == "cross") "cross_neutral" else name) }
        if (cross.all { it != null }) {
            crossNames.forEachIndexed { i, name -> sprites[name] = cross[i]!! }
        } else {
            cross.forEach { it?.recycle() }
            crossNames.forEach { sprite(it) }
        }
        invalidate()
    }''')
edit(p,'        super.onDraw(canvas);background?.let { canvas.drawBitmap(it,null,RectF(0f,0f,width.toFloat(),height.toFloat()),paint) }','''        super.onDraw(canvas)
        background?.let {
            val v = viewport(landscape)
            val opening = RectF(v.left*width, v.top*height, v.right*width, v.bottom*height)
            val saved = canvas.save()
            if (android.os.Build.VERSION.SDK_INT >= 26) canvas.clipOutRect(opening)
            else canvas.clipRect(opening, Region.Op.DIFFERENCE)
            canvas.drawBitmap(it,null,RectF(0f,0f,width.toFloat(),height.toFloat()),paint)
            canvas.restoreToCount(saved)
        }''')
# V13 fast-hold picker remains available. Native button visual uses actual input states.
p=game/"ConsoleSkinEditor.kt"
edit(p,'    val revision = profile.revision.intValue\n    Dialog','''    val revision = profile.revision.intValue
    val gba = profile.system == "gba" && profile.controller == "GBA"
    val prefs = remember(context) { context.getSharedPreferences("primaretro_skin", android.content.Context.MODE_PRIVATE) }
    val chosen = remember(revision) { prefs.getString("variant", "original") }
    Dialog''')
edit(p,'                val panels = if (profile.landscape) listOf("panel_left", "panel_right") else listOf("panel_bottom")\n                for (slot in panels + profile.slots.filterNot { it.startsWith("panel_") }.sorted()) {\n                    val panel = slot.startsWith("panel_")','''                if (gba) {
                    Text("Built-in GBA skins", style = MaterialTheme.typography.titleMedium)
                    PrimaretroSkinView.variants.forEachIndexed { i, key ->
                        TextButton(onClick = {
                            prefs.edit().putString("variant", key).apply()
                            profile.asset("panel_full").delete()
                            profile.changed()
                        }, enabled = !busy) {
                            Text((if (chosen == key) "Selected: " else "") + PrimaretroSkinView.names[i])
                        }
                    }
                    Text("For a custom GBA D-pad, provide all nine direction images.")
                }
                val panels = if (gba) listOf("panel_full") else if (profile.landscape) listOf("panel_left", "panel_right") else listOf("panel_bottom")
                val slots = if (gba) listOf("a","b","l","r","start","select","menu","fast").map { "button_$it" } +
                    listOf("cross_neutral","cross_u","cross_d","cross_l","cross_r","cross_ul","cross_ur","cross_dl","cross_dr")
                    else profile.slots.filterNot { it.startsWith("panel_") }.sorted()
                for (slot in panels + slots) {
                    val panel = slot.startsWith("panel_") || slot.startsWith("cross_")''')
# Explicit menu entry, using existing activity result so GBA and other systems still retain their own layout.
p=root/"gamemenu/GameMenuHomeScreen.kt"
edit(p,'title = { Text(text = stringResource(id = R.string.game_menu_edit_touch_controls)) },','title = { Text(text = "Skin & touch controls") },')

# Dedicated visible Settings card with actual GBA preset chooser and guidance to per-console editor.
p=root/"settings/general/SettingsScreen.kt"
edit(p,'import android.net.Uri','''import android.net.Uri
import android.app.AlertDialog
import android.content.Context
import com.swordfish.lemuroid.app.mobile.feature.game.PrimaretroSkinView''')
edit(p,'        GeneralSettings()\n        InputSettings(navController = navController)','''        GeneralSettings()
        SkinSettings()
        InputSettings(navController = navController)''')
edit(p,'@Composable\nprivate fun InputSettings(navController: NavController) {','''@Composable
private fun SkinSettings() {
    val context = LocalContext.current
    LemuroidCardSettingsGroup(title = { Text("Skin Manager") }) {
        LemuroidSettingsMenuLink(
            title = { Text("GBA skins") },
            subtitle = { Text("Original Smoky Black + five alternatives") },
            onClick = {
                val prefs = context.getSharedPreferences("primaretro_skin", Context.MODE_PRIVATE)
                val selected = PrimaretroSkinView.variants.indexOf(prefs.getString("variant", "original")).coerceAtLeast(0)
                AlertDialog.Builder(context)
                    .setTitle("GBA skin")
                    .setSingleChoiceItems(PrimaretroSkinView.names, selected) { dialog, index ->
                        prefs.edit().putString("variant", PrimaretroSkinView.variants[index]).apply()
                        for (orientation in listOf("portrait", "landscape")) {
                            java.io.File(context.filesDir, "console_skins/gba/GBA/$orientation/panel_full.png").delete()
                        }
                        dialog.dismiss()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            },
        )
        LemuroidSettingsMenuLink(
            title = { Text("Custom skins per console") },
            subtitle = { Text("Import background and normal / pressed button images") },
            onClick = {
                AlertDialog.Builder(context)
                    .setTitle("Custom skins")
                    .setMessage("Open a game, hold the Menu button, then select Skin & touch controls. Choose Customize skin & buttons for non-GBA consoles. Portrait and landscape are saved separately.")
                    .setPositiveButton("OK", null).show()
            },
        )
    }
}

@Composable
private fun InputSettings(navController: NavController) {''')
print("Integrated original GBA renderer, GBA custom image states, and visible Skin Manager")
