#include "adreno_turnip_loader.h"
#include "../log.h"

#include <dlfcn.h>
#include <unistd.h>
#include <android/api-level.h>
#include <string>

#if defined(__aarch64__)
#include "adrenotools/driver.h"
#endif

PFN_vkGetInstanceProcAddr primaretro_vkGetInstanceProcAddr = nullptr;
PFN_vkCreateAndroidSurfaceKHR primaretro_vkCreateAndroidSurfaceKHR = nullptr;

namespace {
void* g_vulkanLibHandle = nullptr;
bool g_loaderInitialized = false;
bool g_usingTurnip = false;

std::string resolveNativeLibDir() {
    Dl_info info {};
    if (dladdr(reinterpret_cast<const void*>(&primaretroInitVulkanLoader), &info) == 0 || info.dli_fname == nullptr) {
        return {};
    }
    std::string fullPath(info.dli_fname);
    auto slash = fullPath.find_last_of('/');
    if (slash == std::string::npos) {
        return {};
    }
    return fullPath.substr(0, slash);
}
} // namespace

extern "C" bool primaretroInitVulkanLoader(void) {
    if (g_loaderInitialized && primaretro_vkGetInstanceProcAddr != nullptr) {
        return true;
    }

#if defined(__aarch64__)
    const int apiLevel = android_get_device_api_level();
    const bool hasAdrenoKgsl = (access("/dev/kgsl-3d0", F_OK) == 0);
    if (apiLevel >= 29 && hasAdrenoKgsl) {
        std::string nativeLibDir = resolveNativeLibDir();
        if (!nativeLibDir.empty()) {
            std::string turnipPath = nativeLibDir + "/libvulkan_freedreno.so";
            std::string hookPath = nativeLibDir + "/libmain_hook.so";
            if (access(turnipPath.c_str(), R_OK) == 0 && access(hookPath.c_str(), R_OK) == 0) {
                std::string nativeLibDirSlash = nativeLibDir + "/";
                LOGI("PrimaRetro: Adreno KGSL detected (API %d). Loading Mesa Turnip axfl3-007 from %s",
                     apiLevel, nativeLibDirSlash.c_str());
                void* handle = adrenotools_open_libvulkan(
                    RTLD_NOW,
                    ADRENOTOOLS_DRIVER_CUSTOM,
                    nullptr,
                    nativeLibDirSlash.c_str(),
                    nativeLibDirSlash.c_str(),
                    "libvulkan_freedreno.so",
                    nullptr,
                    nullptr
                );
                if (handle != nullptr) {
                    auto pfn = reinterpret_cast<PFN_vkGetInstanceProcAddr>(
                        dlsym(handle, "vkGetInstanceProcAddr")
                    );
                    if (pfn != nullptr) {
                        g_vulkanLibHandle = handle;
                        primaretro_vkGetInstanceProcAddr = pfn;
                        g_usingTurnip = true;
                        adrenotools_set_turbo(true);
                        LOGI("PrimaRetro: Mesa Turnip axfl3-007 (Adreno) ACTIVE + KGSL Turbo enabled!");
                    } else {
                        LOGW("PrimaRetro: Turnip handle missing vkGetInstanceProcAddr, falling back to system Vulkan.");
                        dlclose(handle);
                    }
                } else {
                    LOGW("PrimaRetro: adrenotools_open_libvulkan returned null, falling back to system Vulkan.");
                }
            } else {
                LOGI("PrimaRetro: Turnip or hook library not found in %s, using system Vulkan.", nativeLibDir.c_str());
            }
        }
    }
#endif

    if (primaretro_vkGetInstanceProcAddr == nullptr) {
        g_vulkanLibHandle = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
        if (g_vulkanLibHandle == nullptr) {
            LOGE("PrimaRetro: Failed to dlopen system libvulkan.so: %s", dlerror());
            return false;
        }
        primaretro_vkGetInstanceProcAddr = reinterpret_cast<PFN_vkGetInstanceProcAddr>(
            dlsym(g_vulkanLibHandle, "vkGetInstanceProcAddr")
        );
        if (primaretro_vkGetInstanceProcAddr == nullptr) {
            LOGE("PrimaRetro: Failed to resolve vkGetInstanceProcAddr from system libvulkan.so");
            return false;
        }
        LOGI("PrimaRetro: System libvulkan.so loaded (non-Adreno or fallback mode).");
    }

    vulkan_symbol_wrapper_init(primaretro_vkGetInstanceProcAddr);
    if (!vulkan_symbol_wrapper_load_global_symbols()) {
        LOGE("PrimaRetro: vulkan_symbol_wrapper_load_global_symbols failed!");
        return false;
    }

    g_loaderInitialized = true;
    return true;
}

extern "C" void primaretroLoadVulkanInstanceSymbols(VkInstance instance) {
    if (instance == VK_NULL_HANDLE || primaretro_vkGetInstanceProcAddr == nullptr) {
        return;
    }
    vulkan_symbol_wrapper_load_core_instance_symbols(instance);
    vulkan_symbol_wrapper_load_core_symbols(instance);
    VULKAN_SYMBOL_WRAPPER_LOAD_INSTANCE_EXTENSION_SYMBOL(instance, vkDestroySurfaceKHR);
    VULKAN_SYMBOL_WRAPPER_LOAD_INSTANCE_EXTENSION_SYMBOL(instance, vkGetPhysicalDeviceSurfaceSupportKHR);
    VULKAN_SYMBOL_WRAPPER_LOAD_INSTANCE_EXTENSION_SYMBOL(instance, vkGetPhysicalDeviceSurfaceCapabilitiesKHR);
    VULKAN_SYMBOL_WRAPPER_LOAD_INSTANCE_EXTENSION_SYMBOL(instance, vkGetPhysicalDeviceSurfaceFormatsKHR);
    VULKAN_SYMBOL_WRAPPER_LOAD_INSTANCE_EXTENSION_SYMBOL(instance, vkGetPhysicalDeviceSurfacePresentModesKHR);
    primaretro_vkCreateAndroidSurfaceKHR = reinterpret_cast<PFN_vkCreateAndroidSurfaceKHR>(
        primaretro_vkGetInstanceProcAddr(instance, "vkCreateAndroidSurfaceKHR")
    );
    LOGI("PrimaRetro: Loaded Vulkan instance symbols (Turnip=%s, AndroidSurface=%p)",
         g_usingTurnip ? "YES" : "NO", reinterpret_cast<void*>(primaretro_vkCreateAndroidSurfaceKHR));
}

extern "C" void primaretroLoadVulkanDeviceSymbols(VkDevice device) {
    if (device == VK_NULL_HANDLE) {
        return;
    }
    vulkan_symbol_wrapper_load_core_device_symbols(device);
    VULKAN_SYMBOL_WRAPPER_LOAD_DEVICE_EXTENSION_SYMBOL(device, vkCreateSwapchainKHR);
    VULKAN_SYMBOL_WRAPPER_LOAD_DEVICE_EXTENSION_SYMBOL(device, vkDestroySwapchainKHR);
    VULKAN_SYMBOL_WRAPPER_LOAD_DEVICE_EXTENSION_SYMBOL(device, vkGetSwapchainImagesKHR);
    VULKAN_SYMBOL_WRAPPER_LOAD_DEVICE_EXTENSION_SYMBOL(device, vkAcquireNextImageKHR);
    VULKAN_SYMBOL_WRAPPER_LOAD_DEVICE_EXTENSION_SYMBOL(device, vkQueuePresentKHR);
    LOGI("PrimaRetro: Loaded Vulkan device & swapchain symbols (Turnip=%s)",
         g_usingTurnip ? "YES" : "NO");
}
