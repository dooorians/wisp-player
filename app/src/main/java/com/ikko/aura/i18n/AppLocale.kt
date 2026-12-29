package com.ikko.aura.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide language state:
 * - Zero allocation on every Compose frame (reads a single CompositionLocal boolean).
 * - Switches the entire UI instantaneously in 1 frame without destroying MainActivity or interrupting audio.
 * - Syncs with Android 13+ per-app LocaleManager, dynamic shortcuts, and java.util.Locale.
 * - Defaults cleanly to the device language when set to [AppLanguage.SYSTEM] (French if device is `fr`, English otherwise).
 */
object AppLocale {
    private const val PREFS_NAME = "wisp_locale"
    private const val KEY_LANG = "lang"

    private val _language = MutableStateFlow(AppLanguage.SYSTEM)
    val languageFlow: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _isEnglish = MutableStateFlow(resolveIsEnglish(AppLanguage.SYSTEM, deviceLanguage()))
    val isEnglishFlow: StateFlow<Boolean> = _isEnglish.asStateFlow()

    @Volatile
    var isEnglish: Boolean = _isEnglish.value
        private set

    @Volatile
    private var testOverride: AppLanguage? = null

    val currentLanguage: AppLanguage
        get() = testOverride ?: _language.value

    val locale: Locale
        get() = if (isEnglish) Locale.US else Locale.FRANCE

    /** Called once from AuraApplication.attachBaseContext before Compose renders Frame 0. */
    fun init(context: Context) {
        val prefs = runCatching { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
        val stored = AppLanguage.fromCode(prefs?.getString(KEY_LANG, null))
        val systemLang = systemLanguageOf(context.resources?.configuration)
        applyState(stored, systemLang)
        applyJvmDefaultLocale()
    }

    /** Called from Settings when the user changes the app language. */
    fun setLanguage(context: Context, language: AppLanguage) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANG, language.code)
                .apply()
        }
        val systemLang = systemLanguageOf(Resources.getSystem().configuration)
        applyState(language, systemLang)
        applyJvmDefaultLocale()
        com.ikko.aura.ui.components.BarPhrase.text = null
        com.ikko.aura.ui.components.BarPhrase.langEnglish = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val lm = context.getSystemService(LocaleManager::class.java)
                val target = when (language) {
                    AppLanguage.SYSTEM -> LocaleList.getEmptyLocaleList()
                    AppLanguage.FRENCH -> LocaleList.forLanguageTags("fr")
                    AppLanguage.ENGLISH -> LocaleList.forLanguageTags("en")
                }
                lm?.applicationLocales = target
            }
        }
        refreshDynamicShortcuts(context.applicationContext)
    }

    /** Called from MainActivity.onConfigurationChanged when system language changes. */
    fun onSystemConfigurationChanged(config: Configuration) {
        if (testOverride != null) return
        val systemLang = systemLanguageOf(config)
        val prev = isEnglish
        applyState(_language.value, systemLang)
        applyJvmDefaultLocale()
        if (prev != isEnglish) {
            com.ikko.aura.ui.components.BarPhrase.text = null
            com.ikko.aura.ui.components.BarPhrase.langEnglish = null
        }
    }

    /** Deterministic override for JVM unit tests (pass null to restore). */
    fun overrideForTest(language: AppLanguage?) {
        testOverride = language
        val effective = language ?: _language.value
        val en = resolveIsEnglish(effective, deviceLanguage())
        isEnglish = en
        _isEnglish.value = en
    }

    /** Refreshes launcher shortcuts in the active language so long-press icons match Wisp's language. */
    fun refreshDynamicShortcuts(appCtx: Context) {
        runCatching {
            val en = isEnglish
            val shortcuts = listOf(
                Triple("shortcut_search", if (en) "Search" else "Recherche", com.ikko.aura.R.drawable.ic_cu_search) to "search",
                Triple("shortcut_shuffle", if (en) "Shuffle" else "Aléatoire", com.ikko.aura.R.drawable.ic_cu_shuffle) to "shuffle",
                Triple("shortcut_favorites", if (en) "Favorites" else "Favoris", com.ikko.aura.R.drawable.ic_cu_heart_fill) to "favorites",
                Triple("shortcut_stats", if (en) "Stats" else "Statistiques", com.ikko.aura.R.drawable.ic_cu_chart_bar_fill) to "stats",
            ).map { (meta, target) ->
                val (id, label, iconRes) = meta
                androidx.core.content.pm.ShortcutInfoCompat.Builder(appCtx, id)
                    .setShortLabel(label)
                    .setLongLabel(label)
                    .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(appCtx, iconRes))
                    .setIntent(
                        android.content.Intent(appCtx, com.ikko.aura.MainActivity::class.java)
                            .setAction("com.ikko.aura.ACTION_SHORTCUT")
                            .putExtra("shortcut_target", target),
                    )
                    .build()
            }
            androidx.core.content.pm.ShortcutManagerCompat.setDynamicShortcuts(appCtx, shortcuts)
        }
    }

    private fun applyState(language: AppLanguage, systemLang: String) {
        _language.value = language
        val en = resolveIsEnglish(testOverride ?: language, systemLang)
        isEnglish = en
        _isEnglish.value = en
    }

    private fun applyJvmDefaultLocale() {
        runCatching {
            Locale.setDefault(if (isEnglish) Locale.US else Locale.FRANCE)
        }
    }

    private fun resolveIsEnglish(language: AppLanguage, systemLang: String): Boolean = when (language) {
        AppLanguage.FRENCH -> false
        AppLanguage.ENGLISH -> true
        AppLanguage.SYSTEM -> !systemLang.equals("fr", ignoreCase = true)
    }

    private fun systemLanguageOf(config: Configuration?): String {
        val fromConfig = runCatching {
            config?.locales?.takeIf { !it.isEmpty }?.get(0)?.language
        }.getOrNull()
        if (!fromConfig.isNullOrBlank()) return fromConfig
        val fromSystem = runCatching {
            Resources.getSystem()?.configuration?.locales?.takeIf { !it.isEmpty }?.get(0)?.language
        }.getOrNull()
        if (!fromSystem.isNullOrBlank()) return fromSystem
        return deviceLanguage()
    }

    private fun deviceLanguage(): String = runCatching { Locale.getDefault().language }.getOrNull().orEmpty()
}

/** Reactive Compose boolean: true when the UI is in English, false when in French. */
val LocalIsEnglish = compositionLocalOf { AppLocale.isEnglish }

/** Reactive Composable string selector (zero allocation). */
@Composable
inline fun t(fr: String, en: String): String = if (LocalIsEnglish.current) en else fr

/** Non-Composable string selector (ViewModels, repositories, notifications, helpers). */
inline fun tr(fr: String, en: String): String = if (AppLocale.isEnglish) en else fr

/** Reactive Composable singular/plural helper. */
@Composable
fun tCount(n: Int, frOne: String, frMany: String, enOne: String, enMany: String): String =
    if (LocalIsEnglish.current) (if (n == 1) enOne else enMany) else (if (n <= 1) frOne else frMany)

/** Non-Composable singular/plural helper. */
fun trCount(n: Int, frOne: String, frMany: String, enOne: String, enMany: String): String =
    if (AppLocale.isEnglish) (if (n == 1) enOne else enMany) else (if (n <= 1) frOne else frMany)

/** Formats a track count: "1 titre" / "12 titres" vs "1 song" / "12 songs". */
fun formatTrackCount(n: Int, isEnglish: Boolean = AppLocale.isEnglish): String =
    if (isEnglish) (if (n == 1) "1 song" else "$n songs") else (if (n <= 1) "$n titre" else "$n titres")

/** Formats an album count: "1 album" / "5 albums". */
fun formatAlbumCount(n: Int, isEnglish: Boolean = AppLocale.isEnglish): String =
    if (isEnglish) (if (n == 1) "1 album" else "$n albums") else (if (n <= 1) "$n album" else "$n albums")

/** Formats an artist count: "1 artiste" / "5 artistes" vs "1 artist" / "5 artists". */
fun formatArtistCount(n: Int, isEnglish: Boolean = AppLocale.isEnglish): String =
    if (isEnglish) (if (n == 1) "1 artist" else "$n artists") else (if (n <= 1) "$n artiste" else "$n artistes")

/** Formats a playlist count: "1 playlist" / "5 playlists". */
fun formatPlaylistCount(n: Int, isEnglish: Boolean = AppLocale.isEnglish): String =
    if (isEnglish) (if (n == 1) "1 playlist" else "$n playlists") else (if (n <= 1) "$n playlist" else "$n playlists")

/** Formats storage bytes: "509 Mo" / "8,6 Go" (FR) vs "509 MB" / "8.6 GB" (EN). */
fun formatStorageSize(bytes: Long, isEnglish: Boolean = AppLocale.isEnglish): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (isEnglish) {
        when {
            bytes <= 0L -> "0 MB"
            mb >= 1000.0 -> String.format(Locale.US, "%.1f GB", mb / 1024.0)
            mb >= 1.0 -> "${mb.toInt()} MB"
            else -> "${(bytes / 1024).coerceAtLeast(1)} KB"
        }
    } else {
        when {
            bytes <= 0L -> "0 Mo"
            mb >= 1000.0 -> String.format(Locale.FRANCE, "%.1f Go", mb / 1024.0)
            mb >= 1.0 -> "${mb.toInt()} Mo"
            else -> "${(bytes / 1024).coerceAtLeast(1)} Ko"
        }
    }
}

/** Localized display title for built-in Favorites and auto-generated mixes (preserves DB storage names). */
fun localizedPlaylistName(
    id: Long,
    rawName: String,
    autoKey: String? = null,
    isEnglish: Boolean = AppLocale.isEnglish,
): String {
    if (id == com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID) {
        return if (isEnglish) "Favorites" else "Favoris"
    }
    if (!isEnglish) return rawName
    return when (autoKey) {
        "fav" -> "Favorites"
        "top" -> "Your Top Songs"
        "disc" -> "Discovery Mix"
        "daily" -> "Daily Mix"
        "new" -> "New Releases"
        "style" -> "Your Sound"
        "chill" -> "Chill Mix"
        "energy" -> "Upbeat Mix"
        "night" -> "Late Night"
        else -> when (rawName.trim()) {
            "Favoris" -> "Favorites"
            "Tes préférés" -> "Your Top Songs"
            "Découverte" -> "Discovery Mix"
            "Mix du jour" -> "Daily Mix"
            "Nouveautés" -> "New Releases"
            "Dans ton style" -> "Your Sound"
            "Chill" -> "Chill Mix"
            "Ça bouge !" -> "Upbeat Mix"
            "Nuit" -> "Late Night"
            else -> rawName
        }
    }
}
