#ifndef PRIMARETRO_ADRENO_TURNIP_LOADER_H
#define PRIMARETRO_ADRENO_TURNIP_LOADER_H

#ifndef VK_NO_PROTOTYPES
#define VK_NO_PROTOTYPES
#endif

#include <vulkan/vulkan.h>
#include <vulkan/vulkan_android.h>
#include "../libretro/libretro-common/include/vulkan/vulkan_symbol_wrapper.h"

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
