package io.github.nick3m.player

import androidx.media3.common.MediaItem
import io.github.nick3m.player.data.EqPreset
import io.github.nick3m.player.data.GroupType
import io.github.nick3m.player.data.Playlist
import io.github.nick3m.player.data.PositionStore
import io.github.nick3m.player.data.Song
import io.github.nick3m.player.data.SongSort
import io.github.nick3m.player.data.UserData
import io.github.nick3m.player.data.UserDataStore
import io.github.nick3m.player.data.countSongs
import io.github.nick3m.player.data.formatDuration
import io.github.nick3m.player.data.grouped
import io.github.nick3m.player.data.search
import io.github.nick3m.player.data.sortedFor
import io.github.nick3m.player.playback.parseSleepMinutes
import io.github.nick3m.player.playback.resolveRequested
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

fun song(id: Long, title: String, artist: String = "A", album: String = "Al", albumId: Long = 1, track: Int = 0, folder: String = "Music/") =
    Song(id, "external_primary:$folder$title.mp3", title, artist, album, albumId, "Rock", folder, 180_000 + id * 1000, track, id)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class LogicTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun `hledani ignoruje diakritiku a poradi slov`() {
        val songs = listOf(song(1, "Píseň práce", "Žlutý kůň"), song(2, "Jiná"))
        assertEquals(listOf(1L), songs.search("kun PISEN").map { it.id })
        assertTrue(songs.search("  ").isEmpty())
    }

    @Test fun `razeni ctí českou abecedu`() {
        val songs = listOf(song(1, "Zima"), song(2, "Čas"), song(3, "Chata"), song(4, "Cesta"), song(5, "Hora"))
        assertEquals(listOf("Cesta", "Čas", "Hora", "Chata", "Zima"), songs.sortedFor(SongSort.TITLE).map { it.title })
    }

    @Test fun `album se radi podle cisla stopy a ruzna alba stejneho jmena se neslouci`() {
        val songs = listOf(song(1, "B", track = 2), song(2, "A", track = 3), song(3, "C", track = 1), song(4, "D", albumId = 2))
        val albums = songs.grouped(GroupType.ALBUM)
        assertEquals(2, albums.size)
        assertEquals(listOf("C", "B", "A"), albums.first { it.key == "1" }.songs.map { it.title })
    }

    @Test fun `texty`() {
        assertEquals(listOf("1 skladba", "3 skladby", "5 skladeb", "0 skladeb"), listOf(1, 3, 5, 0).map(::countSongs))
        assertEquals("3:05", formatDuration(185_000))
        assertEquals("1:01:01", formatDuration(3_661_000))
    }

    @Test fun `data prezijí ulozeni`() {
        val data = UserData(listOf(Playlist(1, "Běh \"rychlý\"", listOf("a", "b"))), listOf("a"), listOf("b"), mapOf("b" to 3))
        assertEquals(data, UserData.fromJson(data.toJson()))
    }

    @Test fun `poskozeny soubor se odlozi a neprepise`() {
        val file = File(temp.root, "u.json").apply { writeText("{ rozbité") }
        val store = UserDataStore(file, CoroutineScope(Dispatchers.Unconfined))
        assertEquals(UserData(), store.state.value)
        assertEquals("{ rozbité", File(file.path + ".bad").readText())
    }

    @Test fun `zmeny playlistu`() {
        val store = UserDataStore(File(temp.root, "p.json"), CoroutineScope(Dispatchers.Unconfined))
        store.createPlaylist("X", listOf("a", "b"))
        store.addToPlaylist(1, listOf("b", "c"))
        store.swapInPlaylist(1, "c", "a")
        assertEquals(listOf("c", "b", "a"), store.state.value.playlists.single().keys)
        store.removeFromPlaylist(1, "b")
        repeat(2) { store.recordPlay("a") }
        store.recordPlay("c")
        assertEquals(listOf("c", "a"), store.state.value.recent)
        assertEquals(2, store.state.value.plays["a"])
    }

    @Test fun `predvolba ekvalizeru se prizpusobi poctu pasem`() {
        assertEquals(listOf(600, 400, 0, 0, 0), EqPreset.BASS.gains(listOf(60, 230, 910, 3600, 14000)))
        assertEquals(listOf(600, 0), EqPreset.BASS.gains(listOf(30, 20000)))
        assertEquals(listOf(0, 0, 0), EqPreset.FLAT.gains(listOf(60, 1000, 9000)))
    }

    @Test fun `cizi aplikace nepodstrci vlastni adresu`() {
        val evil = MediaItem.Builder().setMediaId("7").setUri("file:///data/data/io.github.nick3m.player/files/userdata.json").build()
        val junk = MediaItem.Builder().setMediaId("../../x").setUri("http://example.com/a.mp3").build()
        val result = resolveRequested(listOf(evil, junk)).single()
        assertEquals("content://media/external/audio/media/7", result.localConfiguration!!.uri.toString())
    }

    @Test fun `misto v dlouhe nahravce`() {
        val prefs = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("p", 0)
        val talk = song(1, "Rozhovor").copy(durationMs = 3_600_000)
        val store = PositionStore(prefs)
        store.save(song(2, "Písnička"), 60_000)
        assertTrue(store.state.value.isEmpty())
        store.save(talk, 1_200_000)
        store.save(talk, 200) // otevření od začátku místo nepřepíše
        assertEquals(mapOf(talk.key to 1_200_000L), PositionStore(prefs).state.value)
        store.save(talk, 3_590_000) // doposlechnuto
        assertTrue(PositionStore(prefs).state.value.isEmpty())
    }

    @Test fun `vlastni minuty casovace`() {
        assertEquals(listOf(1, 25, 720, null, null, null), listOf("1", " 25 ", "720", "0", "721", "").map(::parseSleepMinutes))
    }
}
