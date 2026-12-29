package com.ikko.aura.data.releases

import com.ikko.aura.data.deezer.DeezerRelease
import com.ikko.aura.reco.ArtistNames
import com.ikko.aura.reco.TrackIdentity
import java.time.LocalDate
import org.json.JSONObject

/** Un disque qui vient de sortir et dont l'utilisateur n'a pas encore été prévenu. */
data class NewRelease(val artist: String, val id: Long, val title: String, val type: String, val day: Long, val cover: String) {
    val kind: String get() = when (type) {
        "album" -> com.ikko.aura.i18n.tr("Nouvel album", "New Album")
        "ep" -> com.ikko.aura.i18n.tr("Nouvel EP", "New EP")
        else -> com.ikko.aura.i18n.tr("Nouveau single", "New Single")
    }
}

/** Une écoute récente, pour ne pas annoncer un disque déjà découvert. */
class HeardSong(val title: String, val artist: String, val album: String)

/**
 * Ce que l'alerte a déjà vu. [checked] : le dernier jour où chaque artiste a été regardé ; [known] : chaque disque vu et son jour de sortie.
 * Les jours sont comptés depuis 1970 ([LocalDate.toEpochDay]).
 */
class AlertMemory(val checked: Map<String, Long> = emptyMap(), val known: Map<String, Long> = emptyMap()) {

    fun written(): String = JSONObject().put("checked", JSONObject(checked)).put("known", JSONObject(known)).toString()

    companion object {
        fun read(text: String?): AlertMemory = runCatching {
            val o = JSONObject(text!!)
            fun days(name: String) = o.getJSONObject(name).let { d -> d.keys().asSequence().associateWith { d.getLong(it) } }
            AlertMemory(days("checked"), days("known"))
        }.getOrDefault(AlertMemory())
    }
}

/** Le tri d'un passage : les listes des artistes entrent une à une ([add]), les disques à annoncer et la mémoire du prochain passage en sortent. */
class ReleaseCheck(private val before: AlertMemory, private val heard: List<HeardSong>, private val today: Long) {
    private val checked = HashMap(before.checked)
    private val known = HashMap(before.known)
    private val found = ArrayList<NewRelease>()

    val fresh: List<NewRelease> get() = found.sortedByDescending { it.day }

    fun add(artist: String, releases: List<DeezerRelease>) {
        val who = ArtistNames.key(artist)
        val since = since(before.checked[who], today)
        for (r in releases) {
            val day = runCatching { LocalDate.parse(r.releaseDate).toEpochDay() }.getOrNull() ?: continue
            // Un disque annoncé pour plus tard n'est pas encore sorti : il sera vu le jour venu.
            if (day > today || day < today - KEEP_DAYS) continue
            // Le même disque revient sous deux numéros (version explicite ou non), ou chez deux artistes aimés à la fois.
            val names = listOf("#${r.id}", "$who|${r.type}|${TrackIdentity.titleKey(r.title)}")
            val seen = names.any { it in known }
            names.forEach { known[it] = day }
            if (!seen && day >= since && !isHeard(artist, r)) found += NewRelease(artist, r.id, r.title, r.type, day, r.cover)
        }
        checked[who] = today
    }

    fun memory() = AlertMemory(checked.filterValues { it >= today - FORGET_ARTIST_DAYS }, known.filterValues { it >= today - KEEP_DAYS })

    /** Un single dont la chanson a été écoutée ; un album dont deux titres l'ont été (un seul peut n'être que le single sorti avant lui). */
    private fun isHeard(artist: String, r: DeezerRelease): Boolean {
        val wanted = TrackIdentity.baseKey(r.title)
        if (wanted.isEmpty()) return false
        val theirs = heard.filter { ArtistNames.isCredited(artist, it.artist, it.title) }
        return if (r.type == "single") theirs.any { TrackIdentity.baseKey(it.title) == wanted }
        else theirs.filter { TrackIdentity.baseKey(it.album) == wanted }.distinctBy { TrackIdentity.baseKey(it.title) }.size >= 2
    }

    companion object {
        private const val FIRST_LOOK_DAYS = 7L
        private const val LATE_DAYS = 14L
        private const val LONGEST_LOOK_DAYS = 45L
        const val KEEP_DAYS = 60L
        private const val FORGET_ARTIST_DAYS = 120L

        /**
         * Depuis quel jour un disque est une nouvelle. Artiste jamais regardé : une semaine, pas tout son passé. Sinon depuis le dernier
         * passage, avec deux semaines de marge pour un disque arrivé en retard au catalogue.
         */
        internal fun since(lastChecked: Long?, today: Long): Long =
            if (lastChecked == null) today - FIRST_LOOK_DAYS
            else minOf(today - FIRST_LOOK_DAYS, lastChecked - LATE_DAYS).coerceAtLeast(today - LONGEST_LOOK_DAYS)
    }
}
