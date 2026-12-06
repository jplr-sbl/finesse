package dev.player

import android.content.*
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.media3.common.Player
import androidx.media3.session.*
import java.io.*
import kotlinx.coroutines.*
import org.json.*

class MainActivity : ComponentActivity() {
    private lateinit var connection:
        com.google.common.util.concurrent.ListenableFuture<MediaController>

    private val mediaChanges=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){(application as PlayerApp).lib.scan()}
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        enableEdgeToEdge()
        registerReceiver(mediaChanges,IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addDataScheme("file")
        })
        shortcut=intent.data?.takeIf{it.scheme=="player"}
        connection =
            MediaController.Builder(
                    this,
                    SessionToken(this, ComponentName(this, Playback::class.java)),
                )
                .buildAsync()
        setContent { App(this, (application as PlayerApp).lib) }
    }

    var shortcut by mutableStateOf<Uri?>(null)
        private set

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        shortcut=intent.data?.takeIf{it.scheme=="player"}
    }

    override fun onResume() {
        super.onResume()
        (application as PlayerApp).lib.scan()
    }

    fun consumeShortcut(){shortcut=null}

    override fun onDestroy() {
        unregisterReceiver(mediaChanges)
        MediaController.releaseFuture(connection)
        super.onDestroy()
    }
}

data class Page(
    val name: String,
    val kind: String = "",
    val key: String = "",
    val label: String = "",
)

val mainTabs = listOf("Home", "Library", "Search", "Playlists")

class Ui(
    val activity: MainActivity,
    val lib: Library,
    val scope: CoroutineScope,
    val cfg: State<JSONObject>,
    val data: State<Map<String, Song>>,
) {
    val c
        get() = cfg.value

    var library by mutableStateOf<List<Song>>(emptyList())
    var stack = mutableStateListOf(Page(c.optString("start", "Home")))
    val page
        get() = stack.last()

    var dialog by mutableStateOf<(@Composable () -> Unit)?>(null)
    var dialogTitle by mutableStateOf("")
    val snack = SnackbarHostState()
    var ambiguous by mutableStateOf(emptySet<String>())
    var query by mutableStateOf("")
    var group by mutableStateOf("Songs")
    var replaceRoot: String? = null
    var pickFolder: () -> Unit = {}
    var getImage: (((String) -> Unit) -> Unit) = {}
    var export: ((String, (OutputStream) -> Unit) -> Unit) = { _, _ -> }
    var import: ((Array<String>, (Uri) -> Unit) -> Unit) = { _, _ -> }
    var selected = mutableStateListOf<String>()
    var service by mutableStateOf<Playback?>(null)
    val p
        get() = service?.player

    var ticker by mutableIntStateOf(0)
    var current by mutableStateOf<Song?>(null)
    val all
        get() = data.value

    fun find(id: String) = all[id]?.let { lib.shown(it) }

    fun nav(v: Page) {
        dialog = null
        selected.clear()
        stack.add(v)
    }

    fun tab(name: String) {
        dialog = null
        selected.clear()
        stack.clear()
        stack.add(Page(name))
    }

    fun back() {
        if (dialog != null) dialog = null
        else if (selected.isNotEmpty()) selected.clear()
        else if (stack.size > 1) stack.removeAt(stack.lastIndex) else tab("Home")
    }

    fun menu(title: String, body: @Composable () -> Unit) {
        dialogTitle = title
        dialog = body
    }

    fun say(s: String, action: String? = null, undo: () -> Unit = {}) {
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            if (
                snack.showSnackbar(s, action, duration = SnackbarDuration.Short) ==
                    SnackbarResult.ActionPerformed
            )
                undo()
        }
    }

    fun task(work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
            } catch (e: Exception) {
                say(e.message ?: "Could not complete action")
            }
        }
    }

    fun ask(title: String, initial: String = "", accept: (String) -> Unit) {
        menu(title) {
            var value by remember(title) { mutableStateOf(initial) }
            OutlinedTextField(
                value,
                { value = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(title) },
            )
            Button(
                {
                    if (value.isNotBlank()) {
                        dialog = null
                        accept(value.trim())
                    }
                },
                Modifier.fillMaxWidth().padding(top = 10.dp),
            ) {
                Text("Save")
            }
        }
    }

    fun play(list: List<Song>, start: Song) {
        val player = p ?: return say("Starting the playback service. Tap again in a moment.")
        if (!start.available) return say("Reconnect the music folder to play this file")
        if (start.online && c.optBoolean("wifiOnly") && !wifi(activity))
            return say("Connect to Wi-Fi to stream")
        val tracks = list.filter { it.available && it.uri.isNotBlank() }
        val i = tracks.indexOfFirst { it.id == start.id }
        if (i < 0) return
        service?.albumQueue=false
        service?.radioSeed=null
        player.setMediaItems(tracks.map { it.item() }, i, 0L)
        player.prepare()
        player.play()
    }

    fun pause() {
        p?.let {
            if (it.isPlaying) it.pause()
            else {
                it.prepare()
                it.play()
            }
        }
    }

    fun queue(songs: List<Song>, next: Boolean = false) {
        val player = p ?: return
        val items = songs.filter { it.available && it.uri.isNotEmpty() }.map { it.item() }
        if (items.isEmpty()) return
        if (next)
            player.addMediaItems(
                (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount),
                items,
            )
        else player.addMediaItems(items)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        val message = if(next) "Up next · " else "Added to queue · "
        say(message + (items.singleOrNull()?.mediaMetadata?.title ?: "${items.size} tracks"),"Undo") {
            for(i in player.mediaItemCount-1 downTo 0){
                if(items.any{it === player.getMediaItemAt(i)})player.removeMediaItem(i)
            }
        }
        dialog = null
    }

    fun chooseList(ids: List<String>) {
        menu("Add to playlist") {
            Action(
                "Create playlist",
                {
                    ask("Playlist name") {
                        lib.playlist(it, ids)
                        say("Playlist created")
                    }
                },
            )
            val lists = c.obj("lists")
            lists.keys().forEach { k ->
                Action(
                    lists.obj(k).str("name"),
                    {
                        lib.updateList(k) {
                            it.put("ids", JSONArray(it.arr("ids").strings() + ids))
                        }
                        dialog = null
                        say("Added to playlist")
                    },
                )
            }
        }
    }

    fun handleLink(url: String) {
        if (!url.startsWith("https://")) return
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { say("No app can open this link") }
    }

    fun pin(kind: String, key: String, label: String) {
        val v = JSONObject().put("kind", kind).put("key", key).put("label", label).toString()
        lib.toggle("pins", v)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun App(activity: MainActivity, lib: Library) {
    val cfg = lib.config.collectAsState()
    val db = lib.songs.collectAsState()
    val scope = rememberCoroutineScope()
    val u = remember { Ui(activity, lib, scope, cfg, db) }
    val service by Playback.active.collectAsState()
    val error by Playback.notice.collectAsState()
    LaunchedEffect(error) {
        if (error.isNotBlank()) {
            u.say(error)
            Playback.notice.value = ""
        }
    }
    val edits = cfg.value.obj("edits").toString()
    val shown = remember(db.value, edits) { db.value.values.map { lib.shown(it) } }
    SideEffect {
        u.library = shown
        u.service = service
    }
    LaunchedEffect(service, shown) {
        val p = service?.player ?: return@LaunchedEffect
        while (true) {
            u.current =
                p.currentMediaItem?.let { item ->
                    u.find(item.mediaId)
                        ?: Song(
                            item.mediaId,
                            item.mediaMetadata.title.toString(),
                            item.mediaMetadata.artist?.toString().orEmpty(),
                            art = item.mediaMetadata.artworkUri?.toString().orEmpty(),
                        )
                }
            u.ticker++
            delay(450)
        }
    }
    val root =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            if (uri != null)
                runCatching {
                        activity.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                        lib.addRoot(uri, u.replaceRoot)
                    }
                    .onFailure { u.say("Could not retain folder access") }
            u.replaceRoot = null
        }
    var onImage by remember { mutableStateOf<((String) -> Unit)?>(null) }
    val image =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                u.task {
                    val path =
                        withContext(Dispatchers.IO) {
                            activity.contentResolver.openInputStream(uri)!!.use {
                                val stream = ByteArrayOutputStream()
                                val buffer = ByteArray(8192)
                                while (true) {
                                    val n = it.read(buffer)
                                    if (n < 0) break
                                    require(stream.size() + n <= 12_000_000) {
                                        "Image exceeds 12 MB"
                                    }
                                    stream.write(buffer, 0, n)
                                }
                                val bytes = stream.toByteArray()
                                lib.cacheCover("custom-" + System.nanoTime(), bytes)
                            }
                        }
                    onImage?.invoke(path)
                }
        }
    var onWrite by remember { mutableStateOf<((OutputStream) -> Unit)?>(null) }
    val writer =
        rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
            if (uri != null)
                u.task {
                    withContext(Dispatchers.IO) {
                        activity.contentResolver.openOutputStream(uri, "wt")!!.use {
                            onWrite?.invoke(it)
                        }
                    }
                    u.say("Export saved")
                }
        }
    var onRead by remember { mutableStateOf<((Uri) -> Unit)?>(null) }
    val reader =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) onRead?.invoke(uri)
        }
    SideEffect {
        u.pickFolder = { root.launch(null) }
        u.getImage = { cb ->
            onImage = cb
            image.launch(arrayOf("image/*"))
        }
        u.export = { name, cb ->
            onWrite = cb
            writer.launch(name)
        }
        u.import = { types, cb ->
            onRead = cb
            reader.launch(types)
        }
    }
    val shortcut=activity.shortcut
    LaunchedEffect(shortcut,u.library.isNotEmpty(),u.service){
        if(shortcut!=null && u.library.isNotEmpty() && u.p!=null){
            when(shortcut.host){
                "daily" -> { val songs=u.daily().map{it.song};u.playOrdered(songs);u.mixPage("Daily mix") }
                "playlist" -> shortcut.lastPathSegment?.let{id->val list=u.c.obj("lists").obj(id);u.playOrdered(u.playlistTracks(list).filter{it.available});u.openGroup("Playlist",id,list.str("name"))}
            }
            activity.consumeShortcut()
        }
    }
    val c = cfg.value
    val theme = c.optString("theme", "Sleeve")
    val colors=c.obj("customColors")
    val accent = parseThemeColor(colors.str("Buttons")) ?: accents[c.optInt("accent", 0).coerceIn(accents.indices)]
    val bg = parseThemeColor(colors.str("Background")) ?: if (theme == "OLED") Color.Black else Bg
    val panel=parseThemeColor(colors.str("Cards")) ?: Panel
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalAccent provides accent,
        LocalPanel provides panel,
        LocalProgress provides (parseThemeColor(colors.str("Progress")) ?: accent),
        LocalCorners provides c.optInt("corners", 12),
        LocalDensityMode provides c.optBoolean("compact", theme == "Studio"),
        LocalDensity provides
            Density(density.density, density.fontScale * c.optDouble("textScale", 1.0).toFloat()),
    ) {
        MaterialTheme(
            colorScheme =
                darkColorScheme(
                    primary = accent,
                    onPrimary = Ink,
                    background = bg,
                    surface = panel,
                    onSurface = Paper,
                    secondary = accent,
                )
        ) {
            BackHandler(
                u.dialog != null ||
                    u.selected.isNotEmpty() ||
                    u.stack.size > 1 ||
                    u.page.name != "Home"
            ) {
                u.back()
            }
            val holder = rememberSaveableStateHolder()
            Box(Modifier.fillMaxSize()){
            Backdrop(u,Modifier.fillMaxSize())
            Scaffold(
                modifier = Modifier.fillMaxSize().systemBarsPadding(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0),
                snackbarHost = { SnackbarHost(u.snack) },
                bottomBar = {
                    Column(Modifier.background(Brush.verticalGradient(listOf(bg.copy(alpha=.80f),bg)))) {
                        if (u.current != null && u.page.name != "Now playing") Mini(u)
                        if (u.page.name in mainTabs) {
                            HorizontalDivider(color = Paper.copy(alpha = .1f))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                mainTabs
                                    .filter { it !in c.arr("hiddenTabs").strings() }
                                    .forEach { tab ->
                                        val active = u.page.name == tab
                                        val tint = if (active) accent else Muted
                                        val indicator by animateDpAsState(if(active)30.dp else 0.dp,label="Selected tab")
                                        Column(
                                            Modifier.weight(1f)
                                                .semantics { selected = active }
                                                .clickable(role = Role.Tab) { u.tab(tab) }
                                                .padding(vertical = 9.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Glyph(
                                                mapOf(
                                                        "Home" to "home",
                                                        "Library" to "library",
                                                        "Search" to "search",
                                                        "Playlists" to "lists",
                                                    )
                                                    .getValue(tab),
                                                null,
                                                Modifier.size(21.dp),
                                                tint,
                                            )
                                            Text(tab, fontSize = 11.sp, color = tint)
                                            Spacer(Modifier.height(3.dp))
                                            Box(Modifier.width(indicator).height(2.dp).background(tint,CircleShape))
                                        }
                                    }
                            }
                        }
                    }
                },
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                    Row(
                        Modifier.fillMaxWidth().height(48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (u.stack.size > 1) Tool("back", if (u.page.name == "Now playing") "Close player" else "Go back", { u.back() })
                        else {
                            Glyph("disk", null, Modifier.size(22.dp), accent)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            if (u.stack.size > 1) u.page.name else "Player",
                            Modifier.weight(1f),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-.8).sp,
                        )
                        if (u.page.name != "Settings")
                            Tool("settings", "Settings", { u.nav(Page("Settings")) })
                    }
                    if (u.selected.isNotEmpty())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Line("${u.selected.size} selected", Modifier.weight(1f))
                            if(u.selected.size==3)TextButton({u.mixSelected()}){Text("Mix")}
                            Tool(
                                "lists",
                                "Add selection to playlist",
                                { u.chooseList(u.selected.toList()) },
                            )
                            Tool(
                                "queue",
                                "Queue selection",
                                {
                                    u.queue(u.selected.mapNotNull(u::find))
                                    u.selected.clear()
                                },
                            )
                            TextButton({ u.selected.clear() }) { Text("Done") }
                        }
                    holder.SaveableStateProvider(u.page.toString()) {
                        when (u.page.name) {
                            "Mix Builder" -> MixDesk(u)
                            "Home" -> Home(u)
                            "Library",
                            "Collection" -> LibraryScreen(u)
                            "Search" -> SearchScreen(u)
                            "Playlists" -> Playlists(u)
                            "Now playing" -> NowPlaying(u)
                            "Queue" -> QueueScreen(u)
                            "Mix" -> MixScreen(u)
                            "Listening recap" -> Recap(u)
                            "Library cleanup" -> Cleanup(u)
                            "Music Map" -> MusicMap(u)
                            "Listen Again" -> ListenAgain(u)
                            "Playlist overlap" -> PlaylistOverlap(u)
                            "Bulk playlist" -> BulkPlaylist(u,u.page.key)
                            "Settings" -> Settings(u)
                            "Album online" -> OnlineAlbum(u)
                        }
                    }
                }
            }
            }
            if (u.dialog != null)
                ModalBottomSheet(onDismissRequest={u.dialog=null},containerColor=LocalPanel.current,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
                    key(u.dialogTitle){
                        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,bottom=18.dp)){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Heading(u.dialogTitle,Modifier.weight(1f))
                                TextButton({u.dialog=null}){Text("Close")}
                            }
                            u.dialog?.invoke()
                        }
                    }
                }
        }
    }
}

@Composable
fun Mini(u: Ui) {
    val s = u.current ?: return
    val tick = u.ticker
    val expanded=u.c.str("miniLayout")=="Expanded"
    val tint = sleeveColor(s,LocalAccent.current).copy(alpha=.70f)
    val player = u.p
    val fraction = ((player?.currentPosition ?: 0L).toFloat() / (player?.duration ?: 1L).coerceAtLeast(1L)).coerceIn(0f,1f)
    Column(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=4.dp).pointerInput(s.id){
        var dy=0f
        detectVerticalDragGestures(onDragStart={dy=0f},onDragEnd={if(dy < -34.dp.toPx())u.nav(Page("Now playing"))}){change,delta->change.consume();dy+=delta}
    }.clip(RoundedCornerShape(10.dp)).background(LocalPanel.current).background(Brush.horizontalGradient(listOf(tint,tint.copy(alpha=.18f))))){
    Row(
        Modifier.fillMaxWidth()
            .clickable { u.nav(Page("Now playing")) }
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(s, Modifier.size(if(expanded)54.dp else 40.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Line(s.title, bold = true)
            Line(s.artist.ifBlank { "Unknown artist" }, color = Muted)
        }
        Tool(if (u.p?.isPlaying == true) "pause" else "play", "Play or pause", { u.pause() })
        if(expanded)when(u.c.optString("miniAction","Queue")){
            "Favorite" -> Tool("heart","Toggle favorite",{u.lib.toggle("favorites",s.id)})
            "Queue" -> Tool("queue","Open queue",{u.nav(Page("Queue"))})
            else -> Tool("next","Next track",{u.p?.seekToNextMediaItem()})
        }else Tool("next","Next track",{u.p?.seekToNextMediaItem()})
    }
    Box(Modifier.fillMaxWidth().height(2.dp).background(Paper.copy(alpha=.16f))){
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(LocalProgress.current))
    }
    }
}
