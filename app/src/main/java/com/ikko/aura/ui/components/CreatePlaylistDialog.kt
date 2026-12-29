package com.ikko.aura.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.ikko.aura.data.playlist.SmartKind
import com.ikko.aura.data.playlist.SmartRule
import com.ikko.aura.i18n.t
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Nouvelle playlist": one of the app's windows ([GlassSheet]). The cover on the left, the name on a card as tall as it; the rule of a playlist that
 * fills itself under them.
 */
@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, artworkUri: String?) -> Unit,
    /** Given where a playlist is made for itself: it can then be a smart one. An empty name is the rule's own. */
    onCreateSmart: ((name: String, artworkUri: String?, rule: SmartRule) -> Unit)? = null,
    /** How many songs a rule gathers today, shown under the choice. */
    countOf: (suspend (SmartRule) -> Int)? = null,
    /** The rule of a playlist that exists: only the rule is chosen, and [onCreateSmart] gives it back. */
    editing: SmartRule? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    var name by remember { mutableStateOf("") }
    var smart by remember { mutableStateOf(editing != null) }
    var rule by remember { mutableStateOf(editing ?: SmartRule(SmartKind.LIKED_NEVER_REPLAYED)) }
    val cardFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var selectedArtworkUri by remember { mutableStateOf<String?>(null) }
    var artworkBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        // Once the window has settled: the keyboard coming up in the middle of it moved it twice.
        delay(420L)
        if (!smart) runCatching { focusRequester.requestFocus() }
    }

    fun submit(close: (() -> Unit) -> Unit) {
        val trimmed = name.trim()
        if (!smart && trimmed.isEmpty()) return
        close { if (smart) onCreateSmart?.invoke(trimmed, selectedArtworkUri, rule) else onCreate(trimmed, selectedArtworkUri) }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val savedUri = withContext(Dispatchers.IO) {
                runCatching {
                    val coversDir = File(context.filesDir, "playlist_covers").apply { mkdirs() }
                    val targetFile = File(coversDir, "custom_${System.currentTimeMillis()}.jpg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        targetFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    val bmp = runCatching {
                        val src = android.graphics.ImageDecoder.createSource(targetFile)
                        android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                            decoder.isMutableRequired = true
                            // Only a thumbnail is shown here: a phone's whole photo is hundreds of megabytes, more than a page may draw.
                            val longest = maxOf(info.size.width, info.size.height)
                            if (longest > 512) {
                                val scale = 512f / longest
                                decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                            }
                        }
                    }.getOrNull()
                    Pair(Uri.fromFile(targetFile).toString(), bmp)
                }.getOrNull()
            }
            if (savedUri != null) {
                selectedArtworkUri = savedUri.first
                artworkBitmap = savedUri.second
            }
        }
    }

    val u = designUnit()
    GlassSheet(
        title = if (editing != null) t("Règle de la playlist", "Smart Rule") else t("Nouvelle playlist", "New Playlist"),
        onDismiss = onDismiss,
        action = { close ->
            SheetRound(CupertinoIcons.Check, if (editing != null) t("Enregistrer", "Save") else t("Créer", "Create"), { submit(close) }, enabled = smart || name.isNotBlank(), filled = true)
        },
        // In the title's place: over the keyboard there is no room for one more line.
        middle = if (onCreateSmart == null || editing != null) null else {
            {
                SmartOrNot(smart) { chosen ->
                    smart = chosen
                    // The choices need the room the keyboard takes. The focus goes to the card: only cleared, it came back to the name.
                    if (chosen) {
                        runCatching { cardFocus.requestFocus() }
                        keyboard?.hide()
                    }
                }
            }
        },
    ) { close ->
        val typing by typing()
        val side = u * (if (typing) 150f else 210f)
        val round = RoundedCornerShape(u * (if (typing) 50f else 66f))
        Column(Modifier.fillMaxWidth().focusRequester(cardFocus).focusable(), verticalArrangement = Arrangement.spacedBy(u * Sheet.GAP_U)) {
            if (editing == null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 24f)) {
                Box(
                    modifier = Modifier
                        .size(side)
                        .pressScale(pressedScale = 0.94f)
                        .windowButton(Sheet.Fill, round)
                        .clip(round)
                        .clickable(remember { MutableInteractionSource() }, null) {
                            haptics.perform(Haptic.Tap)
                            photoPicker.launch(arrayOf("image/*"))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = artworkBitmap
                    if (bmp != null) Image(
                        bitmap = remember(bmp) { bmp.asImageBitmap() },
                        contentDescription = t("Changer la pochette", "Change Artwork"),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    ) else Icon(
                        CupertinoIcons.Photo,
                        contentDescription = t("Choisir une pochette", "Choose Artwork"),
                        tint = Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.size(u * (if (typing) 58f else 74f)),
                    )
                }
                Box(Modifier.weight(1f).height(side).clip(round).background(Sheet.Card), contentAlignment = Alignment.Center) {
                    SheetField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = if (smart) rule.title else t("Nom de la playlist", "Playlist name"),
                        sizeU = 42f,
                        focus = focusRequester,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit(close) }),
                    )
                }
            }
            if (smart) SmartRulePicker(rule, onRule = { rule = it }, countOf = countOf)
        }
    }
}
