package kr.local.vault

import java.time.*

val validId = Regex("[A-Za-z0-9_-]{11}")
private val youtube = Regex("""(?i)(?<![\w./@:-])(?:https?://)?(?:(?:www|m|music)\.)?(?:youtu\.be/|youtube\.com/(?:shorts/|live/|watch\?(?:[^\s#]*?&)?v=))([a-z0-9_-]{11})(?![\w-])""")
fun videoId(raw: String) = youtube.find(raw)?.groupValues?.get(1)
fun url(id: String) = "https://www.youtube.com/watch?v=$id"

fun visible(items: List<Video>, group: Long, search: String, order: Int): List<Video> {
    val matches = items.filter { v ->
        (group == -1L || v.folder == group) &&
            listOf(v.title,v.channel,v.note).any { it.contains(search.trim(),true) }
    }
    val sorted = when(order) {
        1 -> matches.sortedBy { it.added }
        2 -> matches.sortedBy { it.title.lowercase() }
        3 -> matches.sortedBy { it.rank }
        else -> matches.sortedByDescending { it.added }
    }
    return sorted.sortedByDescending { it.pinned }
}

fun due(items: List<Video>, folders: List<Folder>, prefs: Prefs, now: Long): List<Video> {
    val enabled = folders.filter { it.remind }.map { it.id }.toSet()
    return items.filter { it.done == null && now - it.added >= prefs.days * 86400000L &&
        (if (it.folder == 0L) prefs.uncategorized else it.folder in enabled) }.sortedBy { it.added }
}

fun nextRun(now: ZonedDateTime, p: Prefs): ZonedDateTime? =
    (0L..7L).map { now.toLocalDate().plusDays(it).atTime(p.minute/60,p.minute%60).atZone(now.zone) }
        .firstOrNull { it > now && it.dayOfWeek.value.toString() in p.week }
