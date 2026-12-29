package com.ikko.aura.ui.screens.settings

import com.ikko.aura.ui.components.Alert
import com.ikko.aura.ui.components.GlassSheet
import com.ikko.aura.ui.components.SheetCard
import com.ikko.aura.ui.components.SheetField
import com.ikko.aura.ui.components.SheetNote
import com.ikko.aura.ui.components.SheetPill
import com.ikko.aura.ui.components.SheetRound
import com.ikko.aura.ui.components.SheetRule
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.source.remote.RemoteKind
import com.ikko.aura.source.remote.SourceConfigEntity
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.launch

@Composable
fun SourceDialog(
    initial: SourceConfigEntity?,
    onDismiss: () -> Unit,
    onTest: suspend (RemoteKind, String, String, String) -> String?,
    onSave: (RemoteKind, String, String, String, String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val kind = RemoteKind.SUBSONIC
    val u = designUnit()
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.baseUrl.orEmpty()) }
    var user by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var statusOk by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val canSave = url.isNotBlank() && user.isNotBlank() && (initial != null || password.isNotEmpty())

    val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)
    GlassSheet(
        title = kind.label,
        onDismiss = onDismiss,
        action = { close -> SheetRound(CupertinoIcons.Check, t("Enregistrer", "Save"), { close { onSave(kind, name, url, user, password) } }, enabled = canSave, filled = true) },
    ) { close ->
        SheetCard {
            SheetField(name, { name = it }, t("Nom", "Name"), t("Facultatif", "Optional"), next = true)
            SheetRule()
            SheetField(url, { url = it; status = null }, t("Adresse", "Server URL"), "http://192.168.1.20:4533", next = true, keyboardOptions = plain.copy(keyboardType = KeyboardType.Uri))
            SheetRule()
            SheetField(user, { user = it; status = null }, t("Identifiant", "Username"), next = true, keyboardOptions = plain)
            SheetRule()
            SheetField(password, { password = it; status = null }, t("Mot de passe", "Password"), if (initial == null) "" else t("Inchangé", "Unchanged"), isPassword = true, keyboardOptions = plain.copy(keyboardType = KeyboardType.Password))
        }
        status?.let { SheetNote(it, if (statusOk) Color(0xFF7BE89A) else Alert.Red) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 20f)) {
            SheetPill(
                label = if (testing) t("Test…", "Testing…") else t("Tester", "Test"),
                enabled = !testing && url.isNotBlank() && user.isNotBlank() && password.isNotEmpty(),
                onClick = {
                    testing = true
                    status = null
                    scope.launch {
                        val error = onTest(kind, url, user, password)
                        statusOk = error == null
                        status = if (error == null) tr("Connexion réussie", "Connection successful") else tr("Échec : $error", "Failed: $error")
                        testing = false
                    }
                },
                modifier = Modifier.weight(1f),
            )
            if (onDelete != null) SheetPill(t("Supprimer", "Delete"), { close(onDelete) }, Modifier.weight(1f), color = Alert.Red)
        }
    }
}
