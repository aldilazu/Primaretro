package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class CheatGame(val name:String,val key:String)
private fun readArray(context:Context,path:String):JSONArray =
    runCatching { context.assets.open(path).bufferedReader().use{JSONArray(it.readText())} }.getOrElse{JSONArray()}
private fun norm(s:String)=s.trim().lowercase(java.util.Locale.ROOT).replace(Regex("[^a-z0-9]+")," ").trim()
private fun stem(s:String)=s.substringBeforeLast('.',s)

@Composable
fun PrimaretroCheatDialog(request:GameMenuActivity.GameMenuRequest,active:List<String>,close:()->Unit,apply:(List<String>)->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val game=request.game
    val system=game.systemId
    val base="primaretro_cheats/$system"
    val gameKey=remember(game.fileUri){java.security.MessageDigest.getInstance("SHA-256").digest(game.fileUri.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}}
    var revision by remember{mutableIntStateOf(0)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    val index by produceState<List<CheatGame>?>(null,system) {
        value=withContext(Dispatchers.IO){val a=readArray(context,"$base/index.json");(0 until a.length()).map{a.getJSONObject(it).let{o->CheatGame(o.getString("name"),o.getString("key"))}}}
    }
    var chosen by remember{mutableStateOf<CheatGame?>(null)}
    var browse by remember{mutableStateOf(false)}
    var customTab by remember{mutableStateOf(false)}
    var search by remember{mutableStateOf(stem(game.fileName).substringBefore(" ("))}
    var filter by remember{mutableStateOf("")}
    var manualName by remember{mutableStateOf("")}
    var manualCode by remember{mutableStateOf("")}
    val enabled=remember{mutableStateListOf<String>().apply{addAll(active.distinct())}}
    LaunchedEffect(index) {
        val list=index ?: return@LaunchedEffect
        val matches=list.filter{norm(it.name)==norm(stem(game.fileName))}
        if(matches.size==1 && chosen==null)chosen=matches.single()
    }
    val bundled by produceState<List<ImportedCode>?>(null,chosen) {
        value=withContext(Dispatchers.IO){
            val key=chosen?.key ?: return@withContext emptyList()
            val a=readArray(context,"$base/$key.json")
            (0 until a.length()).map{a.getJSONObject(it).let{o->ImportedCode(o.getString("name"),o.getString("code"))}}
        }
    }
    val nds by produceState<List<ImportedCode>?>(null,revision) {
        value=withContext(Dispatchers.IO){
            if(system!="nds")emptyList() else runCatching{PrimaCheatImport.importedNds(context,game.fileUri)}.getOrElse{emptyList()}
        }
    }
    val custom by produceState<List<ImportedCode>?>(null,revision) {
        value=withContext(Dispatchers.IO){runCatching{PrimaCheatImport.customCodes(context,gameKey)}.getOrElse{emptyList()}}
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) {
            busy=true
            scope.launch {
                message=withContext(Dispatchers.IO){runCatching{PrimaCheatImport.import(context,uri,system,game.fileUri,gameKey)}.getOrElse{it.message?:"Import failed"}}
                revision++;busy=false;browse=false
            }
        }
    }
    val builtin=(nds.orEmpty()+bundled.orEmpty()).distinctBy{it.code}
    fun toggle(item:ImportedCode) {
        if(item.code in enabled)enabled.remove(item.code)
        else {
            val others=if(item.exclusive)builtin.filter{it.group==item.group && it.code in enabled}.map{it.code} else emptyList()
            val keep=enabled.filterNot{it in others}
            if(keep.size>=32 || keep.sumOf{it.length}+item.code.length>48000){message="Maximum 32 active codes";return}
            enabled.removeAll(others.toSet());enabled.add(item.code)
        }
    }
    Dialog(onDismissRequest={if(!busy)close()}) {
        Card {
            Column(Modifier.fillMaxWidth().heightIn(max=560.dp).padding(12.dp)) {
                Text("Cheats",style=MaterialTheme.typography.titleLarge)
                Text(game.displayName(),style=MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick={customTab=false;browse=false;filter=""}){Text(if(!customTab)"● Database" else "Database")}
                    TextButton(onClick={customTab=true;browse=false;filter=""}){Text(if(customTab)"● Custom" else "Custom")}
                    Spacer(Modifier.weight(1f))
                    TextButton(enabled=!busy,onClick={importer.launch(arrayOf("*/*"))}){Text("Import")}
                }
                if(busy || index==null || bundled==null || nds==null || custom==null)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.bodySmall)
                if(browse) {
                    OutlinedTextField(search,{search=it},label={Text("Game / region / revision")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    val matches=remember(index,search){index.orEmpty().filter{it.name.contains(search.trim(),true)}.take(200)}
                    LazyColumn(Modifier.weight(1f,fill=false).fillMaxWidth()) {
                        items(matches){entry->TextButton(onClick={chosen=entry;browse=false;filter=""}){Text(entry.name)}}
                        if(matches.isEmpty())item{Text("No match. Try a shorter name.")}
                    }
                    TextButton(onClick={browse=false}){Text("Back")}
                } else {
                    if(!customTab) {
                        Text(if(nds.orEmpty().isNotEmpty())"Nintendo DS · header matched" else chosen?.name ?: "No exact database match",style=MaterialTheme.typography.bodySmall)
                        if(chosen==null && nds.orEmpty().isEmpty())TextButton(onClick={browse=true}){Text("Find matching game")}
                        else TextButton(onClick={browse=true}){Text("Change game / region")}
                    }
                    OutlinedTextField(filter,{filter=it},label={Text("Search cheats")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    val raw=if(customTab)custom.orEmpty()+enabled.filter{c->builtin.none{it.code==c} && custom.orEmpty().none{it.code==c}}.map{ImportedCode("Active code",it)} else builtin
                    val visible=raw.distinctBy{it.code}.filter{it.name.contains(filter,true)||it.group.contains(filter,true)}
                    val groups=visible.groupBy{it.group}
                    LazyColumn(Modifier.weight(1f,fill=false).fillMaxWidth()) {
                        groups.forEach { (group,entries)->
                            if(group.isNotEmpty())item{Text(group,style=MaterialTheme.typography.titleSmall,modifier=Modifier.padding(top=8.dp))}
                            items(entries,key={it.code}){item->
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                    Checkbox(checked=item.code in enabled,onCheckedChange={toggle(item)})
                                    Column(Modifier.weight(1f)){Text(item.name);if(item.note.isNotBlank())Text(item.note,style=MaterialTheme.typography.bodySmall)}
                                }
                            }
                        }
                        if(visible.isEmpty())item{Text(if(customTab)"Import a file or add your own code." else "No matching codes. Import or select your exact ROM version.")}
                    }
                    if(customTab) {
                        OutlinedTextField(manualName,{manualName=it.take(120)},label={Text("Name")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(manualCode,{manualCode=it.take(4096)},label={Text("Code")},maxLines=2,modifier=Modifier.fillMaxWidth())
                        TextButton(enabled=!busy&&manualCode.isNotBlank(),onClick={
                            val c=ImportedCode(manualName.ifBlank{"Custom code"},manualCode.trim().replace("\r\n","\n").replace("\n","+"))
                            scope.launch {
                                busy=true
                                message=withContext(Dispatchers.IO){runCatching{PrimaCheatImport.saveCustom(context,gameKey,custom.orEmpty()+c);"Saved"}.getOrElse{it.message?:"Save failed"}}
                                revision++;busy=false;manualCode="";manualName=""
                            }
                        }){Text("Add code")}
                    }
                    Text("Save before using cheats. Choose the correct ROM version.",style=MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        TextButton(onClick={enabled.clear()}){Text("Disable all")}
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick=close,enabled=!busy){Text("Cancel")}
                        Button(onClick={apply(enabled.toList())},enabled=!busy){Text("Apply ("+enabled.size+")")}
                    }
                }
            }
        }
    }
}
