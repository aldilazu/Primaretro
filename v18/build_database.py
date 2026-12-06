from pathlib import Path
import re,json,hashlib,shutil
source=Path("../cheat-db")
out=Path("lemuroid-app/src/main/assets/primaretro_cheats")
out.mkdir(parents=True,exist_ok=True)
systems={"gb":"Nintendo - Game Boy","gbc":"Nintendo - Game Boy Color","gba":"Nintendo - Game Boy Advance","nes":"Nintendo - Nintendo Entertainment System","snes":"Nintendo - Super Nintendo Entertainment System","nds":"Nintendo - Nintendo DS","psx":"Sony - PlayStation","md":"Sega - Mega Drive - Genesis","sms":"Sega - Master System - Mark III","gg":"Sega - Game Gear","scd":"Sega - Mega-CD - Sega CD","pce":"NEC - PC Engine - TurboGrafx 16","atari2600":"Atari - 2600","atari7800":"Atari - 7800","lynx":"Atari - Lynx","ngp":"SNK - Neo Geo Pocket","ngc":"SNK - Neo Geo Pocket Color","ws":"Bandai - WonderSwan","wsc":"Bandai - WonderSwan Color"}
def dump(path,value):
    path.write_text(json.dumps(value,ensure_ascii=False,separators=(",",":")),encoding="utf-8")
def parse(s):
    entries={}
    for line in s.splitlines():
        m=re.match(r'^\s*cheat(\d+)_(desc|code|handler)\s*=\s*(.*?)\s*$',line)
        if m:
            i,k,v=m.groups()
            if len(v)>=2 and v[0]==v[-1]=='"': v=v[1:-1]
            entries.setdefault(int(i),{})[k]=v
    result=[]
    for _,e in sorted(entries.items()):
        code=e.get("code","").strip()
        if e.get("handler","0").strip()!="0" or not code or len(code)>4096: continue
        result.append({"name":e.get("desc","Code")[:240],"code":code})
    return result
counts={}
for sid,folder in systems.items():
    dest=out/sid
    dest.mkdir(exist_ok=True)
    index=[]
    for p in sorted((source/"cht"/folder).rglob("*.cht")):
        entries=parse(p.read_text(encoding="utf-8-sig",errors="replace"))
        if not entries: continue
        key=hashlib.sha256(str(p.relative_to(source)).encode()).hexdigest()[:24]
        name=p.stem
        dump(dest/(key+".json"),entries)
        index.append({"name":name,"key":key})
    dump(dest/"index.json",index)
    counts[sid]={"games":len(index),"codes":sum(len(json.loads((dest/(x["key"]+".json")).read_text())) for x in index)}
for sid in ("gba","gb","gbc","snes","psx"):
    assert counts[sid]["games"]>0,(sid,counts)
shutil.copyfile(source/"LICENSE",out/"LICENSE.txt")
dump(out/"manifest.json",counts)
(out/"SOURCE.txt").write_text("Libretro database contributors, https://github.com/libretro/libretro-database/tree/5be9953e8eeb78db39ae269e8db40aadb03843f0/cht\nCC BY-SA 4.0. Converted to JSON; excludes memory-handler-only entries. All codes disabled by default.\n")
print(json.dumps(counts))
