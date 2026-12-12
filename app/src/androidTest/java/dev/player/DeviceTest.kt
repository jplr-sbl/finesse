package dev.player

import android.content.*
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.*
import java.util.concurrent.TimeUnit
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext
    private val lib = (ctx.applicationContext as PlayerApp).lib

    private fun until(label: String, ms: Long = 60000, test: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (test()) return
            Thread.sleep(150)
        }
        Assert.fail(label)
    }

    @Test
    fun statsSplitAtMidnightAndPreserveUnavailableSongs() {
        val months = org.json.JSONObject()
        val end = java.time.ZonedDateTime.parse("2026-01-01T00:00:04Z")
        addListeningTime(months, "a", 10000, end)
        addListeningTime(months, "a", 3600000, end.plusHours(1))
        addListeningTime(months, "missing", 60000, end.plusHours(1))
        val song = Song("a", "Example", "Test artist")
        val library = mapOf("a" to song)
        val all = listeningReport(months, "All time", library)
        Assert.assertEquals(3670000L, all.rows.sumOf { it.ms })
        Assert.assertEquals(2, all.rows.size)
        Assert.assertEquals("1h 1m", listeningTime(all.rows.sumOf { it.ms }))
        Assert.assertEquals(6000L, listeningReport(months, "2025-12", library).rows.single().ms)
        Assert.assertEquals(3604000L, listeningReport(months, "2026-01", library).rows.first().ms)
    }

    @Test
    fun stationHonorsArtistSpacingAndLocalAvailability(){
        val seed=Song("seed","Seed","A")
        val pool=(0..59).map{Song("t$it","Track $it",('A'+it%6).toString())}
        val station=radioTracks(pool+seed+seed.copy(id="missing",available=false)+seed.copy(id="remote",online=true),org.json.JSONObject(),seed,70,3,listOf(seed.artist))
        Assert.assertEquals(35,station.size)
        Assert.assertEquals(35,station.distinctBy{it.id}.size)
        Assert.assertTrue(station.all{it.available && !it.online && it.id!=seed.id})
        Assert.assertTrue((listOf(seed)+station).take(16).windowed(4).all{row->row.distinctBy{it.artist}.size==4})
    }

    @Test
    fun recommendationsRespectFeedbackAndSpaceArtists() {
        val songs=(1..1200).map { i->Song("id$i","Track $i","Artist ${i%8}",genre="Rock",uri="file:///$i") }
        val config=org.json.JSONObject()
        val ranked=picks(songs,config,songs.first(),"radio",50,123)
        Assert.assertEquals(35,ranked.size)
        Assert.assertEquals(ranked,picks(songs,config,songs.first(),"radio",50,123))
        Assert.assertFalse(ranked.any{it.song.id==songs.first().id})
        val hide=ranked.first().song.id
        config.put("hiddenPicks",org.json.JSONObject().put("radio",org.json.JSONArray().put(hide)))
        Assert.assertFalse(picks(songs,config,songs.first(),"radio",50,123).any{it.song.id==hide})
        val shuffled=smartOrder(songs,setOf(songs.first().id),kotlin.random.Random(12))
        Assert.assertEquals(songs.size,shuffled.distinctBy{it.id}.size)
        Assert.assertTrue(shuffled.take(100).zipWithNext().all{(a,b)->a.artist!=b.artist})
        Assert.assertFalse(shuffled.take(100).contains(songs.first()))
    }

    @Test
    fun indexPlayBackUpAndRestore() {
        val folder = "Music/PlayerTest" + System.nanoTime()
        val cr = ctx.contentResolver
        val songUri =
            cr.insert(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "07 station.mp3")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                    put(MediaStore.MediaColumns.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                },
            )!!
        val root =
            DocumentsContract.buildTreeDocumentUri(
                "com.android.externalstorage.documents",
                "primary:$folder",
            )
        val previous = lib.config.value.toString()
        var controller: MediaController? = null
        val activity = ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            cr.openOutputStream(songUri)!!.use { out ->
                ins.context.assets.open("station.mp3").use { it.copyTo(out) }
            }
            cr.update(
                songUri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
            val initial = DocumentsContract.buildDocumentUriUsingTree(root, DocumentsContract.getTreeDocumentId(root))
            ins.runOnMainSync {
                activity.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial), 42)
            }
            fun labels():List<android.view.accessibility.AccessibilityNodeInfo>{
                val rootNode=ins.uiAutomation.rootInActiveWindow ?: return emptyList()
                val nodes=mutableListOf(rootNode)
                var index=0
                while(index<nodes.size){
                    val parent=nodes[index++]
                    for(child in 0 until parent.childCount)parent.getChild(child)?.let(nodes::add)
                }
                return nodes
            }
            fun matches(node:android.view.accessibility.AccessibilityNodeInfo,label:String)=
                node.text?.toString().equals(label,true) || node.contentDescription?.toString().equals(label,true)
            fun clickLabel(text: String) {
                until("Folder picker did not show $text") {
                    val nodes = labels().filter{matches(it,text)}
                    nodes.any { child ->
                        var node: android.view.accessibility.AccessibilityNodeInfo? = child
                        while (node != null && !node.isClickable) node = node.parent
                        node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true
                    }
                }
            }
            clickLabel("Use this folder")
            clickLabel("Allow")
            until("Folder grant was not delivered") {
                runCatching { cr.takePersistableUriPermission(root, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
            }
            lib.addRoot(root)
            until("SD-style folder scan failed: " + lib.progress.value) {
                lib.songs.value.values.any {
                    it.root == root.toString() && it.title == "Glass Station"
                }
            }
            val s = lib.songs.value.values.first { it.root == root.toString() }
            fun waitForLabel(label:String){
                until("Player did not display $label"){
                    labels().any{matches(it,label)}
                }
            }
            fun capture(name:String){
                val directory=File(ctx.getExternalFilesDir(null),"screens").apply{mkdirs()}
                ins.waitForIdleSync()
                Thread.sleep(400)
                val bitmap=ins.uiAutomation.takeScreenshot()
                File(directory,"$name.png").outputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
                bitmap.recycle()
                val copy=ins.uiAutomation.executeShellCommand("cp ${File(directory,"$name.png").absolutePath} /sdcard/Download/player-ui-$name.png")
                android.os.ParcelFileDescriptor.AutoCloseInputStream(copy).use{it.readBytes()}

            }
            ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            waitForLabel("Play featured album")
            waitForLabel(s.album)
            capture("home")
            clickLabel(s.album)
            waitForLabel("Play album")
            capture("album")
            ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            clickLabel("Library")
            waitForLabel("Find an album or artist")
            capture("albums")
            waitForLabel("Songs")
            clickLabel("Songs")
            waitForLabel("Play all")
            capture("library")
            clickLabel("Playlists")
            waitForLabel("Liked songs")
            capture("playlists")
            ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            waitForLabel("Songs")
            clickLabel("Settings")
            waitForLabel("Listening modes")
            capture("settings")
            for (section in listOf("Appearance","Folders","Online","Backup")) {
                clickLabel(section)
                capture(section.lowercase())
            }
            ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            clickLabel("Search")
            waitForLabel("Browse your music")
            capture("search")
            clickLabel("Filters and saved searches")
            waitForLabel("Close")
            capture("filters")
            clickLabel("Close")
            Assert.assertEquals(7, s.track)
            Assert.assertEquals(2, s.disc)
            Assert.assertEquals("Transit Choir", s.artist)
            Assert.assertTrue(File(Uri.parse(s.art).path!!).exists())
            Assert.assertTrue(s.duration > 11000)
            val future =
                MediaController.Builder(
                        ctx,
                        SessionToken(ctx, ComponentName(ctx, Playback::class.java)),
                    )
                    .buildAsync()
            controller = future.get(35, TimeUnit.SECONDS)
            val p = controller
            ins.runOnMainSync {
                p.setMediaItems(listOf(s.item(), s.item()))
                p.prepare()
                p.play()
            }
            until("Media3 failed to play local MP3") {
                var ok = false
                ins.runOnMainSync {
                    p.playerError?.let { throw AssertionError("Android playback error",it) }
                    ok = p.isPlaying && p.currentPosition > 100
                }
                ok
            }
            ins.runOnMainSync {
                p.pause()
                p.seekTo(0, 3000)
            }
            clickLabel("Open now playing")
            waitForLabel("Playing")
            capture("playing")
            ins.runOnMainSync { p.seekTo(0, 0L); p.play() }
            Thread.sleep(750)
            capture("vinyl")
            ins.runOnMainSync { p.pause() }
            clickLabel("Live waveform")
            waitForLabel("Show artwork")
            ins.runOnMainSync { p.seekTo(1000); p.play() }
            until("Visualizer did not receive PCM peaks") {
                Playback.active.value?.audio?.waveform?.any { it > 0f } == true
            }
            capture("scope")
            ins.runOnMainSync { p.pause() }
            clickLabel("Show artwork")
            waitForLabel("Live waveform")
            clickLabel("Show album details")
            waitForLabel("Show cover")
            capture("details")
            clickLabel("Show cover")
            waitForLabel("Show album details")
            val wasLiked = s.id in lib.config.value.arr("favorites").strings()
            clickLabel(if (wasLiked) "Unlike" else "Like")
            until("Like did not update favorites") {
                (s.id in lib.config.value.arr("favorites").strings()) != wasLiked
            }
            clickLabel(if (wasLiked) "Like" else "Unlike")
            until("Like did not restore favorites") {
                (s.id in lib.config.value.arr("favorites").strings()) == wasLiked
            }
            clickLabel("Queue")
            waitForLabel("Find in queue")
            capture("queue")
            ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            val next = s.copy(id="next-"+s.id, title="Radio follow-up")
            lib.save(listOf(next))
            ins.runOnMainSync {
                p.setMediaItem(s.item())
                p.prepare()
                p.seekTo(s.duration-650)
                p.play()
            }
            until("Autoplay did not continue with another local file"){
                var advanced=false
                ins.runOnMainSync { advanced=p.currentMediaItem?.mediaId==next.id && p.isPlaying }
                advanced
            }
            ins.runOnMainSync { p.pause() }
            Assert.assertTrue(lib.config.value.obj("months").length()>0)
            lib.set("crossfade",2)
            lib.set("leveling",true)
            lib.set("visualizer",true)
            ins.runOnMainSync {
                p.setMediaItems(listOf(s.item(),next.item()),0,s.duration-3400)
                p.prepare()
                p.play()
            }
            var adoptedPosition = 0L
            until("Crossfade did not carry the overlapping track position"){
                ins.runOnMainSync { if(p.currentMediaItem?.mediaId==next.id && p.isPlaying) adoptedPosition=p.currentPosition }
                adoptedPosition > 0L
            }
            Assert.assertTrue("Next track started at $adoptedPosition ms",adoptedPosition>=650L)
            ins.runOnMainSync { p.pause() }
            clickLabel("Listen")
            clickLabel("Stats")
            waitForLabel("Top artists")
            clickLabel("All time")
            waitForLabel("Transit Choir")
            capture("stats")
            clickLabel("Monthly trend")
            capture("trend")
            clickLabel("Monthly trend")
            ins.waitForIdleSync()
            clickLabel("Songs")
            waitForLabel("Top songs")
            clickLabel("Albums")
            waitForLabel("Top albums")
            ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            val list = lib.playlist("fixture", listOf(s.id))
            lib.toggle("favorites", s.id)
            val backup = ByteArrayOutputStream().also(lib::exportBackup).toByteArray()
            lib.mapSet("lists", list, null)
            lib.importBackup(backup.inputStream())
            Assert.assertEquals(
                s.id,
                lib.config.value.obj("lists").obj(list).arr("ids").getString(0),
            )
            Assert.assertTrue(s.id in lib.config.value.arr("favorites").strings())
            cr.delete(songUri, null, null)
            lib.scan()
            until("Unavailable file was not retained") { lib.songs.value[s.id]?.available == false }
            Assert.assertTrue(lib.config.value.obj("lists").has(list))
        } finally {
            controller?.let { p ->
                ins.runOnMainSync {
                    p.pause()
                    p.clearMediaItems()
                    p.release()
                }
            }
            runCatching { cr.delete(songUri, null, null) }
            lib.edit { c ->
                c.keys().asSequence().toList().forEach { c.remove(it) }
                val old = org.json.JSONObject(previous)
                old.keys().forEach { c.put(it, old.get(it)) }
            }
            ins.runOnMainSync { activity.finish() }
        }
    }
}
