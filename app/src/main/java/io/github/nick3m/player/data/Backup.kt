package io.github.nick3m.player.data

import io.github.nick3m.player.PlayerApp
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val FORMAT = "player-backup"
private const val MAX_BYTES = 20 * 1024 * 1024

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class Backup(
    val user: UserData,
    val positions: Map<String, Long>,
    val prints: Map<String, Print>,
    val settings: SavedSettings,
) {
    fun toJson(): String = JSONObject()
        .put("format", FORMAT)
        .put("version", 1)
        .put("user", JSONObject(user.toJson()))
        .put("positions", JSONObject(positions))
        .put("prints", prints.printsToJson())
        .put("settings", settings.toJson())
        .toString(1)

    companion object {
        /** Soubor mohl kdokoli upravit, proto se nejdřív celý ověří a teprve potom použije. */
        fun fromJson(text: String): Backup = try {
            val json = JSONObject(text)
            if (json.optString("format") != FORMAT) throw BackupException("Tohle není záloha z Playeru")
            if (json.getInt("version") > 1) throw BackupException("Záloha je z novější verze Playeru")
            val positions = json.getJSONObject("positions")
            val user = UserData.fromJson(json.getString("user"))
            Backup(
                user = user.copy(
                    playlists = user.playlists.mapIndexed { i, p -> p.copy(id = i + 1L, name = p.name.take(80), keys = p.keys.distinct()) },
                    favorites = user.favorites.distinct(),
                    recent = user.recent.distinct().take(100),
                    plays = user.plays.filterValues { it > 0 },
                    bookmarks = user.bookmarks.filter { it.positionMs >= 0 }.map { it.copy(name = it.name.take(80)) }.distinctBy { it.key to it.positionMs },
                ),
                positions = positions.keys().asSequence().associateWith { positions.getLong(it) }.filterValues { it > 0 },
                prints = json.getJSONObject("prints").toPrints(),
                settings = SavedSettings.fromJson(json.getJSONObject("settings")),
            )
        } catch (e: JSONException) {
            throw BackupException("Záloha je poškozená", e)
        }
    }
}

suspend fun PlayerApp.writeBackup(out: OutputStream) = withContext(Dispatchers.IO) {
    val used = usedKeys()
    val backup = Backup(userData.state.value, positions.state.value, prints.get().filterKeys(used::contains), settings.save())
    out.write(backup.toJson().encodeToByteArray())
}

suspend fun PlayerApp.restoreBackup(input: InputStream) {
    val backup = withContext(Dispatchers.IO) {
        val bytes = input.readNBytes(MAX_BYTES + 1)
        if (bytes.size > MAX_BYTES) throw BackupException("Soubor je na zálohu příliš velký")
        Backup.fromJson(bytes.decodeToString())
    }
    userData.replace(backup.user)
    positions.replace(backup.positions)
    settings.restore(backup.settings)
    withContext(Dispatchers.IO) { prints.addMissing(backup.prints) }
    library.reload() // zároveň dohledá soubory, které jsou v tomto telefonu jinde
}
