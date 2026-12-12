package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.*

fun Ui.match(r: ResultTrack): Song? {
    val reject = c.obj("reject").arr(r.song.id).strings().toSet()
    val saved = c.obj("links").str(r.song.id)
    find(saved)?.let {
        return it
    }
    if (r.song.id in ambiguous) return null
    return library
        .filter { !it.online && it.id !in reject && sameRecording(it, r.song) }
        .singleOrNull()
}

@Composable
fun SearchScreen(u: Ui) {
    val q = u.query.trim()
    val online = u.c.optBoolean("online")
    var page by remember { mutableStateOf(CatalogPage(emptyList())) }
    var busy by remember { mutableStateOf(false) }
    val filters=u.c.obj("searchFilters")
    val aliases = u.c.optJSONObject("aliasTags")
    val index = remember(u.library, aliases) {
        u.library.filter { !it.online }.map { song ->
            val alias = aliases?.optJSONObject(song.id)?.song()
            val tags = listOfNotNull(song, alias).joinToString(" ") {
                listOf(it.title, it.artist, it.album, it.path, it.albumArtist, it.genre, it.track.toString()).joinToString(" ")
            }
            Triple(song, fold(tags), fold(song.title))
        }
    }
    val local =
        remember(index, q, filters.toString(), u.c) {
            if (q.isEmpty() && filters.length()==0) emptyList()
            else
                fold(q).let { query ->
                    val terms = query.split(" ").filter { it.isNotBlank() }
                    index.asSequence().filter { (song, tags, _) ->
                        terms.all { it in tags } && (filters.length() == 0 || u.filterTrack(song, filters))
                    }.sortedBy { (_, _, title) ->
                        when {
                            title == query -> 0
                            title.startsWith(query) -> 1
                            query in title -> 2
                            else -> 3
                        }
                    }.map { it.first }.toList()
                }
        }
    LaunchedEffect(q, online, u.c.str("jamendo")) {
        page = CatalogPage(emptyList())
        busy = false
        if (q.length >= 2 && online) {
            busy = true
            delay(650)
            try {
                page = searchCatalog(u.lib, q)
            } finally {
                busy = false
            }
        }
    }
    val blocked =
        remember(page, u.library) {
            page.rows
                .filter { it.song.recording.isNotEmpty() }
                .groupBy { fold(it.song.artist) + "|" + fold(it.song.title) }
                .values
                .flatMap { group ->
                    group.filter { a ->
                        group.any { b ->
                            a.song.recording != b.song.recording &&
                                kotlin.math.abs(a.song.duration - b.song.duration) <= 1800
                        }
                    }
                }
                .filter { r -> u.library.none { it.recording == r.song.recording } }
                .map { it.song.id }
                .toSet()
        }
    SideEffect { u.ambiguous = blocked }
    val pairs = remember(page, u.library, u.c, u.ambiguous) { page.rows.map { it to u.match(it) } }
    val merged = (local + pairs.mapNotNull { it.second }).distinctBy { it.id }
    var resultType by androidx.compose.runtime.saveable.rememberSaveable(q){mutableStateOf("Songs")}
    val albums=remember(local){local.filter{it.album.isNotBlank()}.groupBy{it.albumKey}.entries.sortedBy{it.value.first().album.lowercase()}}
    val artists=remember(local){local.filter{it.artist.isNotBlank()}.groupBy{it.artist}.entries.sortedBy{it.key.lowercase()}}
    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
        item {

            OutlinedTextField(
                u.query,
                { u.query = it },
                Modifier.fillMaxWidth(),
                singleLine = true,
                shape = Round,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = LocalPanel.current, unfocusedContainerColor = LocalPanel.current,
                    focusedTextColor = Paper, unfocusedTextColor = Paper,
                    focusedPlaceholderColor = Muted, unfocusedPlaceholderColor = Muted,
                    focusedBorderColor = LocalAccent.current, unfocusedBorderColor = Color.Transparent,
                    cursorColor = LocalAccent.current,
                ),
                trailingIcon = {
                    if (u.query.isNotEmpty()) TextButton({ u.query = "" }) { Text("Clear", color = Paper) }
                },
                leadingIcon = { Glyph("search", null, Modifier.size(20.dp),Paper) },
                placeholder = { Text("Songs, artists, albums…") },
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ u.advancedSearch() }, Modifier.semantics { contentDescription = "Filters and saved searches" }) {
                    Glyph("settings", null, Modifier.size(18.dp), LocalAccent.current)
                    Spacer(Modifier.width(6.dp))
                    Text(if (filters.length() == 0) "Filters" else "Filters (${filters.length()})")
                }
                Spacer(Modifier.width(12.dp))
                Text("Online", color = Muted, fontSize = 14.sp)
                Box(Modifier.padding(start=8.dp).heightIn(min=48.dp).semantics { contentDescription="Online search" }.toggleable(online,role=androidx.compose.ui.semantics.Role.Switch) { u.lib.set("online",it) },contentAlignment=Alignment.Center) { SwitchMark(online) }
            }
        }
        if (q.isEmpty() && filters.length()==0)
            item {
                Heading("Browse your music", Modifier.padding(vertical = 12.dp))
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                    val swatches=List(4){Paper}
                    listOf("Albums","Artists","Genres","Folders").chunked(2).forEachIndexed { row,pair ->
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            pair.forEachIndexed { col,name ->
                                val index=row*2+col
                                BrowseTile(name,Modifier.weight(1f),swatches[index]){u.group=name;u.tab("Library")}
                            }
                        }
                    }
                }
            }
        if(q.isNotEmpty())item{
            Pills(listOf("Songs","Albums","Artists","Playlists"),resultType){resultType=it}
        }
        if (q.isNotEmpty() && resultType == "Playlists") {
            val lists = u.c.obj("lists")
            val matches = lists.keys().asSequence().filter { id ->
                fold(q) in fold(lists.obj(id).str("name"))
            }.sortedBy { lists.obj(it).str("name").lowercase() }.toList()
            if (matches.isEmpty()) item { Hint("No playlist names match this search.") }
            items(matches, key = { "playlist-$it" }) { id ->
                val playlist = lists.obj(id)
                val name = playlist.str("name")
                val tracks = remember(playlist, u.library, u.c) { u.playlistTracks(playlist) }
                Row(Modifier.fillMaxWidth().clickable { u.openGroup("Playlist", id, name) }
                    .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistCover(u, playlist, Modifier.size(58.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Line(name, bold = true)
                        Line(trackCount(tracks.size), color = Muted)
                    }
                }
            }
            return@LazyColumn
        }
        if(q.isNotEmpty() && resultType!="Songs"){
            val groups=if(resultType=="Albums")albums else artists
            if(groups.isEmpty())item{Hint("No matching ${resultType.lowercase()} in your library.")}
            items(groups,key={resultType+it.key}){(key,tracks)->
                val cover=tracks.firstOrNull{it.art.isNotBlank()} ?: tracks.first()
                val title=if(resultType=="Albums")cover.album else key
                Row(Modifier.fillMaxWidth().clickable{u.openGroup(resultType,key,title)}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
                    Cover(cover,Modifier.size(58.dp),150,if(resultType=="Artists")29 else 4)
                    Column(Modifier.weight(1f).padding(horizontal=12.dp)){Line(title,bold=true);Line(if(resultType=="Albums")cover.albumArtist.ifBlank{cover.artist} else "${tracks.size} matching tracks",color=Muted)}
                }
            }
            return@LazyColumn
        }
        if (q.isNotEmpty() || filters.length() > 0) item {
            val playable = merged.filter { it.available && !it.online }
            Caps("On device · ${merged.size}")
            if (playable.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton({ u.playOrdered(playable.shuffled()) }) { Text("Shuffle results") }
                    TextButton({ u.queue(playable, true) }) { Text("Play next") }
                    TextButton({ u.chooseList(playable.map { it.id }) }) { Text("Add to playlist") }
                }
            } else if (q.isEmpty()) Hint("No tracks match these filters.")
        }
        items(merged,key={it.id}){song->SongRow(u,song,merged)}
        if (busy)
            item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp)) }
        if (page.message.isNotBlank()) item { Hint(page.message) }
        if (pairs.isNotEmpty())
            item { Caps("Online catalog", Modifier.padding(top = 16.dp, bottom = 6.dp)) }
        items(pairs.filter { it.second == null }) { (r, _) -> CatalogRow(u, r) }
        if (pairs.any { it.second != null })
            item {
                TextButton({
                    u.menu("Matched recordings") {
                        pairs
                            .filter { it.second != null }
                            .forEach { (r, s) ->
                                Action(
                                    r.song.title,
                                    { u.resultDetails(r) },
                                    "On device · " + s!!.path,
                                )
                            }
                    }
                }) {
                    Text("Review matched recordings")
                }
            }
        if (q.isNotEmpty() && !busy && merged.isEmpty() && pairs.isEmpty())
            item { Hint("No matches. Try a shorter title or search by artist.") }
    }
}

@Composable
fun CatalogRow(u: Ui, r: ResultTrack) {
    val local = u.match(r)
    val canStream = r.song.online && r.song.uri.isNotBlank()
    val action =
        when {
            local != null -> "On device"
            canStream -> "Stream · " + r.provider
            r.link.startsWith("https://") -> "Open in provider"
            else -> "View details"
        }
    Row(
        Modifier.fillMaxWidth()
            .clickable {
                when {
                    local != null -> u.play(listOf(local), local)
                    canStream ->
                        u.task {
                            withContext(Dispatchers.IO) { u.lib.save(listOf(r.song)) }
                            u.play(listOf(r.song), r.song)
                        }
                    r.link.isNotEmpty() -> u.handleLink(r.link)
                    else -> u.resultDetails(r)
                }
            }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(local ?: r.song, Modifier.size(42.dp))
        Column(Modifier.weight(1f).padding(horizontal = 9.dp)) {
            Line(r.song.title, bold = true)
            Line(r.song.artist + " · " + action, color = Muted)
        }
        Tool("more", "Recording details", { u.resultDetails(r) })
    }
}

fun Ui.resultDetails(r: ResultTrack) {
    menu("Recording details") {
        Heading(r.song.title)
        Hint(
            listOf(
                    r.song.artist,
                    r.song.album,
                    r.song.year,
                    if (r.song.duration > 0) stamp(r.song.duration) else "",
                    r.provider,
                )
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        )
        val local = match(r)
        if (local != null) {
            Action(
                "Play my file",
                {
                    play(listOf(local), local)
                    dialog = null
                },
                local.path,
            )
            Action("Review metadata and artwork", { corrections(local, r) })
            Action(
                "Unlink this recording",
                {
                    lib.mapSet("links", r.song.id, null)
                    lib.mapSet("aliasTags", local.id, null)
                    val a = c.obj("reject").arr(r.song.id)
                    a.put(local.id)
                    lib.mapSet("reject", r.song.id, a)
                    val e = c.obj("edits").obj(local.id)
                    e.remove("recording")
                    lib.mapSet("edits", local.id, e)
                    dialog = null
                },
            )
        }
        Action("Match to a file…", { pickMatch(r) })
        if (r.release.isNotEmpty())
            Action(
                "View album track list",
                { nav(Page("Album online", key = r.release, label = r.song.album)) },
                r.song.album,
            )
        if (r.provider == "MusicBrainz") {
            var link by remember(r.song.id) { mutableStateOf("") }
            LaunchedEffect(r.song.id) {
                link = runCatching { officialLink(lib, r.song.recording) }.getOrDefault("")
            }
            if (link.isNotBlank()) Action("Open in provider", { handleLink(link) })
            Action(
                "View MusicBrainz entry",
                { handleLink("https://musicbrainz.org/recording/" + r.song.recording) },
            )
        } else {
            if (r.link.isNotBlank()) Action("Open in provider", { handleLink(r.link) })
            if (r.song.uri.isNotBlank()) {
                Action(
                    "Play next",
                    {
                        task {
                            withContext(Dispatchers.IO) { lib.save(listOf(r.song)) }
                            queue(listOf(r.song), true)
                        }
                    },
                )
                Action(
                    "Add to playlist",
                    {
                        task {
                            withContext(Dispatchers.IO) { lib.save(listOf(r.song)) }
                            chooseList(listOf(r.song.id))
                        }
                    },
                )
            }
        }
    }
}

fun Ui.pickMatch(r: ResultTrack) {
    menu("Choose a local file") {
        var q by remember { mutableStateOf(r.song.artist) }
        OutlinedTextField(q, { q = it }, label = { Text("Search your files") }, singleLine = true)
        library
            .filter { !it.online && it.matches(q) }
            .take(60)
            .forEach { s ->
                Action(
                    s.title,
                    {
                        menu("Confirm match") {
                            Hint(
                                s.path +
                                    "\n" +
                                    s.artist +
                                    " · " +
                                    stamp(s.duration) +
                                    "\n\nMatch to " +
                                    r.song.artist +
                                    " — " +
                                    r.song.title +
                                    "?"
                            )
                            Action("Preview my file", { play(listOf(s), s) })
                            Action(
                                "Confirm match",
                                {
                                    lib.mapSet("links", r.song.id, s.id)
                                    lib.mapSet("aliasTags", s.id, r.song.json())
                                    corrections(s, r)
                                },
                            )
                            Action(
                                "Reject match",
                                {
                                    val a = c.obj("reject").arr(r.song.id)
                                    a.put(s.id)
                                    lib.mapSet("reject", r.song.id, a)
                                    dialog = null
                                },
                            )
                        }
                    },
                    s.path,
                )
            }
    }
}

fun Ui.corrections(s: Song, r: ResultTrack) {
    menu("Review changes") {
        val proposals =
            listOf(
                Triple("title", s.title, r.song.title),
                Triple("artist", s.artist, r.song.artist),
                Triple("album", s.album, r.song.album),
                Triple("year", s.year, r.song.year),
                Triple(
                    "disc",
                    s.disc.toString(),
                    r.song.disc.takeIf { it > 0 }?.toString().orEmpty(),
                ),
                Triple(
                    "track",
                    s.track.toString(),
                    r.song.track.takeIf { it > 0 }?.toString().orEmpty(),
                ),
            )
        val selected = remember { mutableStateListOf<String>() }
        proposals
            .filter { it.third.isNotBlank() && it.second != it.third }
            .forEach { (k, old, new) ->
                Toggle(
                    k.replaceFirstChar { it.uppercase() } +
                        " · " +
                        old.ifBlank { "(empty)" } +
                        " → " +
                        new,
                    k in selected,
                ) {
                    if (it) selected.add(k) else selected.remove(k)
                }
            }
        var cover by remember { mutableStateOf("") }
        var use by remember { mutableStateOf(false) }
        if (r.release.isNotEmpty())
            Action(
                "Preview release artwork",
                {
                    task {
                        val cached =
                            withContext(Dispatchers.IO) {
                                lib.cacheCover(
                                    "release-" + r.release,
                                    webBytes(
                                        "https://coverartarchive.org/release/" +
                                            r.release +
                                            "/front-500"
                                    ),
                                )
                            }
                        cover = cached
                    }
                },
            )
        if (cover.isNotEmpty()) {
            Cover(s.copy(art = cover), Modifier.size(110.dp))
            Toggle("Use this cover", use) { use = it }
        }
        PlayerButton({
            val e = c.obj("edits").obj(s.id)
            proposals.filter { it.first in selected }.forEach { (k, _, v) -> e.put(k, v) }
            if (use) e.put("art", cover)
            if (r.song.recording.isNotEmpty()) e.put("recording", r.song.recording)
            lib.mapSet("edits", s.id, e)
            lib.mapSet("links", r.song.id, s.id)
            lib.mapSet("aliasTags", s.id, r.song.json())
            dialog = null
            say("Saved in Player")
        }, shape = Round) {
            Text("Save selected changes")
        }
    }
}

@Composable
fun OnlineAlbum(u: Ui) {
    val id = u.page.key
    var rows by remember(id) { mutableStateOf<List<ResultTrack>>(emptyList()) }
    var status by remember(id) { mutableStateOf("Loading track list…") }
    LaunchedEffect(id) {
        runCatching { releaseTracks(u.lib, id) }
            .onSuccess {
                rows = it
                status = ""
            }
            .onFailure { status = "Album unavailable. Check your connection." }
    }
    LazyColumn {
        item {
            Heading(u.page.label)
            if (status.isNotBlank()) Hint(status)
            else Caps("${rows.count{u.match(it)!=null}} of ${rows.size} on device")
        }
        items(rows) { CatalogRow(u, it) }
    }
}
