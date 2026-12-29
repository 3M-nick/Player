package io.github.nick3m.player

import androidx.media3.common.MediaItem
import io.github.nick3m.player.data.Accent
import io.github.nick3m.player.data.Backup
import io.github.nick3m.player.data.BackupException
import io.github.nick3m.player.data.Bookmark
import io.github.nick3m.player.data.EqSettings
import io.github.nick3m.player.data.LibraryState
import io.github.nick3m.player.data.Look
import io.github.nick3m.player.data.Print
import io.github.nick3m.player.data.SavedSettings
import io.github.nick3m.player.data.ThemeMode
import io.github.nick3m.player.data.findMoved
import io.github.nick3m.player.data.foldersToHide
import io.github.nick3m.player.data.isHidden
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
    Song(id, "external_primary:$folder$title.mp3", title, artist, album, albumId, "Rock", folder, 180_000 + id * 1000, track, id, 5_000 + id)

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

    @Test fun `presunuty soubor se najde podle otisku`() {
        val old = song(1, "Žár")
        val prints = mapOf(old.key to Print(old.size, old.durationMs))
        val moved = song(9, "Žár", folder = "Hudba/Nové/").copy(size = old.size, durationMs = old.durationMs + 3)
        val other = song(2, "Jiná")
        assertEquals(mapOf(old.key to moved.key), findMoved(setOf(old.key), prints, listOf(moved, other)))
        // Soubor je na místě: nic se nemění.
        assertTrue(findMoved(setOf(old.key), prints, listOf(old, moved)).isEmpty())
        // Dva stejně velké soubory jiného jména: raději nic.
        val twins = listOf(moved.copy(key = "v:a.mp3"), moved.copy(key = "v:b.mp3"))
        assertTrue(findMoved(setOf(old.key), prints, twins).isEmpty())
    }

    @Test fun `presun opravi vsechny odkazy`() {
        val data = UserData(
            listOf(Playlist(1, "X", listOf("a", "b"))), listOf("a"), listOf("b", "a"), mapOf("a" to 2, "n" to 1), listOf(Bookmark("a", 5, "z")),
        ).moved(mapOf("a" to "n"))
        assertEquals(listOf("n", "b"), data.playlists[0].keys)
        assertEquals(listOf("b", "n"), data.recent)
        assertEquals(mapOf("n" to 3), data.plays)
        assertEquals("n", data.bookmarks.single().key)
    }

    @Test fun `skryti plati i pro podslozky`() {
        val hidden = setOf("WhatsApp/Voice/")
        assertTrue(isHidden("WhatsApp/Voice/202601/", hidden))
        assertTrue(!isHidden("WhatsApp/Audio/", hidden) && !isHidden("", setOf("")))
        val songs = listOf("WhatsApp/Voice/1/", "WhatsApp/Voice/2/", "Music/").mapIndexed { i, f -> song(i + 1L, "S$i", folder = f) }
        assertEquals(listOf("Music/", "WhatsApp/Voice/", "WhatsApp/Voice/1/", "WhatsApp/Voice/2/"), foldersToHide(songs))
        assertEquals(1, LibraryState(songs, hidden, true).songs.size)
        assertEquals(3, LibraryState(songs, hidden, true).byKey.size)
    }

    @Test fun `zaloha se vrati stejna`() {
        val backup = Backup(
            UserData(listOf(Playlist(1, "Běh", listOf("a"))), listOf("a"), listOf("a"), mapOf("a" to 1), listOf(Bookmark("a", 1_000, "Úvod"))),
            mapOf("a" to 60_000L), mapOf("a" to Print(10, 20)),
            SavedSettings(Look(ThemeMode.DARK, Accent.TEAL), EqSettings(true, listOf(100, -100), 5), 1.5f, true, setOf("X/")),
        )
        assertEquals(backup, Backup.fromJson(backup.toJson()))
    }

    @Test fun `vadna zaloha se odmitne`() {
        for (text in listOf("", "[]", "{}", "{\"format\":\"player-backup\",\"version\":1}", "{\"format\":\"player-backup\",\"version\":9}")) {
            try {
                Backup.fromJson(text)
                org.junit.Assert.fail("Prošlo: $text")
            } catch (_: BackupException) {
            }
        }
    }

    @Test fun `data z verze 1_1 jdou nacist`() {
        val old = """{"version":1,"playlists":[],"favorites":["a"],"recent":[],"plays":{}}"""
        assertEquals(UserData(favorites = listOf("a")), UserData.fromJson(old))
    }
}
