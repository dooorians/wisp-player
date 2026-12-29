package com.ikko.aura.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicLong

/** A few words said in passing (« Copié »), on the app's own glass where Android's grey toast was. They leave by themselves. From any thread. */
object Notice {
    internal class Said(val id: Long, val text: String, val long: Boolean)

    private val ids = AtomicLong()
    internal val now = MutableStateFlow<Said?>(null)

    /** The page, and any window over it: only the one on top speaks. */
    internal val hosts = mutableStateListOf<Any>()

    fun say(text: String, long: Boolean = false) {
        now.value = Said(ids.incrementAndGet(), text, long)
    }
}

/** Where [Notice] is read. */
@Composable
internal fun BoxScope.NoticeHost(modifier: Modifier, atTop: Boolean = false) {
    val key = remember { Any() }
    DisposableEffect(key) {
        Notice.hosts.add(key)
        onDispose { Notice.hosts.remove(key) }
    }
    val said by Notice.now.collectAsStateWithLifecycle()
    LaunchedEffect(said) {
        val words = said ?: return@LaunchedEffect
        delay(if (words.long) 4000L else 2300L)
        Notice.now.compareAndSet(words, null)
    }
    val u = designUnit()
    GlassNotice(said.takeIf { Notice.hosts.lastOrNull() === key }, remember(u) { RoundedCornerShape(u * 54f) }, modifier, atTop, wait = 0L) { words ->
        Text(
            words.text,
            Modifier.padding(horizontal = u * 46f, vertical = u * 30f),
            style = sheetStyle(34f, 48f).copy(textAlign = TextAlign.Center),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A small window that comes and goes by itself over the page, of the same glass as the others ([AlertFace]). [wait]: what was open leaves first. */
@Composable
internal fun <T : Any> BoxScope.GlassNotice(
    value: T?,
    shape: CornerBasedShape,
    modifier: Modifier,
    atTop: Boolean,
    wait: Long,
    content: @Composable (T) -> Unit,
) {
    val context = LocalContext.current
    // What it said stays written while it leaves.
    var shown by remember { mutableStateOf<T?>(null) }
    var still by remember { mutableStateOf(PageStill()) }
    val here = remember { Animatable(0f) }
    LaunchedEffect(value) {
        if (value != null) {
            if (shown == null) {
                delay(wait)
                still = PageStill().also { it.take(context) }
            }
            shown = value
            here.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f))
        } else {
            here.animateTo(0f, tween(180))
            shown = null
        }
    }
    val words = shown ?: return
    Box(
        modifier
            .graphicsLayer {
                val p = here.value
                alpha = p.coerceIn(0f, 1f)
                scaleX = 0.92f + 0.08f * p
                scaleY = scaleX
                translationY = (1f - p) * size.height * (if (atTop) -0.25f else 0.25f)
            }
            .windowEdge(shape)
            .clip(shape)
            // A touch beside its buttons does not reach the page under it.
            .pointerInput(Unit) { detectTapGestures { } }
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        AlertFace(still)
        content(words)
    }
}
