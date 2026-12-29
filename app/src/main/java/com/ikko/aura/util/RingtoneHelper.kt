package com.ikko.aura.util

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.ikko.aura.data.model.Track
import com.ikko.aura.i18n.tr

/**
 * Sets a local audio [track] as the device's default ringtone, guiding the user to
 * grant `WRITE_SETTINGS` if it has not been granted yet.
 */
object RingtoneHelper {
    fun setTrackAsRingtone(context: Context, track: Track) {
        if (!Settings.System.canWrite(context)) {
            Toast.makeText(
                context,
                tr("Autorise la modification des paramètres système pour définir la sonnerie.", "Allow modifying system settings to set a ringtone."),
                Toast.LENGTH_LONG,
            ).show()
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return
        }
        val ok = runCatching {
            RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, track.contentUri)
        }.isSuccess
        com.ikko.aura.ui.components.Notice.say(
            if (ok) tr("Sonnerie définie : ${track.title}", "Ringtone set: ${track.title}")
            else tr("Sonnerie impossible à définir", "Couldn’t set ringtone"),
        )
    }
}
