#!/usr/bin/env python3
"""
PrimaRetro V22 Ultimate - Omnidroid Vulkan Engine Rebrand & ARM64 Optimization Patcher.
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

    # 2. Restrict ABI splits to arm64-v8a only (fast CI build + compact APK for Samsung A23 5G)
    edit(
        app_gradle,
        '            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")\n\n            isUniversalApk = true',
        '            include("arm64-v8a")\n\n            isUniversalApk = false',
    )

    # 3. Restrict omni-libretrodroid CMake build to arm64-v8a only
    omni_lib_gradle = cwd / "omni-libretrodroid/build.gradle.kts"
    if omni_lib_gradle.exists():
        edit(
            omni_lib_gradle,
            "        minSdk = 24",
            '        minSdk = 24\n        ndk { abiFilters.add("arm64-v8a") }',
        )

    print("PrimaRetro V22 Ultimate (Omnidroid Vulkan Engine) patch applied cleanly!")


if __name__ == "__main__":
    main()
