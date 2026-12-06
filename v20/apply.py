from pathlib import Path
import shutil
root=Path("lemuroid-app/src/main/java/com/swordfish/lemuroid/app/mobile/feature/gamemenu")
shutil.copy2(Path(__file__).resolve().parent/"PrimaretroCheatDialog.kt",root/"PrimaretroCheatDialog.kt")
print("V20: full-screen single-list cheat UI, ROM suggestions, saved per-game selection, overflow actions")
