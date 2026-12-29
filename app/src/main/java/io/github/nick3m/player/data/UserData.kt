package io.github.nick3m.player.data

import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class Playlist(val id: Long, val name: String, val keys: List<String>)

/** Vše, co uživatel vytvořil. Skladby jsou uložené jako [Song.key]. */
data class UserData(
    val playlists: List<Playlist> = emptyList(),
    val favorites: List<String> = emptyList(),
    val recent: List<String> = emptyList(),
    val plays: Map<String, Int> = emptyMap(),
) {
    fun toJson(): String = JSONObject()
        .put("version", 1)
        .put("playlists", JSONArray(playlists.map {
            JSONObject().put("id", it.id).put("name", it.name).put("songs", JSONArray(it.keys))
        }))
        .put("favorites", JSONArray(favorites))
        .put("recent", JSONArray(recent))
        .put("plays", JSONObject(plays))
        .toString()

    companion object {
        fun fromJson(text: String): UserData {
            val json = JSONObject(text)
            val plays = json.getJSONObject("plays")
            val lists = json.getJSONArray("playlists")
            return UserData(
                playlists = List(lists.length()) { i ->
                    lists.getJSONObject(i).let { Playlist(it.getLong("id"), it.getString("name"), it.getJSONArray("songs").strings()) }
                },
                favorites = json.getJSONArray("favorites").strings(),
                recent = json.getJSONArray("recent").strings(),
                plays = plays.keys().asSequence().associateWith { plays.getInt(it) },
            )
        }
    }
}

fun JSONArray.strings(): List<String> = List(length()) { getString(it) }

class UserDataStore(private val file: File, private val scope: CoroutineScope) {
    private val atomic = AtomicFile(file)
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<UserData> = _state

    private fun read(): UserData = try {
        UserData.fromJson(atomic.readFully().decodeToString())
    } catch (_: IOException) {
        UserData() // první spuštění
    } catch (e: JSONException) {
        // Poškozený soubor nepřepisujeme, ale odložíme, aby šel zachránit.
        Log.e("UserData", "Poškozená data, odkládám kopii", e)
        file.renameTo(File(file.path + ".bad"))
        UserData()
    }

    private fun change(transform: (UserData) -> UserData) {
        _state.update(transform)
        scope.launch(writer) {
            val out = atomic.startWrite()
            try {
                out.write(_state.value.toJson().encodeToByteArray())
                atomic.finishWrite(out)
            } catch (e: IOException) {
                atomic.failWrite(out)
                Log.e("UserData", "Uložení selhalo", e)
            }
        }
    }

    fun toggleFavorite(key: String) = change {
        it.copy(favorites = if (key in it.favorites) it.favorites - key else listOf(key) + it.favorites)
    }

    fun recordPlay(key: String) = change {
        it.copy(
            recent = (listOf(key) + (it.recent - key)).take(100),
            plays = it.plays + (key to (it.plays[key] ?: 0) + 1),
        )
    }

    fun createPlaylist(name: String, keys: List<String> = emptyList()) = change {
        val id = (it.playlists.maxOfOrNull(Playlist::id) ?: 0) + 1
        it.copy(playlists = it.playlists + Playlist(id, name, keys.distinct()))
    }

    fun deletePlaylist(id: Long) = change { d -> d.copy(playlists = d.playlists.filterNot { it.id == id }) }
    fun renamePlaylist(id: Long, name: String) = edit(id) { it.copy(name = name) }
    fun addToPlaylist(id: Long, keys: List<String>) = edit(id) { it.copy(keys = (it.keys + keys).distinct()) }
    fun removeFromPlaylist(id: Long, key: String) = edit(id) { it.copy(keys = it.keys - key) }

    /** Prohodí skladbu se zadaným sousedem; oba klíče dodá obrazovka, která nezobrazuje chybějící soubory. */
    fun swapInPlaylist(id: Long, a: String, b: String) = edit(id) { p ->
        p.copy(keys = p.keys.map { if (it == a) b else if (it == b) a else it })
    }

    private fun edit(id: Long, transform: (Playlist) -> Playlist) = change { d ->
        d.copy(playlists = d.playlists.map { if (it.id == id) transform(it) else it })
    }
}
