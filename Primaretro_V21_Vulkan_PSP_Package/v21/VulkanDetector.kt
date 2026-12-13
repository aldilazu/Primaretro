package com.swordfish.lemuroid.app.shared.game.view

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object VulkanDetector {
    private const val VULKAN_1_1 = (1 shl 22) or (1 shl 12)

    fun isVulkan11Supported(context: Context): Boolean =
        (getVulkanApiVersion(context) ?: 0) >= VULKAN_1_1

    fun isVulkanSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return false
        }
        val packageManager = context.packageManager
        return packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL) ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
    }

    private fun getVulkanApiVersion(context: Context): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return null
        }
        return context.packageManager.systemAvailableFeatures
            .firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
            ?.version
    }
}
