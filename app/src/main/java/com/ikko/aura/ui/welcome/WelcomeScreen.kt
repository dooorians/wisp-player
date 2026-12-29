package com.ikko.aura.ui.welcome

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ikko.aura.data.backup.BackupManifest
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.startup.StartupGate
import com.ikko.aura.startup.WelcomeGate
import com.ikko.aura.taste.TastePickerViewModel
import com.ikko.aura.ui.components.CoverPools
import com.ikko.aura.ui.components.EctoMesh
import com.ikko.aura.ui.components.EctoPalette
import com.ikko.aura.ui.components.Haptic
import com.ikko.aura.ui.components.LiquidToggle
import com.ikko.aura.ui.components.LocalEctoPalette
import com.ikko.aura.ui.components.LocalMeshBackdrop
import com.ikko.aura.ui.components.LocalWispBackdrop
import com.ikko.aura.ui.components.Notice
import com.ikko.aura.ui.components.NoticeHost
import com.ikko.aura.ui.components.ProfileAvatar
import com.ikko.aura.ui.components.Sheet
import com.ikko.aura.ui.components.SheetCard
import com.ikko.aura.ui.components.SheetField
import com.ikko.aura.ui.components.SheetProgress
import com.ikko.aura.ui.components.SheetRound
import com.ikko.aura.ui.components.SheetRule
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.ectoPaletteFromCover
import com.ikko.aura.ui.components.hueAndSaturation
import com.ikko.aura.ui.components.poolMeshOf
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberHaptics
import com.ikko.aura.ui.components.rememberMeshSnapshot
import com.ikko.aura.ui.components.sheetStyle
import com.ikko.aura.ui.components.windowButton
import com.ikko.aura.ui.components.windowTint
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.screens.settings.OpenWispBackup
import com.ikko.aura.ui.screens.settings.SettingsConfirmDialog
import com.ikko.aura.ui.screens.taste.TastePickerContent
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.RecoSettingsViewModel
import com.ikko.aura.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay

private enum class Step { HELLO, YOU, MUSIC, NOTICES, ONLINE, MIXES, PLAYBACK, ARTISTS, MAKING }

/** One colour a step, as a cover would give it to the page. */
private fun colourOf(step: Step): Color = when (step) {
    Step.HELLO, Step.MAKING -> Color(0xFF7A4BD0)
    Step.YOU -> Color(0xFFB0416F)
    Step.MUSIC -> Color(0xFF2E6FC4)
    Step.NOTICES -> Color(0xFFB5452F)
    Step.ONLINE -> Color(0xFFA03A86)
    Step.MIXES, Step.ARTISTS -> Color(0xFF8A3FB5)
    Step.PLAYBACK -> Color(0xFF3F55C8)
}

private fun paletteOf(colour: Color): EctoPalette {
    val (hue, saturation) = hueAndSaturation(colour)
    val (ground, mesh) = poolMeshOf(CoverPools(colour))
    return ectoPaletteFromCover(hue, saturation).copy(ground = ground, mesh = mesh)
}

/** The first screens: what Wisp needs, what it may do, then the artists the first mixes are made from. [onDone]: into the app. */
@Composable
fun WelcomeScreen(mayReadMusic: Boolean, onMayReadMusic: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val settings: SettingsViewModel = hiltViewModel()
    val reco: RecoSettingsViewModel = hiltViewModel()
    val own: WelcomeViewModel = hiltViewModel()
    var at by rememberSaveable { mutableIntStateOf(0) }
    var picked by rememberSaveable { mutableStateOf(false) }
    val consent by reco.consent.collectAsStateWithLifecycle()
    val steps = remember(consent) {
        Step.entries.filter { step ->
            when (step) {
                Step.NOTICES -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                Step.ARTISTS, Step.MAKING -> consent
                else -> true
            }
        }
    }
    val step = steps[at.coerceIn(0, steps.lastIndex)]
    val palette = remember(step) { paletteOf(colourOf(step)) }
    val glass = rememberMeshSnapshot()

    LaunchedEffect(Unit) {
        WelcomeGate.begin(context)
        own.takeStyle()
        // Home is not loading behind this: the launch screen has nothing to wait for.
        StartupGate.homeLoaded = true
        StartupGate.homeVisualsReady = true
        StartupGate.analysesReady = true
    }
    fun finish() { WelcomeGate.finish(context); onDone() }
    fun next() { if (at >= steps.lastIndex) finish() else at++ }
    BackHandler(enabled = at > 0) { if (step != Step.MAKING) at-- }

    CompositionLocalProvider(LocalEctoPalette provides palette, LocalWispBackdrop provides glass, LocalMeshBackdrop provides glass) {
        Box(Modifier.fillMaxSize()) {
            EctoMesh(palette, drifting = false, snapshot = glass)
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val way = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(420, easing = Ease)) { it * way / 4 } + fadeIn(tween(260, delayMillis = 60))) togetherWith
                        (slideOutHorizontally(tween(420, easing = Ease)) { -it * way / 4 } + fadeOut(tween(160)))
                },
                label = "welcome-step",
            ) { shown ->
                when (shown) {
                    Step.HELLO -> HelloStep(settings, onNext = ::next)
                    Step.YOU -> YouStep(settings, onNext = ::next)
                    Step.MUSIC -> MusicStep(mayReadMusic, onMayReadMusic, onNext = ::next)
                    Step.NOTICES -> NoticesStep(onNext = ::next)
                    Step.ONLINE -> Page(
                        CupertinoIcons.Radio,
                        t("Musique en ligne", "Online Music"),
                        t("Cherche et écoute aussi ce que tu n'as pas sur l'appareil. Sans compte.", "Search and stream songs you don’t have on your device. No account needed."),
                        yes = t("Activer", "Enable"), onYes = { settings.setYtmEnabled(true); next() },
                        no = t("Plus tard", "Not Now"), onNo = ::next,
                    )
                    Step.MIXES -> Page(
                        CupertinoIcons.AutoAwesome,
                        t("Recommandations", "Recommendations"),
                        t("Des mixes et des artistes choisis d'après tes écoutes.", "Personal mixes and artists tailored to what you listen to."),
                        yes = t("Activer", "Enable"), onYes = { reco.setConsent(true); at++ },
                        no = t("Plus tard", "Not Now"), onNo = { reco.setConsent(false); next() },
                    )
                    Step.PLAYBACK -> PlaybackStep(settings, reco, consent, last = !consent, onNext = ::next)
                    Step.ARTISTS -> ArtistsStep(onNext = { picked = true; next() }, onSkip = { picked = false; if (own.hasMusic()) next() else finish() })
                    Step.MAKING -> MakingStep(own, picked, onDone = ::finish)
                }
            }
            if (step != Step.HELLO && step != Step.ARTISTS && step != Step.MAKING) {
                Steps(at - 1, steps.count { it != Step.HELLO && it != Step.ARTISTS && it != Step.MAKING }, onBack = { at-- })
            }
            NoticeHost(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(designUnit() * 40f))
        }
    }
}

private val Ease = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/** The way back, and how far along we are. */
@Composable
private fun Steps(at: Int, count: Int, onBack: () -> Unit) {
    val u = designUnit()
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = u * 40f, vertical = u * 20f)) {
        SheetRound(CupertinoIcons.ChevronLeft, t("Retour", "Back"), onBack, Modifier.align(Alignment.CenterStart))
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(u * 12f)) {
            repeat(count) { i ->
                val on = animateFloatAsState(if (i == at) 1f else 0f, tween(320, easing = Ease), label = "welcome-dot")
                Spacer(
                    Modifier.width(u * (14f + 28f * on.value)).height(u * 14f).drawBehind {
                        drawRoundRect(Color.White.copy(alpha = 0.26f + 0.70f * on.value), cornerRadius = CornerRadius(size.height / 2f))
                    },
                )
            }
        }
    }
}

/** One step: what it is about, in the middle, and its answers at the foot. */
@Composable
private fun Page(
    icon: ImageVector?,
    title: String,
    text: String,
    yes: String,
    onYes: () -> Unit,
    no: String? = null,
    onNo: () -> Unit = {},
    top: (@Composable () -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val u = designUnit()
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = u * 40f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(top = u * 130f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (top != null) top() else if (icon != null) Box(Modifier.size(u * 190f).wispGlass(CircleShape).clip(CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(u * 86f), tint = Color.White)
            }
            if (top != null || icon != null) Spacer(Modifier.height(u * 40f))
            Text(
                title,
                style = TextStyle(
                    fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(72f), lineHeight = designSp(82f),
                    letterSpacing = designSp(72f * -0.03f), color = Color.White, textAlign = TextAlign.Center,
                ),
            )
            Spacer(Modifier.height(u * 16f))
            Text(text, Modifier.padding(horizontal = u * 40f), style = sheetStyle(37f, 50f, Color.White.copy(alpha = 0.70f)).copy(textAlign = TextAlign.Center))
            if (content != null) {
                Spacer(Modifier.height(u * 40f))
                content()
            }
        }
        Column(Modifier.fillMaxWidth().padding(vertical = u * 36f), verticalArrangement = Arrangement.spacedBy(u * 20f)) {
            Answer(yes, main = true, onYes)
            if (no != null) Answer(no, main = false, onNo)
        }
    }
}

@Composable
private fun Answer(label: String, main: Boolean, onClick: () -> Unit) {
    val u = designUnit()
    val tint = windowTint()
    val haptics = rememberHaptics()
    Box(
        Modifier
            .fillMaxWidth()
            .height(u * 118f)
            .pressScale(pressedScale = 0.97f)
            .windowButton(if (main) tint.yes else Sheet.Fill)
            .clickable(remember { MutableInteractionSource() }, null) { haptics.perform(Haptic.Tap); onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(label, style = sheetStyle(39f, color = if (main) tint.onYes else Color.White)) }
}

@Composable
private fun HelloStep(settings: SettingsViewModel, onNext: () -> Unit) {
    val u = designUnit()
    val context = LocalContext.current
    var found by remember { mutableStateOf<BackupManifest?>(null) }
    val picker = rememberLauncherForActivityResult(OpenWispBackup()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        settings.openBackup(
            uri,
            onArchive = { result -> result.onSuccess { found = it }.onFailure { Notice.say(tr("Impossible de lire ce fichier", "Couldn’t read this file"), long = true) } },
            onLegacy = { result -> Notice.say(if (result.isSuccess) tr("Playlists et favoris restaurés", "Playlists and favorites restored") else tr("Fichier de sauvegarde invalide", "Invalid backup file"), long = true) },
        )
    }
    Page(
        icon = null,
        title = t("Bienvenue dans Wisp", "Welcome to Wisp"),
        text = t("Ta musique, réglée pour toi en une minute.", "Your music, set up just the way you like in a minute."),
        yes = t("Commencer", "Get Started"), onYes = onNext,
        no = t("Restaurer une sauvegarde", "Restore a Backup"), onNo = { picker.launch(arrayOf("application/zip", "application/json", "*/*")) },
        top = {
            val icon = remember { context.packageManager.getApplicationIcon(context.packageName).toBitmap(384, 384).asImageBitmap() }
            Image(icon, null, Modifier.size(u * 250f))
        },
    )
    found?.let { backup ->
        SettingsConfirmDialog(
            title = t("Restaurer cette sauvegarde ?", "Restore This Backup?"),
            message = t(
                "${backup.playlists} playlists, ${backup.listens} écoutes. Wisp redémarre ensuite.",
                "${backup.playlists} playlists, ${backup.listens} listens. Wisp will restart afterward.",
            ),
            confirmLabel = t("Restaurer", "Restore"),
            onConfirm = {
                // Before it restarts: what comes back is an app already in use.
                WelcomeGate.finish(context)
                settings.confirmRestore { Notice.say(tr("Rien n'a changé : la restauration a échoué", "Nothing changed: restore failed"), long = true) }
            },
            onDismiss = { found = null },
        )
    }
}

@Composable
private fun YouStep(settings: SettingsViewModel, onNext: () -> Unit) {
    val u = designUnit()
    val focus = LocalFocusManager.current
    val photo by settings.profileImageUri.collectAsStateWithLifecycle()
    val kept by settings.profileFirstName.collectAsStateWithLifecycle()
    var name by rememberSaveable(kept.isEmpty()) { mutableStateOf(kept) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { settings.setProfileImageUri(it.toString()) } }
    fun go() { settings.setProfileFirstName(name.trim()); focus.clearFocus(); onNext() }
    Page(
        icon = null,
        title = t("Et toi ?", "About You"),
        text = t("Ton prénom et une photo, si tu veux.", "Your first name and a photo, if you’d like."),
        yes = t("Continuer", "Continue"), onYes = ::go,
        top = {
            Box(Modifier.size(u * 210f).pressScale(pressedScale = 0.95f).clickable(remember { MutableInteractionSource() }, null) { picker.launch(arrayOf("image/*")) }) {
                if (photo == null) Box(Modifier.fillMaxSize().wispGlass(CircleShape).clip(CircleShape), contentAlignment = Alignment.Center) {
                    Icon(CupertinoIcons.Photo, t("Choisir une photo", "Choose Photo"), Modifier.size(u * 86f), tint = Color.White)
                } else ProfileAvatar(photo, Modifier.fillMaxSize().clip(CircleShape), t("Changer la photo", "Change Photo"))
            }
        },
    ) {
        WelcomeCard {
            SheetField(
                name, { name = it }, label = t("Prénom", "First Name"), placeholder = t("Ton prénom", "Your name"), sizeU = 42.5f,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            )
        }
    }
}

@Composable
private fun MusicStep(allowed: Boolean, onAllowed: () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { onAllowed(); onNext() } else refused = true
    }
    Page(
        CupertinoIcons.Library,
        t("Ta musique", "Your Music"),
        when {
            allowed -> t("C'est autorisé : Wisp range ta bibliothèque.", "All set — Wisp is organizing your library.")
            refused -> t("Sans cet accès, Wisp ne peut pas s'ouvrir. Autorise « Musique et audio » dans les réglages.", "Wisp needs audio access to continue. Allow “Music and audio” in Settings.")
            else -> t("Wisp lit les fichiers audio de ton appareil.", "Wisp reads the audio files stored on your device.")
        },
        yes = if (allowed) t("Continuer", "Continue") else if (refused) t("Ouvrir les réglages", "Open Settings") else t("Autoriser", "Allow"),
        onYes = {
            when {
                allowed -> onNext()
                refused -> context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                else -> ask.launch(com.ikko.aura.ui.components.audioPermission)
            }
        },
    )
}

@Composable
private fun NoticesStep(onNext: () -> Unit) {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onNext() }
    Page(
        CupertinoIcons.MusicNote,
        t("Notifications", "Notifications"),
        t("Les commandes sur l'écran verrouillé, et les sorties de tes artistes.", "Lock screen playback controls and new releases from your artists."),
        yes = t("Autoriser", "Allow"), onYes = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else onNext() },
        no = t("Plus tard", "Not Now"), onNo = onNext,
    )
}

@Composable
private fun PlaybackStep(settings: SettingsViewModel, reco: RecoSettingsViewModel, consent: Boolean, last: Boolean, onNext: () -> Unit) {
    val ui by settings.uiState.collectAsStateWithLifecycle()
    val alerts by reco.alerts.collectAsStateWithLifecycle()
    Page(
        null,
        t("La lecture", "Playback"),
        t("Tout se change plus tard dans les réglages.", "You can change any of this later in Settings."),
        yes = if (last) t("Terminer", "Finish") else t("Continuer", "Continue"),
        onYes = onNext,
    ) {
        WelcomeCard {
            Choice("Automix", t("Enchaîne les titres en rythme", "Beat-matched transitions"), ui.automixEnabled, settings::setAutomixEnabled)
            WelcomeRule()
            Choice(t("Paroles en ligne", "Online Lyrics"), t("Quand le titre n'en a pas", "When a song has none embedded"), ui.onlineLyricsEnabled, settings::setOnlineLyricsEnabled)
            if (consent) {
                WelcomeRule()
                Choice(t("Alerte de sortie", "New Release Alerts"), t("Quand un artiste aimé sort un disque", "When a favorite artist drops an album"), alerts, reco::setAlerts)
            }
        }
    }
}

@Composable
private fun WelcomeCard(content: @Composable ColumnScope.() -> Unit) {
    val u = designUnit()
    val shape = remember(u) { androidx.compose.foundation.shape.RoundedCornerShape(u * 40f) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .drawBehind { drawRect(com.ikko.aura.ui.screens.library.FolderBack) },
        content = content,
    )
}

@Composable
private fun WelcomeRule() {
    val u = designUnit()
    Box(
        Modifier
            .padding(horizontal = u * 34f)
            .fillMaxWidth()
            .height(u * 2f)
            .drawBehind { drawRect(Color.White.copy(alpha = 0.12f)) },
    )
}

@Composable
private fun Choice(title: String, about: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val u = designUnit()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = u * 34f, vertical = u * 24f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = u * 20f)) {
            Text(
                title,
                style = TextStyle(
                    fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
                    fontSize = designSp(42.5f), lineHeight = designSp(50f),
                    letterSpacing = designSp(42.5f * -0.015f), color = Color.White,
                ),
            )
            Text(
                about,
                style = TextStyle(
                    fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
                    fontSize = designSp(32f), lineHeight = designSp(40f), color = Color.White.copy(alpha = 0.58f),
                ),
                maxLines = 1,
            )
        }
        LiquidToggle(on, onChange, accent = windowTint().yes, widthU = 134f, heightU = 58f)
    }
}

@Composable
private fun ArtistsStep(onNext: () -> Unit, onSkip: () -> Unit) {
    val picker: TastePickerViewModel = hiltViewModel()
    val state by picker.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onNext() }
    TastePickerContent(state, picker::toggle, picker::toggleBlock, picker::confirm, picker::setQuery, onSkip = onSkip)
}

/** The first mixes being made. They go on being made if one does not wait. */
@Composable
private fun MakingStep(own: WelcomeViewModel, picked: Boolean, onDone: () -> Unit) {
    val u = designUnit()
    val mixes by own.mixes.collectAsStateWithLifecycle()
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { own.makeMixes(picked); delay(8_000); long = true }
    val busy = mixes == FirstMixes.WAITING || mixes == FirstMixes.MAKING
    LaunchedEffect(mixes) { if (mixes == FirstMixes.READY) { delay(900); onDone() } }
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = u * 56f), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(u * 190f).wispGlass(CircleShape).clip(CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (mixes == FirstMixes.READY) CupertinoIcons.Check else CupertinoIcons.AutoAwesome, null, Modifier.size(u * 86f), tint = Color.White)
            }
            Spacer(Modifier.height(u * 40f))
            Text(
                when (mixes) {
                    FirstMixes.READY -> t("C'est prêt", "You’re All Set")
                    FirstMixes.LATER -> t("Bientôt prêt", "Almost Ready")
                    else -> t("Tes mixes se préparent", "Crafting Your Mixes")
                },
                style = TextStyle(
                    fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(66f), lineHeight = designSp(78f),
                    letterSpacing = designSp(66f * -0.03f), color = Color.White, textAlign = TextAlign.Center,
                ),
            )
            Spacer(Modifier.height(u * 16f))
            Text(
                if (mixes == FirstMixes.LATER) t("Pas de réponse pour l'instant. Tes mixes arriveront tout seuls.", "No response right now. Your mixes will show up on their own.")
                else when {
                    !picked -> t("D'après ta musique.", "Based on your music.")
                    own.hasMusic() -> t("D'après tes artistes et ta musique.", "Based on your artists and music.")
                    else -> t("D'après les artistes que tu as choisis.", "Based on the artists you picked.")
                },
                style = sheetStyle(37f, 50f, Color.White.copy(alpha = 0.70f)).copy(textAlign = TextAlign.Center),
            )
            Spacer(Modifier.height(u * 56f))
            if (busy) SheetProgress(null, Modifier.width(u * 560f)) else if (mixes == FirstMixes.READY) SheetProgress(1f, Modifier.width(u * 560f))
        }
        if (mixes == FirstMixes.LATER || (busy && long)) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = u * 36f)) {
            Answer(if (busy) t("Continuer sans attendre", "Continue Anyway") else t("Ouvrir Wisp", "Open Wisp"), main = !busy, onDone)
        }
    }
}
