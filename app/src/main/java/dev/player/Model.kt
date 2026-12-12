package dev.player

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

data class Song(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val uri: String = "",
    val root: String = "",
    val path: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val track: Int = 0,
    val disc: Int = 0,
    val year: String = "",
    val duration: Long = 0,
    val art: String = "",
    val lyrics: String = "",
    val lrc: String = "",
    val recording: String = "",
    val rate: String = "",
    val bits: String = "",
    val mime: String = "",
    val added: Long = 0,
    val stamp: Long = 0,
    val online: Boolean = false,
    val available: Boolean = true,
) {
    val folder
        get() = path.substringBeforeLast('/', "")

    val albumKey
        get() = (albumArtist.ifBlank { artist }) + " • " + album

    fun matches(query: String): Boolean {
        val haystack =
            fold(
                listOf(title, artist, album, path, albumArtist, genre, track.toString())
                    .joinToString(" ")
            )
        return fold(query).split(" ").all { it in haystack }
    }
}

private val combiningMarks = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")

fun fold(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(combiningMarks, "")
        .replace(separators, " ")
        .trim()

fun sameRecording(a: Song, b: Song): Boolean {
    if (a.recording.isNotBlank() && b.recording.isNotBlank()) return a.recording == b.recording
    return a.artist.isNotBlank() &&
        fold(a.artist) == fold(b.artist) &&
        fold(a.title) == fold(b.title) &&
        a.duration > 0 &&
        b.duration > 0 &&
        abs(a.duration - b.duration) <= 1800
}

data class Lyric(val at: Long, val words: String)

fun timedLyrics(text: String): List<Lyric> {
    val timestamp = Regex("""\[(\d+):(\d{2})(?:[.:](\d{1,3}))?]""")
    val offset =
        Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)
            .find(text)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull() ?: 0
    return text
        .lineSequence()
        .flatMap { line ->
            val words = timestamp.replace(line, "").trim()
            timestamp.findAll(line).map { hit ->
                val (m, s, f) = hit.destructured
                Lyric(
                    ((m.toLong() * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').toLong() - offset)
                        .coerceAtLeast(0),
                    words,
                )
            }
        }
        .sortedBy { it.at }
        .toList()
}

fun trackCount(count: Int) = if (count == 1) "1 track" else "$count tracks"

fun stamp(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
}

fun resolvePlaylistLine(line: String, songs: List<Song>): Song? {
    val name = line.trim().replace('\\', '/').removePrefix("./")
    if (name.isEmpty() || name.startsWith("#")) return null
    songs
        .singleOrNull { it.uri == name || it.id == name }
        ?.let {
            return it
        }
    songs
        .filter { it.path.isNotEmpty() && (it.path == name || name.endsWith("/" + it.path)) }
        .singleOrNull()
        ?.let {
            return it
        }
    return songs
        .filter {
            it.path.isNotEmpty() && it.path.substringAfterLast('/') == name.substringAfterLast('/')
        }
        .singleOrNull()
}
