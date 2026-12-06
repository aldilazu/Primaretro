from pathlib import Path
import shutil

root=Path.cwd()
source=Path(__file__).resolve().parent
touch=root/'lemuroid-touchinput/src/main/java/com/swordfish/touchinput/radial'
app=root/'lemuroid-app/src/main/java/com/swordfish/lemuroid/app'
game=app/'mobile/feature/game'
def edit(p, old, new):
    s=p.read_text()
    assert s.count(old)==1, (str(p),old,s.count(old))
    p.write_text(s.replace(old,new,1))

shutil.copy2(source/'ConsoleSkinProfile.kt',touch/'ConsoleSkinProfile.kt')
shutil.copy2(source/'ConsoleSkinEditor.kt',game/'ConsoleSkinEditor.kt')
p=app/'shared/game/BaseGameScreenViewModel.kt'
edit(p,'    system: GameSystem,\n    systemCoreConfig: SystemCoreConfig,','    private val system: GameSystem,\n    systemCoreConfig: SystemCoreConfig,')
edit(p,'    fun getGameState(): Flow<GameViewModelRetroGameView.GameState> {','    fun skinSystemId(): String = system.id.dbname\n\n    fun getGameState(): Flow<GameViewModelRetroGameView.GameState> {')

p=game/'MobileGameScreen.kt'
edit(p,'import android.graphics.RectF','''import android.graphics.RectF
import com.swordfish.touchinput.radial.ConsoleSkinProfile
import com.swordfish.touchinput.radial.LocalConsoleSkin
import com.swordfish.touchinput.radial.ConsoleSkinImage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue''')
edit(p,'        val currentControllerConfig = controllerConfigState.value','''        val currentControllerConfig = controllerConfigState.value
        val skinContext = LocalContext.current
        val skinSystem = viewModel.skinSystemId()
        val skinController = currentControllerConfig?.touchControllerID?.name ?: "default"
        val skinProfile = remember(skinContext, skinSystem, skinController, isLandscape) {
            ConsoleSkinProfile(skinContext, skinSystem, skinController, isLandscape)
        }''')
# Keep native viewport and native console mappings. Dedicated side panels prevent a shell from covering a game.
edit(p,'currentControllerConfig?.allowTouchOverlay ?: true,','!(touchControllerSettings != null && currentControllerConfig != null && touchControlsVisibleState.value),')
edit(p,'CompositionLocalProvider(LocalLemuroidPadTheme provides LemuroidPadTheme()) {','CompositionLocalProvider(LocalLemuroidPadTheme provides LemuroidPadTheme(), LocalConsoleSkin provides skinProfile) {')
edit(p,'} else if (!currentControllerConfig.allowTouchOverlay) {','} else {')
for ident,slot in [('BOTTOM','panel_bottom'),('LEFT','panel_left'),('RIGHT','panel_right')]:
    edit(p,f'modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_{ident}_CONTAINER),',f'modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_{ident}_CONTAINER),\n                                skinSlot = "{slot}",')
edit(p,'private fun PadContainer(modifier: Modifier = Modifier) {\n    val theme = LocalLemuroidPadTheme.current\n    GlassSurface(\n        modifier = modifier,\n        cornerRadius = theme.level0CornerRadius,\n        fillColor = theme.level0Fill,\n        shadowColor = theme.level0Shadow,\n        shadowWidth = theme.level0ShadowWidth,\n    )\n}', '''private fun PadContainer(modifier: Modifier = Modifier, skinSlot: String) {
    val theme = LocalLemuroidPadTheme.current
    Box(modifier = modifier) {
        if (!ConsoleSkinImage(skinSlot)) {
            GlassSurface(
                modifier = Modifier.fillMaxSize(),
                cornerRadius = theme.level0CornerRadius,
                fillColor = theme.level0Fill,
                shadowColor = theme.level0Shadow,
                shadowWidth = theme.level0ShadowWidth,
            )
        }
    }
}''')
edit(p,'    val showEditControls = viewModel.isEditControlShown().collectAsState(false)\n    if (!showEditControls.value) return','''    val profile = LocalConsoleSkin.current
    var showSkinEditor by remember(profile) { mutableStateOf(false) }
    if (showSkinEditor && profile != null) ConsoleSkinEditor(profile) { showSkinEditor = false }
    val showEditControls = viewModel.isEditControlShown().collectAsState(false)
    if (!showEditControls.value) return''')
edit(p,'                MenuEditTouchControlRow(Icons.Default.OpenInFull, "Scale", 0f) {','''                if (profile != null) {
                    TextButton(onClick = {
                        viewModel.showEditControls(false)
                        showSkinEditor = true
                    }) { Text("Customize skin & buttons") }
                }
                MenuEditTouchControlRow(Icons.Default.OpenInFull, "Scale", 0f) {''')

p=touch/'ui/LemuroidButtonForeground.kt'
edit(p,'import androidx.compose.foundation.layout.BoxWithConstraintsScope','''import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.ui.platform.LocalContext
import com.swordfish.touchinput.radial.ConsoleSkinImage
import com.swordfish.touchinput.radial.consoleButtonKey''')
edit(p,'    LemuroidButtonForeground(\n        modifier = modifier,\n        pressed = pressed,\n        label = { LemuroidButtonForegroundLabel(label, labelScale, pressed) },','''    val key = consoleButtonKey(LocalContext.current, label, icon)
    if (key != null && ConsoleSkinImage(key, modifier.fillMaxSize(), pressed.value)) return
    LemuroidButtonForeground(
        modifier = modifier,
        pressed = pressed,
        label = { LemuroidButtonForegroundLabel(label, labelScale, pressed) },''')
p=touch/'ui/LemuroidCrossForeground.kt'
edit(p,'import androidx.compose.foundation.layout.fillMaxSize','''import androidx.compose.foundation.layout.fillMaxSize
import com.swordfish.touchinput.radial.ConsoleSkinImage''')
for key,arrow in [('left','Left'),('right','Right'),('up','Up'),('down','Down')]:
    edit(p,f'LemuroidCrossButton(it, Icons.Default.KeyboardArrow{arrow})',f'LemuroidCrossButton(it, Icons.Default.KeyboardArrow{arrow}, "dpad_{key}")')
edit(p,'    imageVector: ImageVector,\n) {\n    LemuroidButtonForeground(','    imageVector: ImageVector,\n    slot: String,\n) {\n    if (ConsoleSkinImage(slot, Modifier.fillMaxSize(), pressedState.value)) return\n    LemuroidButtonForeground(')
print("Applied per-console custom skins without altering input mapping")
