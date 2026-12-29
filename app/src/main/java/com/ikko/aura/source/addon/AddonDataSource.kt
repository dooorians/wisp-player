package com.ikko.aura.source.addon

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.ikko.aura.data.SettingsStore
import com.ikko.aura.data.StreamQuality
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Intercepts `addon://{addonId}/{trackId}` and resolves it via the installed extension's base URL.
 */
@UnstableApi
class AddonDataSource(
    private val store: AddonStore,
    private val client: AddonClient,
    private val settings: SettingsStore,
    private val library: com.ikko.aura.source.ytm.YtmLibrary,
    private val upstream: DataSource,
) : DataSource {

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        if (uri.scheme == "addon") {
            val addonId = uri.authority?.takeIf { it.isNotBlank() } ?: uri.host.orEmpty()
            val trackId = uri.path?.removePrefix("/").orEmpty()
            val addon = store.findById(addonId)
            val addons = store.addons.value
            if (addon == null && addons.none { it.enabled }) {
                throw HttpDataSource.HttpDataSourceException(
                    "Unknown extension $addonId",
                    dataSpec,
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN,
                )
            }
            val tier = runBlocking {
                when (settings.streamQuality.first()) {
                    StreamQuality.LOSSLESS, StreamQuality.AUTO -> AudioQualityTier.LOSSLESS
                    StreamQuality.HIGH -> AudioQualityTier.HIGH
                    StreamQuality.STANDARD -> AudioQualityTier.LOW
                }
            }
            val known = runBlocking { library.findById("addon:$addonId/$trackId") }
            val titleHint = uri.getQueryParameter("title").orEmpty().ifBlank { known?.title.orEmpty() }
            val artistHint = uri.getQueryParameter("artist").orEmpty().ifBlank { known?.artist.orEmpty() }
            val stream = runBlocking {
                client.resolveWithFailover(
                    primaryAddonId = addonId,
                    trackId = trackId,
                    quality = tier,
                    addons = addons,
                    titleHint = titleHint,
                    artistHint = artistHint,
                )
            }
                ?: throw HttpDataSource.HttpDataSourceException(
                    "Extension ${addon?.name ?: addonId} could not resolve $trackId",
                    dataSpec,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    HttpDataSource.HttpDataSourceException.TYPE_OPEN,
                )
            return upstream.open(dataSpec.buildUpon().setUri(Uri.parse(stream.url)).build())
        }
        return upstream.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = upstream.read(buffer, offset, length)

    override fun getUri(): Uri? = upstream.uri

    override fun close() {
        upstream.close()
    }
}
