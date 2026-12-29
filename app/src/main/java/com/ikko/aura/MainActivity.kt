package com.ikko.aura

import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.lifecycleScope
import com.ikko.aura.startup.FirstFrame
import com.ikko.aura.startup.StartupGate
import com.ikko.aura.ui.splash.WispLaunchScale
import com.ikko.aura.ui.splash.WispSplashController
import com.ikko.aura.ui.theme.AuraTheme
import com.ikko.aura.viewmodel.SettingsViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** Who is on each YouTube Music song: given to every screen (see LocalTrackCredits). */
    @javax.inject.Inject lateinit var trackCredits: com.ikko.aura.data.credits.TrackCreditsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        if (savedInstanceState == null) StartupGate.resetForLaunch()
        val createdAt = android.os.SystemClock.uptimeMillis()
        val splashController = WispSplashController(expectSystemSplash = savedInstanceState == null)
        // On anime directement la SplashScreenView système (zéro relais vers une seconde icône Compose,
        // donc 0,0 px de décalage de taille ou de position sur tous les écrans).
        splash.setOnExitAnimationListener { provider ->
            splashController.start(
                context = this,
                scope = lifecycleScope,
                provider = provider,
                isReady = { StartupGate.ready(android.os.SystemClock.uptimeMillis() - createdAt) },
                onReadyReleased = { StartupGate.holding = false },
            )
        }
        super.onCreate(savedInstanceState)
        // Both bars fully transparent with light icons, whatever the system theme: the app is dark
        // throughout. Contrast enforcement is off too, or a 3-button navigation bar gets a
        // translucent scrim painted over the bottom of every page.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        val appCtx = applicationContext
        // Mix covers and glass shader pool are deferred past initial startup on low-priority efficiency-core
        // threads so cold-start IO/CPU focuses strictly on Home's visible tiles and À la une blurs.
        val bgPreloadScope = kotlinx.coroutines.CoroutineScope(com.ikko.aura.startup.StartupBackground.dispatcher)
        // The glass of the first page opened: an album's bar of buttons has half a dozen panes (see RuntimeShaderPool).
        bgPreloadScope.launch {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(2_500L)
            listOf("new", "fav", "disc", "night").filter { it != "night" || !Edition.PUBLIC }.forEach { id ->
                com.ikko.aura.ui.components.mixCoverRes(id)?.let { res ->
                    com.ikko.aura.ui.components.MixCoverCache.get(appCtx, res)
                }
            }
            com.ikko.aura.ui.components.backdrop.RuntimeShaderPool.prepare(com.ikko.aura.ui.components.WispGlassShader, 8)
            // Register dynamic app shortcuts so they work across all custom icon <activity-alias> entries and build variants.
            com.ikko.aura.i18n.AppLocale.refreshDynamicShortcuts(appCtx)
        }
        // The menus' shaders and blurs, compiled once the user is idle so the 80-125ms GPU shader compilation
        // never hits the first seconds after launch or a live gesture.
        bgPreloadScope.launch {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(4_500L)
            while (android.os.SystemClock.uptimeMillis() - com.ikko.aura.ui.components.AuroraPace.lastTouchAt < 1_000L) {
                kotlinx.coroutines.delay(300L)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (!isFinishing && !isDestroyed) {
                    com.ikko.aura.ui.wispmenu.overlay.GlassMenuWarmup.start(this@MainActivity)
                }
            }
        }
        bgPreloadScope.launch {
            com.ikko.aura.startup.FirstFrame.await()
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
            listOf("style", "disc", "energy", "night", "chill").filter { it != "night" || !Edition.PUBLIC }.forEach { id ->
                com.ikko.aura.ui.components.mixCoverRes(id)?.let { com.ikko.aura.ui.components.MixCoverCache.get(appCtx, it) }
                kotlinx.coroutines.delay(60)
            }
            // The same covers as their own page draws them (see MixPageArtCache), and their themes.
            listOf("new", "daily", "fav", "style", "disc", "energy", "night", "chill").filter { it != "night" || !Edition.PUBLIC }.forEach { id ->
                com.ikko.aura.ui.components.mixCoverRes(id)?.let { res ->
                    com.ikko.aura.ui.components.MixPageArtCache.get(appCtx, res)?.let { cover ->
                        val seed = (com.ikko.aura.ui.screens.home.cardAmbienceOf(id)?.ordinal ?: 0) * 31 + 7
                        val theme = com.ikko.aura.ui.components.PictureThemes.of(cover, seed = seed)
                        // Those Home shows are kept ready; another is made when its page opens.
                        if (id == "fav" || id == "disc" || id == "new") com.ikko.aura.ui.components.mixBgRes(id)?.let { com.ikko.aura.ui.components.MixPageArtCache.getFadedHero(appCtx, it, theme) }
                    }
                }
                kotlinx.coroutines.delay(80)
            }
        }
        // Le travail différé démarre tout de suite derrière la SplashScreenView système.
        FirstFrame.openBehindLaunchScreen()
        // Opens the gate the deferred start-up work waits on (see FirstFrame) once this window has drawn.
        FirstFrame.watch(this)
        handleExternalIntent(intent)
        setContent {
            val isEnglish by com.ikko.aura.i18n.AppLocale.isEnglishFlow.collectAsStateWithLifecycle()
            androidx.compose.runtime.CompositionLocalProvider(
                com.ikko.aura.ui.components.LocalTrackCredits provides trackCredits,
                com.ikko.aura.i18n.LocalIsEnglish provides isEnglish,
            ) {
                WispLaunchScale(controller = splashController) {
                    AuraApp()
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.ikko.aura.i18n.AppLocale.onSystemConfigurationChanged(newConfig)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalIntent(intent)
    }

    private fun handleExternalIntent(intent: android.content.Intent?) {
        intent ?: return
        when (intent.action) {
            android.content.Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                ExternalLaunchBus.emit(ExternalAction.PlayUri(data))
            }
            "com.ikko.aura.ACTION_SHORTCUT" -> {
                val target = intent.getStringExtra("shortcut_target") ?: return
                ExternalLaunchBus.emit(ExternalAction.Shortcut(target))
            }
            com.ikko.aura.data.releases.ReleaseNotice.ACTION -> {
                // Rouverte depuis les apps récentes, l'activité reçoit de nouveau l'ancien appui : il a déjà servi.
                if (intent.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
                fun said(name: String) = intent.getStringExtra(name).orEmpty()
                val artist = said(com.ikko.aura.data.releases.ReleaseNotice.ARTIST).ifBlank { return }
                ExternalLaunchBus.emit(
                    ExternalAction.Release(
                        ref = said(com.ikko.aura.data.releases.ReleaseNotice.REF).ifBlank { null },
                        artist = artist,
                        title = said(com.ikko.aura.data.releases.ReleaseNotice.TITLE),
                        cover = said(com.ikko.aura.data.releases.ReleaseNotice.COVER),
                    ),
                )
            }
        }
    }
}

@Composable
private fun AuraApp() {
    // Still created here, as before: building it creates the playback connection (SleepTimer -> PlayerController),
    // which itself waits for the first frame before it binds to the service (see PlayerController.init).
    hiltViewModel<SettingsViewModel>()
    AuraTheme {
        MainLayout()
    }
}
