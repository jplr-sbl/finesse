package dev.player

import org.junit.Assert.*
import org.junit.Test

class SmartPlaylistTest {
    @Test fun usesLocalMatchingTracksAndSkipsRecentPlays() {
        val songs = (0..90).map { Song("id$it","Track $it","Band",genre="Rock",online=it==3,available=it!=4) }
        val now = 1000000000L
        val lastPlayed:(String)->Long = { if(it=="id2")now else 0L }
        val rule=SmartRule("rock",3,50)
        val first=rule.tracks(songs,lastPlayed,now,4)
        assertEquals(50,first.size)
        assertTrue(first.none { it.id in setOf("id2","id3","id4") })
        assertEquals(first,rule.tracks(songs.reversed(),lastPlayed,now,4))
        assertNotEquals(first,rule.tracks(songs,lastPlayed,now,5))
        assertEquals("hybrid theory",albumFamily("Hybrid Theory (Deluxe Edition)"))
    }
}
