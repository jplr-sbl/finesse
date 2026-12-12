package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.Offset

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.semantics.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*

@Composable
fun Toggle(name: String, value: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).toggleable(value,role=Role.Switch,onValueChange=set),
        verticalAlignment=Alignment.CenterVertically) {
        Text(name,Modifier.weight(1f).padding(end=12.dp),fontSize=15.sp)
        SwitchMark(value)
    }
}

@Composable
fun SwitchMark(value:Boolean){
    val progress by animateFloatAsState(if(value)1f else 0f,label="Switch position")
    val track by animateColorAsState(if(value) LocalAccent.current else androidx.compose.ui.graphics.Color(0xff44524e),label="Switch track")
    Canvas(Modifier.size(44.dp,26.dp)){
        drawRoundRect(track,cornerRadius=androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
        val inset=3.dp.toPx()
        val side=size.height-2*inset
        val x=inset+progress*(size.width-size.height)
        val thumb=if(value) keyInk(track) else Paper
        drawRoundRect(thumb,Offset(x,inset),androidx.compose.ui.geometry.Size(side,side),
            androidx.compose.ui.geometry.CornerRadius(7.dp.toPx()))
        if(value) drawLine(track,Offset(x+side/2,size.height*.38f),
            Offset(x+side/2,size.height*.62f),2.dp.toPx())
    }
}

val appearanceKeys =
    listOf(
        "theme", "customColors", "homeOrder", "homeHidden", "miniLayout", "miniAction",
        "accent",
        "backdrop", "wallpaper", "backdropStrength",
        "corners",
        "compact",
        "textScale",
        "artSize",
        "grid",
        "shortcuts",
        "hiddenTabs",
        "start",
        "sections",
        "hiddenSections",
    )

fun Ui.resetLook() {
    lib.edit { root -> appearanceKeys.forEach(root::remove) }
}

@Composable
fun Settings(u: Ui) {
    val c = u.c
    val theme = c.optString("theme", "Sleeve")
    val status by u.lib.progress.collectAsState()
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Playback") }
    val groups = listOf("Playback", "Appearance", "Folders", "Online", "Backup")
    Column {
        groups.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)){
                row.forEach { group ->
                    Column(Modifier.clickable { section=group }.heightIn(min=44.dp),
                        verticalArrangement=Arrangement.Center) {
                        Text(group,fontSize=14.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold,
                            color=if(section==group) Paper else Muted)
                        Box(Modifier.padding(top=5.dp).width(24.dp).height(2.dp).background(
                            if(section==group)LocalAccent.current else androidx.compose.ui.graphics.Color.Transparent))
                    }
                }
            }
        }
        HorizontalDivider(color=Edge)
        Spacer(Modifier.height(10.dp))
        key(section) {
        LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (section == "Playback") item {
            Heading("Listening", Modifier.padding(bottom = 8.dp))
            Action("Listening modes",{u.listeningModes()},c.str("activeMode"))
            AudioPreferences(u)
            Action("Bluetooth profiles",{u.outputSettings()})
            Action("Missing-folder recovery",{u.missingFolderTools()})
            Action("Full library scan",{u.lib.scan(full=true)})
            Action("Edit Home",{u.homeEditor()})
            Action("Custom theme and mini-player",{u.themeEditor()})
            AudioDiscoverySettings(u)
            SwipeSettings(u)
            ScanReport(u)
            Toggle("Smart shuffle · space artists and recent tracks",c.optBoolean("smartShuffle",true)){u.lib.set("smartShuffle",it)}
            Toggle("Smart autoplay after the queue",c.optBoolean("autoplay",true)){u.lib.set("autoplay",it)}
        }
        if (section == "Appearance") {
        item {
            Heading("Appearance")
            BackgroundSettings(u)
            Pills(listOf("Sleeve", "OLED", "Studio"), theme) { v ->
                u.lib.edit {
                    it.put("theme", v)
                    it.put("compact", v == "Studio")
                }
            }
            val example =
                u.current
                    ?: u.library.firstOrNull { it.art.isNotBlank() }
                    ?: u.library.firstOrNull()
            Row(
                Modifier.fillMaxWidth()
                    .clip(Round)
                    .background(
                        if (theme == "OLED") androidx.compose.ui.graphics.Color.Black else Panel
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(example, Modifier.size((c.optInt("artSize", 420) / 5).coerceIn(40, 80).dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Caps(theme, color = LocalAccent.current)
                    Line(example?.title ?: "Cover preview", bold = true)
                    Line(example?.artist ?: "Player", color = Muted)
                }
                Glyph("play", null, Modifier.size(22.dp), LocalAccent.current)
            }
        }
        item {
            val names = listOf("Mint", "Sky", "Linen", "Coral", "Honey", "Iris")
            val selectedIndex = c.optInt("accent").coerceIn(accents.indices)
            Caps("Accent  ·  " + names[selectedIndex], Modifier.padding(top = 10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                accents.forEachIndexed { i, color ->
                    Box(
                        Modifier.size(48.dp)
                            .semantics { contentDescription = names[i]; selected = i == selectedIndex }
                            .clickable(role=Role.RadioButton) { u.lib.set("accent", i) }
                            .padding(6.dp)
                            .background(color, Round),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (i == selectedIndex)
                            Glyph("check", "Selected accent", Modifier.size(16.dp), Ink)

                    }
                }
            }
        }
        item {
            Action(
                "Layout and controls",
                {
                    u.menu("Layout and controls") {
                        Caps("Artwork corners")
                        Pills(listOf("0", "8", "16", "32"), u.c.optInt("corners", 0).toString()) {
                            u.lib.set("corners", it.toInt())
                        }
                        Caps("Artwork width")
                        Pills(
                            listOf("240", "300", "340", "420"),
                            u.c.optInt("artSize", 420).toString(),
                        ) {
                            u.lib.set("artSize", it.toInt())
                        }
                        Caps("Text scale")
                        Pills(
                            listOf("0.9", "1.0", "1.1", "1.25"),
                            u.c.optDouble("textScale", 1.0).toString(),
                        ) {
                            u.lib.set("textScale", it.toDouble())
                        }
                        Toggle("Compact rows", u.c.optBoolean("compact")) {
                            u.lib.set("compact", it)
                        }
                        Toggle("Album grid", u.c.optBoolean("grid", true)) { u.lib.set("grid", it) }
                        Caps("Now Playing shortcuts")
                        val active =
                            u.c.arr("shortcuts").strings().ifEmpty {
                                listOf("Queue", "Lyrics", "Tools")
                            }
                        listOf("Queue", "Lyrics", "Tools", "Details", "Playlist").forEach { v ->
                            Toggle(v, v in active) { on ->
                                val next = if (on) active + v else active - v
                                if (next.isNotEmpty()) u.lib.set("shortcuts", JSONArray(next))
                                else u.say("Keep one shortcut")
                            }
                        }
                    }
                },
                "Artwork, type size, density and shortcuts",
            )
        }
        item {
            Action(
                "Navigation and home",
                {
                    u.menu("Navigation and home") {
                        Caps("Start screen")
                        Pills(
                            mainTabs.filter { it !in u.c.arr("hiddenTabs").strings() },
                            u.c.optString("start", "Home"),
                        ) {
                            u.lib.set("start", it)
                        }
                        Caps("Visible tabs")
                        mainTabs
                            .filter { it != "Home" }
                            .forEach { v ->
                                Toggle(v, v !in u.c.arr("hiddenTabs").strings()) {
                                    u.lib.toggle("hiddenTabs", v)
                                    if (u.c.str("start") == v) u.lib.set("start", "Home")
                                }
                            }
                        Caps("Home sections")
                        val order = u.sections()
                        order.forEachIndexed { i, v ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    Toggle(v, v !in u.c.arr("hiddenSections").strings()) {
                                        u.lib.toggle("hiddenSections", v)
                                    }
                                }
                                if (i > 0)
                                    Tool(
                                        "up",
                                        "Move $v up",
                                        {
                                            val x = order.toMutableList()
                                            x.add(i - 1, x.removeAt(i))
                                            u.lib.set("sections", JSONArray(x))
                                        },
                                    )
                            }
                        }
                    }
                },
            )
        }
        item {
            Action(
                "Theme presets",
                {
                    u.menu("Theme presets") {
                        Action(
                            "Save current look",
                            {
                                u.ask("Preset name") { name ->
                                    val saved = JSONObject()
                                    appearanceKeys.forEach { k ->
                                        if (u.c.has(k)) saved.put(k, u.c.get(k))
                                    }
                                    u.lib.mapSet("presets", name, saved)
                                }
                            },
                        )
                        u.c.obj("presets").keys().forEach { name ->
                            Action(
                                name,
                                {
                                    val preset = u.c.obj("presets").obj(name)
                                    u.lib.edit { root ->
                                        appearanceKeys.forEach {
                                            root.remove(it)
                                            if (preset.has(it)) root.put(it, preset.get(it))
                                        }
                                    }
                                    u.dialog = null
                                },
                            )
                        }
                        Action(
                            "Reset one setting",
                            {
                                u.menu("Reset a setting") {
                                    appearanceKeys.forEach { k ->
                                        Action(
                                            k,
                                            {
                                                u.lib.edit { it.remove(k) }
                                                u.dialog = null
                                            },
                                        )
                                    }
                                }
                            },
                        )
                        Action(
                            "Restore default appearance",
                            {
                                u.resetLook()
                                u.dialog = null
                            },
                        )
                    }
                },
            )
        }
        }
        if (section == "Folders") item {
            Heading("Music folders")
            Action("Library cleanup",{u.nav(Page("Library cleanup"))})
            val roots = c.arr("roots").strings()
            roots.forEach { root ->
                Action(
                    android.net.Uri.decode(root.substringAfterLast('/')),
                    {
                        u.replaceRoot = root
                        u.pickFolder()
                    },
                    "Tap to relink",
                )
            }
            Row {
                TextButton({
                    u.replaceRoot = null
                    u.pickFolder()
                }) {
                    Text("Add folder")
                }
                TextButton({
                    u.lib.scan()
                    u.say("Checking music folders")
                }) {
                    Text("Rescan")
                }
            }
            if (status.isNotEmpty()) Hint(status)
        }
        if (section == "Online") item {
            Heading("Online music")
            Toggle("Search online catalog", c.optBoolean("online")) { u.lib.set("online", it) }
            Toggle("Stream only on Wi-Fi", c.optBoolean("wifiOnly")) { u.lib.set("wifiOnly", it) }
            Action(
                "Jamendo streaming",
                {
                    u.menu("Jamendo streaming") {
                        var key by remember { mutableStateOf(u.c.str("jamendo")) }
                        Hint(
                            "Enter a registered Jamendo API client ID to search and stream its catalog. MusicBrainz search works without a key."
                        )
                        OutlinedTextField(
                            key,
                            { key = it },
                            label = { Text("Client ID") },
                            singleLine = true,
                        )
                        PlayerButton({
                            u.lib.set("jamendo", key.trim())
                            u.dialog = null
                        }, shape = Round) {
                            Text("Save")
                        }
                        Action(
                            "Jamendo developer portal",
                            { u.handleLink("https://devportal.jamendo.com/") },
                        )
                    }
                },
                if (c.str("jamendo").isEmpty()) "Client ID required" else "Client ID configured",
            )
        }
        if (section == "Backup") item {
            Heading("Backup")
            Hint(
                "Back up playlists, favorites, pins, preferences, custom covers and recording matches. Keep a separate copy of your audio files."
            )
            Action(
                "Export backup",
                { u.export("Player-backup.zip") { out -> u.lib.exportBackup(out) } },
            )
            Action("Preview or restore backup",{u.chooseBackup()})
        }
    }
}
    }
}
