#ifndef PRIMARETRO_ADRENO_TURNIP_LOADER_H
#define PRIMARETRO_ADRENO_TURNIP_LOADER_H

// vulkan_symbol_wrapper.h defines VK_NO_PROTOTYPES unconditionally; undef first to avoid -Wmacro-redefined
#ifdef VK_NO_PROTOTYPES
#undef VK_NO_PROTOTYPES
#endif
#include "../libretro/libretro-common/include/vulkan/vulkan_symbol_wrapper.h"
#include <vulkan/vulkan_android.h>

#ifdef __cplusplus
extern "C" {
#endif

extern PFN_vkGetInstanceProcAddr primaretro_vkGetInstanceProcAddr;
extern PFN_vkCreateAndroidSurfaceKHR primaretro_vkCreateAndroidSurfaceKHR;

bool primaretroInitVulkanLoader(void);
void primaretroLoadVulkanInstanceSymbols(VkInstance instance);
void primaretroLoadVulkanDeviceSymbols(VkDevice device);

#ifdef __cplusplus
}
#endif

#ifndef vkGetInstanceProcAddr
#define vkGetInstanceProcAddr primaretro_vkGetInstanceProcAddr
#endif

#ifndef vkCreateAndroidSurfaceKHR
#define vkCreateAndroidSurfaceKHR primaretro_vkCreateAndroidSurfaceKHR
#endif

#endif // PRIMARETRO_ADRENO_TURNIP_LOADER_H
