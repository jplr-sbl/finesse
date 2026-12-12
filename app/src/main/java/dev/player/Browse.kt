package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*

val homeSections = listOf("Pinned", "Recent albums", "Recently played")

fun Ui.sections() = c.arr("sections").strings().ifEmpty { homeSections }

fun Ui.openGroup(kind: String, key: String, label: String = key) {
    nav(Page("Collection", kind, key, label))
}

@Composable
fun Home(u: Ui) {
    val local = remember(u.library) { u.library.filter { !it.online } }
    val recent = remember(local) { local.sortedByDescending { it.added }.distinctBy { it.albumKey } }
    val hero = u.current ?: recent.firstOrNull()
    val progress by u.lib.progress.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val fullWidth = maxWidth
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start=14.dp,end=14.dp,bottom=18.dp),
    ) {
        if (local.isEmpty()) {
            item { WelcomeLibrary(u, progress) }
            return@LazyColumn
        }

        val shown=u.homeOrder().filter{it !in u.c.arr("homeHidden").strings()}
        if ("Record shelf" !in shown) item { QuickPlay(u, local) }
        for(shelf in shown) {
        if(shelf=="Record shelf") {
            item { ListenHero(u,recent,local,fullWidth) }
            continue
        }
        when(shelf){
        "Instant stations" -> item { Stations(u, local) }
        "Mix Builder" -> item { RecordBanner(hero,"Mix Builder","Choose your artists and set the length",Color(0xff245549)){u.nav(Page("Mix Builder"))} }
        "Weekly rewind" -> item { Column { WeeklyShelf(u) } }
        "Quick shortcuts" -> item {
            val playlists = u.c.obj("lists")
            val pinned = u.c.arr("pinnedPlaylists").strings().filter{playlists.has(it)}.take(4).map { id ->
                val list = playlists.obj(id)
                HomeShortcut(list.str("name"),list.arr("ids").strings().firstNotNullOfOrNull(u::find),"lists") {
                    u.openGroup("Playlist",id,list.str("name"))
                }
            }.toList()
            val shortcuts = listOf(
                HomeShortcut("Liked songs",u.c.arr("favorites").strings().firstNotNullOfOrNull(u::find),"heart") {
                    u.openGroup("Favorites","","Favorites")
                },
                HomeShortcut("Music folders",null,"folder") { u.group="Folders";u.tab("Library") },
            ) + pinned + recent.take(4-pinned.size).map { album ->
                HomeShortcut(album.album.ifBlank { album.title },album,"disk") {
                    u.openGroup("Albums",album.albumKey,album.album.ifBlank { album.title })
                }
            }
            Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
                shortcuts.chunked(2).forEach { pair ->
                    Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
                        pair.forEach { tile -> CompactShortcut(tile, Modifier.weight(1f)) }
                        if(pair.size==1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        "Continue listening" -> if(u.current!=null) item {
            CompactShortcut(HomeShortcut("Continue listening",u.current,"play"){
                if(u.p?.isPlaying!=true)u.pause()
                u.nav(Page("Now playing"))
            },Modifier.fillMaxWidth())
        }
        "Made for you" -> item { Column { MixHome(u) } }
        "Discovery tools" -> item { DiscoveryShelf(u) }
        "Library shelves" -> {
        u.sections()
            .filter { it !in u.c.arr("hiddenSections").strings() }
            .forEach { section ->
                when (section) {
                    "Pinned" -> {
                        val pins = u.c.arr("pins").strings()
                        if (pins.isNotEmpty()) {
                            item { Heading("Pinned") }
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(pins) { v ->
                                        val j = JSONObject(v)
                                        Surface(
                                            onClick = {
                                                u.openGroup(
                                                    j.str("kind"),
                                                    j.str("key"),
                                                    j.str("label"),
                                                )
                                            },
                                            shape = Round,
                                            color = LocalPanel.current,
                                        ) {
                                            Line(j.str("label"), Modifier.padding(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "Recent albums" ->
                        if (recent.isNotEmpty()) {
                            item { Heading("Recent albums") }
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(recent.take(18), key = { it.albumKey }) { s ->
                                        Column(
                                            Modifier.width(135.dp).clickable {
                                                u.openGroup(
                                                    "Albums",
                                                    s.albumKey,
                                                    s.album.ifBlank { "Unknown album" },
                                                )
                                            }
                                        ) {
                                            Cover(s, Modifier.size(135.dp), 250)
                                            Spacer(Modifier.height(6.dp))
                                            Line(s.album.ifBlank { "Unknown album" }, bold = true)
                                            Line(s.albumArtist.ifBlank { s.artist }, color = Muted)
                                        }
                                    }
                                }
                            }
                        }
                    "Recently played" -> {
                        val hist = u.c.obj("history")
                        val played =
                            hist
                                .keys()
                                .asSequence()
                                .sortedByDescending { hist.obj(it).optLong("at") }
                                .mapNotNull(u::find)
                                .take(8)
                                .toList()
                        if (played.isNotEmpty()) {
                            item { Heading("Recently played") }
                            items(played, key = { it.id }) { SongRow(u, it, played) }
                        }
                    }
                }
            }
        }
        }
        }
        if (progress.isNotBlank()) item { Hint(progress) }
    }

    }
}

@Composable
fun Shortcut(icon: String, label: String, count: Int, mod: Modifier, go: () -> Unit) {
    Column(mod.clip(Round).background(LocalPanel.current).clickable(onClick = go).padding(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Glyph(icon, null, Modifier.size(20.dp), LocalAccent.current)
            Caps(count.toString())
        }
        Spacer(Modifier.height(12.dp))
        Line(label, bold = true)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(u: Ui, s: Song, context: List<Song>, detail: String = "", trackNumber:Boolean=false, onTap: (() -> Unit)? = null) {
    val selected = s.id in u.selected
    fun select() {
        if (!u.selected.remove(s.id)) u.selected.add(s.id)
    }
    Row(
        Modifier.fillMaxWidth()
            .queueSwipe(u,s)
            .background(
                if (selected) LocalAccent.current.copy(alpha = .14f) else Color.Transparent,
                Round,
            )
            .combinedClickable(
                onClick = {
                    if (u.selected.isNotEmpty()) select()
                    else if (onTap != null) onTap() else u.play(context, s)
                },
                onLongClick = { select() },
            )
            .padding(vertical = if (LocalDensityMode.current) 3.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (u.current?.id == s.id) {
            val tick = u.ticker
            Box(Modifier.width(if (trackNumber) 36.dp else 48.dp).height(44.dp), contentAlignment = Alignment.Center) {
                PulseBars(u.p?.isPlaying == true, LocalAccent.current, Modifier.size(24.dp))
            }
        } else if(trackNumber)Box(Modifier.width(36.dp),contentAlignment=Alignment.Center){
            Text(s.track.takeIf { it > 0 }?.toString() ?: "–", fontFamily = FontFamily.Monospace, color = Muted)
        }else Cover(s, Modifier.size(if (LocalDensityMode.current) 38.dp else 48.dp), 110)
        Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
            Line(
                s.title,
                color = if (u.current?.id == s.id) LocalAccent.current else Paper,
                bold = true,
            )
            Line(
                detail.ifBlank {
                    (if (!s.available) "Unavailable · " else "") +
                        s.artist.ifBlank { "Unknown artist" } +
                        if (LocalDensityMode.current && s.track > 0) " · #${s.track}" else ""
                },
                color = Muted,
            )
        }
        if (s.duration > 0)
            Text(
                stamp(s.duration),
                color = Muted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        Tool("more", "Options for " + s.title, { u.songMenu(s) })
    }
}

fun Ui.songMenu(s: Song) {
    menu(s.title) {
        if(!s.online && s.available)Action("Library Radio", { radioDesk(s) })
        Action("Start radio", { mixPage("Song radio",s.id) })
        if(s.album.isNotBlank())Action("Play full album", {dialog=null;playOrdered(library.filter{it.available && it.albumKey==s.albumKey}.sortedWith(compareBy({it.disc},{it.track},{it.title})))})
        Action("Play next", { queue(listOf(s), true) })
        Action("Add to queue", { queue(listOf(s)) })
        Action(
            if (s.id in c.arr("favorites").strings()) "Remove favorite" else "Add to favorites",
            {
                lib.toggle("favorites", s.id)
                dialog = null
            },
        )
        Action("Add to playlist", { chooseList(listOf(s.id)) })
        Action(
            "Go to album",
            { openGroup("Albums", s.albumKey, s.album.ifBlank { "Unknown album" }) },
        )
        Action(
            "Go to artist",
            { openGroup("Artists", s.artist, s.artist.ifBlank { "Unknown artist" }) },
        )
        Action("Track details & artwork", { trackDetails(s) })
    }
}

fun Ui.trackDetails(s: Song) {
    menu("Track details") {
        Cover(s, Modifier.fillMaxWidth().height(160.dp), 360)
        Heading(s.title)
        Hint(listOf(s.artist, s.album, s.year).filter { it.isNotBlank() }.joinToString(" · "))
        Hint(
            listOf(
                    s.path.ifBlank { s.uri },
                    s.mime,
                    if (s.duration > 0) stamp(s.duration) else "",
                    s.bits.toLongOrNull()?.let { "${it/1000} kbps" }.orEmpty(),
                    s.rate.toLongOrNull()?.let { "$it Hz" }.orEmpty(),
                )
                .filter { it.isNotBlank() }
                .joinToString("\n")
        )
        Action(
            "Choose artwork from phone",
            {
                getImage { file ->
                    val e = c.obj("edits").obj(s.id)
                    e.put("art", file)
                    lib.mapSet("edits", s.id, e)
                    dialog = null
                }
            },
        )
        Action(
            "Find artwork and metadata",
            {
                query = (s.artist + " " + s.title).trim()
                tab("Search")
                if (!c.optBoolean("online")) lib.set("online", true)
            },
        )
        Action(
            "Restore file artwork",
            {
                val e = c.obj("edits").obj(s.id)
                e.remove("art")
                lib.mapSet("edits", s.id, e)
                dialog = null
            },
        )
        if (c.obj("edits").has(s.id))
            Action(
                "Clear saved corrections",
                {
                    lib.mapSet("edits", s.id, null)
                    dialog = null
                },
            )
    }
}

val categories =
    listOf(
        "Songs",
        "Albums",
        "Artists",
        "Album artists",
        "Genres",
        "Folders",
        "Favorites",
        "Recently added",
        "Recently played",
        "Most played",
        "Never played",
    )

fun groupKey(s: Song, kind: String) =
    when (kind) {
        "Albums" -> s.albumKey
        "Artists" -> s.artist
        "Album artists" -> s.albumArtist.ifBlank { s.artist }
        "Genres" -> s.genre
        else -> ""
    }

fun Ui.ordered(s: List<Song>, kind: String): List<Song> {
    val hist = c.obj("history")
    val fav = c.arr("favorites").strings().toSet()
    val sort = c.optString("sort", "Title")
    val list =
        when (kind) {
            "Favorites" -> s.filter { it.id in fav }
            "Recently played",
            "Most played" -> s.filter { hist.has(it.id) }
            "Never played" -> s.filter { !hist.has(it.id) }
            else -> s
        }
    val sorted =
        when (kind) {
            "Recently added" -> list.sortedByDescending { it.added }
            "Recently played" -> list.sortedByDescending { hist.obj(it.id).optLong("at") }
            "Most played" -> list.sortedByDescending { hist.obj(it.id).optInt("count") }
            "Albums" -> list.sortedWith(compareBy({ it.disc }, { it.track }, { it.title }))
            else ->
                when (sort) {
                    "Artist" -> list.sortedBy { fold(it.artist) }
                    "Duration" -> list.sortedBy { it.duration }
                    "Added" -> list.sortedBy { it.added }
                    else -> list.sortedBy { fold(it.title) }
                }
        }
    return if (c.optBoolean("reverse")) sorted.reversed() else sorted
}

@Composable
fun LibraryScreen(u: Ui) {
    val page = u.page
    val sub = page.name == "Collection"
    val kind = if (sub) page.kind else u.group
    val lists = u.c.obj("lists")
    val pl = lists.obj(page.key)
    val local = u.library.filter { !it.online }
    val groupMode = !sub && kind in listOf("Albums", "Artists", "Album artists", "Genres")
    val folder = kind == "Folders"
    val folderKey = if (sub) page.key else ""
    val root = folderKey.substringBefore('|')
    val prefix = folderKey.substringAfter('|', "")
    val folderSongs =
        if (folder && sub)
            local.filter { it.root == root && (prefix.isEmpty() || it.path.startsWith("$prefix/")) }
        else emptyList()
    val groups =
        when {
            groupMode -> local.groupBy { groupKey(it, kind) }
            folder && !sub -> local.groupBy { it.root + "|" }
            folder ->
                folderSongs
                    .filter { it.folder != prefix }
                    .groupBy {
                        root +
                            "|" +
                            (if (prefix.isEmpty()) "" else "$prefix/") +
                            it.path
                                .removePrefix(if (prefix.isEmpty()) "" else "$prefix/")
                                .substringBefore('/')
                    }
            else -> emptyMap()
        }
    val visible =
        when {
            kind == "Playlist" -> u.playlistTracks(pl)
            groupMode || (folder && !sub) -> emptyList()
            folder -> u.ordered(folderSongs.filter { it.folder == prefix }, "Songs")
            sub && kind=="Albums" -> local.filter{it.albumKey==page.key}.sortedWith(compareBy({it.disc},{it.track},{it.title}))
            sub && kind in listOf("Artists", "Album artists", "Genres") ->
                u.ordered(local.filter { groupKey(it, kind) == page.key }, kind)
            else -> u.ordered(local, kind)
        }
    var albumQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val albumSort=u.c.optString("albumOrder","Title")
    val columns=u.c.optInt("albumColumns",2).coerceIn(2,3)
    val entries=remember(groups,kind,albumQuery,albumSort){
        if(kind!="Albums" || !groupMode)groups.entries.sortedBy{it.key.lowercase()}
        else groups.entries.filter{albumQuery.isBlank() || fold(it.key).contains(fold(albumQuery))}.let{matches->
            when(albumSort){
                "Artist"->matches.sortedBy{fold(it.key)}
                "Newest"->matches.sortedByDescending{entry->entry.value.maxOf{it.added}}
                else->matches.sortedBy{fold(it.value.first().album)}
            }
        }
    }
    val label = if (sub) page.label else "Your library"
    val availableAlbums = remember(u.library) {
        local.filter { it.available && it.album.isNotBlank() && it.uri.isNotBlank() }.groupBy { it.albumKey }
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 18.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sub) Heading(label, Modifier.weight(1f))
                else {
                    val albumCount = availableAlbums.size
                    Line(if (albumCount == 1) "1 album" else "$albumCount albums", Modifier.weight(1f), Muted)
                    if (albumCount > 0) TextButton({
                        val pool = availableAlbums.keys.filter { it != u.current?.albumKey }
                        val key = pool.randomOrNull() ?: availableAlbums.keys.first()
                        val album = availableAlbums.getValue(key)
                        u.openGroup("Albums", key, album.first().album)
                    }) {
                        Glyph("shuffle", null, Modifier.size(18.dp), LocalAccent.current)
                        Spacer(Modifier.width(6.dp))
                        Text("Surprise me")
                    }
                }
                if (sub)
                    Tool(
                        "plus",
                        "Pin or unpin collection",
                        {
                            u.pin(kind, page.key, label)
                            u.say("Pins updated")
                        },
                    )
                Tool(
                    "settings",
                    "Sort and view",
                    {
                        u.menu("Library view") {
                            Pills(
                                listOf("Title", "Artist", "Duration", "Added"),
                                u.c.optString("sort", "Title"),
                            ) {
                                u.lib.set("sort", it)
                            }
                            Toggle("Reverse order", u.c.optBoolean("reverse")) {
                                u.lib.set("reverse", it)
                            }
                            Toggle("Album grid", u.c.optBoolean("grid", true)) {
                                u.lib.set("grid", it)
                            }
                        }
                    },
                )
            }
        }
        if (!sub) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        listOf("Albums","Artists","Songs","Playlists").forEach { label ->
                            val active = u.group == label
                            Column(Modifier.clickable { if(label=="Playlists")u.nav(Page("Playlists")) else u.group=label }.padding(vertical=10.dp)) {
                                Text(label, fontSize=13.sp, color=if(active)Paper else Muted,fontWeight=FontWeight.Bold)
                                Box(Modifier.padding(top=5.dp).height(2.dp).width(26.dp).background(if(active)LocalAccent.current else Color.Transparent))
                            }
                        }
                    }
                }
                TextButton({
                    u.menu("Library views") {
                        categories.forEach { view ->
                            Action(view, { u.group = view; u.dialog = null })
                        }
                    }
                }, contentPadding = PaddingValues(horizontal = 4.dp)) { Glyph("down","All views",Modifier.size(18.dp),Paper) }
            }
            if (u.group !in listOf("Songs", "Albums", "Artists")) Heading(u.group)
        }
        if(groupMode && kind=="Albums")item{
            OutlinedTextField(albumQuery,{albumQuery=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Find an album or artist")})
            Row(verticalAlignment=Alignment.CenterVertically){
                Caps("${entries.size} albums",Modifier.weight(1f))
                TextButton({u.menu("Sort albums"){listOf("Title","Artist","Newest").forEach{order->Action(order,{u.lib.set("albumOrder",order);u.dialog=null})}}}){Text(albumSort)}
                TextButton({u.lib.set("grid",true);u.lib.set("albumColumns",if(columns==2)3 else 2)}){Text(if(columns==2)"Compact grid" else "Large grid")}
            }
            if(entries.isEmpty() && albumQuery.isNotBlank())TextButton({albumQuery=""}){Text("Clear album search")}
        }
        if (kind == "Playlist")
            item {
                PlaylistCover(u,pl,Modifier.size(140.dp))
                if(pl.has("rule"))Hint("Smart playlist · refreshes daily")
                else TextButton({u.nav(Page("Bulk playlist",key=page.key))}){Text("Edit tracks")}
                TextButton({ u.playlistMenu(page.key) }) { Text("Manage playlist") }
            }
        if(sub && kind=="Albums" && visible.isNotEmpty())item{
            val album=visible.sortedWith(compareBy({it.disc},{it.track},{it.title}))
            val featured=album.firstOrNull{it.art.isNotEmpty()} ?: album.first()
            val tone = lerp(sleeveColor(featured, LocalAccent.current), LocalPanel.current, .78f)
            Row(Modifier.fillMaxWidth().clip(Frame).background(tone).border(1.dp, Edge, Frame).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Cover(featured, Modifier.fillMaxWidth(.44f).aspectRatio(1f), 540, 12)
                Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(featured.albumArtist.ifBlank { featured.artist }, color = Paper, fontSize = 18.sp,
                        fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(featured.year, featured.genre, trackCount(album.size), stamp(album.sumOf { it.duration }))
                        .filter { it.isNotBlank() }.joinToString(" · "), color = Paper, fontSize = 13.sp)
                    PlayerButton({ u.playOrdered(album.filter { it.available }) }, enabled = album.any { it.available },
                        contentPadding = PaddingValues(horizontal = 14.dp), shape = Round) {
                            Glyph("play", null, Modifier.size(18.dp), LocalContentColor.current)
                            Spacer(Modifier.width(5.dp))
                            Text("Play album")
                        }
                }
            }
            }
        if (sub && kind in listOf("Albums", "Artists", "Album artists")) item {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                if (kind == "Albums") TextButton({ u.albumArtwork(visible) }) { Text("Artwork") }
                visible.firstOrNull { it.available }?.let { seed ->
                    TextButton({ u.radioDesk(seed) }) { Text("Start radio") }
                    TextButton({ u.queue(visible, true) }) { Text("Play next") }
                }
            }
        }
        if(sub && kind in listOf("Artists","Album artists"))item { ArtistReleases(u,visible) }
        if (groups.isEmpty() && visible.isEmpty())
            item {
                Hint(
                    if (local.isEmpty()) "Add a music folder to fill your library."
                    else "No tracks in this collection yet."
                )
                if (local.isEmpty()) PlayerButton({ u.pickFolder() }, shape = Round) { Text("Choose folder") }
            }

        if (groupMode && kind == "Albums" && u.c.optBoolean("grid", true))
            items(entries.chunked(columns)) { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (key, ss) ->
                        val s = ss.firstOrNull{it.art.isNotBlank()} ?: ss.first()
                        Column(
                            Modifier.weight(1f)
                                .clickable {
                                    u.openGroup(kind, key, s.album.ifBlank { "Unknown album" })
                                }
                                .padding(bottom = 12.dp)
                        ) {
                            Cover(s, Modifier.fillMaxWidth().aspectRatio(1f), 420, 2)
                            Spacer(Modifier.height(6.dp))
                            Line(s.album.ifBlank { "Unknown album" }, bold = true)
                            Line(s.albumArtist.ifBlank { s.artist }, color = Muted)
                        }
                    }
                    repeat(columns-pair.size){Spacer(Modifier.weight(1f))}
                }
            }
        else
            items(entries) { (key, ss) ->
                val name =
                    if (folder)
                        key.substringAfter('|').substringAfterLast('/').ifBlank {
                            android.net.Uri.decode(key.substringBefore('|').substringAfterLast('/'))
                        }
                    else if (kind == "Albums") ss.first().album else key
                val title = name.ifBlank { "Unknown" }
                Row(Modifier.fillMaxWidth().clickable { u.openGroup(kind, key, title) }
                    .padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (folder) Box(Modifier.size(52.dp).background(LocalPanel.current, Round),
                        contentAlignment = Alignment.Center) { Glyph("folder", null, Modifier.size(24.dp), LocalAccent.current) }
                    else Cover(ss.firstOrNull { it.art.isNotBlank() } ?: ss.first(), Modifier.size(52.dp), 150,
                        if (kind == "Artists" || kind == "Album artists") 26 else 12)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Line(title, bold = true)
                        Line(trackCount(ss.size), color = Muted)
                    }
                    Tool("queue", "Queue $title", { u.queue(ss.filter { it.available }) })
                }
            }
        if (visible.isNotEmpty())
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Caps(trackCount(visible.size), Modifier.weight(1f))
                    TextButton({
                        u.play(visible, visible.first())
                        u.p?.shuffleModeEnabled = false
                    }) {
                        Text("Play all")
                    }
                    TextButton({
                        if(u.c.optBoolean("smartShuffle",true)){
                            val history=u.c.obj("history")
                            val recent=visible.filter{System.currentTimeMillis()-history.obj(it.id).optLong("at")<86400000L}.map{it.id}.toSet()
                            val order=smartOrder(visible,recent)
                            order.firstOrNull()?.let{u.p?.shuffleModeEnabled=false;u.play(order,it)}
                        }else{u.play(visible, visible.random());u.p?.shuffleModeEnabled=true}
                    }) {
                        Text("Shuffle")
                    }
                }
            }
        itemsIndexed(visible) { i, s ->
            if(sub && kind=="Albums" && (visible.firstOrNull()==s || visible.getOrNull(i-1)?.disc!=s.disc) && visible.last().disc>1)
                Caps("Disc ${s.disc.coerceAtLeast(1)}",Modifier.padding(vertical=8.dp))
            SongRow(u,s,visible,trackNumber=sub && kind=="Albums")
            if (kind == "Playlist" && !pl.has("rule"))
                Row {
                    TextButton({ if (i > 0) u.moveList(page.key, i, i - 1) }, enabled = i > 0) {
                        Text("Move up")
                    }
                    TextButton({ u.removeFromList(page.key, i) }) { Text("Remove") }
                }
        }
    }
}

fun Ui.moveList(id: String, from: Int, to: Int) =
    lib.updateList(id) {
        val a = it.arr("ids").strings().toMutableList()
        if (from in a.indices && to in a.indices) a.add(to, a.removeAt(from))
        it.put("ids", JSONArray(a))
    }

fun Ui.removeFromList(id: String, index: Int) =
    lib.updateList(id) {
        val a = it.arr("ids")
        a.remove(index)
    }

fun Ui.playlistMenu(id: String) {
    val list = c.obj("lists").obj(id)
    menu(list.str("name")) {
        if(list.has("rule"))Action("Edit smart rules",{smartPlaylist(id)})
        Action("Design playlist cover",{coverDesigner(id)})
        Action("Add launcher shortcut",{pinLauncher("playlist",id,list.str("name"));dialog=null})
        Action("Add playlist widget",{pinCollectionWidget("playlist",id,list.str("name"));dialog=null})
        Action("Move to folder",{playlistFolder(id)})
        val pinned=id in c.arr("pinnedPlaylists").strings()
        Action(if(pinned)"Unpin from Home" else "Pin to Home",{lib.toggle("pinnedPlaylists",id);dialog=null})
        Action(
            "Rename",
            {
                ask("Playlist name", list.str("name")) { name ->
                    lib.updateList(id) { it.put("name", name) }
                    if (page.kind == "Playlist") {
                        stack.removeAt(stack.lastIndex)
                        openGroup("Playlist", id, name)
                    }
                }
            },
        )
        Action(
            "Duplicate",
            {
                val copy = lib.playlist(list.str("name") + " copy",list.arr("ids").strings(),list.str("cover"))
                lib.updateList(copy) { target ->
                    listOf("rule","coverLayout","coverColor").forEach { key ->
                        if(list.has(key))target.put(key,list.get(key))
                    }
                }
                dialog = null
            },
        )
        Action(
            "Choose cover",
            {
                getImage { file ->
                    lib.updateList(id) { it.put("cover", file) }
                    dialog = null
                }
            },
        )
        Action(
            "Export M3U",
            {
                val songs = playlistTracks(list)
                export(list.str("name") + ".m3u") { out ->
                    out.bufferedWriter().use { w ->
                        w.appendLine("#EXTM3U")
                        songs.forEach { s ->
                            w.appendLine("#EXTINF:${s.duration/1000},${s.artist} - ${s.title}")
                            w.appendLine(if (s.online) s.uri else s.path)
                        }
                    }
                }
                dialog = null
            },
        )
        Action(
            "Delete playlist",
            {
                menu("Delete playlist?") {
                    Action(
                        "Delete " + list.str("name"),
                        {
                            lib.mapSet("lists", id, null)
                            tab("Playlists")
                        },
                    )
                }
            },
        )
    }
}

@Composable
fun Playlists(u: Ui) {
    val lists = u.c.obj("lists")
    var folder by remember { mutableStateOf("All playlists") }
    LazyColumn {
        item {
            Row(verticalAlignment=Alignment.CenterVertically){
                Line("${lists.length()} playlists", Modifier.weight(1f), Muted)
                FilledIconButton({u.ask("Playlist name"){u.lib.playlist(it,emptyList())}}){Glyph("plus","Create playlist",Modifier.size(20.dp),Ink)}
                Tool("more","Playlist tools",{u.menu("Playlist tools"){
                    Action("New smart playlist",{u.smartPlaylist()})
                    Action("Playlist overlap",{u.nav(Page("Playlist overlap"))})
                }})
            }
            val favorites = u.c.arr("favorites").strings().mapNotNull(u::find).filter { it.available }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).consoleSurface().clickable { u.openGroup("Favorites", "", "Liked songs") }
                .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph("heart", null, Modifier.size(38.dp), LocalAccent.current)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Liked songs", color = Paper, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(trackCount(favorites.size), color = Muted, fontSize = 13.sp)
                }
                if (favorites.isNotEmpty()) IconButton({ u.playOrdered(favorites.shuffled()) },
                    Modifier.background(Ink, CircleShape)) { Glyph("shuffle", "Shuffle liked songs", Modifier.size(23.dp), Paper) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Smart playlist" to "settings", "Mix Builder" to "lists").forEach { (name, icon) ->
                    Column(Modifier.weight(1f).clip(Round).background(LocalPanel.current)
                        .clickable { if (icon == "settings") u.smartPlaylist() else u.nav(Page("Mix Builder")) }
                        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Glyph(icon, null, Modifier.size(24.dp), LocalAccent.current)
                        Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (u.c.arr("playlistFolders").length() > 0) Pills(listOf("All playlists")+u.c.arr("playlistFolders").strings(),folder){folder=it}

            Row {

                TextButton({
                    u.import(arrayOf("*/*")) { uri ->
                        u.task {
                            val (ids, missing) =
                                withContext(Dispatchers.IO) {
                                    val lines =
                                        u.lib
                                            .text(uri.toString())
                                            .lineSequence()
                                            .map { it.trim().removePrefix("\uFEFF") }
                                            .filter { it.isNotEmpty() && !it.startsWith('#') }
                                            .toList()
                                    val songs = u.lib.songs.value.values.toList()
                                    val pairs = lines.map { it to resolvePlaylistLine(it, songs) }
                                    pairs.mapNotNull { it.second?.id } to
                                        pairs.filter { it.second == null }.map { it.first }
                                }
                            u.lib.playlist("Imported playlist", ids)
                            u.menu("Playlist imported") {
                                Hint("${ids.size} matched · ${missing.size} need relinking")
                                missing.forEach { Hint(it) }
                            }
                        }
                    }
                }) {
                    Text("Import M3U")
                }
            }
        }
        if (lists.length() == 0)
            item { Hint("Create a playlist or import an M3U from your music folder.") }
        items(lists.keys().asSequence().filter { folder=="All playlists" || lists.obj(it).str("folder")==folder }.toList()) { id ->
            val pl = lists.obj(id)
            val count = u.playlistTracks(pl).size
            Row(
                Modifier.fillMaxWidth()
                    .clickable { u.openGroup("Playlist", id, pl.str("name")) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylistCover(u,pl,Modifier.size(68.dp).clip(Round))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Line(pl.str("name"), bold = true)
                    Line(listOf("$count tracks",if(pl.has("rule")) "Smart" else "",pl.str("folder")).filter{it.isNotBlank()}.joinToString(" · "), color = Muted)
                }
                Tool("more", "Playlist options", { u.playlistMenu(id) })
            }
        }
    }
}
