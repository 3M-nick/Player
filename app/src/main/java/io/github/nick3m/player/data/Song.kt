package io.github.nick3m.player.data

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

data class Song(
    /** ID v systémové databázi MediaStore; po její obnově se může změnit. */
    val id: Long,
    /** Umístění souboru. Playlisty ukládají tento klíč, protože přežije přečíslování MediaStore. */
    val key: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val genre: String,
    val folder: String,
    val durationMs: Long,
    val track: Int,
    val addedAt: Long,
    val size: Long,
) {
    /** Rozhovory, podcasty a audioknihy: pamatuje se místo a jde měnit rychlost. */
    val isLong get() = durationMs >= 10 * 60_000
}

enum class GroupType(val label: String) {
    ALBUM("Alba"), ARTIST("Interpreti"), FOLDER("Složky"), GENRE("Žánry")
}

data class SongGroup(val key: String, val title: String, val subtitle: String, val songs: List<Song>)

enum class SongSort(val label: String) {
    TITLE("Název"), ARTIST("Interpret"), ADDED("Nejnovější"), DURATION("Délka")
}

private val czech: Comparator<String> = Collator.getInstance(Locale.forLanguageTag("cs")).let { c ->
    Comparator { a, b -> c.compare(a, b) }
}

fun List<Song>.sortedFor(sort: SongSort): List<Song> = when (sort) {
    SongSort.TITLE -> sortedWith(compareBy(czech) { it.title })
    SongSort.ARTIST -> sortedWith(compareBy<Song, String>(czech) { it.artist }.thenBy(czech) { it.title })
    SongSort.ADDED -> sortedByDescending { it.addedAt }
    SongSort.DURATION -> sortedByDescending { it.durationMs }
}

fun List<Song>.grouped(type: GroupType): List<SongGroup> = groupBy {
    when (type) {
        GroupType.ALBUM -> it.albumId.toString()
        GroupType.ARTIST -> it.artist
        GroupType.FOLDER -> it.folder
        GroupType.GENRE -> it.genre
    }
}.map { (key, songs) ->
    val count = countSongs(songs.size)
    when (type) {
        GroupType.ALBUM -> SongGroup(
            key, songs[0].album,
            "${songs.map { it.artist }.distinct().singleOrNull() ?: "Různí interpreti"} · $count",
            songs.sortedWith(compareBy<Song> { it.track }.thenBy(czech) { it.title }),
        )
        GroupType.FOLDER -> SongGroup(
            key, key.trimEnd('/').substringAfterLast('/').ifEmpty { "Úložiště" }, "$key · $count",
            songs.sortedFor(SongSort.TITLE),
        )
        else -> SongGroup(key, key, count, songs.sortedFor(SongSort.TITLE))
    }
}.sortedWith(compareBy(czech) { it.title })

/** Složka je skrytá i se vším uvnitř, protože třeba WhatsApp dělí nahrávky do podsložek po týdnech. */
fun isHidden(folder: String, hidden: Set<String>): Boolean = hidden.any { it.isNotEmpty() && folder.startsWith(it) }

/** Složky s hudbou a jejich společné nadřazené složky, ze kterých jde vybírat ke skrytí. */
fun foldersToHide(songs: List<Song>): List<String> {
    val folders = songs.map { it.folder }.filter { it.isNotEmpty() }.toSet()
    val children = HashMap<String, MutableSet<String>>()
    for (folder in folders) {
        val parts = folder.trimEnd('/').split('/')
        for (i in 1 until parts.size) children.getOrPut(parts.take(i).joinToString("/", postfix = "/")) { HashSet() } += parts[i]
    }
    return (folders + children.filterValues { it.size > 1 }.keys).sortedWith(czech)
}

private val marks = Regex("\\p{Mn}+")

/** Malá písmena bez diakritiky, aby „pisen“ našlo „Píseň“. */
fun String.folded(): String = Normalizer.normalize(this, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT)

fun List<Song>.search(query: String): List<Song> {
    val words = query.folded().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return filter { song ->
        val text = "${song.title} ${song.artist} ${song.album}".folded()
        words.all { it in text }
    }
}

fun countSongs(n: Int): String = "$n " + when (n) {
    1 -> "skladba"
    2, 3, 4 -> "skladby"
    else -> "skladeb"
}

fun formatDuration(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
