package com.ikko.aura

import android.app.Application
import com.ikko.aura.data.backup.BackupWorker
import com.ikko.aura.data.backup.PendingRestore
import com.ikko.aura.source.jiosaavn.JioSaavnClient
import com.ikko.aura.source.ytm.YtmClient
import com.ikko.aura.startup.FirstFrame
import com.ikko.aura.startup.atBackgroundPriority
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class AuraApplication : Application() {
    // Lazy: nothing of the sources is built while the process starts, only when the warm-up below runs.
    @Inject lateinit var ytm: Lazy<YtmClient>
    @Inject lateinit var jioSaavn: Lazy<JioSaavnClient>
    @Inject lateinit var downloads: Lazy<com.ikko.aura.source.ytm.YtmDownloads>
    @Inject lateinit var network: com.ikko.aura.net.NetworkMonitor
    @Inject lateinit var settings: Lazy<com.ikko.aura.data.SettingsStore>
    @Inject lateinit var uriAccessGuard: Lazy<com.ikko.aura.data.UriAccessGuard>

    private val appScope = CoroutineScope(SupervisorJob() + com.ikko.aura.startup.StartupBackground.dispatcher)

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        com.ikko.aura.i18n.AppLocale.init(base)
        com.ikko.aura.diagnostic.CrashJournal.install(base)
        // Avant tout le reste : la base et les réglages ne sont pas encore ouverts, une restauration confirmée peut les remplacer.
        runCatching { PendingRestore(base.dataDir).applyIfReady() }
            .onFailure { android.util.Log.e("WispBackup", "restauration interrompue", it) }
    }

    override fun onCreate() {
        super.onCreate()
        // Before anything asks the network: from here every metadata request knows whether there is one, and keeps its answers.
        network.start()
        com.ikko.aura.viewmodel.ArtistPageCache.disk = com.ikko.aura.net.DiskCache(java.io.File(cacheDir, "artist_pages"), maxBytes = 8L * 1024 * 1024)
        registerActivityLifecycleCallbacks(takeUpWithScreen)
        // Defer extractor set-up, DNS/TLS warm-up, and grant pruning past the initial interactive startup window
        // and run them on low-priority background threads so the first seconds after launch stay 100% fluid.
        appScope.launch {
            FirstFrame.await()
            kotlinx.coroutines.delay(com.ikko.aura.startup.StartupBackground.WARMUP_DELAY_MS)
            launch { runCatching { uriAccessGuard.get().pruneLostGrants() } }
            launch { BackupWorker.schedule(this@AuraApplication) }
            launch { com.ikko.aura.data.releases.ReleaseAlertWorker.apply(this@AuraApplication, settings.get().releaseAlerts.first()) }
            launch { runCatching { com.ikko.aura.diagnostic.CrashJournal.of(this@AuraApplication).readSystemExits(this@AuraApplication) } }
            launch { takeUpWithNetwork() }
            if (!network.state.value.online) return@launch
            launch { runCatching { ytm.get().warmUp() } }
            launch { runCatching { jioSaavn.get().warmUp() } }
        }
    }

    /** Au retour dans l'app aussi : écran éteint, Android refuse de relancer les téléchargements. */
    private val takeUpWithScreen = object : ActivityLifecycleCallbacks {
        private var last = android.os.SystemClock.elapsedRealtime()
        override fun onActivityStarted(activity: android.app.Activity) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - last < SCREEN_AGAIN_MS) return
            last = now
            appScope.launch {
                kotlinx.coroutines.delay(NETWORK_SETTLES_MS)
                runCatching { downloads.get().resume() }
            }
        }
        override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
        override fun onActivityResumed(activity: android.app.Activity) = Unit
        override fun onActivityPaused(activity: android.app.Activity) = Unit
        override fun onActivityStopped(activity: android.app.Activity) = Unit
        override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
        override fun onActivityDestroyed(activity: android.app.Activity) = Unit
    }

    /** À chaque retour du réseau, la file des téléchargements reprend d'elle-même. */
    private suspend fun takeUpWithNetwork() {
        network.state.map { it.online }.distinctUntilChanged().drop(1).filter { it }.collect {
            YtmClient.door.onNetworkRestored()
            kotlinx.coroutines.delay(NETWORK_SETTLES_MS)
            runCatching { downloads.get().resume() }
        }
    }

    private companion object {
        const val NETWORK_SETTLES_MS = 5_000L
        const val SCREEN_AGAIN_MS = 60_000L
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.ikko.aura.util.MemoryTrim.dispatch(level)
    }
}
