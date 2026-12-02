package dev.player

import org.junit.Assert.*
import org.junit.Test

class LibraryRulesTest {
    private val songs =
        (1..1200).map { i ->
            Song(
                "t$i",
                "Track $i",
                if (i % 2 == 0) "Élan" else "Orbit",
                "Set " + i / 12,
                path = "Music/Disc ${i/12}/${i%12}.mp3",
                track = i % 12,
                disc = i / 12,
                duration = 180000L + i,
            )
        }

    @Test
    fun searchAcross1200Tracks() {
        assertEquals(600, songs.count { it.matches("elan") })
        assertEquals("t745", songs.single { it.matches("track 745") }.id)
        assertTrue(songs.any { it.matches("disc 45") })
    }

    @Test
    fun recordingsNeedVersionArtistAndDuration() {
        val s = songs[42]
        assertTrue(sameRecording(s, s.copy(duration = s.duration + 1000)))
        assertFalse(sameRecording(s, s.copy(title = s.title + " (live)")))
        assertFalse(sameRecording(s, s.copy(artist = "Other")))
        assertFalse(sameRecording(s, s.copy(duration = 0)))
        assertFalse(sameRecording(s.copy(recording = "one"), s.copy(recording = "two")))
        assertTrue(
            sameRecording(s.copy(recording = "one"), s.copy(recording = "one", title = "Alias"))
        )
    }

    @Test
    fun m3uPreservesExactPathsAndRejectsAmbiguousBasenames() {
        val s = songs[445]
        assertEquals(s, resolvePlaylistLine("./" + s.path, songs))
        assertEquals(s, resolvePlaylistLine("D:\\Backup\\" + s.path.replace('/', '\\'), songs))
        assertNull(resolvePlaylistLine(s.path.substringAfterLast('/'), songs))
        assertNull(resolvePlaylistLine("#EXTM3U", songs))
    }

    @Test
    fun timedLyricsSupportRepeatsAndOffset() {
        val x = timedLyrics("[offset:100]\n[00:04.2][01:00.050]Same line\n[00:03]Intro")
        assertEquals(listOf(2900L, 4100L, 59950L), x.map { it.at })
        assertEquals("Same line", x.last().words)
    }
}
