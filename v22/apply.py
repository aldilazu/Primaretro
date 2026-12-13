#!/usr/bin/env python3
"""
PrimaRetro V22 — Tahap 3 (PS2 + Wii/GC + 3DS Azahar + PSP PPSSPP, 100% Source-Verified):
- Custom Adreno 619 Mesa Turnip (axfl3-007 PGO) + libadrenotools + KGSL Turbo + GPU probe fallback
- PS2 (ARMSX2, verified from ARMSX2/pcsx2-libretro/Main.cpp):
  * Native Vulkan (Turnip) + real Multi-Threaded VU1 (`armsx2_vu1_thread = "on"`, fixing upstream
    Omnidroid's dead `armsx2_mtvu` key) + Instant VU1 + pure EE timing (`armsx2_ee_cycle_skip = "disabled"`)
  * `armsx2_hw_download_mode = "Unsynchronized"`, `armsx2_anisotropic_filtering = "4"`,
    `armsx2_mipmapping = "enabled"`, `armsx2_trilinear_filtering = "Automatic"`,
    `armsx2_no_interlacing_patches = "enabled"`
- Wii & GameCube (Dolphin):
  * Native Vulkan (Turnip) + Async Ubershaders (mode "2") + Scaled EFB Copy + Progressive Scan
  * Crash-safe defaults (fastmem & main_cpu_thread disabled to prevent Android ART SIGSEGV & Libretro deadlocks)
- PSP (PPSSPP, verified from hrydgard/ppsspp/libretro/libretro.cpp):
  * Fixes upstream Omnidroid's dead UI key `ppsspp_rendering_backend` -> real `ppsspp_backend` ("vulkan"/"opengl")
  * Native Vulkan (Turnip) + ARM64 JIT + Fast Memory + Fast UMD I/O + 2x Internal Resolution (`960x544`)
  * 8x Anisotropic Filtering + Auto Texture Filtering + Smart 2D Texture Filtering + Up to 2 Inflight Frames
  * Zero speed hacks (full buffer effects, full GPU readbacks, full-res effects, no frameskip, no full-ISO RAM bloat)
- Nintendo 3DS (Azahar, verified from azahar-emu/azahar/src/citra_libretro/core_settings.cpp):
  * Native Vulkan (Turnip) + ARM64 CPU JIT + HW Shaders + Shader JIT + Disk Shader Cache + HLE Audio + New 3DS mode
  * 2x Internal Resolution (`800x480`) + Accurate Shader Multiplication (`enabled` — fixes lighting/shadow glitches on Vulkan Turnip)
  * GameControlled texture sampling + native textures (`none` filter, no heavy CPU upscaler stutter)
- Anti-Bloat Storage: 256 MB lean cache limit.
Run from the checked-out Omnidroid root directory.
"""
import shutil
from pathlib import Path


def edit(path: Path, old: str, new: str, expected: int = 1) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    assert count == expected, f"Expected {expected} occurrence(s) in {path}, found {count}:\n{old[:200]}"
    path.write_text(text.replace(old, new, expected), encoding="utf-8")


def main() -> None:
    cwd = Path.cwd()
    script_dir = Path(__file__).resolve().parent
    app_gradle = cwd / "omnidroid-app/build.gradle.kts"

    # 1. Rebrand to Primaretro V22 Stage 3 (PS2 + Wii/GC + 3DS + PSP)
    edit(app_gradle, 'applicationId = "com.omnidroid"', 'applicationId = "com.aldilazu.primaretro.allinone"')
    edit(app_gradle, "versionCode = 400", "versionCode = 428")
    edit(
        app_gradle,
        'versionName = "4.0.0" // Keep in sync with OmnidroidCores when you cut version tags',
        'versionName = "22.6-stage3.5-armsx2-turnip-fix"',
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

    # 4. [Tahap 2.5 — Custom C++ Adreno Turnip Loader via libadrenotools]
    cpp_root = cwd / "omni-libretrodroid/src/main/cpp"
    shutil.copy2(script_dir / "adreno_turnip_loader.h", cpp_root / "vulkan/adreno_turnip_loader.h")
    shutil.copy2(script_dir / "adreno_turnip_loader.cpp", cpp_root / "vulkan/adreno_turnip_loader.cpp")

    omni_cmake = cpp_root / "CMakeLists.txt"
    edit(
        omni_cmake,
        'add_definitions("-DVFS_FRONTEND -DHAVE_STRL")',
        'add_definitions("-DVFS_FRONTEND -DHAVE_STRL -DVK_NO_PROTOTYPES")\n'
        'if(CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")\n'
        '    add_subdirectory(adrenotools)\n'
        'endif()',
    )
    edit(
        omni_cmake,
        "        vulkan/vulkancontext.cpp\n",
        "        vulkan/vulkancontext.cpp\n"
        "        vulkan/adreno_turnip_loader.h\n"
        "        vulkan/adreno_turnip_loader.cpp\n"
        "        libretro/libretro-common/vulkan/vulkan_symbol_wrapper.c\n",
    )
    edit(
        omni_cmake,
        "target_compile_options(libretrodroid PRIVATE -O2 -flto)",
        'if(CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")\n'
        "    target_compile_options(libretrodroid PRIVATE -O3 -flto -march=armv8.2-a+fp16+dotprod)\n"
        "else()\n"
        "    target_compile_options(libretrodroid PRIVATE -O2 -flto)\n"
        "endif()",
    )
    edit(
        omni_cmake,
        """target_link_libraries(libretrodroid
                      android
                      log 
                      EGL
                      oboe
                      GLESv3
                      vulkan
                      SoundTouch
)""",
        """target_link_libraries(libretrodroid
                      android
                      log
                      dl
                      EGL
                      oboe
                      GLESv3
                      SoundTouch
)
if(CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")
    target_link_libraries(libretrodroid adrenotools)
endif()""",
    )

    # Wire adreno_turnip_loader into vulkancontext.h & vulkancontext.cpp
    vk_h = cpp_root / "vulkan/vulkancontext.h"
    edit(
        vk_h,
        "#include <vulkan/vulkan.h>\n#include <vulkan/vulkan_android.h>",
        '#include "adreno_turnip_loader.h"',
    )

    vk_cpp = cpp_root / "vulkan/vulkancontext.cpp"
    edit(
        vk_cpp,
        "    libretroInterface.get_device_proc_addr = &vkGetDeviceProcAddr;\n"
        "    libretroInterface.get_instance_proc_addr = &vkGetInstanceProcAddr;",
        "    libretroInterface.get_device_proc_addr = vkGetDeviceProcAddr;\n"
        "    libretroInterface.get_instance_proc_addr = primaretro_vkGetInstanceProcAddr;",
    )
    edit(
        vk_cpp,
        "bool VulkanContext::createInstance() {\n",
        "bool VulkanContext::createInstance() {\n"
        "    if (!primaretroInitVulkanLoader()) {\n"
        '        LOGE("Failed to initialize dynamic Vulkan / Turnip loader");\n'
        "        return false;\n"
        "    }\n",
    )
    edit(
        vk_cpp,
        "        instance = negotiationInterface->create_instance(\n"
        "            &vkGetInstanceProcAddr,",
        "        instance = negotiationInterface->create_instance(\n"
        "            primaretro_vkGetInstanceProcAddr,",
    )
    edit(
        vk_cpp,
        "        LOGI(\"Frontend created VkInstance: %p\", instance);\n    }\n",
        "        LOGI(\"Frontend created VkInstance: %p\", instance);\n    }\n\n"
        "    if (instance != VK_NULL_HANDLE) {\n"
        "        primaretroLoadVulkanInstanceSymbols(instance);\n"
        "    }\n",
    )
    edit(
        vk_cpp,
        "    return inst;\n}\n\nbool VulkanContext::selectPhysicalDevice()",
        "    primaretroLoadVulkanInstanceSymbols(inst);\n"
        "    return inst;\n}\n\nbool VulkanContext::selectPhysicalDevice()",
    )
    edit(
        vk_cpp,
        "            surface,\n"
        "            &vkGetInstanceProcAddr,\n"
        "            &VulkanContext::createDeviceWrapper,",
        "            surface,\n"
        "            primaretro_vkGetInstanceProcAddr,\n"
        "            &VulkanContext::createDeviceWrapper,",
    )
    edit(
        vk_cpp,
        "            surface,\n"
        "            &vkGetInstanceProcAddr,\n"
        "            exts,",
        "            surface,\n"
        "            primaretro_vkGetInstanceProcAddr,\n"
        "            exts,",
    )
    edit(
        vk_cpp,
        "        VkResult res = vkCreateDevice(gpu, &dci, nullptr, &device);\n"
        "        if (res != VK_SUCCESS) {\n"
        "            LOGE(\"vkCreateDevice failed: %d\", res);\n"
        "            return false;\n"
        "        }\n",
        "        VkResult res = vkCreateDevice(gpu, &dci, nullptr, &device);\n"
        "        if (res != VK_SUCCESS) {\n"
        "            LOGE(\"vkCreateDevice failed: %d\", res);\n"
        "            return false;\n"
        "        }\n"
        "        primaretroLoadVulkanDeviceSymbols(device);\n",
    )
    edit(
        vk_cpp,
        "    // Initialize sync fences for synchronization",
        "    if (device != VK_NULL_HANDLE) {\n"
        "        primaretroLoadVulkanDeviceSymbols(device);\n"
        "    }\n\n"
        "    // Initialize sync fences for synchronization",
    )
    edit(
        vk_cpp,
        "    VkResult res = vkCreateDevice(physicalDevice, &modified, nullptr, &dev);\n"
        "    if (res != VK_SUCCESS) {\n"
        "        LOGE(\"createDeviceWrapper: vkCreateDevice failed: %d\", res);\n"
        "        return VK_NULL_HANDLE;\n"
        "    }\n",
        "    VkResult res = vkCreateDevice(physicalDevice, &modified, nullptr, &dev);\n"
        "    if (res != VK_SUCCESS) {\n"
        "        LOGE(\"createDeviceWrapper: vkCreateDevice failed: %d\", res);\n"
        "        return VK_NULL_HANDLE;\n"
        "    }\n"
        "    primaretroLoadVulkanDeviceSymbols(dev);\n",
    )

    # 5. Pure Architectural Hardware Defaults (ZERO speed hacks, best performance + best graphics)
    game_sys = cwd / "retrograde-app-shared/src/main/java/com/omnidroid/lib/library/GameSystem.kt"

    # 5a. [Tahap 3 — PSP PPSSPP]: Verified directly against hrydgard/ppsspp/libretro/libretro.cpp!
    # - Fixes upstream Omnidroid's dead exposed key `ppsspp_rendering_backend` -> real `ppsspp_backend` ("vulkan"/"opengl")
    # - Native Vulkan (Turnip) + ARM64 JIT + Fast Memory + Fast UMD I/O + 2x HD Internal Resolution (`960x544`)
    # - 8x Anisotropic Filtering + Auto Texture Filtering + Smart 2D Texture Filtering + Up to 2 Inflight Frames
    # - Zero speed hacks (full buffer effects, full GPU readbacks, full-res effects, no frameskip, no ISO RAM bloat)
    ppsspp_old = """                        SystemCoreConfig(
                            CoreID.PPSSPP,
                            defaultSettings =
                                listOf(
                                    CoreVariable("ppsspp_frame_duplication", "enabled"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "ppsspp_rendering_backend",
                                        R.string.setting_graphics_api,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "OpenGL",
                                                R.string.value_graphics_api_opengl,
                                            ),
                                            ExposedSetting.Value(
                                                "Vulkan",
                                                R.string.value_graphics_api_vulkan,
                                            ),
                                        ),
                                    ),"""
    ppsspp_new = """                        SystemCoreConfig(
                            CoreID.PPSSPP,
                            defaultSettings =
                                listOf(
                                    CoreVariable("ppsspp_backend", "vulkan"),
                                    CoreVariable("ppsspp_cpu_core", "JIT"),
                                    CoreVariable("ppsspp_fast_memory", "enabled"),
                                    CoreVariable("ppsspp_io_timing_method", "Fast"),
                                    CoreVariable("ppsspp_internal_resolution", "960x544"),
                                    CoreVariable("ppsspp_texture_anisotropic_filtering", "8x"),
                                    CoreVariable("ppsspp_texture_filtering", "Auto"),
                                    CoreVariable("ppsspp_smart_2d_texture_filtering", "enabled"),
                                    CoreVariable("ppsspp_inflight_frames", "Up to 2"),
                                    CoreVariable("ppsspp_skip_buffer_effects", "disabled"),
                                    CoreVariable("ppsspp_skip_gpu_readbacks", "disabled"),
                                    CoreVariable("ppsspp_lower_resolution_for_effects", "disabled"),
                                    CoreVariable("ppsspp_auto_frameskip", "disabled"),
                                    CoreVariable("ppsspp_frameskip", "0"),
                                    CoreVariable("ppsspp_frame_duplication", "enabled"),
                                    CoreVariable("ppsspp_cache_iso", "disabled"),
                                ),
                            exposedSettings =
                                listOf(
                                    ExposedSetting(
                                        "ppsspp_backend",
                                        R.string.setting_graphics_api,
                                        arrayListOf(
                                            ExposedSetting.Value(
                                                "opengl",
                                                R.string.value_graphics_api_opengl,
                                            ),
                                            ExposedSetting.Value(
                                                "vulkan",
                                                R.string.value_graphics_api_vulkan,
                                            ),
                                        ),
                                    ),"""
    edit(game_sys, ppsspp_old, ppsspp_new)

    # 5b. [Tahap 3 — 3DS Azahar]: Verified directly against azahar-emu/azahar/src/citra_libretro/core_settings.cpp!
    # - Native Vulkan (Turnip) + ARM64 Dynarmic CPU JIT + HW Shaders + Shader JIT + Disk Shader Cache + HLE Audio
    # - 2x Internal Resolution (`800x480` — 4x sharper than native 240p at near-zero GPU cost on Adreno 619 Vulkan)
    # - Accurate Shader Multiplication (`enabled` — fixes lighting/shadow glitches across 3DS library on Turnip)
    # - New 3DS mode (`New 3DS`) + GameControlled sampling + native textures (`none`)
    azahar_old = """                            defaultSettings =
                                listOf(
                                    CoreVariable("citra_shaders_accurate_mul", "disabled"),
                                    CoreVariable("citra_enable_touch_touchscreen", "enabled"),
                                    CoreVariable("citra_enable_mouse_touchscreen", "disabled"),
                                    // Without the disk cache every shader is compiled again each session, so
                                    // each new scene stutters while it builds; with it only the first visit does.
                                    CoreVariable("citra_use_disk_shader_cache", "enabled"),
                                    // Vulkan keeps its disk shader cache under libretro; OpenGL lost it until Azahar #2914.
                                    CoreVariable("citra_graphics_api", "Vulkan"),
                                ),"""
    azahar_new = """                            defaultSettings =
                                listOf(
                                    CoreVariable("citra_graphics_api", "Vulkan"),
                                    CoreVariable("citra_use_cpu_jit", "enabled"),
                                    CoreVariable("citra_use_hw_shader", "enabled"),
                                    CoreVariable("citra_use_shader_jit", "enabled"),
                                    CoreVariable("citra_shaders_accurate_mul", "enabled"),
                                    CoreVariable("citra_use_disk_shader_cache", "enabled"),
                                    CoreVariable("citra_resolution_factor", "2"),
                                    CoreVariable("citra_is_new_3ds", "New 3DS"),
                                    CoreVariable("citra_audio_emulation", "hle"),
                                    CoreVariable("citra_texture_filter", "none"),
                                    CoreVariable("citra_texture_sampling", "GameControlled"),
                                    CoreVariable("citra_enable_touch_touchscreen", "enabled"),
                                    CoreVariable("citra_enable_mouse_touchscreen", "disabled"),
                                ),"""
    edit(game_sys, azahar_old, azahar_new)

    # 5c. [Tahap 2.5 Max — PS2 ARMSX2]: Verified directly against ARMSX2/pcsx2-libretro/Main.cpp!
    armsx2_old = """                                    CoreVariable("armsx2_renderer", "OpenGL"),
                                    CoreVariable("armsx2_upscale", "1x"),
                                    CoreVariable("armsx2_blending_accuracy", "Basic"),
                                    CoreVariable("armsx2_hw_download_mode", "Disabled"),
                                    // ARM SX2 exposes no SPU2 sync or time-stretch variable, so the
                                    // frontend stretcher is the only one. Cycle skip stays mild
                                    // until LRDStats shows EE time is the retro_run bottleneck.
                                    CoreVariable("armsx2_ee_cycle_skip", "mild"),
                                    CoreVariable("armsx2_ee_cycle_rate", "100%"),
                                    CoreVariable("armsx2_mtvu", "enabled"),
                                    CoreVariable("armsx2_instant_vu1", "enabled"),
                                    CoreVariable("armsx2_fast_boot", "enabled"),
                                    CoreVariable("armsx2_dithering", "Off"),
                                    CoreVariable("armsx2_anisotropic_filtering", "0"),"""
    armsx2_new = """                                    CoreVariable("armsx2_renderer", "Vulkan"),
                                    CoreVariable("armsx2_upscale", "1x"),
                                    CoreVariable("armsx2_blending_accuracy", "Basic"),
                                    CoreVariable("armsx2_hw_download_mode", "Unsynchronized"),
                                    CoreVariable("armsx2_ee_cycle_skip", "disabled"),
                                    CoreVariable("armsx2_ee_cycle_rate", "100%"),
                                    CoreVariable("armsx2_vu1_thread", "on"),
                                    CoreVariable("armsx2_instant_vu1", "enabled"),
                                    CoreVariable("armsx2_fast_boot", "enabled"),
                                    CoreVariable("armsx2_dithering", "Off"),
                                    CoreVariable("armsx2_anisotropic_filtering", "4"),
                                    CoreVariable("armsx2_mipmapping", "enabled"),
                                    CoreVariable("armsx2_trilinear_filtering", "Automatic"),
                                    CoreVariable("armsx2_no_interlacing_patches", "enabled"),"""
    edit(game_sys, armsx2_old, armsx2_new)

    # 5d. [Tahap 2.5 Max — Wii & GameCube Dolphin]:
    # Native Vulkan (Turnip axfl3-007) + Asynchronous Ubershaders ("2") + Scaled EFB Copy + Progressive Scan.
    # Crash-safe defaults: fastmem & main_cpu_thread disabled to prevent Android ART SIGSEGV & Libretro deadlocks.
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
                                    CoreVariable("dolphin_fastmem", "disabled"),
                                    CoreVariable("dolphin_main_cpu_thread", "disabled"),
                                    CoreVariable("dolphin_efb_to_texture", "enabled"),
                                    CoreVariable("dolphin_efb_scaled_copy", "enabled"),
                                    CoreVariable("dolphin_xfb_to_texture_enable", "enabled"),
                                    CoreVariable("dolphin_immediate_xfb", "enabled"),
                                    CoreVariable("dolphin_defer_efb_copies", "enabled"),
                                    CoreVariable("dolphin_wait_for_shaders", "disabled"),
                                    CoreVariable("dolphin_progressive_scan", "enabled"),
                                    CoreVariable("dolphin_texture_cache_accuracy", "512"),
                                    CoreVariable("dolphin_shader_compilation_mode", "2"),"""
    edit(game_sys, dolphin_old, dolphin_new, expected=2)

    # 6. [Tahap 2 — Anti-Bloat Storage Protection]: Cap default internal ROM cache to 256 MB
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

    print("PrimaRetro V22 Stage 3 (Turnip axfl3-007 + PS2 + Wii/GC + 3DS Azahar + PSP PPSSPP) applied cleanly!")


if __name__ == "__main__":
    main()
