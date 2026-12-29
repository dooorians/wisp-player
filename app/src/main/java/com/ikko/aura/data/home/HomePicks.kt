package com.ikko.aura.data.home

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the listener put in one of the two cards at the top of Home ("À la une"): one of the mixes, one of the playlists or an album.
 *
 * [key] is the mix's id ("fav", "disc"…), or the playlist's or the album's. An album is kept with what its card shows and with its address, so
 * that the card is there on the first frame, and still opens when the album is not in the library.
 */
@Immutable
data class HomePick(
    val kind: Kind,
    val key: String,
    val title: String = "",
    val artist: String = "",
    val cover: String? = null,
    val remoteId: String? = null,
) {
    enum class Kind { MIX, PLAYLIST, ALBUM }

    /** The id of its card: the mix's own, and one no mix can have for the others. */
    val cardId: String
        get() = when (kind) {
            Kind.MIX -> key
            Kind.PLAYLIST -> "playlist:$key"
            Kind.ALBUM -> "album:$key"
        }

    companion object {
        fun mix(id: String) = HomePick(Kind.MIX, id)
    }
}

/** The two places at the top of Home, and what goes in each. */
object HomePicks {
    const val SLOTS = 2

    /** What a place holds as long as the listener put nothing in it, or once what they put there is gone. */
    val DEFAULTS = listOf("fav", "disc")

    val NONE: List<HomePick?> = List(SLOTS) { null }

    /** A card and the place it is in. */
    @Immutable
    data class Placed<T>(val slot: Int, val card: T)

    /**
     * [picks] with [pick] in [slot]. [shown] is the card each place shows now: what is already in the other place changes places with this one
     * rather than being shown twice.
     */
    fun put(picks: List<HomePick?>, shown: Map<Int, String>, slot: Int, pick: HomePick): List<HomePick?> {
        val out = MutableList(SLOTS) { picks.getOrNull(it) }
        val twin = shown.entries.firstOrNull { it.key != slot && it.value == pick.cardId }?.key
        if (twin != null) out[twin] = out[slot] ?: shown[slot]?.let(HomePick::mix)
        out[slot] = pick
        return out
    }

    /**
     * The card of each place: the one picked when [cardOf] has it, else the place's own mix, else the first of [mixes] that is not already
     * shown. A place nothing is left for is not in the result.
     */
    fun <T> place(picks: List<HomePick?>, mixes: List<String>, cardOf: (HomePick) -> T?): List<Placed<T>> {
        val used = HashSet<String>()
        val out = arrayOfNulls<Any?>(SLOTS)
        for (slot in 0 until SLOTS) {
            val pick = picks.getOrNull(slot) ?: continue
            if (pick.cardId in used) continue
            val card = cardOf(pick) ?: continue
            used += pick.cardId
            out[slot] = card
        }
        for (slot in 0 until SLOTS) {
            if (out[slot] != null) continue
            for (id in listOf(DEFAULTS[slot]) + DEFAULTS + mixes) {
                if (id in used) continue
                val card = cardOf(HomePick.mix(id)) ?: continue
                used += id
                out[slot] = card
                break
            }
        }
        @Suppress("UNCHECKED_CAST")
        return out.mapIndexedNotNull { slot, card -> (card as T?)?.let { Placed(slot, it) } }
    }

    fun encode(picks: List<HomePick?>): String {
        val arr = JSONArray()
        for (slot in 0 until SLOTS) {
            val pick = picks.getOrNull(slot)
            arr.put(
                if (pick == null) JSONObject.NULL
                else JSONObject().put("k", pick.kind.name).put("id", pick.key).put("t", pick.title).put("a", pick.artist)
                    .put("c", pick.cover.orEmpty()).put("r", pick.remoteId.orEmpty()),
            )
        }
        return arr.toString()
    }

    /** What [encode] wrote; a place that cannot be read is an empty one. */
    fun decode(text: String?): List<HomePick?> {
        if (text.isNullOrBlank()) return NONE
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return NONE
        return List(SLOTS) { slot ->
            val o = arr.optJSONObject(slot) ?: return@List null
            val kind = HomePick.Kind.entries.firstOrNull { it.name == o.optString("k") } ?: return@List null
            val key = o.optString("id").takeIf { it.isNotBlank() } ?: return@List null
            HomePick(
                kind, key, o.optString("t"), o.optString("a"),
                o.optString("c").takeIf { it.isNotBlank() }, o.optString("r").takeIf { it.isNotBlank() },
            )
        }
    }
}
