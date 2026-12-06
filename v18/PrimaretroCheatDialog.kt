package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class CheatGame(val name: String, val key: String)
private data class CheatCode(val name: String, val code: String)

private fun readArray(context: Context, path: String): JSONArray =
    runCatching { context.assets.open(path).bufferedReader().use { JSONArray(it.readText()) } }.getOrElse { JSONArray() }

private fun normalized(name: String): String = name.trim().lowercase(java.util.Locale.ROOT)
private fun romStem(name: String): String = name.substringBeforeLast('.', name)

@Composable
fun PrimaretroCheatDialog(
    request: GameMenuActivity.GameMenuRequest,
    active: List<String>,
    close: () -> Unit,
    apply: (List<String>) -> Unit,
) {
    val context = LocalContext.current
    val system = request.game.systemId
    val base = "primaretro_cheats/$system"
    val index by produceState<List<CheatGame>?>(null, system) {
        value = withContext(Dispatchers.IO) {
            val a = readArray(context, "$base/index.json")
            (0 until a.length()).map { i -> a.getJSONObject(i).let { CheatGame(it.getString("name"), it.getString("key")) } }
        }
    }
    var chosen by remember { mutableStateOf<CheatGame?>(null) }
    var browsing by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(romStem(request.game.fileName).substringBefore(" (")) }
    var codeSearch by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>().apply { addAll(active.distinct()) } }
    val manualCodes = remember { mutableStateListOf<CheatCode>() }
    LaunchedEffect(index) {
        val candidates = index ?: return@LaunchedEffect
        val exact = candidates.filter { normalized(it.name) == normalized(romStem(request.game.fileName)) }
        if (exact.size == 1 && chosen == null) chosen = exact.single()
    }
    val codes by produceState<List<CheatCode>>(emptyList(), chosen) {
        value = withContext(Dispatchers.IO) {
            val key = chosen?.key ?: return@withContext emptyList()
            val a = readArray(context,"$base/$key.json")
            (0 until a.length()).map { i -> a.getJSONObject(i).let { CheatCode(it.getString("name"),it.getString("code")) } }
        }
    }
    fun toggle(code: String) {
        if (code in selected) selected.remove(code)
        else if (selected.size >= 32 || selected.sumOf { it.length } + code.length > 48000) error = "Too many active codes"
        else { selected.add(code); error = "" }
    }
    Dialog(onDismissRequest = close) {
        Card {
            Column(Modifier.fillMaxWidth().heightIn(max = 540.dp).padding(14.dp)) {
                Text("Cheats",style=MaterialTheme.typography.titleLarge)
                Text(request.game.displayName(),style=MaterialTheme.typography.bodyMedium)
                Text("Save first. Select the exact ROM region/revision. Core support varies.",style=MaterialTheme.typography.bodySmall)
                if (system == "nds") Text("NDS codes may not work with the installed DS core.",style=MaterialTheme.typography.bodySmall)
                if (browsing) {
                    OutlinedTextField(search,{search=it},label={Text("Search game / region")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    val matches = remember(index,search) { index.orEmpty().filter { it.name.contains(search.trim(),true) }.take(150) }
                    LazyColumn(Modifier.weight(1f,fill=false).fillMaxWidth()) {
                        items(matches) { entry ->
                            TextButton(onClick={chosen=entry;browsing=false;codeSearch=""}) { Text(entry.name) }
                        }
                        if(matches.isEmpty()) item { Text("No matches. Try a shorter title.") }
                    }
                    TextButton(onClick={browsing=false}) { Text("Back") }
                } else {
                    Text(chosen?.name ?: if(index==null) "Loading offline database…" else "No exact filename match")
                    TextButton(onClick={browsing=true}) { Text("Choose game / region") }
                    OutlinedTextField(codeSearch,{codeSearch=it},label={Text("Search cheats")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    val visible = (codes + manualCodes + selected.filter { c -> codes.none { it.code==c } && manualCodes.none { it.code==c } }.map { CheatCode("Active code",it) }).distinctBy { it.code }.filter { it.name.contains(codeSearch,true) || it.code in selected }
                    LazyColumn(Modifier.weight(1f,fill=false).fillMaxWidth()) {
                        items(visible,key={it.code}) { item ->
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(checked=item.code in selected,onCheckedChange={toggle(item.code)})
                                Text(item.name,modifier=Modifier.weight(1f))
                            }
                        }
                        if(visible.isEmpty()) item { Text("Choose a database entry or add a code below.") }
                    }
                    OutlinedTextField(manual,{if(it.length<=4096)manual=it},label={Text("Manual core cheat code")},maxLines=2,modifier=Modifier.fillMaxWidth())
                    TextButton(onClick={
                        val c=manual.trim().replace("\r\n","\n").replace("\n","+")
                        if(c.isNotEmpty()) { if(manualCodes.none{it.code==c})manualCodes.add(CheatCode("Custom code",c));if(c !in selected)toggle(c);manual="" }
                    }) { Text("Add custom code") }
                    if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        TextButton(onClick={selected.clear()}) { Text("Disable all") }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick=close) { Text("Cancel") }
                        Button(onClick={apply(selected.toList())}) { Text("Apply ("+selected.size+")") }
                    }
                    Text("Offline database: Libretro contributors · CC BY-SA 4.0",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
