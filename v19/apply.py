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
for n in ("PrimaretroCheatDialog.kt","PrimaCheatImport.kt"):shutil.copy2(src/n,menu/n)
# Restore the actual menu-press loading animation for the GBA custom renderer.
p=game/"MobileGameScreen.kt"
edit(p,'                    val rect = PrimaretroSkinView.viewport(isLandscape, maxWidth.value / maxHeight.value.coerceAtLeast(1f))','''                    val menuOpening = viewModel.isMenuPressed().collectAsState(false)
                    val rect = PrimaretroSkinView.viewport(isLandscape, maxWidth.value / maxHeight.value.coerceAtLeast(1f))''')
edit(p,'                        it.refreshSkin(skinRevision, skinProfile)\n                    })','''                        it.refreshSkin(skinRevision, skinProfile)
                    })
                    if (menuOpening.value) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Card {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    CircularProgressIndicator(Modifier.size(28.dp))
                                    Text("Opening menu")
                                }
                            }
                        }
                    }''')
p=root/"shared/game/viewmodel/GameViewModelTouchControls.kt"
s=p.read_text()
start=s.index('    private fun onMenuPressed(pressed: Boolean) {')
end=s.index('    fun isMenuPressed()',start)
s=s[:start]+'''    private fun onMenuPressed(pressed: Boolean) {
        if (!pressed || loadingMenuJob?.isActive == true) return
        menuPressed.value = true
        loadingMenuJob = scope.launch {
            try {
                delay(MENU_LOADING_ANIMATION_MILLIS.toLong())
                sideEffects.showMenu(tilt, inputs)
            } finally {
                menuPressed.value = false
            }
        }
    }

'''+s[end:]
p.write_text(s)
print("V19: tap-to-open with spinner, database/custom tabs, SAF import, persistent R4/CHT file storage")
