package com.ikko.aura.source.addon

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ikko.aura.data.settingsDataStore
import com.ikko.aura.i18n.tr
import com.ikko.aura.source.addon.model.InstalledAddon
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists and manages user-installed BitChord-compatible extensions (`manifest.json`).
 */
@Singleton
class AddonStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val client: AddonClient,
) {
    private val key = stringPreferencesKey("installed_addons_json")
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val addons: StateFlow<List<InstalledAddon>> = context.settingsDataStore.data
        .map { prefs ->
            val raw = prefs[key].orEmpty()
            if (raw.isBlank()) emptyList()
            else runCatching { json.decodeFromString<List<InstalledAddon>>(raw) }.getOrDefault(emptyList())
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun findById(id: String): InstalledAddon? = addons.value.firstOrNull { it.id == id }

    suspend fun installFromUrl(rawUrl: String, customName: String = ""): Result<InstalledAddon> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = rawUrl.trim()
            require(clean.startsWith("http://") || clean.startsWith("https://")) { tr("URL invalide (http/https requis)", "Invalid URL (http/https required)") }
            val manifest = runCatching { client.fetchManifest(clean) }.getOrNull()
            val entry = if (manifest != null) {
                val base = (manifest.baseUrl ?: manifest.url)?.trim()?.trimEnd('/')
                    ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                    ?: if (clean.endsWith(".json", ignoreCase = true)) {
                        clean.substringBeforeLast('/').trimEnd('/')
                    } else {
                        clean.trimEnd('/')
                    }
                val uniqueId = if (addons.value.any { it.id == manifest.id.trim() && it.manifestUrl != clean }) {
                    "${manifest.id.trim()}_${clean.hashCode().toUInt()}"
                } else {
                    manifest.id.trim().ifBlank { "ext_${clean.hashCode().toUInt()}" }
                }
                InstalledAddon(
                    id = uniqueId,
                    name = customName.trim().ifBlank { manifest.name.trim().ifBlank { hostLabel(clean) } },
                    version = manifest.version.trim().ifBlank { "1.0" },
                    description = manifest.description.orEmpty().trim(),
                    manifestUrl = clean,
                    baseUrl = base,
                    enabled = true,
                )
            } else {
                // Direct link mode (without manifest.json): verify the endpoint answers a search probe, or accept direct HTTP endpoint
                val base = clean.trimEnd('/')
                val reachable = client.probeEndpoint(base)
                require(reachable) { tr("Aucun manifest.json ni endpoint de recherche valide trouvé sur ce lien", "No valid manifest.json or search endpoint found at this URL") }
                val uniqueId = "link_${base.hashCode().toUInt()}"
                InstalledAddon(
                    id = uniqueId,
                    name = customName.trim().ifBlank { hostLabel(base) },
                    version = tr("lien", "link"),
                    description = base.removePrefix("https://").removePrefix("http://"),
                    manifestUrl = clean,
                    baseUrl = base,
                    enabled = true,
                )
            }
            save { list -> list.filterNot { it.id == entry.id } + entry }
            entry
        }
    }

    private fun hostLabel(url: String): String =
        runCatching { java.net.URL(url).host.removePrefix("www.") }.getOrNull()?.ifBlank { "Extension" } ?: "Extension"

    suspend fun setEnabled(id: String, enabled: Boolean) {
        save { list -> list.map { if (it.id == id) it.copy(enabled = enabled) else it } }
    }

    suspend fun remove(id: String) {
        save { list -> list.filterNot { it.id == id } }
    }

    private suspend fun save(transform: (List<InstalledAddon>) -> List<InstalledAddon>) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[key]?.takeIf { it.isNotBlank() }
                ?.let { runCatching { json.decodeFromString<List<InstalledAddon>>(it) }.getOrDefault(emptyList()) }
                .orEmpty()
            prefs[key] = json.encodeToString(transform(current))
        }
    }
}
