package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*

@Composable
fun Toggle(name: String, value: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { set(!value) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f).padding(end = 8.dp), fontSize = 15.sp)
        Switch(value, set)
    }
}

val appearanceKeys =
    listOf(
        "theme",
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
    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        item {
            Heading("Listening")
            Action("Listening modes",{u.listeningModes()},c.str("activeMode"))
            Action("Library cleanup",{u.nav(Page("Library cleanup"))})
            AudioPreferences(u)
            AudioDiscoverySettings(u)
            SwipeSettings(u)
            ScanReport(u)
            Toggle("Smart shuffle · space artists and recent tracks",c.optBoolean("smartShuffle",true)){u.lib.set("smartShuffle",it)}
            Toggle("Smart autoplay after the queue",c.optBoolean("autoplay",true)){u.lib.set("autoplay",it)}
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
                Cover(example, Modifier.size((c.optInt("artSize", 340) / 5).coerceIn(40, 80).dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Caps(theme, color = LocalAccent.current)
                    Line(example?.title ?: "Cover preview", bold = true)
                    Line(example?.artist ?: "Player", color = Muted)
                }
                Glyph("play", null, Modifier.size(22.dp), LocalAccent.current)
            }
        }
        item {
            Caps("Accent", Modifier.padding(top = 10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                accents.forEachIndexed { i, color ->
                    Box(
                        Modifier.size(46.dp)
                            .clickable { u.lib.set("accent", i) }
                            .padding(6.dp)
                            .background(color, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (i == c.optInt("accent"))
                            Glyph("check", "Selected accent", Modifier.size(16.dp), Ink)
                        else Caps((i + 1).toString(), color = Ink)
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
                        Pills(listOf("0", "8", "16", "32"), u.c.optInt("corners", 12).toString()) {
                            u.lib.set("corners", it.toInt())
                        }
                        Caps("Artwork width")
                        Pills(
                            listOf("240", "300", "340", "420"),
                            u.c.optInt("artSize", 340).toString(),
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
        item {
            Heading("Music folders")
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
        item {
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
                        Button({
                            u.lib.set("jamendo", key.trim())
                            u.dialog = null
                        }) {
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
        item {
            Heading("Backup")
            Hint(
                "Back up playlists, favorites, pins, preferences, custom covers and recording matches. Keep a separate copy of your audio files."
            )
            Action(
                "Export backup",
                { u.export("Player-backup.zip") { out -> u.lib.exportBackup(out) } },
            )
            Action(
                "Restore backup",
                {
                    u.menu("Restore backup?") {
                        Hint(
                            "The backup will replace your Player settings and playlists. Reconnect your music folders afterward if prompted."
                        )
                        Action(
                            "Choose backup",
                            {
                                u.dialog = null
                                u.import(arrayOf("application/zip", "application/octet-stream")) {
                                    uri ->
                                    u.task {
                                        withContext(Dispatchers.IO) {
                                            u.activity.contentResolver.openInputStream(uri)!!.use {
                                                u.lib.importBackup(it)
                                            }
                                        }
                                        u.say("Backup restored")
                                    }
                                }
                            },
                        )
                    }
                },
            )
        }
    }
}
