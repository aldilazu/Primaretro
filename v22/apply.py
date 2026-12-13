#!/usr/bin/env python3
"""
PrimaRetro V22 Ultimate - Omnidroid Vulkan Engine Rebrand & Adreno 619 / ARM64 Tuning Patcher.
Run from the checked-out Omnidroid root directory.
"""
from pathlib import Path


def edit(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    assert count == 1, f"Expected 1 occurrence in {path}, found {count}:\n{old[:160]}"
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def main() -> None:
    cwd = Path.cwd()
    app_gradle = cwd / "omnidroid-app/build.gradle.kts"

    # 1. Rebrand to Primaretro V22 Ultimate (ARM64 Vulkan)
    edit(app_gradle, 'applicationId = "com.omnidroid"', 'applicationId = "com.aldilazu.primaretro.allinone"')
    edit(app_gradle, "versionCode = 400", "versionCode = 422")
    edit(
        app_gradle,
        'versionName = "4.0.0" // Keep in sync with OmnidroidCores when you cut version tags',
        'versionName = "22.0-omni-vulkan"',
    )
    edit(app_gradle, 'resValue("string", "omnidroid_name", "Omnidroid")', 'resValue("string", "omnidroid_name", "Primaretro")')
    edit(app_gradle, 'buildConfigField("boolean", "GITHUB_UPDATES", "true")', 'buildConfigField("boolean", "GITHUB_UPDATES", "false")')

    # 2. Disable ABI splits so -PabiFilters=arm64-v8a works cleanly without AGP conflict
    edit(
        app_gradle,
        "            isEnable = !usePlayDynamicFeatures()",
        "            isEnable = false",
    )

    # 3. Restrict omni-libretrodroid CMake build to arm64-v8a only
    omni_lib_gradle = cwd / "omni-libretrodroid/build.gradle.kts"
    if omni_lib_gradle.exists():
        edit(
            omni_lib_gradle,
            "        minSdk = 24",
            '        minSdk = 24\n        ndk { abiFilters.add("arm64-v8a") }',
        )

    # 4. Tune per-console defaults in GameSystem.kt for Snapdragon 695 / Adreno 619 (Vulkan + JIT)
    game_sys = cwd / "retrograde-app-shared/src/main/java/com/omnidroid/lib/library/GameSystem.kt"

    # 4a. PSP: Native Vulkan + 2x HD (960x544) + Anisotropic 4x + Adreno 619 speedups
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
                                    CoreVariable("ppsspp_ignore_bad_memory_access", "enabled"),
                                    CoreVariable("ppsspp_io_timing_method", "Fast"),
                                    CoreVariable("ppsspp_internal_resolution", "960x544"),
                                    CoreVariable("ppsspp_texture_anisotropic_filtering", "4x"),
                                    CoreVariable("ppsspp_frame_duplication", "enabled"),
                                    CoreVariable("ppsspp_frameskip", "disabled"),
                                    CoreVariable("ppsspp_auto_frameskip", "enabled"),
                                    CoreVariable("ppsspp_inflight_frames", "Up to 1"),
                                    CoreVariable("ppsspp_depth_raster", "off"),
                                    CoreVariable("ppsspp_skip_gpu_readbacks", "enabled"),
                                    CoreVariable("ppsspp_lower_resolution_for_effects", "Balanced"),
                                    CoreVariable("ppsspp_cheats", "enabled"),
                                ),""",
    )

    # 4b. PS2 (ARMSX2): Switch default renderer from OpenGL to Vulkan for Adreno 619
    edit(
        game_sys,
        'CoreVariable("armsx2_renderer", "OpenGL"),',
        'CoreVariable("armsx2_renderer", "Vulkan"),',
    )

    # 4c. PS1 (PCSX ReARMed): Enable 2x Enhanced Resolution + Speed Hack by default
    edit(
        game_sys,
        """                        SystemCoreConfig(
                            CoreID.PCSX_REARMED,
                            controllerConfigs =""",
        """                        SystemCoreConfig(
                            CoreID.PCSX_REARMED,
                            defaultSettings =
                                listOf(
                                    CoreVariable("pcsx_rearmed_neon_enhancement_enable", "enabled"),
                                    CoreVariable("pcsx_rearmed_neon_enhancement_no_main", "enabled"),
                                ),
                            controllerConfigs =""",
    )

    # 4d. NDS (melonDS DS): Enable ARM64 JIT + Fast Memory + Branch/Literal optimizations
    edit(
        game_sys,
        """                        SystemCoreConfig(
                            CoreID.MELONDS_DS,
                            exposedSettings =""",
        """                        SystemCoreConfig(
                            CoreID.MELONDS_DS,
                            defaultSettings =
                                listOf(
                                    CoreVariable("melonds_jit_enable", "enabled"),
                                    CoreVariable("melonds_jit_fast_memory", "enabled"),
                                    CoreVariable("melonds_jit_branch_optimisations", "enabled"),
                                    CoreVariable("melonds_jit_literal_optimisations", "enabled"),
                                ),
                            exposedSettings =""",
    )

    print("PrimaRetro V22 Ultimate (Omnidroid Vulkan + Adreno 619 tuning) applied cleanly!")


if __name__ == "__main__":
    main()
