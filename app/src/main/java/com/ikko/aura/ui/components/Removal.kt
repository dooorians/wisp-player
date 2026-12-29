package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.tr
import com.ikko.aura.source.ytm.YtmLibrary

/**
 * Ce qu'une suppression emporte. Les mots sont les mêmes partout : « Supprimer » quand un fichier ou une playlist disparaît, « Retirer » quand
 * quelque chose sort d'une liste, « Effacer » pour vider un champ ou un historique.
 */
@Immutable
data class RemovalAsk(
    /** Vrai : les titres quittent la bibliothèque, téléchargement compris. Faux : seuls les fichiers téléchargés partent. */
    val fromLibrary: Boolean,
    /** Les titres d'une source en ligne. */
    val streamed: List<Track>,
    /** Combien d'entre eux ont un fichier téléchargé. */
    val downloaded: Int,
    /** Les fichiers de l'appareil : pour eux, Android demande lui-même. */
    val files: List<Track> = emptyList(),
) {
    val title: String get() = when {
        fromLibrary -> tr("Retirer de la bibliothèque ?", "Remove from Library?")
        downloaded > 1 -> tr("Supprimer les téléchargements ?", "Delete Downloads?")
        else -> tr("Supprimer le téléchargement ?", "Delete Download?")
    }
    val confirm: String get() = if (fromLibrary) tr("Retirer", "Remove") else tr("Supprimer", "Delete")

    val message: String get() {
        if (AppLocale.isEnglish) {
            val one = streamed.singleOrNull()?.let { "“${it.title}”" }
            val gone = when {
                !fromLibrary && one != null -> "$one will stay in your library."
                !fromLibrary -> "${if (downloaded == 1) "1 file" else "$downloaded files"}. The songs will stay in your library."
                one != null -> "$one will be removed from your library" + if (downloaded > 0) ", along with its download." else "."
                else -> "${streamed.size} songs will be removed from your library" + when (downloaded) {
                    0 -> "."
                    1 -> ", and 1 download will be deleted."
                    else -> ", and $downloaded downloads will be deleted."
                }
            }
            if (files.isEmpty()) return gone
            val rest = if (files.size > 1) "the ${files.size} files on your device" else "the file on your device"
            return "$gone Android will then ask you to confirm deleting $rest."
        }
        val one = streamed.singleOrNull()?.let { "« ${it.title} »" }
        val gone = when {
            !fromLibrary && one != null -> "$one reste dans ta bibliothèque."
            !fromLibrary -> "$downloaded fichier${if (downloaded > 1) "s" else ""}. Les titres restent dans ta bibliothèque."
            one != null -> "$one quittera ta bibliothèque" + if (downloaded > 0) ", son téléchargement aussi." else "."
            else -> "${streamed.size} titres quitteront ta bibliothèque" + when (downloaded) {
                0 -> "."
                1 -> ", et 1 téléchargement sera supprimé."
                else -> ", et $downloaded téléchargements seront supprimés."
            }
        }
        if (files.isEmpty()) return gone
        val rest = if (files.size > 1) "les ${files.size} fichiers de l'appareil" else "le fichier de l'appareil"
        return "$gone Android te demandera ensuite de confirmer pour $rest."
    }

    companion object {
        /** Un fichier de l'appareil et un titre en ligne ne se suppriment pas de la même façon : Android refuse une demande qui mêle les deux. */
        fun library(tracks: List<Track>, onDevice: (String) -> Boolean): RemovalAsk {
            val (streamed, files) = tracks.distinctBy { it.id }.partition { YtmLibrary.isStreamedId(it.id) }
            return RemovalAsk(true, streamed, streamed.count { onDevice(it.id) }, files)
        }

        fun downloads(tracks: List<Track>, onDevice: (String) -> Boolean): RemovalAsk {
            val done = tracks.distinctBy { it.id }.filter { YtmLibrary.isStreamedId(it.id) && onDevice(it.id) }
            return RemovalAsk(false, done, done.size)
        }
    }
}

/** La seule fenêtre qui demande avant de supprimer, dans le verre de l'app. */
@Composable
fun RemovalDialog(ask: RemovalAsk, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    // Read LocalIsEnglish so the dialog updates reactively if the language changes while shown.
    LocalIsEnglish.current
    ConfirmDialog(title = ask.title, message = ask.message, confirmLabel = ask.confirm, onConfirm = onConfirm, onDismiss = onDismiss)
}

/** Une question et ses deux réponses, dans la même fenêtre que celles des réglages. */
@Composable
fun ConfirmDialog(title: String, message: String, confirmLabel: String, danger: Boolean = true, onConfirm: () -> Unit, onDismiss: () -> Unit) =
    com.ikko.aura.ui.screens.settings.SettingsConfirmDialog(title, message, confirmLabel, danger, onConfirm, onDismiss)
