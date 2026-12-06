package com.swordfish.lemuroid.app.mobile.feature.game

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.swordfish.touchinput.radial.ConsoleSkinProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ConsoleSkinEditor(profile: ConsoleSkinProfile, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember(profile) { mutableStateOf<String?>(null) }
    var message by remember(profile) { mutableStateOf("") }
    var busy by remember(profile) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val slot = pending
        pending = null
        if (uri != null && slot != null) {
            busy = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                        require(bounds.outWidth in 1..16000 && bounds.outHeight in 1..16000) { "Invalid image dimensions" }
                        val limit = if (slot.startsWith("panel_")) 2408 else 768
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > limit) sample *= 2
                        val bitmap = context.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                        } ?: error("Cannot decode image")
                        val dest = profile.asset(slot)
                        dest.parentFile?.mkdirs()
                        val temp = File(dest.parentFile, dest.name + ".tmp")
                        try {
                            temp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                            check(temp.renameTo(dest)) { "Cannot save image" }
                        } finally { temp.delete(); bitmap.recycle() }
                    }
                }
                busy = false
                message = result.fold({ profile.changed(); "Saved" }, { it.message ?: "Import failed" })
            }
        }
    }
    fun choose(slot: String) { pending = slot; picker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }
    val revision = profile.revision.intValue
    Dialog(onDismissRequest = { if (!busy) close() }) {
        Card {
            Column(Modifier.padding(16.dp).heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                Text("${profile.system.uppercase()} skin", style = MaterialTheme.typography.titleLarge)
                Text("${profile.controller} · ${if (profile.landscape) "Landscape" else "Portrait"}")
                Text("Import shell images without buttons. Each custom button needs normal and pressed images.")
                val panels = if (profile.landscape) listOf("panel_left", "panel_right") else listOf("panel_bottom")
                for (slot in panels + profile.slots.filterNot { it.startsWith("panel_") }.sorted()) {
                    val panel = slot.startsWith("panel_")
                    val normal = if (panel) slot else "${slot}_normal"
                    val pressed = "${slot}_pressed"
                    val ready = remember(profile, slot, revision) { profile.asset(normal).isFile && (panel || profile.asset(pressed).isFile) }
                    HorizontalDivider()
                    Text(slot.removePrefix("button_").replace('_', ' ').uppercase(), style = MaterialTheme.typography.labelLarge)
                    Text(if (ready) "Custom" else "Default (built-in press feedback)", style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { choose(normal) }, enabled = !busy) { Text(if (panel) "Image" else "Normal") }
                        if (!panel) TextButton(onClick = { choose(pressed) }, enabled = !busy) { Text("Pressed") }
                        TextButton(onClick = {
                            profile.asset(normal).delete()
                            if (!panel) profile.asset(pressed).delete()
                            profile.changed()
                        }, enabled = !busy) { Text("Reset") }
                    }
                }
                if (message.isNotEmpty()) Text(message)
                TextButton(onClick = close, enabled = !busy) { Text("Done") }
            }
        }
    }
}
