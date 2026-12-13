# Primaretro V21 - Native Vulkan PSP (ARM64)

## Perubahan Utama
- **Native Vulkan Engine (`omni-libretrodroid`)**: Mengganti `LibretroDroid` bawaan (OpenGL ES 3 only) dengan `Ahmed-Abousaif/omni-libretrodroid` yang mendukung `RETRO_HW_CONTEXT_VULKAN`, Vulkan pipeline cache persisten (`cacheDir`), dan *async non-blocking Vulkan presentation* untuk GPU Adreno (termasuk Adreno 619 di Samsung Galaxy A23 5G).
- **Renderer Ganda (`PrimaGameView`)**:
  - **PSP (`SystemID.PSP`)**: otomatis memakai `PrimaVulkanRetroView` (native Vulkan) di perangkat Vulkan 1.1+, dengan fallback aman ke OpenGL ES jika perangkat tidak mendukung Vulkan 1.1.
  - **Konsol lain (GBA, NDS, PSX, SNES, NES, dll.)**: tetap memakai `PrimaGLRetroView` (OpenGL ES) seperti V20 tanpa perubahan perilaku.
- **Core PPSSPP Nightly Terbaru**: Diunduh otomatis dari Libretro Buildbot ARM64 (`ppsspp_libretro_android.so` dengan dukungan Vulkan + `adrenotools`) dan dibundel langsung di `jniLibs/arm64-v8a`.
- **Preset Default PSP HD + Performa**: `ppsspp_backend=auto` (otomatis Vulkan), `960x544` (2x PSP), `Anisotropic 4x`, `JIT`, `Fast Memory`, `IO Timing Fast`, `Inflight Frames = Up to 1`, `Depth Raster = off`, `Skip GPU Readbacks = enabled`, `Lower Resolution for Effects = Balanced`, `Auto Frameskip = enabled`.
- **Seluruh fitur V13–V20 tetap utuh**: Skin GBA & konsol, fullscreen, haptic, tema Graphite, dan database cheat offline.

## Cara Build di GitHub Actions
1. Upload isi paket ini ke root repositori `aldilazu/Primaretro` (pertahankan struktur `.github/workflows/build-v21-vulkan-psp.yml` dan folder `v21/`).
2. Buka tab **Actions** > pilih **Primaretro V21 Vulkan PSP ARM64** > klik **Run workflow** (atau otomatis jalan saat push ke `main`).
3. Setelah selesai, unduh APK `Primaretro_V21_Vulkan_PSP_ARM64.apk` dari bagian **Artifacts** > `Primaretro-V21-Vulkan-PSP-ARM64`.
