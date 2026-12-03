package dev.player

import android.net.Uri
import java.io.*
import java.util.UUID
import java.util.zip.*
import org.json.JSONArray
import org.json.JSONObject

fun Library.playlist(name: String, ids: List<String>, cover: String = ""): String {
    val key = UUID.randomUUID().toString()
    mapSet(
        "lists",
        key,
        JSONObject()
            .put("name", name.trim().ifBlank { "Playlist" })
            .put("ids", JSONArray(ids))
            .put("cover", cover),
    )
    return key
}

fun Library.updateList(id: String, block: (JSONObject) -> Unit) = edit { c ->
    val lists = c.obj("lists")
    val list = lists.getJSONObject(id)
    block(list)
    c.put("lists", lists)
}

fun Library.exportBackup(out: OutputStream) {
    val c = JSONObject(config.value.toString()).apply { remove("jamendo") }
    val files = linkedMapOf<String, File>()
    fun portable(owner: JSONObject, key: String) {
        val path = owner.str(key)
        if (path.startsWith("file:")) {
            val f = File(Uri.parse(path).path ?: "")
            if (f.isFile && f.parentFile == artDir) {
                files[f.name] = f
                owner.put(key, "cover:" + f.name)
            }
        }
    }
    portable(c,"wallpaper")
    c.obj("modes").let { m -> m.keys().forEach { portable(m.obj(it),"wallpaper") } }
    c.obj("presets").let { m -> m.keys().forEach { portable(m.obj(it),"wallpaper") } }
    c.obj("edits").let { m -> m.keys().forEach { portable(m.obj(it), "art") } }
    c.obj("lists").let { m -> m.keys().forEach { portable(m.obj(it), "cover") } }
    val meta =
        JSONObject()
            .put("format", "player-backup-1")
            .put("settings", c)
            .put("streams", JSONArray(songs.value.values.filter { it.online }.map { it.json() }))
    ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry("player.json"))
        z.write(meta.toString().toByteArray())
        z.closeEntry()
        files.forEach { (name, file) ->
            z.putNextEntry(ZipEntry("covers/$name"))
            file.inputStream().use { it.copyTo(z) }
            z.closeEntry()
        }
    }
}

class PlayerBackup(val settings:JSONObject,val streams:List<Song>,val covers:Map<String,ByteArray>)

fun Library.importBackup(input:InputStream) = applyBackup(readBackup(input),replace=true)

fun readBackup(input: InputStream):PlayerBackup {
    val covers = mutableMapOf<String, ByteArray>()
    var meta: JSONObject? = null
    var total = 0
    ZipInputStream(input).use { z ->
        while (true) {
            val e = z.nextEntry ?: break
            require(e.name == "player.json" || e.name.matches(Regex("covers/[0-9a-f-]+\\.jpg"))) {
                "Invalid backup entry"
            }
            val buf = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            while (true) {
                val n = z.read(chunk)
                if (n < 0) break
                total += n
                require(total < 96_000_000 && buf.size() + n < 12_000_000) {
                    "Backup exceeds size limit"
                }
                buf.write(chunk, 0, n)
            }
            if (e.name == "player.json") meta = JSONObject(buf.toString("UTF-8"))
            else covers[e.name.substringAfter('/')] = buf.toByteArray()
        }
    }
    val j = requireNotNull(meta)
    require(j.str("format") == "player-backup-1") { "Unrecognized backup" }
    val streams=j.arr("streams").objects().map{it.song()}.filter{it.online && it.id.startsWith("jam:") && it.uri.startsWith("https://")}
    return PlayerBackup(j.getJSONObject("settings"),streams,covers)
}

fun Library.applyBackup(backup:PlayerBackup,replace:Boolean=false,playlists:Boolean=true,favorites:Boolean=true,appearance:Boolean=true){
    val c=JSONObject(backup.settings.toString())
    val covers=backup.covers
    fun restore(m: JSONObject, key: String) {
        val v = m.str(key)
        if (v.startsWith("cover:")) {
            val name = v.substringAfter(':')
            val bytes = covers[name]
            if (bytes != null) m.put(key, cacheCover("restore-$name", bytes)) else m.remove(key)
        }
    }
    restore(c,"wallpaper")
    c.obj("modes").let { m -> m.keys().forEach { restore(m.obj(it),"wallpaper") } }
    c.obj("presets").let { m -> m.keys().forEach { restore(m.obj(it),"wallpaper") } }
    c.obj("edits").let { m -> m.keys().forEach { restore(m.obj(it), "art") } }
    c.obj("lists").let { m -> m.keys().forEach { restore(m.obj(it), "cover") } }
    if(playlists || replace)save(backup.streams)
    edit { old ->
        if(replace){
            val key=old.str("jamendo")
            old.keys().asSequence().toList().forEach { old.remove(it) }
            c.keys().forEach { old.put(it,c.get(it)) }
            old.put("jamendo",key)
        }else{
            if(playlists){
                val lists=old.obj("lists")
                c.obj("lists").keys().forEach { id ->
                    val item=c.obj("lists").obj(id)
                    if(!lists.has(id))lists.put(id,item)
                    else if(lists.obj(id).toString()!=item.toString()){
                        item.put("name",item.str("name")+" (imported)")
                        lists.put(UUID.randomUUID().toString(),item)
                    }
                }
                old.put("lists",lists)
                old.put("playlistFolders",JSONArray((old.arr("playlistFolders").strings()+c.arr("playlistFolders").strings()).distinct()))
            }
            if(favorites)old.put("favorites",JSONArray((old.arr("favorites").strings()+c.arr("favorites").strings()).distinct()))
            if(appearance){
                appearanceKeys.forEach{key->if(c.has(key))old.put(key,c.get(key))}
                val presets=old.obj("presets")
                c.obj("presets").keys().forEach{key->
                    val value=c.obj("presets").get(key)
                    val name=if(presets.has(key)&&presets.get(key).toString()!=value.toString())"$key (imported)" else key
                    presets.put(name,value)
                }
                old.put("presets",presets)
            }
        }
    }
    if(replace)scan()
}
