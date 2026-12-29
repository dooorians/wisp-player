package com.ikko.aura.ui.equalizer

import com.ikko.aura.ui.components.Alert
import com.ikko.aura.ui.components.GlassSheet
import com.ikko.aura.ui.components.SheetCard
import com.ikko.aura.ui.components.SheetField
import com.ikko.aura.ui.components.SheetNote
import com.ikko.aura.ui.components.SheetRound
import com.ikko.aura.ui.components.SheetRule
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.core.audio.dsp.BuiltInProfiles
import com.ikko.aura.core.audio.dsp.IsoBands
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tCount
import com.ikko.aura.i18n.tr
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.screens.settings.LocalSettingsRise
import com.ikko.aura.ui.screens.settings.SettingsDangerColor
import com.ikko.aura.ui.screens.settings.SettingsDivider
import com.ikko.aura.ui.screens.settings.SettingsGlassDialog
import com.ikko.aura.ui.screens.settings.SettingsGroup
import com.ikko.aura.ui.screens.settings.SettingsHeader
import com.ikko.aura.ui.screens.settings.SettingsMenuOption
import com.ikko.aura.ui.screens.settings.SettingsMenuPillRow
import com.ikko.aura.ui.screens.settings.SettingsPillButton
import com.ikko.aura.ui.screens.settings.SettingsRise
import com.ikko.aura.ui.screens.settings.SettingsRow
import com.ikko.aura.ui.screens.settings.SettingsSwitchRow
import com.ikko.aura.ui.screens.settings.SETTINGS_ROW_INSET_U
import com.ikko.aura.ui.screens.settings.SETTINGS_TITLE_LINE_U
import com.ikko.aura.ui.screens.settings.SETTINGS_TITLE_SIZE_U
import com.ikko.aura.ui.screens.settings.SETTINGS_VALUE_SIZE_U
import com.ikko.aura.ui.screens.settings.settingsAccent
import com.ikko.aura.ui.screens.settings.settingsPageBody
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import java.util.Locale

@Composable
fun EqualizerScreen(
    navController: NavHostController,
    viewModel: EqualizerViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val accent = settingsAccent()
    val isEnglish = LocalIsEnglish.current
    val u = designUnit()
    var dialog by rememberSaveable { mutableStateOf<EqDialog?>(null) }
    val rise = remember { SettingsRise() }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSettingsRise provides rise) {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxSize().settingsPageBody().verticalScroll(scroll, flingBehavior = com.ikko.aura.ui.components.rememberGlideFling())) {
                SettingsHeader(t("Égaliseur", "Equalizer"), onBack = { navController.popBackStack() })

                SettingsGroup {
                    SettingsSwitchRow(
                        title = t("Égaliseur", "Equalizer"),
                        checked = ui.enabled,
                        onCheckedChange = viewModel::setEnabled,
                    )
                    SettingsDivider()
                    SettingsMenuPillRow(
                        title = t("Préréglage", "Preset"),
                        selectedLabel = ui.profileName?.let { BuiltInProfiles.localizedName(ui.profileId, it, isEnglish) } ?: t("Personnalisé", "Custom"),
                        options = (ui.builtInProfiles + ui.customProfiles).map { profile ->
                            SettingsMenuOption(
                                label = profile.displayName(isEnglish),
                                selected = profile.id == ui.profileId,
                                onSelect = { viewModel.applyProfile(profile) },
                            )
                        },
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = t("Normalisation (R128)", "Normalization (R128)"),
                        checked = ui.normalizationEnabled,
                        onCheckedChange = viewModel::setNormalization,
                    )
                }

                SettingsGroup(title = t("Réponse en fréquence", "Frequency Response")) {
                    Column(Modifier.padding(horizontal = u * 28f, vertical = u * 24f)) {
                        ui.parametric?.let { filters ->
                            Text(
                                text = tCount(filters.size, "AutoEq · ${filters.size} filtre", "AutoEq · ${filters.size} filtres", "AutoEq · ${filters.size} filter", "AutoEq · ${filters.size} filters"),
                                color = lerp(accent, Color.White, 0.30f),
                                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(30f)),
                                modifier = Modifier.padding(bottom = u * 12f),
                            )
                        }
                        FrequencyResponseGraph(
                            bands = viewModel.bands,
                            parametric = ui.parametric,
                            active = ui.enabled,
                            accent = accent,
                            modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(u * 22f)),
                        )
                    }
                }

                SettingsGroup(title = t("Bandes", "Bands")) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = u * 12f, vertical = u * 28f),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        for (band in 0 until IsoBands.COUNT) {
                            BandSlider(
                                label = IsoBands.LABELS[band],
                                gain = viewModel.bands.gains[band],
                                accent = accent,
                                active = ui.enabled && ui.parametric == null,
                                onDragStart = { viewModel.onBandDragStart(band) },
                                onChange = { viewModel.onBandChange(band, it) },
                                onDragEnd = { viewModel.onBandDragEnd(band) },
                                onReset = { viewModel.resetBand(band) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = u * 28f, end = u * 28f, bottom = u * 28f),
                        horizontalArrangement = Arrangement.spacedBy(u * 16f),
                    ) {
                        SettingsPillButton(
                            label = t("À plat", "Flat"),
                            icon = CupertinoIcons.Refresh,
                            onClick = viewModel::resetFlat,
                            modifier = Modifier.weight(1f),
                        )
                        SettingsPillButton(
                            label = t("Sauver", "Save"),
                            primary = true,
                            onClick = { dialog = EqDialog.Save },
                            modifier = Modifier.weight(1f),
                        )
                        SettingsPillButton(
                            label = "AutoEq",
                            onClick = { dialog = EqDialog.AutoEq },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                SettingsGroup(title = t("Préampli & limiteur", "Preamp & Limiter")) {
                    SettingsSwitchRow(
                        title = t("Préampli auto", "Auto Preamp"),
                        checked = ui.autoPreamp,
                        onCheckedChange = viewModel::setAutoPreamp,
                    )
                    SettingsDivider()
                    LabelledSlider(
                        title = t("Préampli manuel", "Manual Preamp"),
                        value = ui.preampDb,
                        valueLabel = formatDb(ui.preampDb, isEnglish),
                        range = -12f..12f,
                        steps = 47,
                        onChange = viewModel::setPreamp,
                    )
                    if (ui.normalizationEnabled) {
                        SettingsDivider()
                        LabelledSlider(
                            title = t("Loudness cible", "Target Loudness"),
                            value = ui.targetLufs,
                            valueLabel = formatLufs(ui.targetLufs, isEnglish),
                            range = -23f..-8f,
                            steps = 14,
                            onChange = viewModel::setTargetLufs,
                        )
                    }
                }

                ui.bluetoothDevice?.let { device ->
                    val saved = ui.profileId != null
                    SettingsGroup(title = "Bluetooth") {
                        SettingsSwitchRow(
                            title = t("Lier à « $device »", "Link to “$device”"),
                            checked = ui.deviceProfileId != null,
                            onCheckedChange = {
                                if (saved || !it) viewModel.setDeviceAssociation(it)
                                else com.ikko.aura.ui.components.Notice.say(tr("Enregistre d'abord ce profil", "Save this preset first"))
                            },
                        )
                    }
                }

                if (ui.customProfiles.isNotEmpty()) {
                    SettingsGroup(title = t("Profils enregistrés", "Saved Presets")) {
                        ui.customProfiles.forEachIndexed { i, profile ->
                            if (i > 0) SettingsDivider()
                            SettingsRow(
                                title = profile.name,
                                onClick = { viewModel.applyProfile(profile) },
                                trailing = {
                                    Box(
                                        Modifier.size(36.dp).clip(CircleShape).clickable { viewModel.deleteProfile(profile.id) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(CupertinoIcons.Delete, t("Supprimer ${profile.name}", "Delete ${profile.name}"), tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(20.dp))
                                    }
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(LocalPlayerPillHeight.current + u * 64f))
            }
        }

        when (dialog) {
            EqDialog.Save -> EqTextDialog(
                title = t("Enregistrer le profil", "Save Preset"),
                namePlaceholder = t("Nom du profil", "Preset name"),
                initialName = ui.profileName.takeIf { ui.profileId?.startsWith("custom:") == true }.orEmpty(),
                onDismiss = { dialog = null },
                onConfirm = { name, _ ->
                    viewModel.saveAs(name)
                    true
                },
            )
            EqDialog.AutoEq -> EqTextDialog(
                title = t("Importer AutoEq", "Import AutoEq"),
                namePlaceholder = t("Nom (ex. modèle du casque)", "Name (e.g. headphone model)"),
                bodyPlaceholder = t(
                    "Coller ParametricEQ.txt\n\nPreamp: -6.2 dB\nFilter 1: ON LSC Fc 105 Hz Gain 6.0 dB Q 0.70",
                    "Paste ParametricEQ.txt\n\nPreamp: -6.2 dB\nFilter 1: ON LSC Fc 105 Hz Gain 6.0 dB Q 0.70",
                ),
                onDismiss = { dialog = null },
                onConfirm = { name, body -> viewModel.importAutoEq(name, body) },
            )
            null -> Unit
        }
    }
}

private enum class EqDialog { Save, AutoEq }

private fun formatDb(db: Float, isEnglish: Boolean = AppLocale.isEnglish): String =
    if (kotlin.math.abs(db) < 0.05f) "0 dB" else String.format(if (isEnglish) Locale.US else Locale.FRANCE, "%+.1f dB", db).replace('-', '−')

private fun formatLufs(lufs: Float, isEnglish: Boolean = AppLocale.isEnglish): String =
    String.format(if (isEnglish) Locale.US else Locale.FRANCE, "%.0f LUFS", lufs).replace('-', '−')

@Composable
private fun LabelledSlider(
    title: String,
    value: Float,
    valueLabel: String,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    val u = designUnit()
    val accent = settingsAccent()
    Column(Modifier.fillMaxWidth().padding(horizontal = u * SETTINGS_ROW_INSET_U, vertical = u * 22f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                color = Color.White,
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(SETTINGS_TITLE_SIZE_U), lineHeight = designSp(SETTINGS_TITLE_LINE_U)),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueLabel,
                color = Color.White.copy(alpha = 0.72f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = designSp(SETTINGS_VALUE_SIZE_U),
                    fontFeatureSettings = TABULAR_NUMBERS,
                ),
            )
        }
        com.ikko.aura.ui.screens.settings.SettingsSlider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
        )
    }
}

@Composable
private fun EqTextDialog(
    title: String,
    namePlaceholder: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, body: String) -> Boolean,
    initialName: String = "",
    bodyPlaceholder: String? = null,
) {
    var name by remember { mutableStateOf(initialName) }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val canConfirm = if (bodyPlaceholder != null) body.isNotBlank() else name.isNotBlank()

    GlassSheet(
        title = title,
        onDismiss = onDismiss,
        action = { close -> SheetRound(CupertinoIcons.Check, t("Valider", "Save"), { if (onConfirm(name, body)) close(onDismiss) else error = true }, enabled = canConfirm, filled = true) },
    ) {
        SheetCard {
            SheetField(name, { name = it }, t("Nom", "Name"), namePlaceholder)
            if (bodyPlaceholder != null) {
                SheetRule()
                SheetField(body, { body = it; error = false }, placeholder = bodyPlaceholder, singleLine = false)
            }
        }
        if (error) SheetNote(t("Aucun filtre AutoEq reconnu.", "No valid AutoEq filters found."), Alert.Red)
    }
}
