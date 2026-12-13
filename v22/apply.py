#!/usr/bin/env python3
"""
PrimaRetro V22 — Tahap 1 + Tahap 2 (Prioritas #1: PS2 ARMSX2 & Wii/GC Dolphin + Anti-Bloat Cache).
Prinsip: Nol speed hack yang mengorbankan akurasi visual; murni optimasi arsitektur engine,
compiler ARMv8.2-A, Vulkan native, hardware MMU fastmem, dual-core threading, dan Async Ubershaders.
Run from the checked-out Omnidroid root directory.
"""
from pathlib import Path


def edit(path: Path, old: str, new: str, expected: int = 1) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    assert count == expected, f"Expected {expected} occurrence(s) in {path}, found {count}:\n{old[:160]}"
    path.write_text(text.replace(old, new, expected), encoding="utf-8")


def main() -> None:
    cwd = Path.cwd()
    app_gradle = cwd / "omnidroid-app/build.gradle.kts"

    # 1. Rebrand to Primaretro V22 Stage 2 (ARM64 Vulkan — PS2 & Wii Optimized)
    edit(app_gradle, 'applicationId = "com.omnidroid"', 'applicationId = "com.aldilazu.primaretro.allinone"')
    edit(app_gradle, "versionCode = 400", "versionCode = 423")
    edit(
        app_gradle,
        'versionName = "4.0.0" // Keep in sync with OmnidroidCores when you cut version tags',
        'versionName = "22.2-stage2-ps2-wii"',
    )
    edit(app_gradle, 'resValue("string", "omnidroid_name", "Omnidroid")', 'resValue("string", "omnidroid_name", "Primaretro")')
    edit(app_gradle, 'buildConfigField("boolean", "GITHUB_UPDATES", "true")', 'buildConfigField("boolean", "GITHUB_UPDATES", "false")')

    # 2. Disable ABI splits so -PabiFilters=arm64-v8a compiles cleanly without AGP conflict
    edit(
        app_gradle,
        "            isEnable = !usePlayDynamicFeatures()",
        "            isEnable = false",
    )

    # 3. Restrict omni-libretrodroid CMake build to arm64-v8a & optimize C++ for Snapdragon 695 (ARMv8.2-A)
    omni_lib_gradle = cwd / "omni-libretrodroid/build.gradle.kts"
    edit(
        omni_lib_gradle,
        "        minSdk = 24",
        '        minSdk = 24\n        ndk { abiFilters.add("arm64-v8a") }',
    )
    omni_cmake = cwd / "omni-libretrodroid/src/main/cpp/CMakeLists.txt"
    edit(
        omni_cmake,
        "target_compile_options(libretrodroid PRIVATE -O2 -flto)",
        'if(CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")\n'
        "    target_compile_options(libretrodroid PRIVATE -O3 -flto -march=armv8.2-a+fp16+dotprod)\n"
        "else()\n"
        "    target_compile_options(libretrodroid PRIVATE -O2 -flto)\n"
        "endif()",
    )

    # 4. Pure Architectural Hardware Defaults (ZERO speed hacks)
    game_sys = cwd / "retrograde-app-shared/src/main/java/com/omnidroid/lib/library/GameSystem.kt"

    # 4a. [Tahap 1] PSP (PPSSPP): Native Vulkan + JIT + Fast Memory
    edit(
        game_sys,
        """                        SystemCoreConfig(
                            CoreID.PPSSPP,
                            defaultSettings =
                                listOf(
                                    CoreVariable("ppsspp_frame_duplication", "enabled"),
                                ),""",
        """                        SystemCoreConfig(
                            CoreID.PPSSPP,
                            defaultSettings =
                                listOf(
                                    CoreVariable("ppsspp_rendering_backend", "Vulkan"),
                                    CoreVariable("ppsspp_backend", "vulkan"),
                                    CoreVariable("ppsspp_cpu_core", "JIT"),
                                    CoreVariable("ppsspp_fast_memory", "enabled"),
                                    CoreVariable("ppsspp_frame_duplication", "enabled"),
                                ),""",
    )

    # 4b. [Tahap 2 — PS2 ARMSX2]: Native Vulkan + Pure EE Timing (disable upstream mild cycle-skip hack)
    # Keeps MTVU (multi-threaded VU1) & Instant VU1 enabled for real multi-core performance.
    edit(
        game_sys,
        'CoreVariable("armsx2_renderer", "OpenGL"),',
        'CoreVariable("armsx2_renderer", "Vulkan"),',
    )
    edit(
        game_sys,
        'CoreVariable("armsx2_ee_cycle_skip", "mild"),',
        'CoreVariable("armsx2_ee_cycle_skip", "disabled"),',
    )

    # 4c. [Tahap 2 — Wii & GameCube Dolphin]: Native Vulkan + Hardware MMU Fastmem
    # + Dual-Core CPU/GPU Threading + Asynchronous Ubershaders (mode "2": zero frame-skip, zero stutter).
    # Both GameCube and Wii share the exact same 12-line Dolphin defaultSettings block (expected=2).
    dolphin_old = """                                    CoreVariable("dolphin_renderer", "Hardware"),
                                    CoreVariable("dolphin_graphics_api", "OpenGL"),
                                    CoreVariable("dolphin_call_back_audio_method", "0"),
                                    CoreVariable("dolphin_fastmem", "disabled"),
                                    CoreVariable("dolphin_main_cpu_thread", "disabled"),
                                    CoreVariable("dolphin_efb_to_texture", "enabled"),
                                    CoreVariable("dolphin_xfb_to_texture_enable", "enabled"),
                                    CoreVariable("dolphin_immediate_xfb", "enabled"),
                                    CoreVariable("dolphin_defer_efb_copies", "enabled"),
                                    CoreVariable("dolphin_wait_for_shaders", "disabled"),
                                    CoreVariable("dolphin_texture_cache_accuracy", "512"),
                                    CoreVariable("dolphin_shader_compilation_mode", "0"),"""
    dolphin_new = """                                    CoreVariable("dolphin_renderer", "Hardware"),
                                    CoreVariable("dolphin_graphics_api", "Vulkan"),
                                    CoreVariable("dolphin_call_back_audio_method", "0"),
                                    CoreVariable("dolphin_fastmem", "enabled"),
                                    CoreVariable("dolphin_main_cpu_thread", "enabled"),
                                    CoreVariable("dolphin_efb_to_texture", "enabled"),
                                    CoreVariable("dolphin_xfb_to_texture_enable", "enabled"),
                                    CoreVariable("dolphin_immediate_xfb", "enabled"),
                                    CoreVariable("dolphin_defer_efb_copies", "enabled"),
                                    CoreVariable("dolphin_wait_for_shaders", "disabled"),
                                    CoreVariable("dolphin_texture_cache_accuracy", "512"),
                                    CoreVariable("dolphin_shader_compilation_mode", "2"),"""
    edit(game_sys, dolphin_old, dolphin_new, expected=2)

    # 5. [Tahap 2 — Anti-Bloat Storage Protection]: Cap default internal ROM cache to 256 MB
    # instead of 4% of internal storage (~4 GB on 128 GB devices), so SD/internal ROMs don't bloat app size.
    cache_cleaner = cwd / "retrograde-app-shared/src/main/java/com/omnidroid/lib/storage/cache/CacheCleaner.kt"
    edit(
        cache_cleaner,
        """    fun getDefaultCacheLimit(): Long {
        val defaultCacheSize = (getInternalMemorySize() * 0.04f).roundToLong()
        return getClosestCacheLimit(defaultCacheSize)
    }""",
        """    fun getDefaultCacheLimit(): Long {
        return 256L.megaBytes()
    }""",
    )

    print("PrimaRetro V22 Stage 2 (PS2 ARMSX2 + Wii/GC Dolphin Vulkan/Fastmem/DualCore/AsyncUbershaders + 256MB Lean Cache) applied cleanly!")


if __name__ == "__main__":
    main()
