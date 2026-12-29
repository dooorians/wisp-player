package com.ikko.aura.source.addon

import android.net.Uri
import com.ikko.aura.source.PlayableSource
import com.ikko.aura.source.SourceId
import com.ikko.aura.source.SourceProvider
import com.ikko.aura.source.SourceTrackRef
import com.ikko.aura.source.ytm.YtmDownloads
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AddonSource @Inject constructor(
    private val downloads: YtmDownloads,
) : SourceProvider {

    override val id = SourceId("addon")

    override suspend fun playable(itemId: String): PlayableSource {
        downloads.fileFor("addon:$itemId")?.let { (file, mime) ->
            return PlayableSource(
                ref = SourceTrackRef(id, itemId),
                uri = Uri.fromFile(file).toString(),
                mimeType = mime,
                randomAccess = true,
            )
        }
        return PlayableSource(
            ref = SourceTrackRef(id, itemId),
            uri = "addon://$itemId",
            mimeType = null,
            randomAccess = false,
        )
    }
}
