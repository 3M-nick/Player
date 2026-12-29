package io.github.nick3m.player.data

import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.IOException
import kotlin.math.abs
import org.json.JSONException
import org.json.JSONObject

/** Otisk souboru: podle velikosti v bajtech a délky se pozná i po přesunu nebo přejmenování. */
data class Print(val size: Long, val durationMs: Long) {
    // Délku mohou dva telefony změřit nepatrně jinak, velikost v bajtech ne.
    fun matches(song: Song) = size > 0 && size == song.size && abs(durationMs - song.durationMs) <= 1_000
}

/**
 * Najde nové umístění souborů, které z [used] zmizely. Při více shodných souborech rozhodne
 * stejný název; když ani ten ne, raději nic nepřiřadí.
 */
fun findMoved(used: Set<String>, prints: Map<String, Print>, songs: List<Song>): Map<String, String> {
    val present = songs.mapTo(HashSet()) { it.key }
    val missing = used.filter { it !in present && it in prints }
    if (missing.isEmpty()) return emptyMap()
    val bySize = songs.groupBy { it.size }
    return missing.mapNotNull { key ->
        val print = prints.getValue(key)
        val candidates = bySize[print.size].orEmpty().filter(print::matches)
        val name = key.substringAfterLast('/')
        val match = candidates.singleOrNull() ?: candidates.firstOrNull { it.key.substringAfterLast('/') == name }
        match?.let { key to it.key }
    }.toMap()
}

fun Map<String, Print>.printsToJson() = JSONObject().also { json ->
    forEach { (key, p) -> json.put(key, "${p.size}:${p.durationMs}") }
}

fun JSONObject.toPrints(): Map<String, Print> = keys().asSequence().mapNotNull { key ->
    val parts = getString(key).split(':').mapNotNull(String::toLongOrNull)
    if (parts.size == 2) key to Print(parts[0], parts[1]) else null
}.toMap()

/** Otisky všech známých souborů z posledního načtení knihovny. Volá se mimo hlavní vlákno. */
class PrintStore(file: File) {
    private val atomic = AtomicFile(file)
    private var prints: Map<String, Print> = try {
        JSONObject(atomic.readFully().decodeToString()).toPrints()
    } catch (_: IOException) {
        emptyMap()
    } catch (e: JSONException) {
        Log.w("PrintStore", "Otisky nejdou přečíst, vytvoří se znovu", e)
        emptyMap()
    }

    @Synchronized fun get(): Map<String, Print> = prints

    /** Doplní otisky ze zálohy; vlastní změřené mají přednost. */
    @Synchronized fun addMissing(extra: Map<String, Print>) = save(extra + prints)

    /** Ponechá i otisky chybějících, ale používaných souborů: karta SD se může vrátit. */
    @Synchronized fun update(songs: List<Song>, used: Set<String>) =
        save(prints.filterKeys(used::contains) + songs.associate { it.key to Print(it.size, it.durationMs) })

    private fun save(new: Map<String, Print>) {
        if (new == prints) return
        prints = new
        val out = atomic.startWrite()
        try {
            out.write(new.printsToJson().toString().encodeToByteArray())
            atomic.finishWrite(out)
        } catch (e: IOException) {
            atomic.failWrite(out)
            Log.e("PrintStore", "Uložení selhalo", e)
        }
    }
}
