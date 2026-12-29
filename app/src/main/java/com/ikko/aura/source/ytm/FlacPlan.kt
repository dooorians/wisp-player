package com.ikko.aura.source.ytm

import com.ikko.aura.data.model.Track

/**
 * Ce qu'un appui sur « télécharger » peut faire d'un album (ou d'un titre) dont des FLAC ont été trouvés ou demandés. Rien n'est décidé à la
 * place de l'utilisateur : dès qu'un titre n'a pas de FLAC, ou que le sien a échoué, la page lui laisse le choix (voir [mustAsk]).
 */
class FlacPlan(
    /** Le FLAC trouvé (le premier) de chaque titre (le second) qui n'a pas encore le sien. */
    val ready: List<Pair<Track, Track>>,
    /** Les titres dont le FLAC a échoué et n'est plus sous la main : il se redemande. */
    val again: List<Track>,
    /** Les titres sans FLAC, absents de l'appareil. */
    val ordinary: List<Track>,
    /** Les titres dont le FLAC a échoué. */
    val failed: List<Track>,
    /** Tout ce qui n'est pas sur l'appareil, FLAC trouvé ou non. */
    val missing: List<Track>,
) {
    val flacCount: Int get() = ready.size + again.size
    val mustAsk: Boolean get() = flacCount > 0 && (ordinary.isNotEmpty() || failed.isNotEmpty())

    companion object {
        fun of(songs: List<Track>, found: Map<String, Track>, downloads: Map<String, DownloadEntry>): FlacPlan {
            fun running(t: Track) = downloads[t.id]?.state.let { it == DownloadState.QUEUED || it == DownloadState.DOWNLOADING }
            val open = songs.filterNot { t -> running(t) || downloads[t.id].let { it != null && it.onDevice && it.flac } }
            val failed = open.filter { t -> downloads[t.id].let { it != null && (it.flacFailed || it.asFlac && it.state == DownloadState.FAILED) } }
            val ready = open.mapNotNull { t -> found[t.id]?.let { it to t } }
            val again = failed.filter { it.id !in found }
            val missing = open.filter { downloads[it.id]?.onDevice != true }
            val withFlac = (ready.map { it.second.id } + again.map { it.id }).toHashSet()
            return FlacPlan(ready, again, missing.filter { it.id !in withFlac }, failed, missing)
        }
    }
}
