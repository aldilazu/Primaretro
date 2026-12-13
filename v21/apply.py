#!/usr/bin/env python3
"""
PrimaRetro V21 - Native Vulkan PSP + omni-libretrodroid Integration Patcher.
Run from the checked-out Lemuroid root directory AFTER v14..v20 patches.
"""
from pathlib import Path
import shutil


def edit(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    assert count == 1, f"Expected 1 occurrence in {path}, found {count}:\n{old[:160]}"
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def main() -> None:
    v21_dir = Path(__file__).resolve().parent
    cwd = Path.cwd()

    # 1. Wire :omni-libretrodroid Gradle module & bump minSdk to 24 (required by Vulkan API)
    edit(
        cwd / "settings.gradle.kts",
        '    ":baselineprofile"\n)',
        '    ":baselineprofile",\n    ":omni-libretrodroid"\n)',
    )
    edit(
        cwd / "buildSrc/src/main/java/deps.kt",
        "const val minSdkVersion     = 23",
        "const val minSdkVersion     = 24",
    )
    edit(
        cwd / "lemuroid-app/build.gradle.kts",
        "    implementation(deps.libs.libretrodroid)",
        '    implementation(project(":omni-libretrodroid"))',
    )
    edit(
        cwd / "omni-libretrodroid/build.gradle.kts",
        "        minSdk = 24",
        '        minSdk = 24\n        ndk { abiFilters.add("arm64-v8a") }',
    )
    edit(
        cwd / "omni-libretrodroid/src/main/java/com/omnidroid/libretrodroid/DetachedVirtualFile.kt",
        "internal data class DetachedVirtualFile",
        "data class DetachedVirtualFile",
    )
    edit(
        cwd / "omni-libretrodroid/src/main/java/com/omnidroid/libretrodroid/GLRetroShader.kt",
        "internal data class GLRetroShader",
        "data class GLRetroShader",
    )
    edit(
        cwd / "lemuroid-app/proguard-rules.pro",
        "-keep class com.swordfish.libretrodroid.** { *; }",
        "-keep class com.omnidroid.libretrodroid.** { *; }\n-keep class com.swordfish.lemuroid.app.shared.game.view.** { *; }",
    )

    # 2. Copy PrimaRetro V21 Vulkan view classes
    view_dir = cwd / "lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/game/view"
    view_dir.mkdir(parents=True, exist_ok=True)
    for fname in ("VulkanDetector.kt", "PrimaGameView.kt", "PrimaVulkanRetroView.kt"):
        shutil.copy2(v21_dir / fname, view_dir / fname)

    # 3. Migrate all com.swordfish.libretrodroid references in lemuroid-app to com.omnidroid.libretrodroid
    app_src = cwd / "lemuroid-app/src/main/java"
    migrated = 0
    for kt_file in app_src.rglob("*.kt"):
        text = kt_file.read_text(encoding="utf-8")
        if "com.swordfish.libretrodroid" in text:
            kt_file.write_text(
                text.replace("com.swordfish.libretrodroid", "com.omnidroid.libretrodroid"),
                encoding="utf-8",
            )
            migrated += 1
    assert migrated >= 8, f"Expected >= 8 migrated files, got {migrated}"

    # 4. Update GameViewModelRetroGameView.kt to use PrimaGameView & native Vulkan for PSP
    vm_retro = app_src / "com/swordfish/lemuroid/app/shared/game/viewmodel/GameViewModelRetroGameView.kt"
    edit(
        vm_retro,
        "import com.swordfish.lemuroid.lib.library.GameSystem",
        "import com.swordfish.lemuroid.lib.library.GameSystem\n"
        "import com.swordfish.lemuroid.lib.library.SystemID\n"
        "import com.swordfish.lemuroid.app.shared.game.view.PrimaGLRetroView\n"
        "import com.swordfish.lemuroid.app.shared.game.view.PrimaGameView\n"
        "import com.swordfish.lemuroid.app.shared.game.view.PrimaVulkanRetroView\n"
        "import com.swordfish.lemuroid.app.shared.game.view.VulkanDetector",
    )
    edit(
        vm_retro,
        "    private val retroGameViewFlow = MutableStateFlow<GLRetroView?>(null)\n"
        "    var retroGameView: GLRetroView? by MutableStateProperty(retroGameViewFlow)",
        "    private val retroGameViewFlow = MutableStateFlow<PrimaGameView?>(null)\n"
        "    var retroGameView: PrimaGameView? by MutableStateProperty(retroGameViewFlow)",
    )
    edit(
        vm_retro,
        """    fun createRetroView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): Pair<GameLoader.GameData, GLRetroView> {
        val currentState = gameState.value
        if (currentState !is GameState.Loaded) throw IllegalStateException("Game is not loaded.")

        val result =
            GLRetroView(context, currentState.retroViewData)
                .apply {
                    isFocusable = false
                    isFocusableInTouchMode = false
                }

        if (!system.hasTouchScreen) {
            result.disableTouchEvents()
        }

        lifecycle.lifecycle.addObserver(result)""",
        """    fun createRetroView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): Pair<GameLoader.GameData, PrimaGameView> {
        val currentState = gameState.value
        if (currentState !is GameState.Loaded) throw IllegalStateException("Game is not loaded.")

        val useVulkan =
            system.id == SystemID.PSP &&
                VulkanDetector.isVulkan11Supported(context)

        val result: PrimaGameView =
            if (useVulkan) {
                Timber.i("PrimaRetro V21: launching PSP with native Vulkan renderer")
                PrimaVulkanRetroView(context, currentState.retroViewData)
            } else {
                PrimaGLRetroView(
                    GLRetroView(context, currentState.retroViewData).apply {
                        isFocusable = false
                        isFocusableInTouchMode = false
                    },
                )
            }

        if (!system.hasTouchScreen) {
            result.disableTouchEvents()
        }

        lifecycle.lifecycle.addObserver(result.lifecycleObserver())""",
    )
    edit(
        vm_retro,
        "    private fun printRetroVariables(retroGameView: GLRetroView) {",
        "    private fun printRetroVariables(retroGameView: PrimaGameView) {",
    )
    edit(
        vm_retro,
        "            immersiveMode = buildImmersiveModeConfiguration(enableImmersiveMode)",
        "            immersiveMode = buildImmersiveModeConfiguration(enableImmersiveMode)\n"
        "            nonBlockingVulkanPresent = true\n"
        "            asyncVulkanPresentation = true",
    )

    # 5. Update BaseGameScreenViewModel.kt (return View from createRetroView + Float frameSpeed)
    base_vm = app_src / "com/swordfish/lemuroid/app/shared/game/BaseGameScreenViewModel.kt"
    edit(
        base_vm,
        "import android.content.Context",
        "import android.content.Context\nimport android.view.View",
    )
    edit(
        base_vm,
        """    fun createRetroView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): GLRetroView {
        val (gameData, result) = retroGameView.createRetroView(context, lifecycle)
        viewModelScope.launch {
            gameData.quickSaveData?.let {
                saves.restoreAutoSaveAsync(it)
            }
        }
        return result
    }""",
        """    fun createRetroView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): View {
        val (gameData, result) = retroGameView.createRetroView(context, lifecycle)
        viewModelScope.launch {
            gameData.quickSaveData?.let {
                saves.restoreAutoSaveAsync(it)
            }
        }
        return result.asView()
    }""",
    )
    edit(
        base_vm,
        "frameSpeed = if (frameSpeed == 1) 2 else 1",
        "frameSpeed = if (frameSpeed == 1f) 2f else 1f",
    )

    # 6. Update BaseGameActivity.kt (Float frameSpeed)
    base_act = app_src / "com/swordfish/lemuroid/app/shared/game/BaseGameActivity.kt"
    edit(
        base_act,
        "(baseGameScreenViewModel.retroGameView.retroGameView?.frameSpeed ?: 1) > 1",
        "(baseGameScreenViewModel.retroGameView.retroGameView?.frameSpeed ?: 1f) > 1f",
    )
    edit(
        base_act,
        "this.frameSpeed = if (fastForwardEnabled) 2 else 1",
        "this.frameSpeed = if (fastForwardEnabled) 2f else 1f",
    )

    # 7. Update GameViewModelSaves.kt (takeScreenshot on SurfaceView)
    vm_saves = app_src / "com/swordfish/lemuroid/app/shared/game/viewmodel/GameViewModelSaves.kt"
    edit(
        vm_saves,
        "retroGameView.retroGameView?.takeScreenshot(previewSize, 3)",
        "(retroGameView.retroGameView?.asSurfaceView() as? android.opengl.GLSurfaceView)?.takeScreenshot(previewSize, 3)",
    )

    # 8. Tune PPSSPP default core options in GameSystem.kt for Vulkan + Snapdragon 695 / Adreno 619
    game_sys = cwd / "retrograde-app-shared/src/main/java/com/swordfish/lemuroid/lib/library/GameSystem.kt"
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
                                    CoreVariable("ppsspp_backend", "auto"),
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

    print(f"PrimaRetro V21 Vulkan PSP patch applied cleanly ({migrated} files migrated to omni-libretrodroid)")


if __name__ == "__main__":
    main()
