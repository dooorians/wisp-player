package com.ikko.aura.ui.screens.settings

import com.ikko.aura.ui.components.Alert
import com.ikko.aura.ui.components.GlassSheet
import com.ikko.aura.ui.components.SheetCard
import com.ikko.aura.ui.components.SheetField
import com.ikko.aura.ui.components.SheetNote
import com.ikko.aura.ui.components.SheetPill
import com.ikko.aura.ui.components.SheetRule
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.lastfm.LastFm
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.theme.AuraFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LastFmDialog(lastFm: LastFm, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf(lastFm.savedKey) }
    var secret by remember { mutableStateOf(lastFm.savedSecret) }
    var token by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)

    LaunchedEffect(token) {
        val authToken = token ?: return@LaunchedEffect
        repeat(300) {
            val answer = lastFm.finishWebLogin(key, secret, authToken)
            when {
                answer.isFailure -> { status = tr("Échec : ${answer.exceptionOrNull()?.message}", "Failed: ${answer.exceptionOrNull()?.message}"); token = null; return@LaunchedEffect }
                answer.getOrNull() == true -> { connected = true; return@LaunchedEffect }
            }
            delay(2_000)
        }
        status = tr("Délai dépassé, recommence.", "Timed out. Please try again.")
        token = null
    }

    GlassSheet(
        title = "Last.fm",
        onDismiss = onDismiss,
        action = {
            SheetPill(
                label = if (token == null) t("Ouvrir", "Open") else t("Rouvrir", "Reopen"),
                enabled = !working && key.isNotBlank() && secret.isNotBlank(),
                onClick = {
                    working = true
                    status = null
                    scope.launch {
                        lastFm.startWebLogin(key, secret)
                            .onSuccess { (authToken, url) ->
                                token = authToken
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }.onFailure { status = tr("Aucun navigateur trouvé.", "No browser found."); token = null }
                            }
                            .onFailure { status = tr("Échec : ${it.message}", "Failed: ${it.message}") }
                        working = false
                    }
                },
            )
        },
    ) { close ->
        LaunchedEffect(connected) { if (connected) close(onDismiss) }
        if (!lastFm.hasBuiltInKey) SheetCard {
            SheetField(key, { key = it.trim(); status = null }, t("Clé d'API", "API Key"), "last.fm/api", next = true, enabled = token == null, keyboardOptions = plain)
            SheetRule()
            SheetField(secret, { secret = it.trim(); status = null }, "Secret", enabled = token == null, keyboardOptions = plain)
        }
        val said = status
        if (said != null) SheetNote(said, Alert.Red) else SheetNote(if (token != null) t("En attente de ta validation…", "Waiting for authorization…") else t("Valide l'accès dans le navigateur, puis reviens.", "Authorize access in your browser, then come back."))
    }
}
