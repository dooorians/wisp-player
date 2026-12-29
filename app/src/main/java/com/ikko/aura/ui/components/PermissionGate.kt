package com.ikko.aura.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ikko.aura.i18n.t
import com.ikko.aura.startup.WelcomeGate
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.welcome.WelcomeScreen
import com.ikko.aura.ui.welcome.WelcomeViewModel

internal val audioPermission: String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

/** The app, once it may read the music; on a phone where it was never used, the first screens before it (see [WelcomeGate]). */
@Composable
fun PermissionGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    fun allowed(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    var isGranted by remember { mutableStateOf(allowed(audioPermission)) }
    var answer by remember { mutableStateOf(WelcomeGate.answer(context, isGranted)) }
    // It may be given in Android's settings: read again on the way back.
    LifecycleResumeEffect(Unit) {
        if (!isGranted) isGranted = allowed(audioPermission)
        onPauseOrDispose { }
    }
    // Just given: the music is read at once, whoever asked for it before was told nothing. Home, which reads it otherwise, may already be there.
    val hadIt = remember { isGranted }
    if (isGranted && !hadIt) {
        val library: WelcomeViewModel = hiltViewModel()
        LaunchedEffect(Unit) { library.readLibrary() }
    }
    when (answer) {
        WelcomeGate.Answer.APP -> if (isGranted) {
            // The controls on the lock screen are silently withheld without it (API 33). Asked once, and nothing waits for it.
            val notices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !WelcomeGate.askedNotices(context) && !allowed(Manifest.permission.POST_NOTIFICATIONS)) {
                    notices.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            content()
        } else MusicAccess(onGranted = { isGranted = true })
        WelcomeGate.Answer.WELCOME -> WelcomeScreen(isGranted, onMayReadMusic = { isGranted = true }, onDone = { answer = WelcomeGate.Answer.APP })
        WelcomeGate.Answer.LOOK -> {
            val vm: WelcomeViewModel = hiltViewModel()
            LaunchedEffect(Unit) { answer = if (vm.isNew()) WelcomeGate.Answer.WELCOME else WelcomeGate.Answer.APP }
        }
    }
}

/** An app already in use whose access was taken back. */
@Composable
private fun MusicAccess(onGranted: () -> Unit) {
    val context = LocalContext.current
    val u = designUnit()
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) onGranted() else refused = true }
    Box(Modifier.fillMaxSize().padding(u * 80f), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 34f)) {
            Icon(CupertinoIcons.Library, null, Modifier.size(u * 110f), tint = Color.White)
            Text(t("Accès à ta musique", "Access Your Music"), style = sheetStyle(60f))
            Text(t("Wisp a besoin de lire tes fichiers audio.", "Wisp needs permission to access your audio files."), style = sheetStyle(37f, 50f, Color.White.copy(alpha = 0.70f)).copy(textAlign = TextAlign.Center))
            SheetPill(if (refused) t("Ouvrir les réglages", "Open Settings") else t("Autoriser", "Allow"), {
                if (refused) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                else ask.launch(audioPermission)
            }, color = windowTint().onYes, fill = windowTint().yes)
        }
    }
}
