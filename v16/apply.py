from pathlib import Path
import json,struct,hashlib
root=Path("lemuroid-app/src/main")
assets=root/"assets/primaretro_skin/v16"
game=root/"java/com/swordfish/lemuroid/app/mobile/feature/game"
layout=json.loads((assets/"layout.json").read_text())
variants=("original","smokegray","atomicpurple","firered","leafgreen","waveblue")
directions=("u","d","l","r","ul","ur","dl","dr")
buttons=("a","b","l","r","select","start","menu","fast")
def png_size(p):
    with p.open("rb") as f: h=f.read(26)
    assert h[:8]==b"\x89PNG\r\n\x1a\n" and h[12:16]==b"IHDR",p
    return struct.unpack(">II",h[16:24]),h[25]
for v in variants:
    for o,d in layout.items():
        folder=assets/v/o
        assert png_size(folder/"background.png")[0]==tuple(d["size"]),folder
        for n in (*buttons,"cross"):
            normal=folder/(n+".png")
            size,ctype=png_size(normal)
            assert ctype==6,normal
            for suffix in (directions if n=="cross" else ("pressed",)):
                down=folder/(n+"_"+suffix+".png")
                assert png_size(down)==(size,6),down
                assert hashlib.sha256(normal.read_bytes()).digest()!=hashlib.sha256(down.read_bytes()).digest(),down
        assert set(d["controls"])==set((*buttons,"cross"))
codes={"a":"KeyEvent.KEYCODE_BUTTON_A","b":"KeyEvent.KEYCODE_BUTTON_B","l":"KeyEvent.KEYCODE_BUTTON_L1","r":"KeyEvent.KEYCODE_BUTTON_R1","select":"KeyEvent.KEYCODE_BUTTON_SELECT","start":"KeyEvent.KEYCODE_BUTTON_START"}
def f(x): return f"{float(x):.9f}f"
def rect(o): return "RectF("+", ".join(map(f,layout[o]["viewport"])) + ")"
def controls(o):
    return "listOf(\n"+",\n".join('                Control("'+n+'", '+", ".join(map(f,coords))+", "+codes.get(n,"0")+")" for n,coords in layout[o]["controls"].items())+"\n            )"
p=game/"PrimaretroSkinView.kt"
s=p.read_text()
start=s.index("        fun viewport(landscape: Boolean): RectF")
end=s.index("    private val prefs=",start)
s=s[:start]+f"""        fun viewport(landscape: Boolean): RectF =
            if (landscape) {rect('landscape')} else {rect('portrait')}
        private fun controls(landscape: Boolean): List<Control> =
            if (landscape) {controls('landscape')} else {controls('portrait')}
    }}
"""+s[end:]
def replace(old,new):
    global s
    assert s.count(old)==1,(old,s.count(old))
    s=s.replace(old,new,1)
replace('private val profile: ConsoleSkinProfile? = null','private var profile: ConsoleSkinProfile? = null')
replace('    private fun load(name:String)=context.assets.open("primaretro_skin/$name.png").use { BitmapFactory.decodeStream(it) ?: error("Bad skin: $name") }','''    private fun load(name: String): Bitmap {
        val orientation = if (landscape) "landscape" else "portrait"
        val file = if (name == variant + "_" + orientation) "background" else name
        return context.assets.open("primaretro_skin/v16/$variant/$orientation/$file.png").use {
            BitmapFactory.decodeStream(it) ?: error("Bad skin: $variant/$orientation/$file")
        }
    }''')
replace('    fun refreshSkin(revision: Int) {','''    fun refreshSkin(revision: Int, newProfile: ConsoleSkinProfile?) {
        val profileChanged = profile !== newProfile
        profile = newProfile''')
replace('        if (revision == lastRevision && selected == variant) return','        if (!profileChanged && revision == lastRevision && selected == variant) return')
replace('    private fun hit(x:Float,y:Float):Control?=controls.firstOrNull { abs(x-it.x)<=it.w*.56f && abs(y-it.y)<=it.h*.56f }','''    private fun hit(x: Float, y: Float): Control? = controls
        .filter { abs(x-it.x)<=it.w*.56f && abs(y-it.y)<=it.h*.56f }
        .minByOrNull { ((x-it.x)/it.w).pow(2) + ((y-it.y)/it.h).pow(2) }''')
p.write_text(s)
p=game/"MobileGameScreen.kt"
s=p.read_text()
assert s.count('it.refreshSkin(skinRevision)')==1
p.write_text(s.replace('it.refreshSkin(skinRevision)','it.refreshSkin(skinRevision, skinProfile)'))
p=Path("lemuroid-touchinput/src/main/java/com/swordfish/touchinput/radial/ConsoleSkinProfile.kt")
s=p.read_text()
old='console_skins/$system/$controller/'
new='console_skins/$'+'{if (system == "gba" && controller == "GBA") "gba-v16" else system}/$controller/'
assert s.count(old)==1
p.write_text(s.replace(old,new))
p=game.parent/"settings/general/SettingsScreen.kt"
s=p.read_text()
assert s.count('console_skins/gba/GBA/')==1
p.write_text(s.replace('console_skins/gba/GBA/','console_skins/gba-v16/GBA/'))
print("V16: validated 12 backgrounds, 300 interactive sprites and new GBA geometry")
