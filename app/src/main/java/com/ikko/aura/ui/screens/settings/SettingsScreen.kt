package com.ikko.aura.ui.screens.settings

import com.ikko.aura.ui.components.Alert
import com.ikko.aura.ui.components.GlassSheet
import com.ikko.aura.ui.components.Sheet
import com.ikko.aura.ui.components.SheetCard
import com.ikko.aura.ui.components.SheetChoice
import com.ikko.aura.ui.components.SheetField
import com.ikko.aura.ui.components.SheetLine
import com.ikko.aura.ui.components.SheetNote
import com.ikko.aura.ui.components.SheetPill
import com.ikko.aura.ui.components.SheetRound
import com.ikko.aura.ui.components.SheetRule
import com.ikko.aura.ui.components.sheetStyle
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.BuildConfig
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.ArtistLayoutMode
import com.ikko.aura.data.StreamQuality
import com.ikko.aura.data.TrackLayoutMode
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.source.remote.SourceConfigEntity
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA
import com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS
import com.ikko.aura.ui.components.LocalEctoPalette
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.ProfileAvatar
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.LastFmViewModel
import com.ikko.aura.viewmodel.ListenBrainzViewModel
import com.ikko.aura.viewmodel.RecoSettingsViewModel
import com.ikko.aura.i18n.AppLanguage
import com.ikko.aura.i18n.AppLocale
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.viewmodel.SettingsViewModel
import com.ikko.aura.viewmodel.SourcesViewModel

/** Cleanly organized Settings subpages (each opens with the unified Hero settings trip). */
private enum class SettingsPage(private val titleFr: String, private val titleEn: String) {
    LIBRARY("Bibliothèque", "Library"),
    LANGUAGE("Langue", "Language"),
    PLAYBACK("Lecture", "Playback"),
    SOURCES("Sources", "Sources"),
    AUDIO_QUALITY("Qualité audio", "Audio Quality"),
    SCROBBLING("Scrobbling", "Scrobbling"),
    RECOMMENDATIONS("Recommandations", "Recommendations"),
    PROFILE("Profil", "Profile"),
    ABOUT("À propos", "About"),
    ;

    val title: String get() = tr(titleFr, titleEn)
}

@Composable
fun SettingsScreen(
    navController: NavHostController,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    SettingsHub(settingsViewModel, navController, onBack = { navController.popBackStack() })
}

@Composable
fun SettingsPageScreen(
    navController: NavHostController,
    pageName: String?,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val page = SettingsPage.entries.firstOrNull { it.name == pageName }
    if (page == null) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }
    SettingsPageContent(page, settingsViewModel, navController, onBack = { navController.popBackStack() })
}

// ---------------------------------------------------------------------------------------------------------------------

private const val TITLE_SIZE_U = 74f
private const val TITLE_LINE_U = 82f
private const val SUBTITLE_SIZE_U = 31f
private const val SUBTITLE_LINE_U = 38f
private const val SUBTITLE_GAP_U = 4f

@Composable
internal fun SettingsHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable RowScope.(blockHeightU: Float) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val titleStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = designSp(TITLE_SIZE_U),
        lineHeight = designSp(TITLE_LINE_U),
        letterSpacing = designSp(TITLE_SIZE_U * -0.03f),
    )
    val ink = rememberListInk()
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = u * 112f, start = u * 40f, end = u * 40f, bottom = u * 24f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f, fill = trailing != null)) {
                Text(
                    text = title,
                    color = ink.title,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .heroRipple(pageKey = pageKey)
                        .settingsPageTitle(title, titleStyle, ink.title),
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        color = ink.secondary,
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = designSp(SUBTITLE_SIZE_U),
                        lineHeight = designSp(SUBTITLE_LINE_U),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(top = u * SUBTITLE_GAP_U)
                            .heroRipple(pageKey = pageKey)
                            .heroRise(0, rows = true),
                    )
                }
            }
            trailing?.invoke(this, TITLE_LINE_U + if (subtitle != null) SUBTITLE_GAP_U + SUBTITLE_LINE_U else 0f)
        }
        if (trailing != null) {
            Box(
                Modifier
                    .padding(start = u * 40f, end = u * 40f, top = u * 6f, bottom = u * 8f)
                    .fillMaxWidth()
                    .height(u * 1.5f)
                    .background(Color.White.copy(alpha = 0.16f)),
            )
        }
    }
}

@Composable
private fun SettingsHub(
    settingsViewModel: SettingsViewModel,
    navController: NavHostController,
    onBack: () -> Unit,
) {
    val haptics = com.ikko.aura.ui.components.rememberHaptics()
    val firstName by settingsViewModel.profileFirstName.collectAsStateWithLifecycle()
    val profileUri by settingsViewModel.profileImageUri.collectAsStateWithLifecycle()

    val u = designUnit()
    val hero = LocalHero.current
    val ink = rememberListInk()

    val isEnglish = LocalIsEnglish.current
    fun openPage(page: SettingsPage) = navController.navigate(AuraDestination.SettingsPagePattern.route(page.name))
    fun routeOf(page: SettingsPage) = AuraDestination.SettingsPagePattern.route(page.name)

    SettingsPageScaffold(title = t("Réglages", "Settings"), onBack = onBack) {
        // Profile card: a little taller than a row, never as tall as the mini player.
        SettingsGroup {
            val profileRoute = routeOf(SettingsPage.PROFILE)
            val tripKey = tripKeyOf(profileRoute)
            val anchor = remember { HeroAnchor() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(u * 156f)
                    .heroAnchor(tripKey, anchor)
                    .pressScale(
                        pressedScale = 0.975f,
                        highlightAlpha = LIST_ROW_PRESS_ALPHA,
                        highlightRadius = LIST_ROW_PRESS_RADIUS,
                        highlightOutset = (-4).dp,
                        highlightInsetY = 2.dp,
                        lit = com.ikko.aura.ui.components.rememberLit(tripKey),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        haptics.perform(com.ikko.aura.ui.components.Haptic.Tap)
                        if (hero.begin(
                                key = tripKey,
                                uri = null,
                                cacheKey = null,
                                cover = anchor,
                                radiusPx = 0f,
                                title = null,
                                sub = null,
                                drawCover = false,
                            )
                        ) openPage(SettingsPage.PROFILE)
                    }
                    .padding(horizontal = u * SETTINGS_ROW_INSET_U),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(u * 28f),
            ) {
                ProfileAvatar(imageUri = profileUri, modifier = Modifier.size(u * 108f), contentDescription = t("Profil", "Profile"))
                Text(
                    text = firstName.ifBlank { t("Ton profil", "Your Profile") },
                    color = ink.title,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = designSp(46f),
                        lineHeight = designSp(54f),
                        letterSpacing = designSp(46f * -0.02f),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ChevronTrailing()
            }
        }

        // Affichage
        SettingsGroup(title = t("Affichage", "Display")) {
            SettingsRow(
                title = SettingsPage.LIBRARY.title,
                icon = CupertinoIcons.AlbumFilled,
                tripRoute = routeOf(SettingsPage.LIBRARY),
                onClick = { openPage(SettingsPage.LIBRARY) },
                trailing = { ChevronTrailing() },
            )
            SettingsDivider(withIcon = true)
            SettingsRow(
                title = SettingsPage.LANGUAGE.title,
                icon = CupertinoIcons.Globe,
                tripRoute = routeOf(SettingsPage.LANGUAGE),
                onClick = { openPage(SettingsPage.LANGUAGE) },
                trailing = { ChevronTrailing() },
            )
        }

        // Audio et sources
        SettingsGroup(title = t("Audio et sources", "Audio & Sources")) {
            SettingsRow(
                title = SettingsPage.PLAYBACK.title,
                icon = CupertinoIcons.PlayCircleFilled,
                tripRoute = routeOf(SettingsPage.PLAYBACK),
                onClick = { openPage(SettingsPage.PLAYBACK) },
                trailing = { ChevronTrailing() },
            )
            SettingsDivider(withIcon = true)
            SettingsRow(
                title = SettingsPage.SOURCES.title,
                icon = CupertinoIcons.CloudFilled,
                tripRoute = routeOf(SettingsPage.SOURCES),
                onClick = { openPage(SettingsPage.SOURCES) },
                trailing = { ChevronTrailing() },
            )
            SettingsDivider(withIcon = true)
            SettingsRow(
                title = SettingsPage.SCROBBLING.title,
                icon = CupertinoIcons.PaperplaneFilled,
                tripRoute = routeOf(SettingsPage.SCROBBLING),
                onClick = { openPage(SettingsPage.SCROBBLING) },
                trailing = { ChevronTrailing() },
            )
        }

        // Pour toi
        SettingsGroup(title = t("Pour toi", "For You")) {
            SettingsRow(
                title = SettingsPage.RECOMMENDATIONS.title,
                icon = CupertinoIcons.HeartFilled,
                tripRoute = routeOf(SettingsPage.RECOMMENDATIONS),
                onClick = { openPage(SettingsPage.RECOMMENDATIONS) },
                trailing = { ChevronTrailing() },
            )
        }

        // Sans titre de section : À propos
        SettingsGroup {
            SettingsRow(
                title = SettingsPage.ABOUT.title,
                icon = CupertinoIcons.InfoCircleFilled,
                tripRoute = routeOf(SettingsPage.ABOUT),
                onClick = { openPage(SettingsPage.ABOUT) },
                trailing = { ChevronTrailing() },
            )
        }
    }
}

@Composable
private fun SettingsPageContent(
    page: SettingsPage,
    vm: SettingsViewModel,
    navController: NavHostController,
    onBack: () -> Unit,
) {
    // Reading LocalIsEnglish guarantees the header title updates live if language changes on this page.
    LocalIsEnglish.current
    SettingsPageScaffold(title = page.title, onBack = onBack) {
        when (page) {
            SettingsPage.LIBRARY -> LibraryPage(vm, navController)
            SettingsPage.LANGUAGE -> LanguagePage(vm)
            SettingsPage.PLAYBACK -> PlaybackPage(vm, navController)
            SettingsPage.SOURCES -> SourcesPage(vm, navController)
            SettingsPage.AUDIO_QUALITY -> AudioQualityPage(vm)
            SettingsPage.SCROBBLING -> ScrobblingPage()
            SettingsPage.RECOMMENDATIONS -> RecommendationsPage(navController, vm)
            SettingsPage.PROFILE -> ProfilePage(vm)
            SettingsPage.ABOUT -> AboutPage(vm)
        }
    }
}

@Composable
private fun LanguagePage(vm: SettingsViewModel) {
    val selected by vm.appLanguage.collectAsStateWithLifecycle()
    val isEnglish = LocalIsEnglish.current
    val u = designUnit()

    SettingsGroup(
        title = t("Langue de l’app", "App Language"),
        footer = t(
            "En mode Système, Wisp suit la langue de ton appareil.",
            "In System mode, Wisp follows your device language.",
        ),
    ) {
        AppLanguage.entries.forEachIndexed { index, language ->
            if (index > 0) SettingsDivider()
            SettingsRow(
                title = language.label(isEnglish),
                onClick = { vm.setAppLanguage(language) },
                trailing = if (selected == language) {
                    {
                        Icon(
                            imageVector = CupertinoIcons.Check,
                            contentDescription = t("Sélectionné", "Selected"),
                            tint = Color.White,
                            modifier = Modifier.size(u * 46f),
                        )
                    }
                } else null,
            )
        }
    }
}

// --- Subpages (clean text-first style: no icons, 142u rows, 138x60u switches, no mockups) ---

private enum class LibraryLayoutPicker { ALBUMS, TRACKS, ARTISTS, PLAYLISTS }

@Composable
private fun LibraryPage(vm: SettingsViewModel, navController: NavHostController) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    LocalIsEnglish.current

    SettingsGroup(title = t("Affichage", "Display")) {
        SettingsMenuPillRow(
            title = t("Albums", "Albums"),
            selectedLabel = shortLayoutLabel(ui.albumLayoutMode.label),
            options = AlbumLayoutMode.entries.map { mode ->
                SettingsMenuOption(
                    label = mode.label,
                    selected = ui.albumLayoutMode == mode,
                    onSelect = { vm.setAlbumLayoutMode(mode) },
                )
            },
        )
        SettingsDivider()
        SettingsMenuPillRow(
            title = t("Titres", "Songs"),
            selectedLabel = shortLayoutLabel(ui.trackLayoutMode.label),
            options = TrackLayoutMode.entries.map { mode ->
                SettingsMenuOption(
                    label = mode.label,
                    selected = ui.trackLayoutMode == mode,
                    onSelect = { vm.setTrackLayoutMode(mode) },
                )
            },
        )
        SettingsDivider()
        SettingsMenuPillRow(
            title = t("Artistes", "Artists"),
            selectedLabel = shortLayoutLabel(ui.artistLayoutMode.label),
            options = ArtistLayoutMode.entries.map { mode ->
                SettingsMenuOption(
                    label = mode.label,
                    selected = ui.artistLayoutMode == mode,
                    onSelect = { vm.setArtistLayoutMode(mode) },
                )
            },
            preferAbove = true,
        )
        SettingsDivider()
        SettingsMenuPillRow(
            title = t("Playlists", "Playlists"),
            selectedLabel = shortLayoutLabel(ui.playlistLayoutMode.label),
            options = AlbumLayoutMode.entries.map { mode ->
                SettingsMenuOption(
                    label = mode.label,
                    selected = ui.playlistLayoutMode == mode,
                    onSelect = { vm.setPlaylistLayoutMode(mode) },
                )
            },
            preferAbove = true,
        )
    }

    SettingsGroup(title = t("Fichiers de l'appareil", "On-Device Files")) {
        SettingsRow(
            title = t("Rescanner la bibliothèque", "Rescan Library"),
            onClick = { if (!ui.isScanning) vm.rescanLibrary() },
            trailing = if (ui.isScanning) {
                { CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) }
            } else null,
        )
        SettingsDivider()
        SettingsRow(
            title = t("Parcourir par dossiers", "Browse Folders"),
            tripRoute = "librarypage/folders",
            onClick = { navController.navigate(AuraDestination.LibraryPagePattern.route("folders")) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Détecter les doublons", "Find Duplicates"),
            tripRoute = AuraDestination.Duplicates.route,
            onClick = { navController.navigate(AuraDestination.Duplicates.route) },
            trailing = { ChevronTrailing() },
        )
    }
}

@Composable
private fun PlaybackPage(vm: SettingsViewModel, navController: NavHostController) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    val isEnglish = LocalIsEnglish.current

    SettingsGroup(title = t("Transitions", "Transitions")) {
        SettingsSwitchRow(
            title = "Automix",
            checked = ui.automixEnabled,
            onCheckedChange = vm::setAutomixEnabled,
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = t("Ignorer les silences", "Skip Silence"),
            checked = ui.trimSilenceEnabled,
            onCheckedChange = vm::setTrimSilenceEnabled,
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = t("Fondu au changement", "Crossfade on Skip"),
            checked = ui.smoothSkipEnabled,
            onCheckedChange = vm::setSmoothSkipEnabled,
        )
        if (ui.smoothSkipEnabled) {
            SettingsDivider()
            SmoothSkipDuration(ui.smoothSkipSeconds, vm::setSmoothSkipSeconds)
        }
    }

    SettingsGroup(title = t("Son et outils", "Sound & Tools")) {
        SettingsRow(
            title = t("Égaliseur", "Equalizer"),
            tripRoute = AuraDestination.Equalizer.route,
            onClick = { navController.navigate(AuraDestination.Equalizer.route) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsMenuPillRow(
            title = t("Minuteur de veille", "Sleep Timer"),
            selectedLabel = ui.sleepMinutesLeft?.let { "$it min" } ?: t("Arrêt", "Off"),
            preferAbove = true,
            options = buildList {
                if (ui.sleepMinutesLeft != null) {
                    add(
                        SettingsMenuOption(
                            label = t("Désactiver", "Turn Off"),
                            selected = false,
                            onSelect = { vm.cancelSleepTimer() },
                        ),
                    )
                }
                val durations = if (isEnglish) {
                    listOf(15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "1 hour", 90 to "1h 30m")
                } else {
                    listOf(15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "1 heure", 90 to "1 h 30")
                }
                durations.forEach { (minutes, label) ->
                    add(
                        SettingsMenuOption(
                            label = label,
                            selected = ui.sleepMinutesLeft == minutes,
                            onSelect = { vm.startSleepTimer(minutes) },
                        ),
                    )
                }
            },
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = t("Paroles en ligne", "Online Lyrics"),
            checked = ui.onlineLyricsEnabled,
            onCheckedChange = vm::setOnlineLyricsEnabled,
        )
    }
}

@Composable
private fun ScrobblingPage() {
    val lastFm = hiltViewModel<LastFmViewModel>().lastFm
    val lastFmUser by lastFm.user.collectAsStateWithLifecycle()
    val lastFmOn by lastFm.enabled.collectAsStateWithLifecycle()
    var showLastFm by remember { mutableStateOf(false) }

    val listenBrainz = hiltViewModel<ListenBrainzViewModel>().listenBrainz
    val listenBrainzUser by listenBrainz.user.collectAsStateWithLifecycle()
    val listenBrainzOn by listenBrainz.enabled.collectAsStateWithLifecycle()
    var showListenBrainz by remember { mutableStateOf(false) }

    SettingsGroup(title = "Last.fm") {
        if (lastFmUser == null) {
            SettingsRow(
                title = t("Connecter Last.fm", "Connect Last.fm"),
                onClick = { showLastFm = true },
                trailing = { ChevronTrailing() },
            )
        } else {
            SettingsRow(
                title = lastFmUser.orEmpty(),
                onClick = { lastFm.setEnabled(!lastFmOn) },
                trailing = { IosSwitch(lastFmOn, lastFm::setEnabled) },
            )
            SettingsDivider()
            SettingsRow(
                title = t("Déconnecter Last.fm", "Disconnect Last.fm"),
                danger = true,
                onClick = { lastFm.logout() },
            )
        }
    }

    SettingsGroup(title = "ListenBrainz") {
        if (listenBrainzUser == null) {
            SettingsRow(
                title = t("Connecter ListenBrainz", "Connect ListenBrainz"),
                onClick = { showListenBrainz = true },
                trailing = { ChevronTrailing() },
            )
        } else {
            SettingsRow(
                title = listenBrainzUser.orEmpty(),
                onClick = { listenBrainz.setEnabled(!listenBrainzOn) },
                trailing = { IosSwitch(listenBrainzOn, listenBrainz::setEnabled) },
            )
            SettingsDivider()
            SettingsRow(
                title = t("Déconnecter ListenBrainz", "Disconnect ListenBrainz"),
                danger = true,
                onClick = { listenBrainz.logout() },
            )
        }
    }

    if (showLastFm) LastFmDialog(lastFm) { showLastFm = false }
    if (showListenBrainz) ListenBrainzDialog(listenBrainz) { showListenBrainz = false }
}

@Composable
private fun AudioQualityPage(vm: SettingsViewModel) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    LocalIsEnglish.current
    val u = designUnit()
    var editingHifi by remember { mutableStateOf(false) }

    SettingsGroup(title = t("Qualité", "Quality")) {
        StreamQuality.entries.forEachIndexed { at, quality ->
            if (at > 0) SettingsDivider()
            SettingsRow(
                title = quality.label,
                onClick = { vm.setStreamQuality(quality) },
                trailing = if (ui.streamQuality == quality) {
                    {
                        Icon(
                            imageVector = CupertinoIcons.Check,
                            contentDescription = t("Sélectionné", "Selected"),
                            tint = Color.White,
                            modifier = Modifier.size(u * 46f),
                        )
                    }
                } else null,
            )
        }
    }

    SettingsGroup(title = "Hi-Fi Lossless") {
        SettingsRow(
            title = t("Instance Hi-Fi", "Hi-Fi Instance"),
            onClick = { editingHifi = true },
            trailing = { ChevronTrailing(ui.hifiInstanceUrl.ifBlank { t("Automatique", "Automatic") }) },
        )
    }

    if (editingHifi) {
        var draftUrl by remember { mutableStateOf(ui.hifiInstanceUrl) }
        var testing by remember { mutableStateOf(false) }
        var testStatus by remember { mutableStateOf<String?>(null) }
        GlassSheet(
            title = t("Instance Hi-Fi", "Hi-Fi Instance"),
            onDismiss = { editingHifi = false },
            action = { close -> SheetRound(CupertinoIcons.Check, t("Enregistrer", "Save"), { close { vm.setHifiInstanceUrl(draftUrl); editingHifi = false } }, filled = true) },
        ) {
            SheetCard { SheetField(draftUrl, { draftUrl = it; testStatus = null }, label = t("Adresse", "Address"), placeholder = t("Automatique", "Automatic")) }
            SheetPill(
                label = testStatus ?: t("Tester", "Test"),
                modifier = Modifier.fillMaxWidth(),
                enabled = !testing,
                onClick = {
                    testing = true
                    testStatus = tr("Test…", "Testing…")
                    vm.testHiFiInstance(draftUrl) { ok ->
                        testing = false
                        testStatus = if (ok) tr("Connexion réussie", "Connected") else tr("Aucune instance accessible", "No instance reachable")
                    }
                },
            )
        }
    }
}

@Composable
private fun SourcesPage(vm: SettingsViewModel, navController: NavHostController) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    val isEnglish = LocalIsEnglish.current
    val songs by vm.downloadedSongs.collectAsStateWithLifecycle()
    val bytes by vm.downloadedBytes.collectAsStateWithLifecycle()
    val failed by vm.failedDownloads.collectAsStateWithLifecycle()
    val cacheBytes by vm.streamCacheBytes.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshStreamCacheSize() }
    var confirmDownloads by remember { mutableStateOf(false) }
    var confirmCache by remember { mutableStateOf(false) }

    val sourcesViewModel: SourcesViewModel = hiltViewModel()
    val configs by sourcesViewModel.configs.collectAsStateWithLifecycle()
    val addons by vm.installedAddons.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SourceConfigEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var addingAddon by remember { mutableStateOf(false) }
    var inspectingAddon by remember { mutableStateOf<com.ikko.aura.source.addon.model.InstalledAddon?>(null) }
    val qualityRoute = AuraDestination.SettingsPagePattern.route(SettingsPage.AUDIO_QUALITY.name)

    SettingsGroup(title = "Streaming") {
        SettingsSwitchRow(
            title = "YouTube Music",
            checked = ui.ytmEnabled,
            onCheckedChange = vm::setYtmEnabled,
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = "JioSaavn",
            checked = ui.jioSaavnEnabled,
            onCheckedChange = vm::setJioSaavnEnabled,
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = "Hi-Fi Lossless",
            checked = ui.hifiEnabled,
            onCheckedChange = vm::setHifiEnabled,
        )
        SettingsDivider()
        SettingsMenuPillRow(
            title = t("Qualité audio", "Audio Quality"),
            selectedLabel = ui.streamQuality.label,
            preferAbove = true,
            options = StreamQuality.entries.map { quality ->
                SettingsMenuOption(
                    label = quality.label,
                    selected = ui.streamQuality == quality,
                    onSelect = { vm.setStreamQuality(quality) },
                )
            },
        )
        if (ui.hifiEnabled) {
            SettingsDivider()
            SettingsRow(
                title = t("Instance Hi-Fi", "Hi-Fi Instance"),
                tripRoute = qualityRoute,
                onClick = { navController.navigate(qualityRoute) },
                trailing = { ChevronTrailing(ui.hifiInstanceUrl.ifBlank { "Auto" }) },
            )
        }
    }

    SettingsGroup(title = t("Extensions", "Extensions")) {
        addons.forEach { addon ->
            SettingsRow(
                title = addon.name,
                onClick = { inspectingAddon = addon },
                trailing = { IosSwitch(addon.enabled) { vm.setAddonEnabled(addon.id, it) } },
            )
            SettingsDivider()
        }
        SettingsRow(
            title = t("Ajouter une extension", "Add Extension"),
            onClick = { addingAddon = true },
            trailing = { PlusTrailing() },
        )
    }

    SettingsGroup(title = t("Serveurs personnels", "Personal Servers")) {
        configs.forEach { config ->
            SettingsRow(
                title = config.name,
                onClick = { editing = config },
                trailing = { IosSwitch(config.enabled) { sourcesViewModel.setEnabled(config.id, it) } },
            )
            SettingsDivider()
        }
        SettingsRow(
            title = t("Priorité des sources", "Source Priority"),
            tripRoute = AuraDestination.SourceOrder.route,
            onClick = { navController.navigate(AuraDestination.SourceOrder.route) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Ajouter un serveur", "Add Server"),
            onClick = { adding = true },
            trailing = { PlusTrailing() },
        )
    }

    SettingsGroup(title = t("Stockage", "Storage")) {
        if (failed > 0) {
            SettingsRow(
                title = t("Relancer les échecs", "Retry Failed"),
                onClick = vm::retryFailedDownloads,
                trailing = {
                    TrailingValue(
                        if (isEnglish) "${formatFrenchCount(failed)} ${if (failed == 1) "song" else "songs"}"
                        else "${formatFrenchCount(failed)} titre${if (failed > 1) "s" else ""}",
                    )
                },
            )
            SettingsDivider()
        }
        SettingsRow(
            title = t("Vider le cache", "Clear Cache"),
            onClick = { confirmCache = true },
            trailing = { TrailingValue(formatStorageSize(cacheBytes)) },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Supprimer les téléchargements", "Delete Downloads"),
            danger = true,
            onClick = { if (songs > 0) confirmDownloads = true },
            trailing = { TrailingValue(formatStorageSize(bytes)) },
        )
    }

    if (adding) {
        SourceDialog(
            initial = null,
            onDismiss = { adding = false },
            onTest = sourcesViewModel::test,
            onSave = { kind, name, url, user, password -> sourcesViewModel.add(kind, name, url, user, password); adding = false },
            onDelete = null,
        )
    }
    editing?.let { config ->
        SourceDialog(
            initial = config,
            onDismiss = { editing = null },
            onTest = sourcesViewModel::test,
            onSave = { _, name, url, user, password -> sourcesViewModel.update(config.id, name, url, user, password); editing = null },
            onDelete = { sourcesViewModel.remove(config.id); editing = null },
        )
    }
    if (confirmDownloads) {
        SettingsConfirmDialog(
            title = t("Supprimer les téléchargements ?", "Delete Downloads?"),
            message = if (isEnglish) {
                "${formatFrenchCount(songs)} ${if (songs == 1) "song" else "songs"}. Your library won’t be affected."
            } else {
                "${formatFrenchCount(songs)} titre${if (songs > 1) "s" else ""}. Ta bibliothèque ne change pas."
            },
            confirmLabel = t("Supprimer", "Delete"),
            danger = true,
            onConfirm = vm::deleteAllDownloads,
            onDismiss = { confirmDownloads = false },
        )
    }
    if (confirmCache) {
        SettingsConfirmDialog(
            title = t("Vider le cache des flux ?", "Clear Stream Cache?"),
            message = t("Les titres seront rechargés à la prochaine écoute.", "Songs will be loaded again next time you play them."),
            confirmLabel = t("Vider", "Clear"),
            danger = true,
            onConfirm = vm::clearStreamCache,
            onDismiss = { confirmCache = false },
        )
    }
    if (addingAddon) {
        var manifestUrl by remember { mutableStateOf("") }
        var customName by remember { mutableStateOf("") }
        var installing by remember { mutableStateOf(false) }
        var errorText by remember { mutableStateOf<String?>(null) }
        GlassSheet(
            title = t("Extension", "Extension"),
            onDismiss = { addingAddon = false },
            action = { close ->
                SheetRound(CupertinoIcons.Check, t("Ajouter", "Add"), filled = true, enabled = !installing && manifestUrl.isNotBlank(), onClick = {
                    installing = true
                    errorText = null
                    vm.installAddon(manifestUrl, customName) { res ->
                        installing = false
                        res.onSuccess { close { addingAddon = false } }
                            .onFailure { errorText = it.message ?: tr("Impossible de charger le lien", "Couldn’t load link") }
                    }
                })
            },
        ) {
            SheetCard {
                SheetField(manifestUrl, { manifestUrl = it; errorText = null }, label = t("Lien", "Link"), placeholder = "https://", next = true)
                SheetRule()
                SheetField(customName, { customName = it }, label = t("Nom", "Name"), placeholder = t("Facultatif", "Optional"))
            }
            if (installing) SheetNote(t("Vérification…", "Checking…"))
            errorText?.let { SheetNote(it, Alert.Red) }
        }
    }
    inspectingAddon?.let { addon ->
        val u = designUnit()
        GlassSheet(title = addon.name, onDismiss = { inspectingAddon = null }) { close ->
            SheetCard {
                SheetLine(t("Version", "Version"), addon.version)
                if (addon.description.isNotBlank()) {
                    SheetRule()
                    Text(
                        text = addon.description,
                        style = sheetStyle(line = Sheet.TEXT_LINE_U, color = Color.White.copy(alpha = 0.88f)),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = u * Sheet.LINE_U, vertical = u * 20f),
                    )
                }
                SheetRule()
                SheetLine(t("Lien", "Link"), addon.manifestUrl)
            }
            SheetPill(t("Supprimer", "Remove"), { close { vm.removeAddon(addon.id); inspectingAddon = null } }, Modifier.fillMaxWidth(), color = Alert.Red)
        }
    }
}

/** Le choix d'un fichier, ouvert d'emblée sur Documents/Wisp, où sont les sauvegardes automatiques. */
internal class OpenWispBackup : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: android.content.Context, input: Array<String>): android.content.Intent =
        super.createIntent(context, input).putExtra(
            android.provider.DocumentsContract.EXTRA_INITIAL_URI,
            android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents/Wisp"),
        )
}

private fun backupDate(atMs: Long, prefix: String = "le "): String {
    val zoned = java.time.Instant.ofEpochMilli(atMs).atZone(java.time.ZoneId.systemDefault())
    return if (AppLocale.isEnglish) {
        val enPrefix = if (prefix.trim().equals("Du", ignoreCase = true)) "From " else "on "
        enPrefix + zoned.format(java.time.format.DateTimeFormatter.ofPattern("MMMM d 'at' h:mm a", java.util.Locale.US))
    } else {
        prefix + zoned.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM 'à' H' h 'mm", java.util.Locale.FRENCH))
    }
}

/** The day of the last backup, or its hour when that is today: what fits at the end of its row. */
private fun shortBackupDate(atMs: Long): String {
    val at = java.time.Instant.ofEpochMilli(atMs).atZone(java.time.ZoneId.systemDefault())
    val today = at.toLocalDate() == java.time.LocalDate.now()
    return if (AppLocale.isEnglish) {
        at.format(java.time.format.DateTimeFormatter.ofPattern(if (today) "h:mm a" else "MMM d", java.util.Locale.US))
    } else {
        at.format(java.time.format.DateTimeFormatter.ofPattern(if (today) "H' h 'mm" else "d MMM", java.util.Locale.FRENCH))
    }
}

@Composable
private fun RecommendationsPage(navController: NavHostController, settingsVm: SettingsViewModel) {
    val isEnglish = LocalIsEnglish.current
    val vm: RecoSettingsViewModel = hiltViewModel()
    val consent by vm.consent.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val seeds by vm.seeds.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Relu au retour dans l'app : l'autorisation se donne dans les réglages d'Android.
    var mayNotify by remember { mutableStateOf(com.ikko.aura.data.releases.ReleaseNotice.allowed(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        mayNotify = com.ikko.aura.data.releases.ReleaseNotice.allowed(context)
        onPauseOrDispose { }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        vm.exportHistory(uri) { count ->
            com.ikko.aura.ui.components.Notice.say(
                if (count == null) tr("Échec de l'export", "Export failed")
                else tr("$count écoutes exportées", "$count listens exported"),
                long = true,
            )
        }
    }
    val lastBackupAt by settingsVm.lastBackupAt.collectAsStateWithLifecycle()
    val backupBusy by settingsVm.backupBusy.collectAsStateWithLifecycle()
    var toRestore by remember { mutableStateOf<com.ikko.aura.data.backup.BackupManifest?>(null) }
    LaunchedEffect(Unit) { settingsVm.refreshLastBackup() }
    fun say(message: String) = com.ikko.aura.ui.components.Notice.say(message, long = true)
    val backupExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        settingsVm.exportBackup(uri) { result -> say(if (result.isSuccess) tr("Sauvegarde exportée", "Backup exported") else tr("Échec de l'export", "Export failed")) }
    }
    val backupRestoreLauncher = rememberLauncherForActivityResult(OpenWispBackup()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        settingsVm.openBackup(
            uri,
            onArchive = { result ->
                result.onSuccess { toRestore = it }
                    .onFailure { say((it as? com.ikko.aura.data.backup.InvalidBackupException)?.message ?: tr("Impossible de lire ce fichier", "Couldn’t read this file")) }
            },
            onLegacy = { result ->
                say(
                    result.fold(
                        onSuccess = { s ->
                            tr(
                                "Restauré : ${s.playlistsCount} playlists, ${s.favoritesCount} favoris",
                                "Restored: ${s.playlistsCount} playlists, ${s.favoritesCount} favorites",
                            )
                        },
                        onFailure = { tr("Fichier de sauvegarde invalide", "Invalid backup file") },
                    ),
                )
            },
        )
    }

    SettingsGroup(title = t("Personnalisation", "Personalization")) {
        SettingsSwitchRow(
            title = t("Recommandations en ligne", "Online Recommendations"),
            checked = consent,
            onCheckedChange = vm::setConsent,
        )
        if (consent) {
            SettingsDivider()
            SettingsRow(
                title = t("Actualiser les mixes", "Refresh Mixes"),
                onClick = { if (!refreshing) vm.refresh() },
                trailing = if (refreshing) {
                    { CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) }
                } else null,
            )
        }
    }

    SettingsGroup(title = t("Tes goûts", "Your Taste")) {
        SettingsRow(
            title = t("Choisir mes artistes", "Pick Your Artists"),
            tripRoute = AuraDestination.TastePicker.route,
            onClick = { navController.navigate(AuraDestination.TastePicker.route) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Artistes aimés", "Liked Artists"),
            tripRoute = AuraDestination.LikedArtists.route,
            onClick = { navController.navigate(AuraDestination.LikedArtists.route) },
            trailing = { ChevronTrailing(if (seeds.isEmpty()) t("Aucun", "None") else formatFrenchCount(seeds.size)) },
        )
        if (consent) {
            SettingsDivider()
            SettingsSwitchRow(
                title = t("Alerte de sortie", "New Release Alerts"),
                checked = alerts && mayNotify,
                onCheckedChange = { on ->
                    if (!mayNotify) {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                    vm.setAlerts(on)
                },
            )
        }
        SettingsDivider()
        SettingsRow(
            title = t("Artistes bloqués", "Blocked Artists"),
            tripRoute = AuraDestination.BlockedArtists.route,
            onClick = { navController.navigate(AuraDestination.BlockedArtists.route) },
            trailing = { ChevronTrailing(if (blocked.isEmpty()) t("Aucun", "None") else formatFrenchCount(blocked.size)) },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Ton profil musical", "Your Music Profile"),
            tripRoute = AuraDestination.TasteProfile.route,
            onClick = { navController.navigate(AuraDestination.TasteProfile.route) },
            trailing = { ChevronTrailing() },
        )
    }

    SettingsGroup(title = t("Données", "Data")) {
        SettingsRow(
            title = t("Sauvegarde automatique", "Automatic Backup"),
            onClick = {
                settingsVm.backupNow { result ->
                    say(if (result.isSuccess) tr("Sauvegardé dans Documents/Wisp", "Saved to Documents/Wisp") else tr("Échec de la sauvegarde", "Backup failed"))
                }
            },
            trailing = {
                if (backupBusy) CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                else lastBackupAt?.let { TrailingValue(if (it == 0L) t("Aucune", "None") else shortBackupDate(it)) }
            },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Exporter une sauvegarde", "Export Backup"),
            onClick = { if (!backupBusy) backupExportLauncher.launch("Wisp.zip") },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Restaurer une sauvegarde", "Restore Backup"),
            onClick = { if (!backupBusy) backupRestoreLauncher.launch(arrayOf("application/zip", "application/json", "*/*")) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Exporter l'historique", "Export History"),
            onClick = { exportLauncher.launch(if (isEnglish) "wisp-history.json" else "aura-historique.json") },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = t("Réinitialiser le profil", "Reset Profile"),
            danger = true,
            onClick = { confirmReset = true },
        )
    }

    toRestore?.let { backup ->
        SettingsConfirmDialog(
            title = t("Restaurer cette sauvegarde ?", "Restore This Backup?"),
            message = if (isEnglish) {
                "${backupDate(backup.createdAtMs, "Du ")}: ${backup.playlists} playlists, ${backup.listens} listens. Your current data will be backed up first, then Wisp will restart."
            } else {
                "${backupDate(backup.createdAtMs, "Du ")} : ${backup.playlists} playlists, ${backup.listens} écoutes. Elle remplace tes données, sauvegardées avant, et Wisp redémarre."
            },
            confirmLabel = t("Restaurer", "Restore"),
            danger = true,
            onConfirm = { settingsVm.confirmRestore { say(tr("Rien n'a changé : la sauvegarde préalable a échoué", "Nothing changed: safety backup failed")) } },
            onDismiss = { toRestore = null },
        )
    }

    if (confirmReset) {
        SettingsConfirmDialog(
            title = t("Réinitialiser le profil ?", "Reset Music Profile?"),
            message = t(
                "Efface tes écoutes et tes « je n'aime pas ». Ta bibliothèque et tes playlists restent.",
                "Clears your listening history and dislikes. Your library and playlists stay untouched.",
            ),
            confirmLabel = t("Réinitialiser", "Reset"),
            danger = true,
            onConfirm = vm::reset,
            onDismiss = { confirmReset = false },
        )
    }
}

@Composable
private fun ProfilePage(vm: SettingsViewModel) {
    val haptics = com.ikko.aura.ui.components.rememberHaptics()
    val u = designUnit()
    val context = LocalContext.current
    val imageUri by vm.profileImageUri.collectAsStateWithLifecycle()
    val firstName by vm.profileFirstName.collectAsStateWithLifecycle()
    var edited by remember(firstName) { mutableStateOf(firstName) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        vm.setProfileImageUri(uri.toString())
    }

    SettingsGroup(title = t("Identité", "Identity")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = u * 156f)
                .pressScale(
                    pressedScale = 0.975f,
                    highlightAlpha = LIST_ROW_PRESS_ALPHA,
                    highlightRadius = LIST_ROW_PRESS_RADIUS,
                    highlightOutset = (-4).dp,
                    highlightInsetY = 2.dp,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { haptics.perform(com.ikko.aura.ui.components.Haptic.Tap); picker.launch(arrayOf("image/*")) }
                .padding(horizontal = u * SETTINGS_ROW_INSET_U, vertical = u * 20f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 28f),
        ) {
            ProfileAvatar(imageUri = imageUri, modifier = Modifier.size(u * 110f), contentDescription = t("Photo de profil", "Profile Photo"))
            Text(
                text = t("Photo de profil", "Profile Photo"),
                color = Color.White,
                modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(SETTINGS_TITLE_SIZE_U), lineHeight = designSp(SETTINGS_TITLE_LINE_U)),
            )
            ChevronTrailing()
        }
        SettingsDivider()
        SheetField(edited, { edited = it; vm.setProfileFirstName(it) }, label = t("Prénom", "First Name"), placeholder = t("Ton prénom", "Your name"), insetU = SETTINGS_ROW_INSET_U, sizeU = SETTINGS_TITLE_SIZE_U, padU = 41f)
    }
}

/** Le nom de l'appareil, tel qu'il se donne lui-même : « iKKO MindOne Pro » n'est vrai que sur celui-là. */
private fun deviceName(): String {
    val maker = android.os.Build.MANUFACTURER.orEmpty().trim()
    val model = android.os.Build.MODEL.orEmpty().trim()
    return if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim()
}

@Composable
private fun AboutPage(vm: SettingsViewModel) {
    val context = LocalContext.current
    val journal = remember(context) { com.ikko.aura.diagnostic.CrashJournal.of(context) }
    val crashes by vm.crashes.collectAsStateWithLifecycle()
    var showCrashes by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.readCrashes(journal) }
    SettingsGroup(title = "Wisp") {
        SettingsRow(title = t("Version", "Version"), trailing = { TrailingValue(BuildConfig.VERSION_NAME) })
        SettingsDivider()
        SettingsRow(title = t("Appareil", "Device"), trailing = { TrailingValue(remember { deviceName() }) })
        SettingsDivider()
        SettingsRow(
            title = t("Journal des plantages", "Crash Log"),
            onClick = { if (!crashes.isNullOrEmpty()) showCrashes = true },
            trailing = {
                val list = crashes
                if (list == null) Unit
                else if (list.isEmpty()) TrailingValue(t("Aucun", "None"))
                else ChevronTrailing(formatFrenchCount(list.size))
            },
        )
    }
    if (showCrashes) CrashJournalDialog(
        entries = crashes.orEmpty(),
        onCopy = {
            val text = crashes.orEmpty().joinToString("\n\n") { "${crashDate(it.atMs)} · ${it.kind.label}\n${it.summary}\n${it.details}" }
            context.getSystemService(android.content.ClipboardManager::class.java)
                ?.setPrimaryClip(android.content.ClipData.newPlainText(tr("Journal Wisp", "Wisp Crash Log"), text))
        },
        onClear = { showCrashes = false; vm.clearCrashes(journal) },
        onDismiss = { showCrashes = false },
    )
    if (BuildConfig.IS_QA) {
        val u = designUnit()
        Text(
            text = BuildConfig.QA_INFO,
            color = Color.White.copy(alpha = 0.58f),
            textAlign = TextAlign.Center,
            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(28f), lineHeight = designSp(36f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = u * 40f, vertical = u * 30f),
        )
    }
}

private fun crashDate(atMs: Long): String =
    if (AppLocale.isEnglish) {
        java.text.SimpleDateFormat("MMM d 'at' HH:mm", java.util.Locale.US).format(java.util.Date(atMs))
    } else {
        java.text.SimpleDateFormat("d MMM 'à' HH:mm", java.util.Locale.FRENCH).format(java.util.Date(atMs))
    }

/** Les derniers incidents, une ligne de date et une de cause chacun ; « Copier » prend le journal entier, détails compris. */
@Composable
private fun CrashJournalDialog(
    entries: List<com.ikko.aura.diagnostic.CrashJournal.Entry>,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val u = designUnit()
    var copied by remember { mutableStateOf(false) }
    GlassSheet(
        title = t("Plantages", "Crashes"),
        onDismiss = onDismiss,
        action = { SheetPill(if (copied) t("Copié", "Copied") else t("Copier", "Copy"), { copied = true; onCopy() }) },
    ) { close ->
        SheetCard {
            entries.take(CRASHES_SHOWN).forEachIndexed { at, entry ->
                if (at > 0) SheetRule()
                Column(Modifier.padding(horizontal = u * Sheet.LINE_U, vertical = u * 18f)) {
                    Text("${entry.kind.label} · ${crashDate(entry.atMs)}", style = sheetStyle())
                    Text(entry.summary, style = sheetStyle(31f, 39f, Color.White.copy(alpha = 0.56f)), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
        SheetPill(t("Effacer", "Clear"), { close(onClear) }, Modifier.fillMaxWidth(), color = Alert.Red)
    }
}

private const val CRASHES_SHOWN = 4
