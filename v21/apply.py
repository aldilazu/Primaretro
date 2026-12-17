#!/usr/bin/env python3
"""
PrimaRetro V21 - Native Vulkan PSP + omni-libretrodroid Integration Patcher.
Run from the checked-out Lemuroid root directory AFTER v14..v20 patches.
"""
from pathlib import Path
import shutil
import json
import zipfile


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
        "            immersiveMode = if (system.id == SystemID.PSP || system.id == SystemID.GBA || system.id == SystemID.SNES || system.id == SystemID.PSX || system.id == SystemID.NDS) null else buildImmersiveModeConfiguration(enableImmersiveMode)\n"
        "            nonBlockingVulkanPresent = system.id != SystemID.PSP\n"
        "            asyncVulkanPresentation = false\n"
        "            allowFrameCatchUp = system.id != SystemID.PSP",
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

    # 7. Update GameViewModelSaves.kt (GLSurfaceView takeScreenshot + Android 8+ PixelCopy for Vulkan SurfaceView)
    vm_saves = app_src / "com/swordfish/lemuroid/app/shared/game/viewmodel/GameViewModelSaves.kt"
    edit(
        vm_saves,
        "val preview = retroGameView.retroGameView?.takeScreenshot(previewSize, 3)",
        """val surfaceView = retroGameView.retroGameView?.asSurfaceView()
        val preview =
            if (surfaceView is android.opengl.GLSurfaceView) {
                surfaceView.takeScreenshot(previewSize, 3)
            } else if (
                surfaceView != null &&
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                surfaceView.width > 0 &&
                surfaceView.height > 0
            ) {
                kotlinx.coroutines.suspendCancellableCoroutine<android.graphics.Bitmap?> { cont ->
                    runCatching {
                        val bmp =
                            android.graphics.Bitmap.createBitmap(
                                surfaceView.width,
                                surfaceView.height,
                                android.graphics.Bitmap.Config.ARGB_8888,
                            )
                        val handler = android.os.Handler(android.os.Looper.getMainLooper())
                        android.view.PixelCopy.request(
                            surfaceView,
                            bmp,
                            { result ->
                                if (cont.isActive) {
                                    if (result == android.view.PixelCopy.SUCCESS) {
                                        val scaledH = (previewSize * bmp.height / bmp.width).coerceAtLeast(1)
                                        val scaled = android.graphics.Bitmap.createScaledBitmap(bmp, previewSize, scaledH, true)
                                        if (scaled !== bmp) bmp.recycle()
                                        cont.resumeWith(Result.success(scaled))
                                    } else {
                                        bmp.recycle()
                                        cont.resumeWith(Result.success(null))
                                    }
                                } else {
                                    bmp.recycle()
                                }
                            },
                            handler,
                        )
                    }.onFailure {
                        if (cont.isActive) cont.resumeWith(Result.success(null))
                    }
                }
            } else {
                null
            }""",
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
                                    CoreVariable("ppsspp_backend", "vulkan"),
                                    CoreVariable("ppsspp_cpu_core", "JIT"),
                                    CoreVariable("ppsspp_fast_memory", "enabled"),
                                    CoreVariable("ppsspp_ignore_bad_memory_access", "enabled"),
                                    CoreVariable("ppsspp_io_timing_method", "Fast"),
                                    CoreVariable("ppsspp_internal_resolution", "1440x816"),
                                    CoreVariable("ppsspp_mulitsample_level", "Disabled"),
                                    CoreVariable("ppsspp_texture_anisotropic_filtering", "16x"),
                                    CoreVariable("ppsspp_texture_filtering", "Auto max quality"),
                                    CoreVariable("ppsspp_cache_iso", "disabled"),
                                    CoreVariable("ppsspp_frame_duplication", "enabled"),
                                    CoreVariable("ppsspp_frameskip", "disabled"),
                                    CoreVariable("ppsspp_auto_frameskip", "enabled"),
                                    CoreVariable("ppsspp_inflight_frames", "Up to 2"),
                                    CoreVariable("ppsspp_depth_raster", "off"),
                                    CoreVariable("ppsspp_skip_gpu_readbacks", "enabled"),
                                    CoreVariable("ppsspp_lower_resolution_for_effects", "disabled"),
                                    CoreVariable("ppsspp_cheats", "enabled"),
                                ),""",
    )


    # 9. Konsep C (PS5 Minimalist Slate) UI + All-Systems 20% Opacity
    # 9a. Systems tab: show all supported systems (0-ROM at 20% opacity, non-clickable, default console icons untouched)
    vm_systems = app_src / "com/swordfish/lemuroid/app/mobile/feature/systems/MetaSystemsViewModel.kt"
    edit(
        vm_systems,
        """                systemCounts.asSequence()
                    .filter { (_, count) -> count > 0 }
                    .map { (systemId, count) -> GameSystem.findById(systemId).metaSystemID() to count }
                    .groupBy { (metaSystemId, _) -> metaSystemId }
                    .map { (metaSystemId, counts) -> MetaSystemInfo(metaSystemId, counts.sumBy { it.second }) }
                    .sortedBy { it.getName(appContext) }
                    .toList()""",
        """                val countsByMeta =
                    systemCounts.asSequence()
                        .filter { (_, count) -> count > 0 }
                        .map { (systemId, count) -> GameSystem.findById(systemId).metaSystemID() to count }
                        .groupBy { (metaSystemId, _) -> metaSystemId }
                        .mapValues { (_, counts) -> counts.sumOf { it.second } }

                GameSystem.all()
                    .asSequence()
                    .map { it.metaSystemID() }
                    .distinct()
                    .map { metaSystemId ->
                        MetaSystemInfo(metaSystemId, countsByMeta[metaSystemId] ?: 0)
                    }
                    .sortedWith(
                        compareByDescending<MetaSystemInfo> { it.count > 0 }
                            .thenBy { it.getName(appContext) },
                    )
                    .toList()""",
    )

    sys_card = app_src / "com/swordfish/lemuroid/app/mobile/shared/compose/ui/LemuroidSystemCard.kt"
    edit(
        sys_card,
        "import androidx.compose.ui.Modifier",
        "import androidx.compose.ui.Modifier\nimport androidx.compose.ui.draw.alpha",
    )
    edit(
        sys_card,
        "    val subtitle =\n        remember(system.metaSystem.titleResId) {",
        "    val subtitle =\n        remember(system.metaSystem.titleResId, system.count) {",
    )
    edit(
        sys_card,
        """    ElevatedCard(
        modifier = modifier,
        onClick = onClick,
    ) {""",
        """    ElevatedCard(
        modifier = modifier.alpha(if (system.count > 0) 1f else 0.20f),
        onClick = { if (system.count > 0) onClick() },
    ) {""",
    )

    # 9b. PS5 Minimalist Slate Dark Palette (Color.kt in release & debug)
    color_replacements = {
        "0xFF3EE366": "0xFFE2E8F0",
        "0xFF003911": "0xFF0A0B0E",
        "0xFF00531C": "0xFF252A36",
        "0xFF6BFF84": "0xFFF8FAFC",
        "0xFFB9CCB5": "0xFFCBD5E1",
        "0xFF243424": "0xFF0F172A",
        "0xFF3A4B39": "0xFF2D3342",
        "0xFFD4E8D0": "0xFFFFFFFF",
        "0xFFA1CED6": "0xFF94A3B8",
        "0xFF1F4D53": "0xFF1E222D",
        "0xFF1A1C19": "0xFF0A0B0E",
        "0xFFE2E3DD": "0xFFF1F5F9",
        "0xFF424940": "0xFF1E222D",
        "0xFFC2C9BD": "0xFF94A3B8",
        "0xFF8C9389": "0xFF333A4A",
        "0xFFDDDDDD": "0xFF94A3B8",
    }
    for variant in ("release", "debug"):
        color_kt = cwd / f"lemuroid-app/src/{variant}/java/com/swordfish/lemuroid/app/mobile/shared/compose/ui/Color.kt"
        if color_kt.exists():
            ctext = color_kt.read_text(encoding="utf-8")
            for old_c, new_c in color_replacements.items():
                ctext = ctext.replace(old_c, new_c)
            color_kt.write_text(ctext, encoding="utf-8")

    # 9c. Vertical 4:5 Poster Game Cards (LemuroidGameImage.kt & LemuroidGameCard.kt)
    game_img = app_src / "com/swordfish/lemuroid/app/mobile/shared/compose/ui/LemuroidGameImage.kt"
    edit(game_img, ".aspectRatio(1.0f),", ".aspectRatio(0.80f),")

    game_card = app_src / "com/swordfish/lemuroid/app/mobile/shared/compose/ui/LemuroidGameCard.kt"
    edit(
        game_card,
        "import androidx.compose.material3.ElevatedCard",
        "import androidx.compose.foundation.shape.RoundedCornerShape\nimport androidx.compose.material3.ElevatedCard\nimport androidx.compose.ui.unit.dp",
    )
    edit(
        game_card,
        """    ElevatedCard(
        modifier = modifier,
    ) {""",
        """    ElevatedCard(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
    ) {""",
    )

    # 9d. Clean Borderless Games List with Soft-Rounded 10dp Thumbnails (no left accent line)
    small_img = app_src / "com/swordfish/lemuroid/app/mobile/shared/compose/ui/LemuroidSmallGameImage.kt"
    edit(
        small_img,
        "import androidx.compose.ui.Modifier",
        "import androidx.compose.foundation.shape.RoundedCornerShape\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.draw.clip",
    )
    edit(
        small_img,
        "                .aspectRatio(1.0f)\n                .background(",
        "                .aspectRatio(1.0f)\n                .clip(RoundedCornerShape(10.dp))\n                .background(",
    )

    list_row = app_src / "com/swordfish/lemuroid/app/mobile/shared/compose/ui/LemuroidGameListRow.kt"
    edit(
        list_row,
        """            LemuroidSmallGameImage(
                modifier =
                    Modifier
                        .width(40.dp)
                        .height(40.dp)""",
        """            LemuroidSmallGameImage(
                modifier =
                    Modifier
                        .width(44.dp)
                        .height(44.dp)""",
    )
    edit(list_row, "top = 8.dp,\n                    bottom = 8.dp,", "top = 10.dp,\n                    bottom = 10.dp,")

    # 9e. Home Screen: PS5 Hero Spotlight Card ("Last Played" + white Play pill)
    home_dir = app_src / "com/swordfish/lemuroid/app/mobile/feature/home"
    shutil.copy2(v21_dir / "HomeHeroCard.kt", home_dir / "HomeHeroCard.kt")
    home_kt = home_dir / "HomeScreen.kt"
    edit(
        home_kt,
        """        HomeRow(
            stringResource(id = R.string.recent),
            state.recentGames,
            onGameClicked,
            onGameLongClick,
        )""",
        """        val heroGame = state.recentGames.firstOrNull()
            ?: state.favoritesGames.firstOrNull()
            ?: state.discoveryGames.firstOrNull()
        val isRecentHero = state.recentGames.isNotEmpty()
        if (heroGame != null) {
            HomeHeroCard(
                game = heroGame,
                badgeLabel = if (isRecentHero) "LAST PLAYED" else "FEATURED",
                onGameClicked = { onGameClicked(heroGame) },
                onGameLongClick = { onGameLongClick(heroGame) },
            )
        }
        val remainingRecent = if (state.recentGames.size > 1) state.recentGames.drop(1) else emptyList()
        HomeRow(
            stringResource(id = R.string.recent),
            remainingRecent,
            onGameClicked,
            onGameLongClick,
        )""",
    )

    # 10. PSP Interactive 3-Variant Handheld Skin (Piano Black, Ceramic White, Classic Gray)
    game_dir = app_src / "com/swordfish/lemuroid/app/mobile/feature/game"
    shutil.copy2(v21_dir / "PrimaretroPspSkinView.kt", game_dir / "PrimaretroPspSkinView.kt")

    psp_zip = v21_dir / "psp_skin_assets.zip"
    assert psp_zip.is_file(), f"Missing {psp_zip}"
    assets_root = cwd / "lemuroid-app/src/main/assets"
    assets_root.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(psp_zip, "r") as zf:
        zf.extractall(assets_root)
    for _v in ("pianoblack", "classicgray", "mysticsilver", "ffpearl", "valkyria", "seventhdragon", "fftype0"):
        assert (assets_root / f"primaretro_skin/psp/{_v}/layout.json").is_file(), _v
        assert (assets_root / f"primaretro_skin/psp/{_v}/landscape/background.jpg").is_file(), _v

    # 10b. SNES Interactive 6-Variant Handheld Skin (V21.20)
    shutil.copy2(v21_dir / "PrimaretroSnesSkinView.kt", game_dir / "PrimaretroSnesSkinView.kt")
    snes_zip = v21_dir / "snes_skin_assets.zip"
    assert snes_zip.is_file(), f"Missing {snes_zip}"
    with zipfile.ZipFile(snes_zip, "r") as zf:
        zf.extractall(assets_root)
    for _sv in ("sfc_classic", "snes_lavender", "smoke_black", "ff6_magitek", "dq_zenithia", "mana_tree"):
        assert (assets_root / f"primaretro_skin/snes/{_sv}/landscape/background.png").is_file(), _sv
        assert (assets_root / f"primaretro_skin/snes/{_sv}/portrait/background.png").is_file(), _sv
        assert (assets_root / f"primaretro_skin/psp/{_v}/portrait/background.jpg").is_file(), _v
        assert (assets_root / f"primaretro_skin/psp/{_v}/landscape/analog.png").is_file(), _v

    # 10c. PS1 DualShock Interactive 5-Variant Handheld Skin (V21.27)
    shutil.copy2(v21_dir / "PrimaretroPs1SkinView.kt", game_dir / "PrimaretroPs1SkinView.kt")
    ps1_zip = v21_dir / "ps1_skin_assets.zip"
    assert ps1_zip.is_file(), f"Missing {ps1_zip}"
    with zipfile.ZipFile(ps1_zip, "r") as zf:
        zf.extractall(assets_root)
    for _pv in ("classic", "obsidian", "smoke", "mako", "astral"):
        assert (assets_root / f"primaretro_skin/ps1/{_pv}/layout.json").is_file(), _pv
        assert (assets_root / f"primaretro_skin/ps1/{_pv}/landscape/background.jpg").is_file(), _pv
        assert (assets_root / f"primaretro_skin/ps1/{_pv}/portrait/background.jpg").is_file(), _pv
        assert (assets_root / f"primaretro_skin/ps1/{_pv}/landscape/analog_l.png").is_file(), _pv
        assert (assets_root / f"primaretro_skin/ps1/{_pv}/landscape/analog_r.png").is_file(), _pv

    # 10c. NDS 5-Variant Interactive Dual-Screen Skin (MelonDS & DeSmuME)
    shutil.copy2(v21_dir / "PrimaretroNdsSkinView.kt", game_dir / "PrimaretroNdsSkinView.kt")
    nds_zip = v21_dir / "nds_skin_assets.zip"
    assert nds_zip.is_file(), f"Missing {nds_zip}"
    with zipfile.ZipFile(nds_zip, "r") as zf:
        zf.extractall(assets_root)
    for _nv in ("obsidian", "cobalt", "smoke", "chrono", "emerald"):
        assert (assets_root / f"primaretro_skin/nds/{_nv}/layout.json").is_file(), _nv
        assert (assets_root / f"primaretro_skin/nds/{_nv}/landscape/background.jpg").is_file(), _nv
        assert (assets_root / f"primaretro_skin/nds/{_nv}/portrait/background.jpg").is_file(), _nv
        assert (assets_root / f"primaretro_skin/nds/{_nv}/landscape/dpad.png").is_file(), _nv

    mobile_game = game_dir / "MobileGameScreen.kt"
    edit(
        mobile_game,
        """            AndroidView(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { fullScreenPosition.value = it.boundsInRoot() },
                factory = {
                    viewModel.createRetroView(localContext, lifecycle)
                },
            )""",
        """            val activeSkinViewport =
                if (touchControlsVisibleState.value) {
                    when (currentControllerConfig?.touchControllerID) {
                        TouchControllerID.PSP -> PrimaretroPspSkinView.viewport(isLandscape)
                        TouchControllerID.GBA -> PrimaretroSkinView.viewport(isLandscape, maxWidth.value / maxHeight.value.coerceAtLeast(1f))
                        TouchControllerID.SNES -> PrimaretroSnesSkinView.viewport(isLandscape)
                        TouchControllerID.PSX, TouchControllerID.PSX_DUALSHOCK -> PrimaretroPs1SkinView.viewport(isLandscape)
                        TouchControllerID.MELONDS, TouchControllerID.DESMUME -> PrimaretroNdsSkinView.viewport(isLandscape)
                        else -> null
                    }
                } else {
                    null
                }
            AndroidView(
                modifier =
                    (if (activeSkinViewport != null) {
                        Modifier
                            .offset(x = maxWidth * activeSkinViewport.left, y = maxHeight * activeSkinViewport.top)
                            .size(width = maxWidth * activeSkinViewport.width(), height = maxHeight * activeSkinViewport.height())
                    } else {
                        Modifier.fillMaxSize()
                    }).onGloballyPositioned { fullScreenPosition.value = it.boundsInRoot() },
                factory = {
                    viewModel.createRetroView(localContext, lifecycle)
                },
            )""",
    )
    edit(
        mobile_game,
        """                    }, update = {
                        it.setTouchHaptics(hapticFeedbackMode.value)
                        it.refreshSkin(skinRevision, skinProfile)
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
                    }
                }
            } else {""",
        """                    }, update = {
                        it.setTouchHaptics(hapticFeedbackMode.value)
                        it.refreshSkin(skinRevision, skinProfile)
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
                    }
                }
            } else if (currentControllerConfig?.touchControllerID == TouchControllerID.PSP && touchControlsVisibleState.value) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val menuOpening = viewModel.isMenuPressed().collectAsState(false)
                    val rect = PrimaretroPspSkinView.viewport(isLandscape)
                    Box(
                        Modifier
                            .offset(x = maxWidth * rect.left, y = maxHeight * rect.top)
                            .size(width = maxWidth * rect.width(), height = maxHeight * rect.height())
                            .onGloballyPositioned { viewportPosition.value = it.boundsInRoot() },
                    )
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            PrimaretroPspSkinView(
                                context,
                                object : PrimaretroPspSkinView.Sink {
                                    override fun button(code: Int, down: Boolean) {
                                        viewModel.retroGameView.retroGameView?.sendKeyEvent(
                                            if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                                            code,
                                        )
                                    }

                                    override fun dpad(x: Float, y: Float) {
                                        viewModel.retroGameView.retroGameView?.sendMotionEvent(
                                            GLRetroView.MOTION_SOURCE_DPAD,
                                            x,
                                            y,
                                        )
                                    }

                                    override fun analog(x: Float, y: Float) {
                                        viewModel.retroGameView.retroGameView?.sendMotionEvent(
                                            GLRetroView.MOTION_SOURCE_ANALOG_LEFT,
                                            x,
                                            y,
                                        )
                                    }

                                    override fun menu(down: Boolean) {
                                        viewModel.handleVirtualInputEvent(
                                            listOf(InputEvent.Button(id = KeyEvent.KEYCODE_BUTTON_MODE, pressed = down)),
                                        )
                                    }

                                    override fun fastForward() {
                                        viewModel.toggleFastForward()
                                    }
                                },
                            )
                        },
                        update = {
                            it.setTouchHaptics(hapticFeedbackMode.value)
                        },
                    )
                    if (menuOpening.value) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Card {
                                Row(
                                    Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(Modifier.size(28.dp))
                                    Text("Opening menu")
                                }
                            }
                        }
                    }
                }
            } else if (currentControllerConfig?.touchControllerID == TouchControllerID.SNES && touchControlsVisibleState.value) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val menuOpening = viewModel.isMenuPressed().collectAsState(false)
                    val rect = PrimaretroSnesSkinView.viewport(isLandscape)
                    Box(
                        Modifier
                            .offset(x = maxWidth * rect.left, y = maxHeight * rect.top)
                            .size(width = maxWidth * rect.width(), height = maxHeight * rect.height())
                            .onGloballyPositioned { viewportPosition.value = it.boundsInRoot() },
                    )
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            PrimaretroSnesSkinView(
                                context,
                                object : PrimaretroSnesSkinView.Sink {
                                    override fun button(code: Int, down: Boolean) {
                                        viewModel.retroGameView.retroGameView?.sendKeyEvent(
                                            if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                                            code,
                                        )
                                    }

                                    override fun dpad(x: Float, y: Float) {
                                        viewModel.retroGameView.retroGameView?.sendMotionEvent(
                                            GLRetroView.MOTION_SOURCE_DPAD,
                                            x,
                                            y,
                                        )
                                    }

                                    override fun menu(down: Boolean) {
                                        viewModel.handleVirtualInputEvent(
                                            listOf(InputEvent.Button(id = KeyEvent.KEYCODE_BUTTON_MODE, pressed = down)),
                                        )
                                    }

                                    override fun fastForward() {
                                        viewModel.toggleFastForward()
                                    }
                                },
                            )
                        },
                        update = {
                            it.setTouchHaptics(hapticFeedbackMode.value)
                        },
                    )
                    if (menuOpening.value) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Card {
                                Row(
                                    Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(Modifier.size(28.dp))
                                    Text("Opening menu")
                                }
                            }
                        }
                    }
                }
            } else if ((currentControllerConfig?.touchControllerID == TouchControllerID.PSX || currentControllerConfig?.touchControllerID == TouchControllerID.PSX_DUALSHOCK) && touchControlsVisibleState.value) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val menuOpening = viewModel.isMenuPressed().collectAsState(false)
                    val rect = PrimaretroPs1SkinView.viewport(isLandscape)
                    Box(
                        Modifier
                            .offset(x = maxWidth * rect.left, y = maxHeight * rect.top)
                            .size(width = maxWidth * rect.width(), height = maxHeight * rect.height())
                            .onGloballyPositioned { viewportPosition.value = it.boundsInRoot() },
                    )
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            PrimaretroPs1SkinView(
                                context,
                                object : PrimaretroPs1SkinView.Sink {
                                    override fun button(code: Int, down: Boolean) {
                                        viewModel.retroGameView.retroGameView?.sendKeyEvent(
                                            if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                                            code,
                                        )
                                    }

                                    override fun dpad(x: Float, y: Float) {
                                        viewModel.retroGameView.retroGameView?.sendMotionEvent(
                                            GLRetroView.MOTION_SOURCE_DPAD,
                                            x,
                                            y,
                                        )
                                    }

                                    override fun analogLeft(x: Float, y: Float) {
                                        viewModel.retroGameView.retroGameView?.sendMotionEvent(
                                            GLRetroView.MOTION_SOURCE_ANALOG_LEFT,
                                            x,
                                            y,
                                        )
                                    }

                                    override fun analogRight(x: Float, y: Float) {
                                        viewModel.retroGameView.retroGameView?.sendMotionEvent(
                                            GLRetroView.MOTION_SOURCE_ANALOG_RIGHT,
                                            x,
                                            y,
                                        )
                                    }

                                    override fun menu(down: Boolean) {
                                        viewModel.handleVirtualInputEvent(
                                            listOf(InputEvent.Button(id = KeyEvent.KEYCODE_BUTTON_MODE, pressed = down)),
                                        )
                                    }

                                    override fun fastForward() {
                                        viewModel.toggleFastForward()
                                    }
                                },
                            )
                        },
                        update = {
                            it.setTouchHaptics(hapticFeedbackMode.value)
                        },
                    )
                    if (menuOpening.value) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Card {
                                Row(
                                    Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(Modifier.size(28.dp))
                                    Text("Opening menu")
                                }
                            }
                        }
                    }
                }
            } else if ((currentControllerConfig?.touchControllerID == TouchControllerID.MELONDS || currentControllerConfig?.touchControllerID == TouchControllerID.DESMUME) && touchControlsVisibleState.value) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val menuOpening = viewModel.isMenuPressed().collectAsState(false)
                    val ndsSwapped = remember { mutableStateOf(false) }
                    LaunchedEffect(isLandscape, ndsSwapped.value) {
                        val gv = viewModel.retroGameView.retroGameViewFlow()
                        val mode =
                            when {
                                isLandscape && !ndsSwapped.value -> "land_normal"
                                isLandscape && ndsSwapped.value -> "land_swap"
                                !isLandscape && ndsSwapped.value -> "port_swap"
                                else -> "port_normal"
                            }
                        val applyMode = {
                            runCatching {
                                gv.updateVariables(
                                    com.omnidroid.libretrodroid.Variable("melonds_screen_gap", "0"),
                                    com.omnidroid.libretrodroid.Variable("desmume_screens_gap", "0"),
                                    com.omnidroid.libretrodroid.Variable("primaretro_nds_mode", mode),
                                )
                            }
                        }
                        applyMode()
                        kotlinx.coroutines.delay(300L)
                        applyMode()
                    }
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        onDispose {
                            runCatching {
                                viewModel.retroGameView.retroGameView?.updateVariables(
                                    com.omnidroid.libretrodroid.Variable("primaretro_nds_mode", "off"),
                                )
                            }
                        }
                    }
                    val rect = PrimaretroNdsSkinView.viewport(isLandscape)
                    Box(
                        Modifier
                            .offset(x = maxWidth * rect.left, y = maxHeight * rect.top)
                            .size(width = maxWidth * rect.width(), height = maxHeight * rect.height())
                            .onGloballyPositioned { viewportPosition.value = it.boundsInRoot() },
                    )
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            PrimaretroNdsSkinView(
                                context,
                                object : PrimaretroNdsSkinView.Sink {
                                    override fun button(code: Int, down: Boolean) {
                                        viewModel.retroGameView.retroGameView?.sendKeyEvent(
                                            if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
                                            code,
                                        )
                                    }

                                    override fun dpad(x: Float, y: Float) {
                                        viewModel.retroGameView.retroGameView?.sendMotionEvent(
                                            GLRetroView.MOTION_SOURCE_DPAD,
                                            x,
                                            y,
                                        )
                                    }

                                    override fun menu(down: Boolean) {
                                        viewModel.handleVirtualInputEvent(
                                            listOf(InputEvent.Button(id = KeyEvent.KEYCODE_BUTTON_MODE, pressed = down)),
                                        )
                                    }

                                    override fun fastForward() {
                                        viewModel.toggleFastForward()
                                    }

                                    override fun swapScreens() {
                                        ndsSwapped.value = !ndsSwapped.value
                                    }

                                    override fun pointer(x: Float, y: Float) {
                                        viewModel.retroGameView.retroGameView?.sendMotionEvent(
                                            GLRetroView.MOTION_SOURCE_POINTER,
                                            x,
                                            y,
                                        )
                                    }
                                },
                            )
                        },
                        update = {
                            it.setTouchHaptics(hapticFeedbackMode.value)
                        },
                    )
                    if (menuOpening.value) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Card {
                                Row(
                                    Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(Modifier.size(28.dp))
                                    Text("Opening menu")
                                }
                            }
                        }
                    }
                }
            } else {""",
    )

    # 11. GBA V4 Landscape 3:2 Tight LCD Bezel + Enlarged D-Pad / A / B / Corner L & R (All 6 Skins)
    gba_v4_zip = v21_dir / "gba_landscape_v4.zip"
    assert gba_v4_zip.is_file(), f"Missing {gba_v4_zip}"
    with zipfile.ZipFile(gba_v4_zip, "r") as zf:
        zf.extractall(assets_root)
    gba_collector_zip = v21_dir / "gba_collector_skins.zip"
    assert gba_collector_zip.is_file(), f"Missing {gba_collector_zip}"
    with zipfile.ZipFile(gba_collector_zip, "r") as zf:
        zf.extractall(assets_root)
    gba_layout = json.loads((assets_root / "primaretro_skin/v16/layout.json").read_text())
    gba_codes = {
        "a": "KeyEvent.KEYCODE_BUTTON_A",
        "b": "KeyEvent.KEYCODE_BUTTON_B",
        "l": "KeyEvent.KEYCODE_BUTTON_L1",
        "r": "KeyEvent.KEYCODE_BUTTON_R1",
        "select": "KeyEvent.KEYCODE_BUTTON_SELECT",
        "start": "KeyEvent.KEYCODE_BUTTON_START",
    }

    def _gba_controls(ori: str) -> str:
        items = []
        for n, coords in gba_layout[ori]["controls"].items():
            fs = ", ".join(f"{float(c):.9f}f" for c in coords)
            items.append(f'                Control("{n}", {fs}, {gba_codes.get(n, "0")})')
        return "listOf(\n" + ",\n".join(items) + "\n            )"

    gba_skin_kt = game_dir / "PrimaretroSkinView.kt"
    gba_src = gba_skin_kt.read_text()
    c_start = gba_src.index("        private fun controls(landscape: Boolean): List<Control> =")
    c_end = gba_src.index("    private val prefs=", c_start)
    gba_src = (
        gba_src[:c_start]
        + "        private fun controls(landscape: Boolean): List<Control> =\n"
        + f"            if (landscape) {_gba_controls('landscape')} else {_gba_controls('portrait')}\n"
        + "    }\n"
        + gba_src[c_end:]
    )
    gba_skin_kt.write_text(gba_src)

    # 12. 3DS Azahar Performance Preset (keeps 100% Lemuroid base + OpenGL ES 3.2 stability)
    game_system_kt = cwd / "retrograde-app-shared/src/main/java/com/swordfish/lemuroid/lib/library/GameSystem.kt"
    edit(
        game_system_kt,
        """                            defaultSettings =
                                listOf(
                                    CoreVariable("citra_use_acc_mul", "disabled"),
                                    CoreVariable("citra_touch_touchscreen", "enabled"),
                                    CoreVariable("citra_mouse_touchscreen", "disabled"),
                                    CoreVariable("citra_render_touchscreen", "disabled"),
                                    CoreVariable("citra_use_hw_shader_cache", "disabled"),
                                ),""",
        """                            defaultSettings =
                                listOf(
                                    CoreVariable("citra_use_cpu_jit", "enabled"),
                                    CoreVariable("citra_use_hw_shader", "enabled"),
                                    CoreVariable("citra_use_shader_jit", "enabled"),
                                    CoreVariable("citra_use_disk_shader_cache", "enabled"),
                                    CoreVariable("citra_shaders_accurate_mul", "disabled"),
                                    CoreVariable("citra_is_new_3ds", "disabled"),
                                    CoreVariable("citra_enable_touch_touchscreen", "enabled"),
                                    CoreVariable("citra_enable_mouse_touchscreen", "disabled"),
                                ),""",
    )

    # 13. V21.12: Add (1x)/(2x)/(3x) multiplier labels to PSP internal resolution setting
    core_opt_kt = app_src / "com/swordfish/lemuroid/app/shared/coreoptions/LemuroidCoreOption.kt"
    edit(
        core_opt_kt,
        """    fun getEntries(context: Context): List<String> {
        if (exposedSetting.values.isEmpty()) {
            return coreOption.optionValues.map { it.capitalize() }
        }""",
        """    fun getEntries(context: Context): List<String> {
        if (exposedSetting.values.isEmpty()) {
            if (exposedSetting.key == "ppsspp_internal_resolution") {
                return coreOption.optionValues.map { value ->
                    val w = value.substringBefore("x").toDoubleOrNull()
                    if (w != null && w >= 480.0) {
                        val mult = w / 480.0
                        val tag = if (mult % 1.0 == 0.0) "${mult.toInt()}x" else String.format(java.util.Locale.US, "%.1fx", mult)
                        "$value ($tag)"
                    } else {
                        value
                    }
                }
            }
            return coreOption.optionValues.map { it.capitalize() }
        }""",
    )

    # 14. V21.12: Remove non-editable "Custom skins per console" link from main SettingsScreen
    settings_kt = app_src / "com/swordfish/lemuroid/app/mobile/feature/settings/general/SettingsScreen.kt"
    edit(
        settings_kt,
        """        LemuroidSettingsMenuLink(
            title = { Text("Custom skins per console") },
            subtitle = { Text("Import background and normal / pressed button images") },
            onClick = {
                AlertDialog.Builder(context)
                    .setTitle("Custom skins")
                    .setMessage("Open a game, hold the Menu button, then select Skin & touch controls. Choose Customize skin & buttons for non-GBA consoles. Portrait and landscape are saved separately.")
                    .setPositiveButton("OK", null).show()
            },
        )""",
        "",
    )

    # 15. V21.13: Real-time FPS counter badge (bottom-right, 15% black blocking, all emulators)
    edit(
        mobile_game,
        "import androidx.compose.ui.unit.dp",
        "import androidx.compose.foundation.background\n"
        "import androidx.compose.foundation.shape.RoundedCornerShape\n"
        "import androidx.compose.ui.graphics.Color\n"
        "import androidx.compose.ui.text.font.FontFamily\n"
        "import androidx.compose.ui.unit.dp\n"
        "import androidx.compose.ui.unit.sp",
    )
    edit(
        mobile_game,
        """        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }""",
        """        if (!isLoading) {
            val fpsValue = remember { mutableStateOf(0) }
            LaunchedEffect(viewModel) {
                val gameView = viewModel.retroGameView.retroGameViewFlow()
                var frames = 0
                var windowStartNs = android.os.SystemClock.elapsedRealtimeNanos()
                gameView.getGLRetroEvents().collect { event ->
                    if (event is com.omnidroid.libretrodroid.GLRetroView.GLRetroEvents.FrameRendered) {
                        frames++
                        val nowNs = android.os.SystemClock.elapsedRealtimeNanos()
                        val elapsedNs = nowNs - windowStartNs
                        if (elapsedNs >= 500_000_000L) {
                            val measured = kotlin.math.round(frames * 1_000_000_000.0 / elapsedNs).toInt()
                            fpsValue.value = measured.coerceAtLeast(0)
                            frames = 0
                            windowStartNs = nowNs
                        }
                    }
                }
            }
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 8.dp)
                        .background(
                            color = Color.Black.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${fpsValue.value} fps",
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }""",
    )

    # 16. V21.16: GBA Ultimate Optimized HD Graphics (mathematically maxed CUT3 + HD Mode lock + mGBA Color Auto + mix_smart)
    shader_chooser_kt = app_src / "com/swordfish/lemuroid/app/shared/game/ShaderChooser.kt"
    gba_ultimate_cut3 = """ShaderConfig.CUT3(
                useDynamicBlend = true,
                blendMinContrastEdge = 0.05f,
                blendMaxContrastEdge = 0.45f,
                blendMinSharpness = 0.0f,
                blendMaxSharpness = 0.85f,
                edgeUseFastLuma = false,
                softEdgesSharpening = true,
                softEdgesSharpeningAmount = 1.0f,
                hardEdgesSearchMaxError = 0.25f,
                hardEdgesSearchMaxDistance = 8,
            )"""
    edit(
        shader_chooser_kt,
        "SystemID.GBA -> ShaderConfig.LCD",
        f"SystemID.GBA -> {gba_ultimate_cut3}",
    )
    edit(
        shader_chooser_kt,
        """    private fun getHDShaderForSystem(
        system: GameSystem,
        hdModeQuality: HDModeQuality,
    ): ShaderConfig {
        return when (hdModeQuality) {""",
        f"""    private fun getHDShaderForSystem(
        system: GameSystem,
        hdModeQuality: HDModeQuality,
    ): ShaderConfig {{
        if (system.id == SystemID.GBA) {{
            return {gba_ultimate_cut3}
        }}
        return when (hdModeQuality) {{""",
    )
    edit(
        game_system_kt,
        """                        SystemCoreConfig(
                            CoreID.MGBA,
                            exposedSettings =""",
        """                        SystemCoreConfig(
                            CoreID.MGBA,
                            defaultSettings =
                                listOf(
                                    CoreVariable("mgba_color_correction", "Auto"),
                                    CoreVariable("mgba_interframe_blending", "mix_smart"),
                                ),
                            exposedSettings =""",
    )
    edit(
        game_system_kt,
        """                                            ExposedSetting.Value(
                                                "mix",
                                                R.string.value_mgba_interframe_blending_mix,
                                            ),""",
        """                                            ExposedSetting.Value(
                                                "mix_smart",
                                                R.string.value_mgba_interframe_blending_mix,
                                            ),""",
    )


    # V21.33: Native omni-libretrodroid C++ repacker for NDS 2:3 Top/Bottom frames -> exact Landscape Hybrid Top-Right
    # with instant 0ms SWAP (controlled by Variable "primaretro_nds_mode": off/land_normal/land_swap/port_normal/port_swap).
    omni_cpp = Path("omni-libretrodroid") / "src" / "main" / "cpp"
    lr_cpp = omni_cpp / "libretrodroid.cpp"
    video_cpp = omni_cpp / "video.cpp"
    if lr_cpp.exists() and video_cpp.exists():
        edit(
            lr_cpp,
            """namespace libretrodroid {

""",
            """namespace libretrodroid {

// 0=off, 1=land_normal, 2=land_swap, 3=port_normal, 4=port_swap
std::atomic<int> gPrimaNdsMode{0};

""",
        )
        edit(
            lr_cpp,
            """    if (variable.key == "omnidroid_gambatte_smooth_sound") {
        smoothGameBoySound = variable.value != "off";
        if (audio) audio->setGameBoySmoothing(smoothGameBoySound);
        return;
    }""",
            """    if (variable.key == "omnidroid_gambatte_smooth_sound") {
        smoothGameBoySound = variable.value != "off";
        if (audio) audio->setGameBoySmoothing(smoothGameBoySound);
        return;
    }
    if (variable.key == "primaretro_nds_mode") {
        int m = 0;
        if (variable.value == "land_normal") m = 1;
        else if (variable.value == "land_swap") m = 2;
        else if (variable.value == "port_normal") m = 3;
        else if (variable.value == "port_swap") m = 4;
        gPrimaNdsMode.store(m, std::memory_order_relaxed);
        return;
    }""",
        )
        edit(
            video_cpp,
            """#include <sstream>

#include "log.h"
""",
            """#include <atomic>
#include <cstring>
#include <sstream>
#include <vector>

#include "log.h"
""",
        )
        edit(
            video_cpp,
            """namespace libretrodroid {

""",
            """namespace libretrodroid {

extern std::atomic<int> gPrimaNdsMode;

""",
        )
        edit(
            video_cpp,
            """void Video::onNewFrame(const void *data, unsigned width, unsigned height, size_t pitch) {
    if (data != nullptr) {
        renderer->onNewFrame(data, width, height, pitch);
        isDirty = true;
    }
}""",
            """void Video::onNewFrame(const void *data, unsigned width, unsigned height, size_t pitch) {
    if (data != nullptr) {
        const int ndsMode = gPrimaNdsMode.load(std::memory_order_relaxed);
        // Intercept ANY 2:3 Top/Bottom dual-screen NDS frame (256x384, 512x768, etc.)
        if (ndsMode > 0 && width > 0 && height > 0 && (width * 3 == height * 2)) {
            const unsigned halfH = height / 2;
            const size_t bpp = pitch / width;
            const uint8_t *src = static_cast<const uint8_t *>(data);
            static thread_local std::vector<uint8_t> ndsBuf;

            if (ndsMode == 1 || ndsMode == 2) {
                // Repack into exact Hybrid 2.01:1 (772:384) scaled to match native DS height!
                // Left 2*W x 2*halfH (exact 4:3) = Main screen; Right-Top W x halfH (exact 4:3) = Secondary screen.
                const unsigned gap = std::max(1u, width / 64u);
                const unsigned outW = width * 3u + gap;
                const unsigned outH = halfH * 2u;
                const size_t outPitch = static_cast<size_t>(outW) * bpp;
                const size_t totalBytes = outPitch * outH;
                if (ndsBuf.size() < totalBytes) ndsBuf.resize(totalBytes);
                std::memset(ndsBuf.data(), 0, totalBytes);

                const bool swapped = (ndsMode == 2);
                const unsigned mainOffY = swapped ? halfH : 0u;
                const unsigned subOffY  = swapped ? 0u : halfH;

                // 1. Scale Main screen 2x cleanly into left [0..2*W, 0..2*halfH]
                if (bpp == 4) {
                    for (unsigned y = 0; y < halfH; ++y) {
                        const uint32_t *sRow = reinterpret_cast<const uint32_t *>(src + static_cast<size_t>(y + mainOffY) * pitch);
                        uint32_t *dRow0 = reinterpret_cast<uint32_t *>(ndsBuf.data() + static_cast<size_t>(y * 2u) * outPitch);
                        uint32_t *dRow1 = reinterpret_cast<uint32_t *>(ndsBuf.data() + static_cast<size_t>(y * 2u + 1u) * outPitch);
                        for (unsigned x = 0; x < width; ++x) {
                            const uint32_t px = sRow[x];
                            dRow0[x * 2u] = px;
                            dRow0[x * 2u + 1u] = px;
                            dRow1[x * 2u] = px;
                            dRow1[x * 2u + 1u] = px;
                        }
                    }
                } else {
                    for (unsigned y = 0; y < halfH; ++y) {
                        const uint16_t *sRow = reinterpret_cast<const uint16_t *>(src + static_cast<size_t>(y + mainOffY) * pitch);
                        uint16_t *dRow0 = reinterpret_cast<uint16_t *>(ndsBuf.data() + static_cast<size_t>(y * 2u) * outPitch);
                        uint16_t *dRow1 = reinterpret_cast<uint16_t *>(ndsBuf.data() + static_cast<size_t>(y * 2u + 1u) * outPitch);
                        for (unsigned x = 0; x < width; ++x) {
                            const uint16_t px = sRow[x];
                            dRow0[x * 2u] = px;
                            dRow0[x * 2u + 1u] = px;
                            dRow1[x * 2u] = px;
                            dRow1[x * 2u + 1u] = px;
                        }
                    }
                }

                // 2. Copy Secondary screen 1:1 into TOP-RIGHT [2*W+gap..outW, 0..halfH]
                const size_t subXBytes = static_cast<size_t>(width * 2u + gap) * bpp;
                const size_t rowBytes = static_cast<size_t>(width) * bpp;
                for (unsigned y = 0; y < halfH; ++y) {
                    std::memcpy(
                        ndsBuf.data() + static_cast<size_t>(y) * outPitch + subXBytes,
                        src + static_cast<size_t>(y + subOffY) * pitch,
                        rowBytes
                    );
                }

                renderer->onNewFrame(ndsBuf.data(), outW, outH, outPitch);
                isDirty = true;
                return;
            } else if (ndsMode == 4) {
                // Portrait SWAP: flip Top and Bottom halves vertically inside exact 2:3 buffer!
                const size_t totalBytes = pitch * height;
                if (ndsBuf.size() < totalBytes) ndsBuf.resize(totalBytes);
                const size_t halfBytes = pitch * halfH;
                std::memcpy(ndsBuf.data(), src + halfBytes, halfBytes);
                std::memcpy(ndsBuf.data() + halfBytes, src, halfBytes);
                renderer->onNewFrame(ndsBuf.data(), width, height, pitch);
                isDirty = true;
                return;
            }
        }
        renderer->onNewFrame(data, width, height, pitch);
        isDirty = true;
    }
}""",
        )
        print("Patched omni-libretrodroid C++ with V21.33 native 2:3->Hybrid repacker + instant SWAP!")

    print(f"PrimaRetro V21 Vulkan PSP patch applied cleanly ({migrated} files migrated to omni-libretrodroid)")


if __name__ == "__main__":
    main()
