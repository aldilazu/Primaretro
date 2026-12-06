package com.swordfish.lemuroid.app.mobile.feature.gamemenu

import android.content.Context
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import org.json.JSONArray
import org.json.JSONObject

internal data class ImportedCode(val name: String, val code: String, val group: String="", val note: String="", val exclusive: Boolean=false)
internal object PrimaCheatImport {
    private const val MAX = 48*1024*1024
    private fun bytes(context: Context, uri: Uri, max: Int): ByteArray {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val out=java.io.ByteArrayOutputStream()
            val buf=ByteArray(32768)
            while(true) {
                val n=input.read(buf)
                if(n<0)break
                require(out.size()+n<=max){"File too large"}
                out.write(buf,0,n)
            }
            out.toByteArray()
        } ?: error("Cannot read file")
    }
    private fun database(context: Context)=File(context.filesDir,"prima_usrcheat.dat")
    private fun custom(context:Context,gameKey:String)=File(context.filesDir,"prima_cheats/"+gameKey+".json")
    private fun readR4(data: ByteArray, header: ByteArray): List<ImportedCode> {
        require(data.size>=0x110 && String(data,0,12,Charsets.US_ASCII)=="R4 CheatCode"){"Not an unencrypted usrcheat.dat"}
        require(header.size>=512){"Nintendo DS ROM header unavailable"}
        val b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val h=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val id=h.getInt(12)
        val crc=CRC32().apply { update(header,0,512) }.value.toInt().inv()
        var idx=0x100
        var start=-1;var end=-1
        while(idx+32<=data.size) {
            val offset=b.getLong(idx+8)
            if(offset==0L)break
            require(offset in 0x110L until data.size.toLong()){"Invalid R4 index"}
            if(b.getInt(idx)==id && b.getInt(idx+4)==crc) {
                val next=b.getLong(idx+24)
                start=offset.toInt()
                end=if(next==0L)data.size else next.toInt()
                break
            }
            idx+=16
            if(idx>=offset)break
        }
        if(start<0)return emptyList()
        require(end in (start+1)..data.size){"Invalid game block"}
        fun number(p:Int):Int { require(p>=start && p<=end-4);return b.getInt(p) }
        fun string(p:Int):Pair<String,Int> {
            require(p in start until end)
            var q=p
            while(q<end && data[q]!=0.toByte())q++
            require(q<end)
            return String(data,p,q-p,Charsets.UTF_8) to (q+1)
        }
        fun align(p:Int)=(p+3) and -4
        var pos=align(string(start).second)
        val count=number(pos) and 0x0fffffff
        require(count<=20000){"Too many entries"}
        pos+=36
        var used=0
        val out=mutableListOf<ImportedCode>()
        fun entry(group:String,exclusive:Boolean) {
            val flags=number(pos)
            val next=pos+((flags and 0xffffff)+1)*4
            require(next>pos && next<=end)
            val (name,p1)=string(pos+4)
            val (note,p2)=string(p1)
            val p=align(p2)
            val words=number(p)
            require(words>=0 && words<=(next-p-4)/4)
            if(words>0 && words%2==0 && words<=450) {
                val code=(0 until words step 2).joinToString("+") { k ->
                    "%08X %08X".format(java.util.Locale.ROOT,number(p+4+k*4),number(p+8+k*4))
                }
                out.add(ImportedCode(name,code,group,note,exclusive))
            }
            used++;pos=next
        }
        while(used<count) {
            val flags=number(pos)
            if(flags and 0x10000000!=0) {
                val children=flags and 0xffffff
                val exclusive=(flags ushr 24)==0x11
                require(children<=count-used-1)
                val (name,p1)=string(pos+4)
                val (_,p2)=string(p1)
                pos=align(p2);used++
                repeat(children){entry(name,exclusive)}
            } else entry("",false)
        }
        return out
    }
    private fun header(context:Context,uri:String):ByteArray {
        val b=ByteArray(512)
        val input=context.contentResolver.openInputStream(Uri.parse(uri)) ?: error("Cannot open ROM")
        input.use {
            var n=0
            while(n<b.size){val r=it.read(b,n,b.size-n);require(r>0){"ROM header unavailable"};n+=r}
        }
        require(String(b,0,2,Charsets.US_ASCII)!="PK"){"Extract the NDS ROM from ZIP before matching usrcheat.dat"}
        return b
    }
    fun importedNds(context:Context,romUri:String):List<ImportedCode> {
        val f=database(context)
        if(!f.isFile)return emptyList()
        require(f.length()<=MAX)
        return readR4(f.readBytes(),header(context,romUri))
    }
    fun customCodes(context:Context,gameKey:String):List<ImportedCode> {
        val f=custom(context,gameKey)
        if(!f.isFile)return emptyList()
        val a=JSONArray(f.readText())
        return (0 until a.length()).map { a.getJSONObject(it).let { o -> ImportedCode(o.getString("name"),o.getString("code"),"Imported / custom") } }
    }
    fun saveCustom(context:Context,key:String,codes:List<ImportedCode>) {
        val f=custom(context,key);f.parentFile?.mkdirs()
        val a=JSONArray()
        codes.distinctBy{it.code}.take(2000).forEach { a.put(JSONObject().put("name",it.name).put("code",it.code)) }
        val tmp=File(f.path+".tmp");tmp.writeText(a.toString());require(tmp.renameTo(f)){"Cannot save cheats"}
    }
    fun import(context:Context,uri:Uri,system:String,romUri:String,key:String):String {
        val data=bytes(context,uri,MAX)
        if(data.size>=12 && String(data,0,12,Charsets.US_ASCII)=="R4 CheatCode") {
            require(system=="nds"){"usrcheat.dat is only for Nintendo DS"}
            val matches=readR4(data,header(context,romUri))
            val f=database(context);val tmp=File(f.path+".tmp");tmp.writeBytes(data);require(tmp.renameTo(f)){"Cannot save database"}
            return "Database imported: "+matches.size+" codes matched to this ROM"
        }
        require(data.size<=2*1024*1024){"CHT file too large"}
        val text=String(data,Charsets.UTF_8).removePrefix("\uFEFF")
        val regex=Regex("""^\s*cheat(\d+)_(desc|code|handler)\s*=\s*(.*?)\s*$""")
        val entries=linkedMapOf<Int,MutableMap<String,String>>()
        text.lineSequence().forEach { line ->
            val m=regex.matchEntire(line) ?: return@forEach
            val i=m.groupValues[1].toIntOrNull() ?: return@forEach
            entries.getOrPut(i){mutableMapOf()}[m.groupValues[2]]=m.groupValues[3].removeSurrounding("\"")
        }
        val codes=entries.values.mapNotNull { e ->
            val c=e["code"]?.trim().orEmpty()
            if(c.isEmpty() || c.length>4096 || e["handler"]?.trim()?.let{it!="0"}==true)null else ImportedCode(e["desc"]?:"Imported code",c)
        }
        require(codes.isNotEmpty()){"No supported codes. Select usrcheat.dat or a core-handled .cht file"}
        saveCustom(context,key,customCodes(context,key)+codes)
        return "Imported "+codes.size+" codes for this game"
    }
}
