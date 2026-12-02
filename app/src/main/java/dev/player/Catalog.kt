package dev.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ResultTrack(
    val song: Song,
    val release: String = "",
    val provider: String = "MusicBrainz",
    val link: String = "",
)

data class CatalogPage(val rows: List<ResultTrack>, val message: String = "")

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

fun wifi(ctx: Context): Boolean {
    val m = ctx.getSystemService(ConnectivityManager::class.java)
    return m.getNetworkCapabilities(m.activeNetwork)
        ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
}

fun webBytes(url: String, limit: Int = 4_000_000): ByteArray {
    require(url.startsWith("https://"))
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 8000
        c.readTimeout = 12000
        c.setRequestProperty("User-Agent", "Player/1.0 (https://github.com/jplr-sbl/finesse)")
        check(c.responseCode in 200..299) { "Service returned HTTP ${c.responseCode}" }
        return c.inputStream.use {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                check(out.size() + n <= limit) { "Response too large" }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    } finally {
        c.disconnect()
    }
}

private var lastRequest = 0L

@Synchronized
private fun request(ctx: Context, url: String): JSONObject {
    val hash =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") {
            "%02x".format(it)
        }
    val file = File(ctx.cacheDir, "api-$hash")
    if (file.exists() && System.currentTimeMillis() - file.lastModified() < 86_400_000)
        return JSONObject(file.readText())
    if ("musicbrainz.org/ws/" in url) {
        val gap = 1100 - (android.os.SystemClock.elapsedRealtime() - lastRequest)
        if (gap > 0) Thread.sleep(gap)
        lastRequest = android.os.SystemClock.elapsedRealtime()
    }
    return try {
        JSONObject(webBytes(url).toString(Charsets.UTF_8)).also { file.writeText(it.toString()) }
    } catch (e: Exception) {
        if (file.exists()) JSONObject(file.readText()) else throw e
    }
}

fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }

private fun credit(j: JSONObject) =
    j.arr("artist-credit").objects().joinToString("") {
        it.optString("name", it.obj("artist").str("name")) + it.str("joinphrase")
    }

suspend fun searchCatalog(lib: Library, query: String): CatalogPage =
    withContext(Dispatchers.IO) {
        val rows = mutableListOf<ResultTrack>()
        val issues = mutableListOf<String>()
        runCatching {
                val data =
                    request(
                        lib.ctx,
                        "https://musicbrainz.org/ws/2/recording/?fmt=json&limit=18&query=" +
                            enc(query),
                    )
                data.arr("recordings").objects().forEach { j ->
                    val release = j.arr("releases").optJSONObject(0) ?: JSONObject()
                    val name = j.str("title")
                    val version = j.str("disambiguation")
                    val title = if (version.isBlank()) name else "$name ($version)"
                    val s =
                        Song(
                            "mb:" + j.str("id"),
                            title,
                            credit(j),
                            release.str("title"),
                            recording = j.str("id"),
                            year = j.str("first-release-date").take(4),
                            duration = j.optLong("length"),
                        )
                    rows += ResultTrack(s, release.str("id"))
                }
            }
            .onFailure { issues += "MusicBrainz unavailable" }
        val key = lib.config.value.str("jamendo").trim()
        if (key.isNotEmpty())
            runCatching {
                    val j =
                        request(
                            lib.ctx,
                            "https://api.jamendo.com/v3.0/tracks/?format=json&limit=15&type=single%20albumtrack&client_id=" +
                                enc(key) +
                                "&search=" +
                                enc(query),
                        )
                    check(j.obj("headers").str("status") != "failed")
                    j.arr("results").objects().forEach { r ->
                        val audio = r.str("audio").replaceFirst("http://", "https://")
                        rows +=
                            ResultTrack(
                                Song(
                                    "jam:" + r.str("id"),
                                    r.str("name"),
                                    r.str("artist_name"),
                                    r.str("album_name"),
                                    uri = audio,
                                    duration = r.optLong("duration") * 1000,
                                    art = r.str("image").replaceFirst("http://", "https://"),
                                    online = true,
                                ),
                                provider = "Jamendo",
                                link = r.str("shareurl"),
                            )
                    }
                }
                .onFailure { issues += "Jamendo unavailable · check your client ID" }
        CatalogPage(rows, issues.joinToString(" · "))
    }

suspend fun releaseTracks(lib: Library, id: String): List<ResultTrack> =
    withContext(Dispatchers.IO) {
        val j =
            request(
                lib.ctx,
                "https://musicbrainz.org/ws/2/release/$id?fmt=json&inc=recordings%2Bartist-credits",
            )
        j.arr("media").objects().flatMapIndexed { d, medium ->
            medium.arr("tracks").objects().map { t ->
                val r = t.obj("recording")
                ResultTrack(
                    Song(
                        "mb:" + r.str("id"),
                        t.str("title").ifBlank { r.str("title") },
                        credit(t).ifBlank { credit(r) }.ifBlank { credit(j) },
                        j.str("title"),
                        duration = t.optLong("length", r.optLong("length")),
                        recording = r.str("id"),
                        disc = d + 1,
                        track = t.optInt("position"),
                        year = j.str("date").take(4),
                    ),
                    id,
                )
            }
        }
    }

suspend fun officialLink(lib: Library, id: String): String =
    withContext(Dispatchers.IO) {
        val j = request(lib.ctx, "https://musicbrainz.org/ws/2/recording/$id?fmt=json&inc=url-rels")
        j.arr("relations")
            .objects()
            .filter {
                it.str("type") in
                    setOf("free streaming", "streaming", "paid streaming", "purchase for download")
            }
            .map { it.obj("url").str("resource") }
            .firstOrNull { it.startsWith("https://") }
            .orEmpty()
    }
