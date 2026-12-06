package com.swordfish.touchinput.radial

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import java.io.File
import java.util.Locale

/** A private directory per hardware system, controller type and orientation.
 * No shared layouts or external executable skin code.
 */
class ConsoleSkinProfile(context: Context, val system: String, val controller: String, val landscape: Boolean) {
    val folder = File(context.filesDir, "console_skins/$system/$controller/${if (landscape) "landscape" else "portrait"}")
    val slots = mutableStateListOf<String>()
    val revision = mutableIntStateOf(0)
    fun asset(slot: String): File {
        require(slot.matches(Regex("[a-z0-9_]{1,80}")))
        return File(folder, "$slot.png")
    }
    fun changed() { revision.intValue++ }
}

val LocalConsoleSkin = compositionLocalOf<ConsoleSkinProfile?> { null }

fun consoleButtonKey(context: Context, label: String?, icon: Int?): String? {
    val raw = icon?.let { runCatching { context.resources.getResourceEntryName(it) }.getOrNull() } ?: label
    return raw?.lowercase(Locale.ROOT)?.replace(Regex("[^a-z0-9_]+"), "_")?.trim('_')?.takeIf { it.isNotEmpty() }?.let { "button_$it" }
}

@Composable
fun ConsoleSkinImage(slot: String, modifier: Modifier = Modifier.fillMaxSize(), pressed: Boolean? = null): Boolean {
    val profile = LocalConsoleSkin.current ?: return false
    SideEffect { if (slot !in profile.slots) profile.slots.add(slot) }
    val revision = profile.revision.intValue
    val image = remember(profile, slot, pressed, revision) {
        runCatching {
            val normal = profile.asset(if (pressed == null) slot else "${slot}_normal")
            val down = if (pressed == null) normal else profile.asset("${slot}_pressed")
            // A custom control is activated only once both visual states exist.
            if (!normal.isFile || !down.isFile) null
            else BitmapFactory.decodeFile(if (pressed == true) down.path else normal.path)?.asImageBitmap()
        }.getOrNull()
    } ?: return false
    Image(image, contentDescription = null, modifier = modifier, contentScale = if (pressed == null) ContentScale.Crop else ContentScale.FillBounds)
    return true
}
