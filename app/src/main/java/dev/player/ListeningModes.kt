package dev.player

import androidx.compose.material3.*
import androidx.compose.runtime.*
import org.json.JSONObject

fun Ui.listeningModes() {
    menu("Listening modes") {
        val modes = c.obj("modes")
        Hint("Save your current background and equalizer with a playlist or library filter.")
        Action("Create a mode", { editMode(null) })
        modes.keys().forEach { name ->
            val mode = modes.obj(name)
            Action(name, { applyMode(name,mode) }, mode.str("source").ifBlank { mode.str("query") })
            Action("Edit $name", { editMode(name) })
        }
    }
}

private fun Ui.editMode(existing: String?) {
    menu(existing?.let { "Edit $it" } ?: "Create a mode") {
        val saved = c.obj("modes").obj(existing.orEmpty())
        var name by remember { mutableStateOf(existing.orEmpty()) }
        var query by remember { mutableStateOf(saved.str("query")) }
        var source by remember { mutableStateOf(saved.str("source")) }
        val playlists = c.obj("lists")
        OutlinedTextField(name,{name=it},label={Text("Mode name")},singleLine=true)
        Hint("Try Gym, Late Night, or Focus.")
        OutlinedTextField(query,{query=it;source=""},label={Text("Artist, genre or folder")},singleLine=true)
        Action("Use a playlist", { menu("Choose a playlist") {
            playlists.keys().forEach { id -> Action(playlists.obj(id).str("name"),{
                saveMode(existing,name,query,id); listeningModes()
            }) }
        } })
        if(source.isNotEmpty())Hint("Playlist: "+playlists.obj(source).str("name"))
        PlayerButton({ saveMode(existing,name,query,source);listeningModes() },enabled=name.isNotBlank(), shape = Round) { Text("Save current look and EQ") }
        if(existing!=null) Action("Remove mode",{ lib.mapSet("modes",existing,null);listeningModes() })
    }
}

private val modeKeys = listOf("theme","accent","backdrop","backdropStrength","wallpaper","eqEnabled","eqPreset","bands")
private fun Ui.saveMode(existing:String?,name:String,query:String,source:String) {
    if(name.isBlank()) { say("Enter a mode name first");return }
    lib.edit { config ->
        val modes=config.obj("modes")
        val value=JSONObject().put("query",query.trim()).put("source",source)
        modeKeys.forEach { key -> if(config.has(key))value.put(key,config.get(key)) }
        if(existing!=null && existing!=name.trim())modes.remove(existing)
        modes.put(name.trim(),value);config.put("modes",modes)
    }
}

private fun Ui.applyMode(name:String,mode:JSONObject) {
    val source=mode.str("source")
    val list = if(source.isEmpty())library.filter { !it.online && it.available && (mode.str("query").isBlank() || it.matches(mode.str("query"))) }
        else playlistTracks(c.obj("lists").obj(source)).filter { it.available }
    lib.edit { config ->
        modeKeys.forEach { key -> if(mode.has(key))config.put(key,mode.get(key)) else config.remove(key) }
        config.put("activeMode",name)
    }
    service?.equalize()
    dialog=null
    if(list.isNotEmpty())play(list,list.first()) else say("$name applied · no matching songs")
}
