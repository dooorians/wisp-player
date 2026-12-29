package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.ikko.aura.data.AlbumAsk
import com.ikko.aura.data.PageFacts

/**
 * The tile of an album of a source (or of an artist, with no [title]): as it comes on screen, the style and the year its page will show are
 * learnt, so that the page has them in its first frame. Only puts it in a queue: nothing is asked nor read here.
 */
@Composable
fun LearnsPageFacts(ref: String?, title: String, artist: String) {
    remember(ref, title, artist) { PageFacts.shared?.seen(AlbumAsk(ref.orEmpty(), title, artist)) }
}
