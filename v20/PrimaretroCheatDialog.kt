package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class CheatGame(val name:String,val key:String)
private data class CheatData(
    val entries:List<CheatGame>,
    val nds:List<ImportedCode>,
    val custom:List<ImportedCode>,
    val error:String?,
)
private fun readArray(context:Context,path:String):JSONArray =
    context.assets.open(path).bufferedReader().use{JSONArray(it.readText())}
private fun norm(s:String)=s.trim().lowercase(java.util.Locale.ROOT).replace(Regex("[^a-z0-9]+")," ").trim()
private fun stem(s:String)=s.substringBeforeLast('.',s)
private fun titlePart(s:String)=s.substringBefore(" (").substringBefore(" [").trim()
private fun romNames(s:String):Set<String> {
    val raw=stem(s)
    val cleaned=raw.replace(Regex("^\\d{3,5}\\s*[-_.]\\s*"),"")
    return setOf(norm(raw),norm(cleaned))
}
private fun suggested(list:List<CheatGame>,fileName:String,title:String):List<CheatGame> {
    val names=listOf(norm(titlePart(stem(fileName).replace(Regex("^\\d{3,5}\\s*[-_.]\\s*"),""))),norm(titlePart(title))).filter{it.length>=3}
    return list.filter{item->names.any{norm(titlePart(item.name))==it}}.take(16)
}

@Composable
fun PrimaretroCheatDialog(request:GameMenuActivity.GameMenuRequest,active:List<String>,close:()->Unit,apply:(List<String>)->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val game=request.game
    val system=game.systemId
    val base="primaretro_cheats/$system"
    val prefs=remember { context.getSharedPreferences("prima_cheat_choices",Context.MODE_PRIVATE) }
    val gameKey=remember(game.fileUri){java.security.MessageDigest.getInstance("SHA-256").digest(game.fileUri.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}}
    var revision by remember{mutableIntStateOf(0)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var selectedKey by remember(gameKey){mutableStateOf(prefs.getString(gameKey,null))}
    var options by remember{mutableStateOf(false)}
    var searchOpen by remember{mutableStateOf(false)}
    var filter by remember{mutableStateOf("")}
    var picker by remember{mutableStateOf(false)}
    var pickerSearch by remember{mutableStateOf(titlePart(stem(game.fileName).replace(Regex("^\\d{3,5}\\s*[-_.]\\s*"),"")))}
    var add by remember{mutableStateOf(false)}
    var manualName by remember{mutableStateOf("")}
    var manualCode by remember{mutableStateOf("")}
    var details by remember{mutableStateOf<ImportedCode?>(null)}
    val enabled=remember{mutableStateListOf<String>().apply{addAll(active.distinct())}}
    val groupOverrides=remember{mutableStateMapOf<String,Boolean>()}

    val data by produceState<CheatData?>(null,system,revision) {
        value=withContext(Dispatchers.IO) {
            var problem:String?=null
            val entries=runCatching{
                val a=readArray(context,"$base/index.json")
                (0 until a.length()).map{a.getJSONObject(it).let{o->CheatGame(o.getString("name"),o.getString("key"))}}
            }.getOrElse{problem="Built-in database unavailable";emptyList()}
            val nds=if(system=="nds")runCatching{PrimaCheatImport.importedNds(context,game.fileUri)}.getOrElse{problem=it.message?:"NDS database could not be read";emptyList()} else emptyList()
            val custom=runCatching{PrimaCheatImport.customCodes(context,gameKey)}.getOrElse{problem="Custom codes could not be read";emptyList()}
            CheatData(entries,nds,custom,problem)
        }
    }
    val entries=data?.entries.orEmpty()
    val exact=remember(entries,game.fileName){entries.filter{norm(it.name) in romNames(game.fileName)}.singleOrNull()}
    val chosen=entries.firstOrNull{it.key==selectedKey} ?: exact
    val candidates=remember(entries,game.fileName,game.title){suggested(entries,game.fileName,game.title)}
    val bundled by produceState<List<ImportedCode>?>(null,chosen?.key) {
        value=null
        value=withContext(Dispatchers.IO){
            val key=chosen?.key ?: return@withContext emptyList()
            runCatching{
                val a=readArray(context,"$base/$key.json")
                (0 until a.length()).map{a.getJSONObject(it).let{o->ImportedCode(o.getString("name"),o.getString("code"))}}
            }.getOrElse{emptyList()}
        }
    }
    val imported=data?.nds.orEmpty()
    val custom=data?.custom.orEmpty()
    // Prefer ROM-header-matched NDS database over filename-matched entries.
    val builtin=if(imported.isNotEmpty())imported else bundled.orEmpty()
    val available=(builtin+custom).distinctBy{it.code}
    val all=available+enabled.filter{c->available.none{it.code==c}}.map{ImportedCode("Previously enabled code",it,"Active")}
    val loading=data==null || (chosen!=null && imported.isEmpty() && bundled==null)
    fun selectGame(entry:CheatGame) {
        if(chosen?.key!=entry.key) {
            // Don't keep built-in codes from a different ROM revision.
            val oldCodes=builtin.map{it.code}.toSet()
            enabled.removeAll(oldCodes)
        }
        selectedKey=entry.key
        prefs.edit().putString(gameKey,entry.key).apply()
        picker=false;filter="";groupOverrides.clear()
    }
    fun toggle(item:ImportedCode) {
        if(item.code in enabled)enabled.remove(item.code)
        else {
            val others=if(item.exclusive)builtin.filter{it.group==item.group && it.code in enabled}.map{it.code}.toSet() else emptySet()
            val keep=enabled.filterNot{it in others}
            if(keep.size>=32 || keep.sumOf{it.length}+item.code.length>48000){message="Maximum 32 active codes";return}
            enabled.removeAll(others);enabled.add(item.code)
        }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) {
            busy=true
            scope.launch {
                message=withContext(Dispatchers.IO){runCatching{PrimaCheatImport.import(context,uri,system,game.fileUri,gameKey)}.getOrElse{it.message?:"Import failed"}}
                revision++;busy=false;groupOverrides.clear()
            }
        }
    }
    fun openImport(){importer.launch(arrayOf("*/*"))}
    val displayed=all.filter{it.name.contains(filter,true)||it.group.contains(filter,true)}
    val activeItems=displayed.filter{it.code in enabled}
    val otherGroups=displayed.filterNot{it.code in enabled}.groupBy{it.group}
    Dialog(onDismissRequest={if(!busy)close()},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    TextButton(onClick=close,enabled=!busy){Text("Back")}
                    Column(Modifier.weight(1f).padding(horizontal=4.dp)) {
                        Text("Cheats",style=MaterialTheme.typography.titleLarge)
                        Text(game.displayName(),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick={searchOpen=!searchOpen;if(!searchOpen)filter=""}){Text(if(searchOpen)"Hide" else "Search")}
                    Box {
                        TextButton(onClick={options=true},enabled=!busy){Text("More")}
                        DropdownMenu(expanded=options,onDismissRequest={options=false}) {
                            DropdownMenuItem(text={Text("Import cheat file")},onClick={options=false;openImport()})
                            DropdownMenuItem(text={Text("Add custom code")},onClick={options=false;add=true})
                            DropdownMenuItem(text={Text("Select ROM version")},onClick={options=false;picker=true})
                            DropdownMenuItem(text={Text("Disable all cheats")},onClick={options=false;enabled.clear()})
                        }
                    }
                }
                Divider()
                if(busy || loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if(searchOpen) OutlinedTextField(filter,{filter=it},placeholder={Text("Search cheats")},singleLine=true,modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp))
                if(message.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(message,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                        TextButton(onClick={message=""}){Text("OK")}
                    }
                }
                if(!loading && available.isNotEmpty()) {
                    Text(
                        if(imported.isNotEmpty()) "ROM matched · "+available.size+" cheats" else available.size.toString()+" cheats"+(chosen?.let{" · "+it.name} ?: ""),
                        Modifier.padding(horizontal=16.dp,vertical=6.dp),maxLines=2,overflow=TextOverflow.Ellipsis,
                        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(bottom=8.dp)) {
                    if(loading && all.isEmpty()) item {
                        Box(Modifier.fillMaxWidth().padding(32.dp),contentAlignment=Alignment.Center){CircularProgressIndicator()}
                    }
                    if(!loading && builtin.isEmpty()) item {
                        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            Text("No built-in cheats matched",style=MaterialTheme.typography.titleMedium)
                            Text("Select the exact ROM version or import a cheat file.",style=MaterialTheme.typography.bodyMedium)
                            data?.error?.let{Text(it,style=MaterialTheme.typography.bodySmall)}
                            if(candidates.isNotEmpty()) Text("Suggested ROM versions",style=MaterialTheme.typography.labelLarge)
                            candidates.take(4).forEach { entry ->
                                OutlinedButton(onClick={selectGame(entry)},modifier=Modifier.fillMaxWidth()){Text(entry.name)}
                            }
                            Button(onClick={picker=true},modifier=Modifier.fillMaxWidth(),enabled=!busy){Text("Find ROM version")}
                            OutlinedButton(onClick={openImport()},modifier=Modifier.fillMaxWidth(),enabled=!busy){Text(if(system=="nds")"Import usrcheat.dat or .cht" else "Import .cht file")}
                        }
                    }
                    if(activeItems.isNotEmpty()) {
                        item{Text("Selected ("+activeItems.size+")",Modifier.padding(start=16.dp,top=8.dp,bottom=4.dp),style=MaterialTheme.typography.labelLarge)}
                        items(activeItems,key={"active:"+it.code}) { entry ->
                            CheatRow(entry,true,{toggle(entry)},{details=entry})
                        }
                    }
                    otherGroups.forEach { (group,itemsInGroup)->
                        val name=group.ifBlank{"Available cheats"}
                        val expanded=filter.isNotBlank() || (groupOverrides[group] ?: (group.isBlank() || otherGroups.size<=3))
                        if(group.isNotBlank() || activeItems.isNotEmpty()) item {
                            Row(Modifier.fillMaxWidth().clickable{groupOverrides[group]=!expanded}.padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(name,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                                Text(itemsInGroup.size.toString()+"  "+if(expanded)"−" else "+",style=MaterialTheme.typography.labelMedium)
                            }
                            Divider()
                        }
                        if(expanded)items(itemsInGroup,key={"available:"+it.code}){entry->
                            CheatRow(entry,false,{toggle(entry)},{details=entry})
                        }
                    }
                    if(!loading && filter.isNotBlank() && displayed.isEmpty()) item{Text("No matching cheats",Modifier.padding(16.dp))}
                }
                Divider()
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)){
                        Text(enabled.size.toString()+" selected",style=MaterialTheme.typography.titleSmall)
                        Text("Save game before using cheats",style=MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick={apply(enabled.toList())},enabled=!busy){Text("Apply & resume")}
                }
            }
        }
    }
    if(picker) Dialog(onDismissRequest={picker=false},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    TextButton(onClick={picker=false}){Text("Back")}
                    Text("Select ROM version",style=MaterialTheme.typography.titleLarge)
                }
                Text("Match region and revision to your ROM. Wrong versions can corrupt saves.",style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(pickerSearch,{pickerSearch=it},placeholder={Text("Search game")},singleLine=true,modifier=Modifier.fillMaxWidth())
                val results=remember(entries,pickerSearch){entries.filter{it.name.contains(pickerSearch.trim(),true)||norm(it.name).contains(norm(pickerSearch))}.take(250)}
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(results,key={it.key}) { entry ->
                        ListItem(headlineContent={Text(entry.name)},modifier=Modifier.clickable{selectGame(entry)})
                        Divider()
                    }
                    if(results.isEmpty())item{Text("No games found. Try a shorter name.",Modifier.padding(16.dp))}
                }
            }
        }
    }
    if(add) AlertDialog(
        onDismissRequest={if(!busy)add=false},title={Text("Add custom cheat")},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(manualName,{manualName=it.take(120)},label={Text("Name")},singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(manualCode,{manualCode=it.take(4096)},label={Text("Code")},minLines=2,maxLines=4,modifier=Modifier.fillMaxWidth())
            }
        },
        confirmButton={TextButton(enabled=!busy&&manualCode.isNotBlank(),onClick={
            val c=ImportedCode(manualName.ifBlank{"Custom cheat"},manualCode.trim().replace("\r\n","\n").replace("\n","+"))
            busy=true
            scope.launch {
                val result=withContext(Dispatchers.IO){runCatching{PrimaCheatImport.saveCustom(context,gameKey,custom+c)}}
                busy=false
                if(result.isSuccess){revision++;message="Custom cheat saved";manualCode="";manualName="";add=false}
                else message=result.exceptionOrNull()?.message?:"Save failed"
            }
        }){Text("Save")}},
        dismissButton={TextButton(onClick={add=false},enabled=!busy){Text("Cancel")}}
    )
    details?.let{entry->
        AlertDialog(onDismissRequest={details=null},title={Text(entry.name)},text={Text(entry.note.ifBlank{"No description."})},confirmButton={TextButton(onClick={details=null}){Text("OK")}})
    }
}
@Composable
private fun CheatRow(entry:ImportedCode,checked:Boolean,toggle:()->Unit,info:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=toggle).heightIn(min=48.dp).padding(start=12.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Checkbox(checked=checked,onCheckedChange=null,modifier=Modifier.padding(end=12.dp))
        Text(entry.name,Modifier.weight(1f).padding(vertical=10.dp),style=MaterialTheme.typography.bodyMedium)
        if(entry.note.isNotBlank())TextButton(onClick=info){Text("Info")}
    }
    Divider(Modifier.padding(start=44.dp))
}
