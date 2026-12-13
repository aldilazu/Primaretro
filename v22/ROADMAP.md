# PrimaRetro V22 — Skala Prioritas Pengembangan Bertahap (Locked)

Target perangkat acuan: **Samsung Galaxy A23 5G** (Snapdragon 695 5G / Kryo 660 Cortex-A78+A55 / Adreno 619 / ARM64 Vulkan 1.1+).
Prinsip utama: **optimasi di level arsitektur engine, compiler C++, hardware Vulkan, dan driver—bukan memaksa speed hack yang merusak grafis.**

## Tahap 1 — Fondasi Engine V22 Bersih + Optimasi C++ ARMv8.2-A
- Basis engine `Omnidroid` + `omni-libretrodroid` native Vulkan (`com.aldilazu.primaretro.allinone`, `arm64-v8a`).
- Cabut semua speed hack yang menurunkan akurasi grafis.
- Optimasi compiler NDK C++ `omni-libretrodroid` ke `-O3 -flto -march=armv8.2-a+fp16+dotprod`.
- Default hardware Vulkan bersih pada PSP (`PPSSPP`) dan PS2 (`ARMSX2`).

## Tahap 2 — Prioritas #1 (Paling Berat): PS2 (`ARMSX2`) & Wii (`Dolphin`)
- Optimasi jalur Vulkan native, *async ubershaders* & *pipeline cache* untuk menghilangkan stutter tanpa merusak grafis.
- Evaluasi integrasi custom Adreno Vulkan driver (Mesa Turnip) untuk Adreno 619.

## Tahap 3 — Prioritas #2: 3DS (`Azahar`) & PSP (`PPSSPP`)
- Hardware Vulkan murni tanpa speed hack, *disk shader cache* penuh (Azahar), dan *pipeline cache + async Vulkan present* (PPSSPP).

## Tahap 4 — Prioritas #3: PS1 (`SwanStation`) & NDS (`melonDS DS`)
- Jalur hardware Vulkan asli untuk PS1 (SwanStation / DuckStation) menggantikan software hack, dan ARM64 JIT murni untuk NDS (`melonDS DS`).

## Tahap 5 — Prioritas #4: N64 (`Mupen64Plus-Next`), SNES (`Snes9x`), GBA (`mGBA`) + Polish PrimaRetro
- Akurasi audio/input, shader tajam, dan integrasi tampilan/skin/cheat PrimaRetro.
