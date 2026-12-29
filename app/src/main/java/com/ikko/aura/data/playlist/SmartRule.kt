package com.ikko.aura.data.playlist

import androidx.compose.runtime.Immutable
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.tr
import com.ikko.aura.reco.ListenHistory
import com.ikko.aura.reco.TrackIdentity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Ce qu'une playlist intelligente rassemble. [about] dit la règle en une phrase, sous le choix. */
enum class SmartKind(
    private val frLabel: String,
    private val enLabel: String,
    private val frAbout: String,
    private val enAbout: String,
    val periods: List<SmartPeriod>,
    val defaultPeriod: SmartPeriod,
    val defaultLimit: Int,
) {
    LIKED_NEVER_REPLAYED(
        "Aimés jamais réécoutés", "Liked, Never Replayed",
        "Tes titres aimés que tu n'as pas relancés depuis.", "Songs you liked and haven’t played again since.",
        emptyList(), SmartPeriod.ALL, SmartRule.NO_LIMIT,
    ),
    LIKED_FORGOTTEN(
        "Aimés oubliés", "Forgotten Favorites",
        "Tes titres aimés que tu n'as pas écoutés depuis un moment.", "Songs you liked and haven’t heard in a while.",
        listOf(SmartPeriod.ONE_MONTH, SmartPeriod.THREE_MONTHS, SmartPeriod.SIX_MONTHS), SmartPeriod.ONE_MONTH, SmartRule.NO_LIMIT,
    ),
    ADDED(
        "Ajoutés récemment", "Recently Added",
        "Les titres entrés dans ta bibliothèque, les derniers d'abord.", "Songs added to your library, newest first.",
        listOf(SmartPeriod.WEEK, SmartPeriod.MONTH, SmartPeriod.YEAR), SmartPeriod.MONTH, SmartRule.NO_LIMIT,
    ),
    MOST_PLAYED(
        "Les plus écoutés", "Most Played",
        "Classés par nombre d'écoutes.", "Ranked by play count.",
        listOf(SmartPeriod.WEEK, SmartPeriod.MONTH, SmartPeriod.YEAR, SmartPeriod.ALL), SmartPeriod.YEAR, 50,
    ),
    NEVER_PLAYED(
        "Jamais écoutés", "Never Played",
        "Les titres de ta bibliothèque que tu n'as pas encore écoutés.", "Songs in your library you haven’t played yet.",
        emptyList(), SmartPeriod.ALL, 100,
    );

    val label: String get() = tr(frLabel, enLabel)
    val about: String get() = tr(frAbout, enAbout)
}

/** [label] sur le choix ; [phrase] à la fin du nom que la playlist prend d'elle-même. */
enum class SmartPeriod(
    private val frLabel: String,
    private val enLabel: String,
    private val frPhrase: String,
    private val enPhrase: String,
) {
    WEEK("Semaine", "Week", "cette semaine", "This Week"),
    MONTH("Mois", "Month", "ce mois-ci", "This Month"),
    YEAR("Année", "Year", "cette année", "This Year"),
    ALL("Toujours", "All Time", "depuis toujours", "of All Time"),
    ONE_MONTH("1 mois", "1 Month", "depuis 1 mois", "for 1 Month"),
    THREE_MONTHS("3 mois", "3 Months", "depuis 3 mois", "for 3 Months"),
    SIX_MONTHS("6 mois", "6 Months", "depuis 6 mois", "for 6 Months");

    val label: String get() = tr(frLabel, enLabel)
    val phrase: String get() = tr(frPhrase, enPhrase)

    /** Le moment où la période commence. Les semaines, mois et années sont ceux du calendrier. */
    fun startMs(nowMs: Long, zone: ZoneId): Long {
        val day: LocalDate = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val from = when (this) {
            WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            MONTH -> day.withDayOfMonth(1)
            YEAR -> day.withDayOfYear(1)
            ALL -> return 0L
            ONE_MONTH -> day.minusMonths(1)
            THREE_MONTHS -> day.minusMonths(3)
            SIX_MONTHS -> day.minusMonths(6)
        }
        return from.atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

/** La règle d'une playlist intelligente : elle dit ce que la playlist contient, qui n'est donc écrit nulle part. */
@Immutable
data class SmartRule(val kind: SmartKind, val period: SmartPeriod = kind.defaultPeriod, val limit: Int = kind.defaultLimit) {
    /** Le nom que prend la playlist quand on ne lui en donne pas. */
    val title: String
        get() = when (kind) {
            SmartKind.LIKED_NEVER_REPLAYED, SmartKind.LIKED_FORGOTTEN, SmartKind.NEVER_PLAYED -> kind.label
            SmartKind.ADDED -> tr("Ajoutés ${period.phrase}", "Added ${period.phrase}")
            SmartKind.MOST_PLAYED -> tr("Les plus écoutés ${period.phrase}", "Most Played ${period.phrase}")
        }

    fun written(): String = "${kind.name}|${period.name}|$limit"

    companion object {
        const val NO_LIMIT = 0
        val LIMITS = listOf(25, 50, 100, NO_LIMIT)

        /** Null pour un texte qui n'est pas une règle connue ; une période ou un nombre illisible reprend celui de la règle. */
        fun read(text: String?): SmartRule? {
            val parts = text?.split('|') ?: return null
            val kind = SmartKind.entries.firstOrNull { it.name == parts[0] } ?: return null
            val period = SmartPeriod.entries.firstOrNull { it.name == parts.getOrNull(1) }?.takeIf { it in kind.periods } ?: kind.defaultPeriod
            return SmartRule(kind, period, parts.getOrNull(2)?.toIntOrNull()?.takeIf { it >= 0 } ?: kind.defaultLimit)
        }
    }
}

/** Une vraie écoute : le titre entendu une demi-minute au moins, ou jusqu'au bout. Un titre passé n'en est pas une. */
data class SongPlay(val trackId: String, val title: String, val artist: String, val endedAtMs: Long, val playedMs: Long)

/** Un titre lu jusqu'au bout au moins une fois, d'après son compteur, qui remonte plus loin que les écoutes. */
data class SongFinished(val trackId: String, val lastAtMs: Long)

/** Une réponse donnée sur un titre (j'aime, je n'aime pas, masqué) et sa date. */
data class SongAnswer(val kind: String, val subject: String, val atMs: Long)

/** Un titre d'une playlist intelligente ; [atMs] : quand il a été aimé, ou ajouté. */
data class SmartSong(val track: Track, val atMs: Long)

/** Tout ce que les règles regardent. */
class SmartInput(
    val library: List<Track>,
    /** Les titres connus par leur identifiant, hors bibliothèque compris. */
    val byId: Map<String, Track>,
    /** Les titres aimés et la date où ils l'ont été. */
    val likes: Map<String, Long>,
    val plays: List<SongPlay>,
    val finished: List<SongFinished>,
    /** Les titres refusés ou masqués : dans aucune playlist intelligente. */
    val refused: Set<String>,
    /** Ce qui réunit un même enregistrement sous plusieurs identifiants (un fichier, un titre en ligne). */
    val keyOf: (artist: String, title: String) -> String = TrackIdentity::canonicalKey,
) {
    fun key(track: Track): String = keyOf(track.artist, track.title)

    /** Les écoutes de chaque enregistrement. */
    val playsByKey: Map<String, List<SongPlay>> by lazy { plays.groupBy { keyOf(it.artist, it.title) } }

    private val finishedByKey: Map<String, Long> by lazy {
        val out = HashMap<String, Long>()
        for (f in finished) byId[f.trackId]?.let { out.merge(key(it), f.lastAtMs, ::maxOf) }
        out
    }

    /** La dernière fois que l'enregistrement a été entendu, null si jamais. */
    fun lastHeardMs(key: String): Long? = playsByKey[key]?.maxOf { it.endedAtMs } ?: finishedByKey[key]

    /** Relancé après avoir été aimé. L'écoute pendant laquelle on a touché le cœur ne compte pas : elle avait commencé avant. */
    fun replayedAfter(key: String, likedMs: Long): Boolean {
        val plays = playsByKey[key]
        if (plays != null) return plays.any { it.endedAtMs - it.playedMs > likedMs }
        return (finishedByKey[key] ?: return false) > likedMs + SAME_LISTEN_MS
    }

    private companion object {
        /** Sans le détail des écoutes, une fin aussi proche du cœur est celle de la même écoute. */
        const val SAME_LISTEN_MS = 15 * 60_000L
    }
}

/** Le contenu de [rule] : chaque enregistrement une seule fois, dans l'ordre de la règle. */
internal fun smartSongs(rule: SmartRule, input: SmartInput, nowMs: Long, zone: ZoneId): List<SmartSong> {
    val from = rule.period.startMs(nowMs, zone)

    fun liked() = input.likes.entries.mapNotNull { (id, at) -> input.byId[id]?.let { SmartSong(it, at) } }
    fun added() = input.library.map { SmartSong(it, it.addedAtSec * 1000L) }.sortedByDescending { it.atMs }

    val songs: List<SmartSong> = when (rule.kind) {
        SmartKind.LIKED_NEVER_REPLAYED -> liked()
            .filterNot { input.replayedAfter(input.key(it.track), it.atMs) }
            .sortedByDescending { it.atMs }

        SmartKind.LIKED_FORGOTTEN -> liked()
            .map { it to (input.lastHeardMs(input.key(it.track)) ?: it.atMs) }
            // Aimé depuis peu, il n'est pas oublié, même si l'écoute n'est pas connue.
            .filter { (song, heard) -> maxOf(heard, song.atMs) < from }
            .sortedBy { it.second }
            .map { it.first }

        SmartKind.ADDED -> added().filter { it.atMs >= from && it.atMs > 0L }

        SmartKind.NEVER_PLAYED -> added().filter { input.lastHeardMs(input.key(it.track)) == null }

        SmartKind.MOST_PLAYED -> {
            // Les écoutes mises de côté (les essais de l'app) ne reviennent pas dans un classement.
            val since = ListenHistory.since(from)
            val libraryByKey by lazy { input.library.associateBy(input::key) }
            input.playsByKey.entries
                .mapNotNull { (key, all) ->
                    val plays = all.filter { it.endedAtMs >= since }
                    if (plays.isEmpty()) null else Triple(key, plays, plays.maxOf { it.endedAtMs })
                }
                .sortedWith(compareByDescending<Triple<String, List<SongPlay>, Long>> { it.second.size }.thenByDescending { it.third })
                .mapNotNull { (key, plays, _) ->
                    val track = libraryByKey[key] ?: plays.asReversed().firstNotNullOfOrNull { input.byId[it.trackId] }
                    track?.let { SmartSong(it, it.addedAtSec * 1000L) }
                }
        }
    }
    val kept = songs.asSequence().filter { it.track.id !in input.refused }.distinctBy { input.key(it.track) }
    return (if (rule.limit == SmartRule.NO_LIMIT) kept else kept.take(rule.limit)).toList()
}
