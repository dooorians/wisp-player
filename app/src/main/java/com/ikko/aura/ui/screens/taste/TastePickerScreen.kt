package com.ikko.aura.ui.screens.taste

import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.screens.settings.rememberSettingsPageKey
import com.ikko.aura.ui.screens.settings.settingsPageTitle
import com.ikko.aura.ui.screens.settings.settingsPageBody
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.rememberArtistImage
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tr
import com.ikko.aura.taste.PickerArtist
import com.ikko.aura.taste.TastePickerUiState
import com.ikko.aura.taste.TastePickerViewModel
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.AuraButton
import com.ikko.aura.ui.components.ButtonTone
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.LocalEctoPalette
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.glassSurface
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons

private val Ink = Color.White.copy(alpha = 0.62f)
private val Muted = Color.White.copy(alpha = 0.42f)

/**
 * "Tes artistes": a grid of round artist bubbles. A tap picks one (an accent ring and a check), a second tap takes it back; each
 * pick brings the artists close to it into the grid, beside it. Five picks unlock the button.
 */
@Composable
fun TastePickerScreen(navController: NavHostController, viewModel: TastePickerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val consent by viewModel.consent.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) {
        if (state.saved) {
            if (consent) com.ikko.aura.ui.components.Notice.say(tr("Goûts enregistrés", "Taste saved"), long = true)
            navController.popBackStack()
        }
    }
    TastePickerContent(state, onToggle = viewModel::toggle, onBlock = viewModel::toggleBlock, onConfirm = viewModel::confirm, onQuery = viewModel::setQuery)
}

@Composable
internal fun TastePickerContent(state: TastePickerUiState, onToggle: (PickerArtist) -> Unit, onBlock: (PickerArtist) -> Unit, onConfirm: () -> Unit, onQuery: (String) -> Unit, onSkip: (() -> Unit)? = null) {
    val u = designUnit()
    // No mini-player on this page: the bar and the list only keep clear of the system's bottom bar.
    val navBottom = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(this).toDp() }
    val barHeight = u * (BAR_U + 80f)
    GradientScreenScaffold(applyStatusBarInset = false) {
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().settingsPageBody(),
                contentPadding = PaddingValues(start = u * 40f, end = u * 40f, bottom = navBottom + barHeight),
                horizontalArrangement = Arrangement.spacedBy(u * 26f),
                verticalArrangement = Arrangement.spacedBy(u * 34f),
                flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }, key = "header", contentType = "header") {
                    val ink = com.ikko.aura.ui.theme.rememberListInk()
                    val heading = t("Tes artistes", "Your Artists")
                    Column(Modifier.padding(top = u * 112f, bottom = u * 24f)) {
                        Text(
                            heading, color = ink.title,
                            style = TextStyle(
                                fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold,
                                fontSize = designSp(84f), lineHeight = designSp(96f), letterSpacing = designSp(84f * -0.03f),
                            ),
                            modifier = Modifier
                                .heroRipple(pageKey = rememberSettingsPageKey())
                                .settingsPageTitle(
                                    heading,
                                    TextStyle(
                                        fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold,
                                        fontSize = designSp(84f), lineHeight = designSp(96f), letterSpacing = designSp(84f * -0.03f),
                                    ),
                                    ink.title,
                                ),
                        )
                        Text(
                            t("Touche ceux que tu aimes. Reste appuyé pour bloquer.", "Tap artists you like. Press and hold to block."), color = ink.secondary,
                            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(34f), lineHeight = designSp(44f)),
                            modifier = Modifier.padding(top = u * 12f),
                        )
                    }
                }
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }, key = "search", contentType = "search") {
                    SearchField(state.query, onQuery, Modifier.padding(bottom = u * 10f))
                }
                if (state.query.isNotBlank() && !state.searching && state.results.isEmpty()) {
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }, key = "none", contentType = "empty") {
                        Text(
                            t("Aucun artiste trouvé pour « ${state.query.trim()} »", "No artists found for “${state.query.trim()}”"), color = Muted,
                            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(34f), lineHeight = designSp(44f)),
                            modifier = Modifier.padding(vertical = u * 30f),
                        )
                    }
                }
                items(state.shown, key = { it.key }, contentType = { "artist" }) { artist ->
                    ArtistBubbleItem(
                        artist = artist,
                        selected = artist.key in state.selected,
                        blocked = artist.key in state.blocked,
                        onClick = { onToggle(artist) },
                        onLongClick = { onBlock(artist) },
                        // New bubbles slide to their place and fade in; the others make room, with no jump.
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(180),
                            placementSpec = tween(220, easing = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)),
                            fadeOutSpec = tween(120),
                        ),
                    )
                }
            }
            ConfirmBar(state, onConfirm, onSkip, Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + u * 40f))
        }
    }
}

/** One round artist: the photo (or the initial), the name under it, and what picking it looks like. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ArtistBubbleItem(
    artist: PickerArtist, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    blocked: Boolean = false, onLongClick: () -> Unit = {},
) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val u = designUnit()
    val accent = LocalEctoPalette.current.cols[3]
    val easeOut = remember { androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f) }
    val press = animateFloatAsState(if (selected) 0.94f else 1f, tween(160, easing = easeOut), label = "bubble-pick")
    val ring = animateFloatAsState(if (selected) 1f else 0f, tween(160, easing = easeOut), label = "bubble-ring")
    val block = animateFloatAsState(if (blocked) 1f else 0f, tween(160, easing = easeOut), label = "bubble-block")
    val ringVisible by remember { androidx.compose.runtime.derivedStateOf { ring.value > 0.01f } }
    val blockVisible by remember { androidx.compose.runtime.derivedStateOf { block.value > 0.01f } }
    val danger = Color(0xFFE5484D)
    val photo = rememberArtistImage(artist.name)

    Column(
        modifier
            .pressScale(pressedScale = 0.95f)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick,
                onLongClick = { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onLongClick() },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(u * 14f),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = press.value
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.6f * block.value
                    }
                    .clip(CircleShape)
                    .background(com.ikko.aura.ui.components.NoPicture)
                    .drawWithContent {
                        drawContent()
                        val strokePx = (u * 6f).toPx()
                        val r = ring.value
                        if (r > 0.001f) {
                            drawCircle(Color.Black.copy(alpha = 0.28f * r))
                            drawCircle(
                                color = accent.copy(alpha = r),
                                radius = (size.minDimension - strokePx) / 2f,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
                            )
                        }
                        val b = block.value
                        if (b > 0.001f) {
                            drawCircle(
                                color = danger.copy(alpha = b),
                                radius = (size.minDimension - strokePx) / 2f,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    artist.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                    color = Color(0xFFC4C4CD), fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(86f),
                )
                photo?.let {
                    AlbumArt(
                        uri = it, contentDescription = artist.name, shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                        modifier = Modifier.fillMaxSize(), targetSizeDp = u * 316f, cacheKey = it.toString(),
                    )
                }
            }
            // Blocked: crossed-out badge; the name is struck through.
            if (blockVisible) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(end = u * 6f, bottom = u * 6f).size(u * 76f)
                        .graphicsLayer {
                            val b = block.value
                            val sc = 0.88f + 0.12f * b
                            scaleX = sc; scaleY = sc; alpha = b
                        }
                        .clip(CircleShape).background(danger),
                    contentAlignment = Alignment.Center,
                ) { Icon(CupertinoIcons.Close, t("Bloqué", "Blocked"), tint = Color.White, modifier = Modifier.size(u * 40f)) }
            }
            if (ringVisible) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(end = u * 6f, bottom = u * 6f).size(u * 76f)
                        .graphicsLayer {
                            val r = ring.value
                            val sc = 0.88f + 0.12f * r
                            scaleX = sc; scaleY = sc; alpha = r
                        }
                        .clip(CircleShape).background(accent),
                    contentAlignment = Alignment.Center,
                ) { Icon(CupertinoIcons.Check, null, tint = Color.White, modifier = Modifier.size(u * 40f)) }
            }
        }
        Text(
            artist.name, color = if (blocked) danger.copy(alpha = 0.85f) else if (selected) Color.White.copy(alpha = 0.9f) else Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(32f), lineHeight = designSp(40f),
                textDecoration = if (blocked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            ),
        )
    }
}

/** The counter ("Choisis-en encore 3") with its gauge, and the button beside it, which unlocks at the minimum: a pane of glass, as the mini player. */
@Composable
private fun ConfirmBar(state: TastePickerUiState, onConfirm: () -> Unit, onSkip: (() -> Unit)?, modifier: Modifier) {
    val u = designUnit()
    val tint = com.ikko.aura.ui.components.windowTint()
    val shape = remember(u) { androidx.compose.foundation.shape.RoundedCornerShape(u * 40f) }
    val isEnglish = LocalIsEnglish.current
    val n = state.selected.size
    val skip = onSkip != null && n == 0
    Row(
        modifier.padding(horizontal = u * 40f).fillMaxWidth().height(u * BAR_U).wispGlass(shape).clip(shape)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .padding(start = u * 38f, end = u * 28f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 32f),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 18f)) {
            Text(
                if (isEnglish) {
                    when {
                        state.remaining == 0 -> "$n ${if (n == 1) "artist" else "artists"} picked"
                        state.minSelection == 1 -> "Pick an artist"
                        n == 0 -> "Pick ${state.minSelection} artists"
                        else -> "${state.remaining} more to go"
                    }
                } else {
                    when {
                        state.remaining == 0 -> "$n artiste${if (n > 1) "s" else ""} choisi${if (n > 1) "s" else ""}"
                        state.minSelection == 1 -> "Choisis un artiste"
                        n == 0 -> "Choisis-en ${state.minSelection}"
                        else -> "Encore ${state.remaining}"
                    }
                },
                maxLines = 1,
                style = com.ikko.aura.ui.components.sheetStyle(36f),
            )
            com.ikko.aura.ui.components.SheetProgress((n.toFloat() / state.minSelection).coerceIn(0f, 1f))
        }
        Box(contentAlignment = Alignment.Center) {
            com.ikko.aura.ui.components.SheetPill(
                if (skip) t("Passer", "Skip") else if (state.saving) "        " else t("Valider", "Done"),
                { if (skip) onSkip?.invoke() else if (!state.saving) onConfirm() },
                enabled = skip || state.canConfirm || state.saving,
                color = if (!skip && state.canConfirm) tint.onYes else Color.White,
                fill = if (!skip && (state.canConfirm || state.saving)) tint.yes else com.ikko.aura.ui.components.Sheet.Fill,
            )
            // Saving: a spinner in the button, so it is clear that something is going on.
            if (state.saving) androidx.compose.material3.CircularProgressIndicator(Modifier.size(u * 40f), strokeWidth = u * 5f, color = tint.onYes)
        }
    }
}

private const val BAR_U = 164f

/** The search field: the glass of the round buttons, a magnifier and a cross to clear. */
@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val u = designUnit()
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().height(u * 104f).wispGlass(CircleShape).clip(CircleShape).padding(horizontal = u * 34f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 20f),
    ) {
        Icon(
            painter = androidx.compose.ui.res.painterResource(com.ikko.aura.R.drawable.ic_search_bar),
            contentDescription = null,
            tint = Ink,
            modifier = Modifier.size(u * 44f),
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(t("Chercher un artiste", "Search for an artist"), color = Muted, style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(36f)))
            }
            androidx.compose.foundation.text.BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                textStyle = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(36f), color = Color.White.copy(alpha = 0.9f)),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(LocalEctoPalette.current.cols[3]),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                CupertinoIcons.Close, t("Effacer", "Clear"), tint = Ink,
                modifier = Modifier.size(u * 40f).pressScale(pressedScale = 0.85f, immediate = true).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onQuery("") },
            )
        }
    }
}

