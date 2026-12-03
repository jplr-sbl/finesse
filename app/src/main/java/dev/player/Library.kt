package dev.player

import android.app.Application
import android.content.*
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.util.AtomicFile
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

fun JSONObject.str(key: String) = optString(key, "")

fun JSONArray.strings() = (0 until length()).map { getString(it) }

fun JSONObject.obj(key: String) = optJSONObject(key) ?: JSONObject()

fun JSONObject.arr(key: String) = optJSONArray(key) ?: JSONArray()

fun Song.json() =
    JSONObject().apply {
        listOf(
                "id" to id,
                "title" to title,
                "artist" to artist,
                "album" to album,
                "uri" to uri,
                "root" to root,
                "path" to path,
                "albumArtist" to albumArtist,
                "genre" to genre,
                "year" to year,
                "art" to art,
                "lyrics" to lyrics,
                "lrc" to lrc,
                "recording" to recording,
                "rate" to rate,
                "bits" to bits,
                "mime" to mime,
            )
            .forEach { (k, v) -> put(k, v) }
        put("track", track)
        put("disc", disc)
        put("duration", duration)
        put("stamp", stamp)
        put("added", added)
        put("online", online)
        put("available", available)
    }

fun JSONObject.song() =
    Song(
        str("id"),
        str("title"),
        str("artist"),
        str("album"),
        str("uri"),
        str("root"),
        str("path"),
        str("albumArtist"),
        str("genre"),
        optInt("track"),
        optInt("disc"),
        str("year"),
        optLong("duration"),
        str("art"),
        str("lyrics"),
        str("lrc"),
        str("recording"),
        str("rate"),
        str("bits"),
        str("mime"),
        optLong("added"),
        optLong("stamp"),
        optBoolean("online"),
        optBoolean("available", true),
    )

class PlayerApp : Application() {
    lateinit var lib: Library

    override fun onCreate() {
        super.onCreate()
        lib = Library(this)
        lib.start()
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_REMOVED)
                addAction(Intent.ACTION_MEDIA_EJECT)
                addDataScheme("file")
            }
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    lib.scan()
                }
            },
            filter,
        )
    }
}

class SongDb(ctx: Context) : SQLiteOpenHelper(ctx, "tracks.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE songs(id TEXT PRIMARY KEY, data TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}
}

data class Entry(
    val doc: String,
    val name: String,
    val type: String,
    val modified: Long,
    val size: Long,
)

class Library(val ctx: Context) {
    val audioScanRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    val audioScanPaused=MutableStateFlow(false)
    val audioScanProgress = MutableStateFlow("")
    val scanSummary = MutableStateFlow("")
    private val database = SongDb(ctx)
    val prefs = ctx.getSharedPreferences("player", Context.MODE_PRIVATE)
    val songs = MutableStateFlow<Map<String, Song>>(emptyMap())
    val config = MutableStateFlow(JSONObject(prefs.getString("config", "{}")!!))
    val progress = MutableStateFlow("")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanning = java.util.concurrent.atomic.AtomicBoolean(false)
    private val changedFolders=java.util.concurrent.ConcurrentHashMap<String,Long>()
    private val fullScan=java.util.concurrent.atomic.AtomicBoolean(false)
    private val pending = java.util.concurrent.atomic.AtomicBoolean(false)
    private val initialized = CompletableDeferred<Unit>()
    val artDir = File(ctx.filesDir, "covers").apply { mkdirs() }

    fun start() {
        scope.launch {
            val initial = linkedMapOf<String, Song>()
            database.readableDatabase.rawQuery("SELECT data FROM songs", null).use { cur ->
                while (cur.moveToNext()) {
                    val s = JSONObject(cur.getString(0)).song()
                    initial[s.id] = s
                }
            }
            synchronized(this@Library) { songs.value = initial }
            initialized.complete(Unit)
            scan()
        }
    }

    @Synchronized
    fun edit(block: (JSONObject) -> Unit) {
        val next = JSONObject(config.value.toString())
        block(next)
        prefs.edit().putString("config", next.toString()).apply()
        config.value = next
    }

    fun set(k: String, v: Any) = edit { it.put(k, v) }

    fun mapSet(k: String, id: String, v: Any?) = edit {
        val m = it.obj(k)
        m.put(id, v)
        it.put(k, m)
    }

    fun toggle(k: String, id: String) = edit {
        val a = it.arr(k).strings().toMutableList()
        if (!a.remove(id)) a.add(id)
        it.put(k, JSONArray(a))
    }

    fun played(id: String) = edit {
        val m = it.obj("history")
        val h = m.obj(id)
        h.put("count", h.optInt("count") + 1)
        h.put("at", System.currentTimeMillis())
        m.put(id, h)
        it.put("history", m)
    }

    fun shown(s: Song, c: JSONObject = config.value): Song {
        val o = c.obj("edits").obj(s.id)
        return s.copy(
            title = o.optString("title", s.title),
            artist = o.optString("artist", s.artist),
            album = o.optString("album", s.album),
            genre = o.optString("genre", s.genre),
            albumArtist = o.optString("albumArtist", s.albumArtist),
            year = o.optString("year", s.year),
            disc = o.optInt("disc", s.disc),
            track = o.optInt("track", s.track),
            art = o.optString("art", s.art),
            recording = o.optString("recording", s.recording),
        )
    }

    @Synchronized
    fun save(batch: Collection<Song>) {
        if (batch.isEmpty()) return
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            db.compileStatement("INSERT OR REPLACE INTO songs VALUES(?,?)").use { sql ->
                batch.forEach { s ->
                    sql.bindString(1, s.id)
                    sql.bindString(2, s.json().toString())
                    sql.executeInsert()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        songs.value = songs.value.toMutableMap().apply { batch.forEach { put(it.id, it) } }
    }

    fun addRoot(uri: Uri, replace: String? = null) {
        edit { c ->
            val roots = c.arr("roots").strings().toMutableList()
            if (replace != null) {
                roots.remove(replace)
                val m = c.obj("aliases")
                m.put(uri.toString(), m.optString(replace, replace))
                c.put("aliases", m)
            }
            if (uri.toString() !in roots) roots.add(uri.toString())
            c.put("roots", JSONArray(roots))
        }
        scan()
    }

    fun scan(full:Boolean=false) {
        if(full)fullScan.set(true)
        pending.set(true)
        if (!scanning.compareAndSet(false, true)) return
        scope.launch {
            try {
                initialized.await()
                while (pending.getAndSet(false)) {
                    val before = songs.value
                    val rebuild=fullScan.getAndSet(false)
                    val errors = mutableListOf<String>()
                    config.value.arr("roots").strings().forEach { root ->
                        try {
                            indexRoot(Uri.parse(root),rebuild)
                        } catch (e: Exception) {
                            errors +=
                                "Folder unavailable: " + Uri.decode(root.substringAfterLast('/'))
                            val canonical = config.value.obj("aliases").optString(root, root)
                            save(
                                songs.value.values
                                    .filter { it.root == canonical && it.available }
                                    .map { it.copy(available = false) }
                            )
                        }
                    }
                    val after=songs.value
                    val added=after.values.count{ !it.online && it.available && it.id !in before }
                    val missing=after.values.count{ !it.online && !it.available && before[it.id]?.available==true }
                    val moved=moveSuggestions(after.values).count{!config.value.obj("reconnected").has(it.first.id)}
                    if(added>0 || missing>0 || moved>0 || scanSummary.value.isBlank())
                        scanSummary.value="$added added · $missing newly unavailable · $moved possible moves"
                    progress.value = errors.joinToString("\n")
                }
            } finally {
                scanning.set(false)
                if (pending.get()) scan()
            }
        }
    }

    private fun children(tree: Uri, parent: String): List<Entry> {
        val uri = Docs.buildChildDocumentsUriUsingTree(tree, parent)
        val cols =
            arrayOf(
                Docs.Document.COLUMN_DOCUMENT_ID,
                Docs.Document.COLUMN_DISPLAY_NAME,
                Docs.Document.COLUMN_MIME_TYPE,
                Docs.Document.COLUMN_LAST_MODIFIED,
                Docs.Document.COLUMN_SIZE,
            )
        return (ctx.contentResolver.query(uri, cols, null, null, null)
                ?: error("Folder unavailable"))
            .use { cur ->
                buildList {
                    while (cur.moveToNext()) add(
                        Entry(
                            cur.getString(0),
                            cur.getString(1) ?: "",
                            cur.getString(2) ?: "",
                            cur.getLong(3),
                            cur.getLong(4),
                        )
                    )
                }
            }
    }

    private fun indexRoot(tree: Uri, rebuild:Boolean) {
        val canonical = config.value.obj("aliases").optString(tree.toString(), tree.toString())
        val seen = hashSetOf<String>()
        val visited = hashSetOf<String>()
        val dirs = ArrayDeque<Pair<String, String>>()
        dirs.add(Docs.getTreeDocumentId(tree) to "")
        val batch = mutableListOf<Song>()
        var count = 0
        while (dirs.isNotEmpty()) {
            val (doc, prefix) = dirs.removeFirst()
            if (!visited.add(doc)) continue
            val files = children(tree, doc)
            val folderCover =
                files.firstOrNull {
                    it.name.lowercase() in
                        listOf("cover.jpg", "folder.jpg", "cover.png", "folder.png", "front.jpg")
                }
            val sidecars =
                files
                    .filter { it.name.endsWith(".lrc", true) }
                    .associateBy { it.name.substringBeforeLast('.').lowercase() }
            for (f in files.sortedByDescending { if(it.type==Docs.Document.MIME_TYPE_DIR) it.modified else 0L }) {
                val path = prefix + f.name
                if (f.type == Docs.Document.MIME_TYPE_DIR) {
                    val priorityKey=tree.toString()+"|"+f.doc
                    val prior=changedFolders.put(priorityKey,f.modified)
                    if(!rebuild && prior!=f.modified)dirs.addFirst(f.doc to "$path/") else dirs.addLast(f.doc to "$path/")
                    continue
                }
                if (
                    !f.type.startsWith("audio/") &&
                        f.name.substringAfterLast('.').lowercase() !in
                            setOf(
                                "mp3",
                                "flac",
                                "wav",
                                "aac",
                                "m4a",
                                "ogg",
                                "opus",
                                "wma",
                                "aif",
                                "aiff",
                                "m4b",
                            )
                )
                    continue
                val id =
                    UUID.nameUUIDFromBytes((canonical + "\u0000" + path).toByteArray()).toString()
                seen += id
                val old = songs.value[id]
                val uri = Docs.buildDocumentUriUsingTree(tree, f.doc)
                val mark = f.modified xor f.size
                val lrc =
                    sidecars[f.name.substringBeforeLast('.').lowercase()]
                        ?.let { Docs.buildDocumentUriUsingTree(tree, it.doc).toString() }
                        .orEmpty()
                val folderArt =
                    folderCover
                        ?.let { Docs.buildDocumentUriUsingTree(tree, it.doc).toString() }
                        .orEmpty()
                val s =
                    if (!rebuild && old != null && old.stamp == mark && old.uri == uri.toString()) {
                        old.copy(
                            available = true,
                            lrc = lrc,
                            art = if (old.art.startsWith("file:")) old.art else folderArt,
                        )
                    } else readTrack(id, uri, f, path, canonical, mark, lrc, folderArt, old?.added)
                if (s != old) batch += s
                count++
                if (count == 1 || count % 16 == 0) {
                    save(batch)
                    batch.clear()
                    progress.value = "Scanning · $count songs"
                }
            }
        }
        save(batch)
        save(
            songs.value.values
                .filter { it.root == canonical && it.id !in seen && it.available }
                .map { it.copy(available = false) }
        )
    }

    private fun readTrack(
        id: String,
        uri: Uri,
        f: Entry,
        path: String,
        root: String,
        mark: Long,
        lrc: String,
        folderArt: String,
        added: Long?,
    ): Song {
        val basic =
            Song(
                id,
                f.name.substringBeforeLast('.'),
                uri = uri.toString(),
                root = root,
                path = path,
                stamp = mark,
                added = added ?: System.currentTimeMillis(),
                lrc = lrc,
                art = folderArt,
                mime = f.type,
            )
        return runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(ctx, uri)
                    fun tag(key: Int) = r.extractMetadata(key).orEmpty()
                    val embedded =
                        r.embeddedPicture?.let { raw ->
                            runCatching { cacheCover(id, raw) }.getOrNull()
                        }
                    val extra =
                        if (f.name.endsWith(".mp3", true))
                            runCatching { ctx.contentResolver.openInputStream(uri)?.use(::readId3) }
                                .getOrNull()
                        else null
                    basic.copy(
                        title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank { basic.title },
                        artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                        album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                        albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                        year = tag(MediaMetadataRetriever.METADATA_KEY_YEAR),
                        genre = tag(MediaMetadataRetriever.METADATA_KEY_GENRE),
                        disc = tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER).substringBefore('/').toIntOrNull() ?: 0,
                        track = tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).substringBefore('/').toIntOrNull() ?: 0,
                        duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0,
                        art = embedded ?: folderArt,
                        bits = tag(MediaMetadataRetriever.METADATA_KEY_BITRATE),
                        rate = if (android.os.Build.VERSION.SDK_INT >= 31) tag(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE) else "",
                        mime = tag(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).ifBlank { f.type },
                        lyrics = extra?.first.orEmpty(),
                        recording = extra?.second.orEmpty(),
                    )
                } finally { r.release() }
            }
            .getOrDefault(basic)
    }

    fun cacheCover(id: String, bytes: ByteArray): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val opt = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (maxOf(bounds.outWidth, bounds.outHeight) / opt.inSampleSize > 1024) opt
            .inSampleSize *= 2
        val bitmap =
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt) ?: error("Unreadable image")
        val dest = File(artDir, UUID.nameUUIDFromBytes(id.toByteArray()).toString() + ".jpg")
        val atomic = AtomicFile(dest)
        val out = atomic.startWrite()
        try {
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out))
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            throw e
        } finally {
            bitmap.recycle()
        }
        return Uri.fromFile(dest).toString()
    }

    fun text(uri: String) =
        ctx.contentResolver
            .openInputStream(Uri.parse(uri))
            ?.bufferedReader()
            ?.use { it.readText() }
            .orEmpty()
}

// Read lyric and MusicBrainz identity frames without interpreting artwork as text.
fun readId3(input: InputStream): Pair<String, String> {
    val data = java.io.DataInputStream(input)
    val h = ByteArray(10)
    data.readFully(h)
    if (String(h, 0, 3) != "ID3" || h[3].toInt() !in 3..4) return "" to ""
    fun size(bytes: ByteArray, sync: Boolean): Int =
        bytes.fold(0) { a, b ->
            (a shl if (sync) 7 else 8) or (b.toInt() and if (sync) 127 else 255)
        }
    val version = h[3].toInt()
    var remaining = size(h.copyOfRange(6, 10), true).coerceAtMost(16 * 1024 * 1024)
    var lyrics = ""
    var mb = ""
    while (remaining >= 10) {
        data.readFully(h, 0, 10)
        val type = String(h, 0, 4)
        val n = size(h.copyOfRange(4, 8), false)
        val length =
            if (type.all { it.isLetterOrDigit() })
                if (version == 4) size(h.copyOfRange(4, 8), true) else n
            else break
        if (length <= 0 || length > remaining - 10) break
        if (type in setOf("USLT", "TXXX", "UFID") && length <= 256000) {
            val bytes = ByteArray(length)
            data.readFully(bytes)
            if (type == "UFID") {
                val s = String(bytes, Charsets.ISO_8859_1)
                if (s.startsWith("http://musicbrainz.org\u0000")) mb = s.substringAfter('\u0000')
            } else {
                val enc =
                    listOf(Charsets.ISO_8859_1, Charsets.UTF_16, Charsets.UTF_16BE, Charsets.UTF_8)
                        .getOrElse(bytes[0].toInt()) { Charsets.UTF_8 }
                val start = if (type == "USLT") 4 else 1
                if (start < bytes.size) {
                    val s = String(bytes, start, bytes.size - start, enc)
                    if (type == "USLT") lyrics = s.substringAfter('\u0000').trim('\u0000', '\uFEFF')
                    else if (s.substringBefore('\u0000').equals("MusicBrainz Recording Id", true))
                        mb = s.substringAfter('\u0000').trim('\u0000')
                }
            }
        } else {
            var skip = length
            while (skip > 0) {
                val x = data.skipBytes(skip)
                if (x == 0) return lyrics to mb
                skip -= x
            }
        }
        remaining -= length + 10
    }
    return lyrics to mb
}
