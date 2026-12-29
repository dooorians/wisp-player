package com.ikko.aura.data.releases

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ikko.aura.MainActivity
import com.ikko.aura.R
import com.ikko.aura.i18n.tr
import com.ikko.aura.ui.components.AlbumArtCache

/** Les notifications de sortie : une par disque, sans son (Wisp joue peut-être de la musique), regroupées quand il y en a plusieurs. */
object ReleaseNotice {
    const val ACTION = "com.ikko.aura.ACTION_RELEASE"
    const val REF = "release_ref"
    const val ARTIST = "release_artist"
    const val TITLE = "release_title"
    const val COVER = "release_cover"

    private const val CHANNEL = "wisp_sorties"
    // Le premier canal, trop discret : Android rangeait ses notifications tout en bas, réduites à une icône.
    private const val OLD_CHANNEL = "wisp_releases"
    private const val GROUP = "wisp_releases"
    private const val TAG = "sortie"
    private const val SUMMARY_ID = 1

    fun allowed(context: Context): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val manager = NotificationManagerCompat.from(context)
        return granted && manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** [releases] : chaque disque et sa page chez la source, si elle est connue. */
    @SuppressLint("MissingPermission")
    suspend fun post(context: Context, releases: List<Pair<NewRelease, String?>>) {
        if (releases.isEmpty() || !allowed(context)) return
        val manager = NotificationManagerCompat.from(context)
        manager.deleteNotificationChannel(OLD_CHANNEL)
        // Parmi les notifications ordinaires, mais sans son ni vibration.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Nouvelles sorties", "New Releases"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            },
        )
        for ((release, ref) in releases) {
            val kindLabel = when (release.type) {
                "album" -> tr("Nouvel album", "New Album")
                "ep" -> tr("Nouvel EP", "New EP")
                else -> tr("Nouveau single", "New Single")
            }
            val said = tr("$kindLabel : ${release.title}", "$kindLabel: ${release.title}")
            val open = Intent(context, MainActivity::class.java).setAction(ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(REF, ref).putExtra(ARTIST, release.artist).putExtra(TITLE, release.title).putExtra(COVER, release.cover)
            val id = release.id.hashCode()
            manager.notify(
                TAG, id,
                base(context)
                    .setContentTitle(release.artist)
                    .setContentText(said)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(said))
                    .setLargeIcon(cover(context, release.cover))
                    .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                    .build(),
            )
        }
        if (releases.size > 1) manager.notify(TAG, SUMMARY_ID, base(context).setGroupSummary(true).build())
    }

    private fun base(context: Context) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_cu_music_note)
        .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
        .setGroup(GROUP)
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)

    private suspend fun cover(context: Context, url: String): Bitmap? =
        if (url.isBlank()) null else runCatching { AlbumArtCache.load(context, Uri.parse(url), targetSizePx = 256, keep = false) }.getOrNull()
}
