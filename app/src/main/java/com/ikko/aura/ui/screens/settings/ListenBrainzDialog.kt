package com.ikko.aura.ui.screens.settings

import com.ikko.aura.ui.components.Alert
import com.ikko.aura.ui.components.GlassSheet
import com.ikko.aura.ui.components.SheetCard
import com.ikko.aura.ui.components.SheetField
import com.ikko.aura.ui.components.SheetNote
import com.ikko.aura.ui.components.SheetRound
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.listenbrainz.ListenBrainz
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.launch

@Composable
fun ListenBrainzDialog(listenBrainz: ListenBrainz, onDismiss: () -> Unit) {
    var token by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)

    GlassSheet(
        title = "ListenBrainz",
        onDismiss = onDismiss,
        action = { close ->
            SheetRound(
                CupertinoIcons.Check,
                t("Connecter", "Connect"),
                filled = true,
                enabled = !working && token.isNotBlank(),
                onClick = {
                    working = true
                    status = null
                    scope.launch {
                        listenBrainz.connect(token)
                            .onSuccess { close(onDismiss) }
                            .onFailure { status = tr("Échec : ${it.message}", "Failed: ${it.message}") }
                        working = false
                    }
                },
            )
        },
    ) {
        SheetCard {
            SheetField(token, { token = it.trim(); status = null }, t("Jeton", "Token"), "listenbrainz.org/settings", enabled = !working, isPassword = true, keyboardOptions = plain)
        }
        if (working) SheetNote(t("Connexion…", "Connecting…"))
        status?.let { SheetNote(it, Alert.Red) }
    }
}
