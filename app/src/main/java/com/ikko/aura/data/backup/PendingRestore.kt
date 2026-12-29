package com.ikko.aura.data.backup

import com.ikko.aura.i18n.tr
import java.io.File

/**
 * Une restauration en deux temps. La base et les réglages sont ouverts dès que l'app tourne : on ne peut pas les remplacer sous elle. La
 * sauvegarde est donc déposée à côté ([staged]), puis mise en place au lancement suivant, avant que quoi que ce soit ne les ouvre.
 *
 * Chaque fichier est déplacé seul et retiré du dépôt une fois en place : interrompue, la mise en place reprend où elle en était.
 */
class PendingRestore(private val dataDir: File) {
    private val root = File(dataDir, "restore")
    private val ready = File(root, "ready")
    val staged = File(root, "staged")

    /** Ce que la restauration a remplacé, gardé jusqu'à la prochaine sauvegarde réussie. */
    val previous = File(root, "previous")

    val isConfirmed: Boolean get() = ready.exists()

    /** Un dépôt vide, sans rien de l'éventuel précédent. */
    fun newStage(): File {
        discard()
        staged.mkdirs()
        return staged
    }

    fun confirm() {
        check(File(staged, BackupArchive.DATABASE).isFile) { tr("rien à restaurer", "Nothing to restore") }
        ready.writeText("1")
    }

    fun discard() {
        ready.delete()
        staged.deleteRecursively()
    }

    fun forgetPrevious() {
        previous.deleteRecursively()
    }

    /** Met en place une restauration confirmée. Rend faux s'il n'y en a pas ; un dépôt jamais confirmé est alors effacé. */
    fun applyIfReady(): Boolean {
        if (!ready.exists()) {
            if (staged.exists()) staged.deleteRecursively()
            return false
        }
        staged.walkTopDown().filter { it.isFile }.toList().forEach { file ->
            val path = file.relativeTo(staged).invariantSeparatorsPath
            val target = File(dataDir, path)
            // Le journal d'une base ne vaut que pour elle : rejoué sur une autre, il la corromprait.
            if (path.endsWith(".db")) JOURNALS.forEach { setAside(File(dataDir, path + it), path + it) }
            setAside(target, path)
            move(file, target)
        }
        discard()
        return true
    }

    private fun setAside(file: File, path: String) {
        if (file.exists()) move(file, File(previous, path))
    }

    private fun move(from: File, to: File) {
        to.parentFile?.mkdirs()
        to.delete()
        if (!from.renameTo(to)) {
            from.copyTo(to, overwrite = true)
            from.delete()
        }
    }

    private companion object {
        val JOURNALS = listOf("-wal", "-shm", "-journal")
    }
}
