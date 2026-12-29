package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import com.ikko.aura.ui.components.collectOnceArrived
import kotlinx.coroutines.flow.first
import com.ikko.aura.ui.components.WindowKind
import com.ikko.aura.ui.components.WindowStart
import com.ikko.aura.ui.components.windowElement
import com.ikko.aura.ui.components.pressBeforeWindow
import com.ikko.aura.ui.components.underPicture
import com.ikko.aura.ui.components.groundUnderPicture
import com.ikko.aura.ui.screens.artist.warmsArtistPage
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Album
import com.ikko.aura.data.model.Track
import com.ikko.aura.data.rememberArtistImage
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.formatTrackCount
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tCount
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GlassSegmentedSwitch
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroPhase
import com.ikko.aura.ui.components.HeroState
import com.ikko.aura.ui.components.HeroText
import com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA
import com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS
import com.ikko.aura.ui.components.LibraryContextTarget
import com.ikko.aura.ui.components.LocalAuraBackdrop
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.LocalMeshBackdrop
import com.ikko.aura.ui.components.LocalWispBackdrop
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.ImageRowSize
import com.ikko.aura.ui.components.TextScale
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.screens.artist.ArtistAlbumCard
import com.ikko.aura.ui.screens.library.LibraryListRow
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.LocalMiniPlayerTop
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.CountryStat
import com.ikko.aura.viewmodel.GenreStat
import com.ikko.aura.viewmodel.ListeningStatsCalculator
import com.ikko.aura.viewmodel.ListeningStatsViewModel
import com.ikko.aura.viewmodel.PeriodStatsSnapshot
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.viewmodel.RankedAlbumStat
import com.ikko.aura.viewmodel.RankedArtistStat
import com.ikko.aura.viewmodel.RankedTrackStat
import com.ikko.aura.viewmodel.SoundProfileStat
import com.ikko.aura.viewmodel.StatsBucket
import com.ikko.aura.viewmodel.StatsPeriod
import com.ikko.aura.viewmodel.rememberAlbumTracks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TOP_TRACKS_SHOWN = 5
/** The parts of the page under its first screen (see rememberPartsBuilt). */
private const val STATS_PARTS = 7
private val PERIOD_LABELS_FR = listOf("7J", "30J", "Tout")
private val PERIOD_LABELS_EN = listOf("7D", "30D", "All")
private val CHART_MODE_LABELS_DAILY_FR = listOf("Par jour", "Par heure")
private val CHART_MODE_LABELS_DAILY_EN = listOf("Daily", "Hourly")
private val CHART_MODE_LABELS_MONTHLY_FR = listOf("Par mois", "Par heure")
private val CHART_MODE_LABELS_MONTHLY_EN = listOf("Monthly", "Hourly")
private val TOPS_TAB_LABELS_FR = listOf("Artistes", "Albums", "Titres")
private val TOPS_TAB_LABELS_EN = listOf("Artists", "Albums", "Songs")

/**
 * Statistiques screen built strictly in Aura Ink's native design system:
 * [SettingsHeader], [GlassSegmentedSwitch], Home-scale editorial typography over EctoMesh,
 * an above-the-fold translucent animated bar chart, native [ArtistAlbumCard] / [LibraryListRow],
 * and plain cards, of the colour behind the library's folders.
 */
@Composable
internal fun StatsPage(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    statsViewModel: ListeningStatsViewModel = hiltViewModel(),
) {
    // What is read while the page opens is put on it once it is in its place.
    val ui by statsViewModel.uiState.collectOnceArrived { it.loaded }
    var periodIndex by rememberSaveable { mutableIntStateOf(0) }
    var chartMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Par jour/mois, 1 = Par heure
    var topsTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Artistes, 1 = Albums, 2 = Titres
    var selectedBucketIndex by rememberSaveable(periodIndex, chartMode) { mutableStateOf<Int?>(null) }

    val period = StatsPeriod.entries[periodIndex.coerceIn(0, StatsPeriod.entries.lastIndex)]
    val snap = ui.forPeriod(period)
    val activeBuckets = if (chartMode == 0) snap.buckets else snap.hourlyBuckets
    val activeBucket = selectedBucketIndex?.let { activeBuckets.getOrNull(it) }
    // Another period, or new figures: the chart has them at once, what is under it one part a frame. The whole page made by one frame held it for 37 ms.
    val topsSnap = rememberFramesLater(snap, 1)
    val habits = rememberFramesLater(snap, 2)
    val soundSnap = rememberFramesLater(snap, 3)
    val countriesSnap = rememberFramesLater(snap, 4)
    val genresSnap = rememberFramesLater(snap, 5)
    val lastTops = remember { arrayOfNulls<TopsShown>(1) }
    val tops = lastTops[0]?.takeIf { topsSnap != snap } ?: TopsShown(
        period = period, bucketIndex = selectedBucketIndex, tab = topsTab, bucketLabel = activeBucket?.detailLabel,
        artists = activeBucket?.topArtists ?: snap.topArtists,
        albums = activeBucket?.topAlbums ?: snap.topAlbums,
        tracks = activeBucket?.topTracks ?: snap.topTracks,
        any = snap.topArtists.isNotEmpty() || snap.topAlbums.isNotEmpty() || snap.topTracks.isNotEmpty() || activeBucket != null,
    ).also { lastTops[0] = it }

    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val hero = LocalHero.current
    val accent = rememberPlayerAccent()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current
    val glassBackdrop = LocalMeshBackdrop.current ?: LocalWispBackdrop.current ?: LocalAuraBackdrop.current

    // Dynamically fit the entire hero chart (including x-axis labels) above the floating mini-player on entry.
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    val reservedBottom = maxOf(LocalPlayerPillHeight.current, LocalMiniPlayerTop.current)
    val heroChartHeight = (screenH - reservedBottom - u * 593f).coerceIn(u * 290f, u * 420f)

    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { playerViewModel.songIdOf(it.currentTrack) to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }

    // A column, and not a list: it has a dozen parts at most, and each of them, made as it came on screen, stopped the scroll for two frames.
    val scroll = rememberScrollState()
    val headPx = remember { intArrayOf(0) }
    com.ikko.aura.ui.components.TellsWindowHead(scroll) { headPx[0] }
    com.ikko.aura.ui.components.TrackScrollPace { scroll.isScrollInProgress }
    val built by com.ikko.aura.ui.components.rememberPartsBuilt(STATS_PARTS, scroll)

    GradientScreenScaffold(applyStatusBarInset = false) {
        MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
            Column(
                Modifier
                    .fillMaxSize()
                    .settingsPageBody()
                    .verticalScroll(scroll, flingBehavior = com.ikko.aura.ui.components.rememberGlideFling())
                    .padding(bottom = LocalPlayerPillHeight.current + u * 64f),
            ) {
                Box(Modifier.fillMaxWidth().onSizeChanged { headPx[0] = it.height }) {
                    SettingsHeader(
                        title = t("Statistiques", "Stats"),
                        onBack = {},
                    )
                }

                // Native liquid-glass period switch.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heroRipple(pageKey = pageKey)
                        .padding(horizontal = u * 40f)
                        .padding(bottom = u * 22f)
                        .heroRise(1),
                ) {
                    GlassSegmentedSwitch(
                        labels = if (isEnglish) PERIOD_LABELS_EN else PERIOD_LABELS_FR,
                        selected = periodIndex,
                        onSelect = { periodIndex = it },
                        height = u * 102f,
                        backdrop = glassBackdrop,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Above-the-fold translucent animated bar chart sitting directly on the EctoMesh canvas.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heroRipple(pageKey = pageKey)
                        .padding(horizontal = u * 40f)
                        .heroRise(2),
                ) {
                    HeroTranslucentBarSection(
                        snap = snap,
                        chartMode = chartMode,
                        onChartMode = { chartMode = it },
                        selectedBucketIndex = selectedBucketIndex,
                        onSelectBucket = { selectedBucketIndex = it },
                        accent = accent,
                        chartHeight = heroChartHeight,
                        glassBackdrop = glassBackdrop,
                    )
                }

                if (ui.loaded && snap.listenCount == 0) {
                    Text(
                        text = t("Aucune écoute sur cette période", "No listens during this period"),
                        color = ink.secondary,
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = designSp(34f),
                        lineHeight = designSp(46f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heroRipple(pageKey = pageKey)
                            .padding(horizontal = u * 40f, vertical = u * 36f)
                            .heroRise(3),
                    )
                }

                // Tops section (Artistes / Albums / Titres) with Home-scale section title.
                if (tops.any) {
                    val topsTitle = tops.bucketLabel?.let { t("Les plus écoutés · $it", "Top Played · $it") } ?: t("Les plus écoutés", "Top Played")
                    if (built >= 1) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heroRipple(pageKey = pageKey)
                                .padding(horizontal = u * 40f)
                                .padding(top = u * 54f, bottom = u * 24f)
                                .heroRise(3),
                            verticalArrangement = Arrangement.spacedBy(u * 20f),
                        ) {
                            StatsSectionTitle(title = topsTitle)
                            GlassSegmentedSwitch(
                                labels = if (isEnglish) TOPS_TAB_LABELS_EN else TOPS_TAB_LABELS_FR,
                                selected = topsTab,
                                onSelect = { topsTab = it },
                                height = u * 98f,
                                backdrop = glassBackdrop,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    if (built >= 2) {
                        AnimatedContent(
                            targetState = tops,
                            contentKey = { Triple(it.period, it.bucketIndex, it.tab) },
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                            label = "stats-tops-tab",
                        ) { shown ->
                            val emptySuffix = shown.bucketLabel?.let { " ($it)" } ?: t(" sur cette période", " during this period")
                            when (shown.tab) {
                                0 -> TopArtistsRow(
                                    artists = if (built >= 3) shown.artists else shown.artists.take(2),
                                    emptyNote = t("Aucun artiste", "No artists") + emptySuffix,
                                    pageKey = pageKey,
                                    hero = hero,
                                    navController = navController,
                                )
                                1 -> TopAlbumsRow(
                                    albums = shown.albums,
                                    emptyNote = t("Aucun album", "No albums") + emptySuffix,
                                    pageKey = pageKey,
                                    navController = navController,
                                    onLongClick = { menu.show(it) },
                                )
                                else -> TopTracksColumn(
                                    tracks = remember(shown.tracks) { shown.tracks.take(TOP_TRACKS_SHOWN) },
                                    allTopTracks = remember(shown.tracks) { shown.tracks.map { it.track } },
                                    emptyNote = t("Aucun titre", "No songs") + emptySuffix,
                                    nowPlayingProvider = nowPlayingProvider,
                                    accent = accent,
                                    pageKey = pageKey,
                                    hero = hero,
                                    playerViewModel = playerViewModel,
                                    onLongClick = { menu.show(it) },
                                )
                            }
                        }
                    }
                }

                // Habits card in luminous light frosted glass (no heavy smoked black).
                val hasHighlights = habits.obsession != null ||
                    habits.discovery != null ||
                    habits.recordDay != null ||
                    habits.streakDays > 0 ||
                    habits.longestStreakDays > 0 ||
                    habits.completionPercent != null

                if (hasHighlights) {
                    if (built >= 4) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heroRipple(pageKey = pageKey)
                                .padding(horizontal = u * 40f)
                                .padding(top = u * 54f)
                                .heroRise(4),
                            verticalArrangement = Arrangement.spacedBy(u * 20f),
                        ) {
                            StatsSectionTitle(title = t("Habitudes", "Habits"))
                            StatsGlassCard {
                                var first = true
                                @Composable fun sep() {
                                    if (!first) StatsGlassDivider()
                                    first = false
                                }

                                habits.obsession?.let { obs ->
                                    sep()
                                    ObsessionRow(
                                        track = obs.track,
                                        detail = tCount(obs.listens, "${obs.listens} écoute en boucle", "${obs.listens} écoutes en boucle", "1 play on repeat", "${obs.listens} plays on repeat"),
                                        onClick = { playerViewModel.playQueue(listOf(obs.track), 0) },
                                        onLongClick = { menu.show(obs.track) },
                                    )
                                }

                                habits.discovery?.let { disc ->
                                    sep()
                                    StatEditorialRow(
                                        label = t("Découvertes", "Discoveries"),
                                        value = if (isEnglish) "${disc.discoveryPercent}%" else "${disc.discoveryPercent} %",
                                    )
                                }

                                habits.recordDay?.let { rec ->
                                    sep()
                                    StatEditorialRow(
                                        label = t("Record · ${rec.detailLabel}", "Best Day · ${rec.detailLabel}"),
                                        value = ListeningStatsCalculator.formatListeningTime(rec.playedMs, isEnglish),
                                    )
                                }

                                if (habits.streakDays > 0 || habits.longestStreakDays > 0) {
                                    sep()
                                    val streakValue = if (isEnglish) {
                                        "${habits.streakDays}d" + if (habits.longestStreakDays > habits.streakDays) " (best ${habits.longestStreakDays})" else ""
                                    } else {
                                        "${habits.streakDays} j" + if (habits.longestStreakDays > habits.streakDays) " (record ${habits.longestStreakDays})" else ""
                                    }
                                    StatEditorialRow(
                                        label = t("Série d'écoute", "Listening Streak"),
                                        value = streakValue,
                                    )
                                }

                                habits.completionPercent?.let { pct ->
                                    sep()
                                    StatEditorialRow(
                                        label = t("Écoutés en entier", "Played in Full"),
                                        value = if (isEnglish) "$pct%" else "$pct %",
                                    )
                                }

                                if (habits.peakHourLabel.isNotEmpty()) {
                                    sep()
                                    StatEditorialRow(label = t("Heure de pointe", "Peak Hour"), value = habits.peakHourLabel)
                                }
                            }
                        }
                    }
                }

                // Revamped Origines & Son section: visual, airy, luminous frosted glass cards.
                val hasOriginOrSound = soundSnap.soundProfile != null ||
                    soundSnap.topCountries.isNotEmpty() ||
                    soundSnap.topGenres.isNotEmpty()
                if (hasOriginOrSound) {
                    if (built >= 5) {
                        OriginsAndSoundSection(
                            soundProfile = soundSnap.soundProfile,
                            topCountries = if (built >= 6) countriesSnap.topCountries else emptyList(),
                            topGenres = if (built >= 7) genresSnap.topGenres else emptyList(),
                            accent = accent,
                            pageKey = pageKey,
                            glassBackdrop = glassBackdrop,
                            animationKey = risesFor(soundSnap),
                            scroll = scroll,
                        )
                    }
                }
            }
        }
    }
}

/** What stands under « Les plus écoutés », whole: the one that goes keeps its own while the other comes in its place. */
private data class TopsShown(
    val period: StatsPeriod,
    val bucketIndex: Int?,
    val tab: Int,
    val bucketLabel: String?,
    val artists: List<RankedArtistStat>,
    val albums: List<RankedAlbumStat>,
    val tracks: List<RankedTrackStat>,
    val any: Boolean,
)

/** [value], [frames] frames after it has changed. */
@Composable
private fun <T> rememberFramesLater(value: T, frames: Int): T {
    val held = remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (held.value == value) return@LaunchedEffect
        repeat(frames) { androidx.compose.runtime.withFrameNanos { } }
        held.value = value
    }
    return held.value
}

/**
 * What has the bars rise: another period, or the first figures there are. Never figures worked out again: these come once the screen is left alone, so
 * that with music on, every bar fell and rose again a moment after each scroll.
 */
internal fun risesFor(snap: PeriodStatsSnapshot): String = "${snap.period.name}:${snap.totalMs > 0L}"

/** The title of a section, at the size it has in the whole app ([TextScale.SECTION]). */
@Composable
private fun StatsSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    val ink = rememberListInk()
    Text(
        text = title,
        color = ink.title,
        style = TextStyle(
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = designSp(TextScale.SECTION),
            lineHeight = designSp(60f),
            letterSpacing = designSp(TextScale.SECTION * -0.02f),
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** A card of the statistics: the plain back leaf of the library's folders, as in the settings. */
@Composable
private fun StatsGlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val u = designUnit()
    val shape = remember(u) { RoundedCornerShape(u * 38f) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(com.ikko.aura.ui.screens.library.FolderBack),
        content = content,
    )
}

@Composable
private fun StatsGlassDivider() {
    val u = designUnit()
    Box(
        Modifier
            .padding(horizontal = u * 28f)
            .fillMaxWidth()
            .height(u * 1.5f)
            .background(Color.White.copy(alpha = 0.14f)),
    )
}

/**
 * Bare editorial headline + compact mode switch (Activité / 24h) + above-the-fold translucent animated bar chart.
 * Each bar rises with a staggered spring and responds to finger scrubbing with haptic ticks.
 */
@Composable
private fun HeroTranslucentBarSection(
    snap: PeriodStatsSnapshot,
    chartMode: Int,
    onChartMode: (Int) -> Unit,
    selectedBucketIndex: Int?,
    onSelectBucket: (Int?) -> Unit,
    accent: Color,
    chartHeight: Dp,
    glassBackdrop: Backdrop,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current
    val buckets = if (chartMode == 0) snap.buckets else snap.hourlyBuckets
    val chartModeLabels = if (snap.period == StatsPeriod.ALL) {
        if (isEnglish) CHART_MODE_LABELS_MONTHLY_EN else CHART_MODE_LABELS_MONTHLY_FR
    } else {
        if (isEnglish) CHART_MODE_LABELS_DAILY_EN else CHART_MODE_LABELS_DAILY_FR
    }

    val activeBucket = selectedBucketIndex?.let { buckets.getOrNull(it) }
    val headline = ListeningStatsCalculator.formatListeningTime(activeBucket?.playedMs ?: snap.totalMs, isEnglish)
    val subtitle = if (activeBucket != null) {
        "${activeBucket.detailLabel} · " + tCount(activeBucket.listens, "${activeBucket.listens} écoute", "${activeBucket.listens} écoutes", "1 play", "${activeBucket.listens} plays")
    } else if (chartMode == 1 && snap.peakHourLabel.isNotEmpty()) {
        t("Pic autour de ${snap.peakHourLabel}", "Peak around ${snap.peakHourLabel}")
    } else {
        tCount(snap.listenCount, "${snap.listenCount} écoute", "${snap.listenCount} écoutes", "1 play", "${snap.listenCount} plays") + " · " + formatTrackCount(snap.uniqueTracks, isEnglish)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    color = ink.title,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = designSp(70f),
                        lineHeight = designSp(76f),
                        fontFeatureSettings = TABULAR_NUMBERS,
                    ),
                    maxLines = 1,
                )
                Spacer(Modifier.height(u * 4f))
                Text(
                    text = subtitle,
                    color = ink.secondary,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = designSp(34f),
                        lineHeight = designSp(42f),
                        fontFeatureSettings = TABULAR_NUMBERS,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(u * 20f))
            GlassSegmentedSwitch(
                labels = chartModeLabels,
                selected = chartMode,
                onSelect = onChartMode,
                height = u * 90f,
                equalWidths = false,
                backdrop = glassBackdrop,
            )
        }

        Spacer(Modifier.height(u * 18f))

        TranslucentAnimatedBarChart(
            buckets = buckets,
            period = snap.period,
            isHourly = chartMode == 1,
            accent = accent,
            scrubIndex = selectedBucketIndex,
            onScrub = onSelectBucket,
            height = chartHeight,
            animationKey = "${risesFor(snap)}:$chartMode",
        )
    }
}

/**
 * Translucent glass-like vertical bar chart with staggered elastic spring entry and direct finger scrubbing.
 * Drawn directly over the live EctoMesh so every translucent capsule lets the aurora breathe through it.
 */
@Composable
private fun TranslucentAnimatedBarChart(
    buckets: List<StatsBucket>,
    period: StatsPeriod,
    isHourly: Boolean,
    accent: Color,
    scrubIndex: Int?,
    onScrub: (Int?) -> Unit,
    height: Dp,
    animationKey: String,
) {
    val u = designUnit()
    val haptics = LocalHapticFeedback.current
    val count = buckets.size
    val maxMs = remember(buckets) { (buckets.maxOfOrNull { it.playedMs } ?: 0L).coerceAtLeast(60_000L) }
    val hasAny = remember(buckets) { buckets.any { it.playedMs > 0L } }
    val peakIdx = remember(buckets) {
        if (!hasAny) -1 else buckets.indices.maxByOrNull { buckets[it].playedMs } ?: -1
    }

    val hero = LocalHero.current
    val barProgress = remember(count) { List(count) { Animatable(0f) } }
    LaunchedEffect(animationKey, count) {
        barProgress.forEach { it.snapTo(0f) }
        // Once the page is in its place: rising on the way, they had it drawn again whole, with its glass, at every frame of its opening.
        snapshotFlow { hero.window.arriving }.first { !it }
        val staggerMs = when {
            count <= 8 -> 34L
            count <= 14 -> 22L
            else -> 10L
        }
        barProgress.forEachIndexed { i, anim ->
            launch {
                if (i > 0) delay(i * staggerMs)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.70f,
                        stiffness = 300f,
                        visibilityThreshold = 0.002f,
                    ),
                )
            }
        }
    }

    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.34f) }
    val activeTopColor = remember(accent) { lerp(Color.White, accent, 0.36f) }
    val selectedColors = remember(accent, brightAccent) { listOf(brightAccent.copy(alpha = 0.80f), accent.copy(alpha = 0.36f)) }
    val peakColors = remember(accent, brightAccent) { listOf(brightAccent.copy(alpha = 0.64f), accent.copy(alpha = 0.26f)) }
    val zeroColors = remember { listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.05f)) }
    val zeroDimmedColors = remember { listOf(Color.White.copy(alpha = 0.12f * 0.34f), Color.White.copy(alpha = 0.05f * 0.34f)) }
    val activeColors = remember(activeTopColor) { listOf(activeTopColor.copy(alpha = 0.42f), Color.White.copy(alpha = 0.11f)) }
    val activeDimmedColors = remember(activeTopColor) { listOf(activeTopColor.copy(alpha = 0.42f * 0.34f), Color.White.copy(alpha = 0.11f * 0.34f)) }
    val rimStrongColors = remember { listOf(Color.White.copy(alpha = 0.54f), Color.White.copy(alpha = 0.05f)) }
    val rimNormalColors = remember { listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f)) }
    val rimDimmedColors = remember { listOf(Color.White.copy(alpha = 0.28f * 0.34f), Color.White.copy(alpha = 0.05f * 0.34f)) }
    val currentScrub by rememberUpdatedState(scrubIndex)
    val currentOnScrub by rememberUpdatedState(onScrub)

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(buckets) {
                    if (buckets.isEmpty()) return@pointerInput
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dx = 0f
                        var dy = 0f
                        var scrubbing = false
                        var cancelledByScroll = false
                        var lastIdx = -1

                        fun indexAt(xPx: Float): Int {
                            val w = size.width.coerceAtLeast(1).toFloat()
                            return ((xPx / w) * buckets.size).toInt().coerceIn(0, buckets.lastIndex)
                        }

                        fun updateAt(xPx: Float) {
                            val idx = indexAt(xPx)
                            if (idx != lastIdx) {
                                lastIdx = idx
                                currentOnScrub(idx)
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.isConsumed) {
                                cancelledByScroll = true
                                break
                            }
                            val d = change.positionChange()
                            dx += d.x
                            dy += d.y
                            if (!scrubbing) {
                                if (abs(dy) > slop && abs(dy) >= abs(dx) * 0.85f) {
                                    // Vertical page scroll: bail immediately with zero chart reaction.
                                    cancelledByScroll = true
                                    break
                                }
                                if (abs(dx) > slop && abs(dx) > abs(dy) * 1.25f) {
                                    scrubbing = true
                                    change.consume()
                                    updateAt(change.position.x)
                                }
                            } else {
                                change.consume()
                                updateAt(change.position.x)
                            }
                        }

                        if (!scrubbing && !cancelledByScroll && abs(dx) <= slop && abs(dy) <= slop) {
                            // Clean deliberate tap on a bar toggles its selection without interfering with scroll.
                            val tapped = indexAt(down.position.x)
                            currentOnScrub(if (currentScrub == tapped) null else tapped)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (count == 0) return@Canvas
                val topPad = 4.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                val baselineY = topPad + chartH

                drawLine(
                    color = Color.White.copy(alpha = 0.14f),
                    start = Offset(0f, baselineY),
                    end = Offset(size.width, baselineY),
                    strokeWidth = 1.dp.toPx(),
                )

                val gapFraction = when {
                    count <= 8 -> 0.30f
                    count <= 14 -> 0.28f
                    else -> 0.24f
                }
                val slotW = size.width / count
                val gap = (slotW * gapFraction).coerceIn(2.dp.toPx(), 14.dp.toPx())
                val barW = (slotW - gap).coerceAtLeast(3.dp.toPx())
                val radiusPx = (barW * 0.42f).coerceAtMost(14.dp.toPx())
                val minStubH = 5.dp.toPx()
                val rimStroke = Stroke(width = 0.85.dp.toPx())

                for (i in 0 until count) {
                    val left = i * slotW + (slotW - barW) * 0.5f
                    val targetFrac = if (!hasAny) 0f else (buckets[i].playedMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                    val anim = barProgress.getOrNull(i)?.value ?: 1f
                    val isSelected = scrubIndex == i
                    val isPeak = scrubIndex == null && i == peakIdx && hasAny
                    val dimmed = scrubIndex != null && !isSelected

                    if (count <= 14) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = if (dimmed) 0.03f else 0.055f),
                            topLeft = Offset(left, topPad),
                            size = Size(barW, chartH),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                        )
                    }

                    val rawH = if (targetFrac <= 0f) minStubH else (minStubH + (chartH - minStubH) * targetFrac)
                    val barH = (rawH * anim).coerceIn(if (targetFrac <= 0f) minStubH * anim else minStubH, chartH)
                    val topY = baselineY - barH

                    val fillColors = when {
                        isSelected -> selectedColors
                        isPeak -> peakColors
                        targetFrac <= 0f -> if (dimmed) zeroDimmedColors else zeroColors
                        else -> if (dimmed) activeDimmedColors else activeColors
                    }

                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = fillColors,
                            startY = topY,
                            endY = baselineY,
                        ),
                        topLeft = Offset(left, topY),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                    )

                    if (targetFrac > 0f || isSelected) {
                        val rimColors = when {
                            isSelected || isPeak -> rimStrongColors
                            dimmed -> rimDimmedColors
                            else -> rimNormalColors
                        }
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = rimColors,
                                startY = topY,
                                endY = baselineY,
                            ),
                            topLeft = Offset(left, topY),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                            style = rimStroke,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(u * 12f))
        BarChartAxisLabels(
            buckets = buckets,
            period = period,
            isHourly = isHourly,
            scrubIndex = scrubIndex,
            peakIdx = peakIdx,
            accent = brightAccent,
        )
    }
}

@Composable
private fun BarChartAxisLabels(
    buckets: List<StatsBucket>,
    period: StatsPeriod,
    isHourly: Boolean,
    scrubIndex: Int?,
    peakIdx: Int,
    accent: Color,
) {
    if (buckets.isEmpty()) return
    val indices = remember(buckets.size, period, isHourly) {
        when {
            isHourly -> listOf(0, 6, 12, 18, 23).filter { it in buckets.indices }
            buckets.size <= 8 -> buckets.indices.toList()
            period == StatsPeriod.ALL -> {
                val step = ((buckets.size - 1) / 5f).coerceAtLeast(1f)
                (0..5).map { (it * step).roundToInt().coerceIn(0, buckets.lastIndex) }.distinct()
            }
            else -> {
                val step = (buckets.size - 1) / 4f
                (0..4).map { (it * step).roundToInt().coerceIn(0, buckets.lastIndex) }.distinct()
            }
        }
    }
    // Place each tick label dead-center beneath bar idx's exact center ((idx + 0.5) / count * width).
    val totalCount = buckets.size
    Layout(
        content = {
            indices.forEach { idx ->
                val highlighted = scrubIndex == idx || (scrubIndex == null && idx == peakIdx)
                Text(
                    text = buckets[idx].shortLabel,
                    color = if (highlighted) accent else Color.White.copy(alpha = 0.56f),
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = if (highlighted) FontWeight.ExtraBold else FontWeight.Bold,
                        fontSize = designSp(TextScale.SUB),
                        lineHeight = designSp(40f),
                        fontFeatureSettings = TABULAR_NUMBERS,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val h = placeables.maxOfOrNull { it.height } ?: 0
        val w = constraints.maxWidth
        layout(w, h) {
            val slotW = w.toFloat() / totalCount.coerceAtLeast(1)
            placeables.forEachIndexed { pos, p ->
                val idx = indices[pos]
                val barCenterX = (idx + 0.5f) * slotW
                val maxX = (w - p.width).coerceAtLeast(0)
                val x = (barCenterX - p.width * 0.5f).roundToInt().coerceIn(0, maxX)
                p.placeRelative(x, (h - p.height) / 2)
            }
        }
    }
}

/**
 * Revamped Origines & Son section: three airy, visual, luminous light-frosted glass cards
 * (Sound Signature + Energy gauge, Artist Origins with animated translucent bars, and Genres ribbon).
 */
@Composable
private fun OriginsAndSoundSection(
    soundProfile: SoundProfileStat?,
    topCountries: List<CountryStat>,
    topGenres: List<GenreStat>,
    accent: Color,
    pageKey: String?,
    glassBackdrop: Backdrop,
    animationKey: String,
    scroll: ScrollState,
) {
    val u = designUnit()
    // Read while drawing only: read here, the three cards were made again at every frame of it, in the middle of the scroll that brings them.
    val reveal = remember { Animatable(0f) }
    var top by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    LaunchedEffect(animationKey) {
        reveal.snapTo(0f)
        // Made before it is seen, it moves once it is.
        snapshotFlow { scroll.value + scroll.viewportSize > top }.first { it }
        reveal.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f, visibilityThreshold = 0.002f),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { top = it.positionInParent().y }
            .heroRipple(pageKey = pageKey)
            .padding(horizontal = u * 40f)
            .padding(top = u * 54f)
            .heroRise(5),
        verticalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        StatsSectionTitle(title = t("Origines & Son", "Origins & Sound"))

        if (soundProfile != null) {
            SoundSignatureCard(
                profile = soundProfile,
                accent = accent,
                progress = { reveal.value },
                backdrop = glassBackdrop,
            )
        }

        if (topCountries.isNotEmpty()) {
            OriginsBarsCard(
                countries = topCountries,
                accent = accent,
                progress = { reveal.value },
                backdrop = glassBackdrop,
            )
        }

        if (topGenres.isNotEmpty()) {
            GenresRibbonCard(
                genres = topGenres,
                accent = accent,
                progress = { reveal.value },
                backdrop = glassBackdrop,
            )
        }
    }
}

@Composable
private fun SoundSignatureCard(
    profile: SoundProfileStat,
    accent: Color,
    progress: () -> Float,
    backdrop: Backdrop,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current
    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.34f) }

    StatsGlassCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = u * 30f, vertical = u * 28f),
            verticalArrangement = Arrangement.spacedBy(u * 22f),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = t("Profil sonore", "Sound Profile"),
                        color = ink.secondary,
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = designSp(TextScale.SUB),
                        lineHeight = designSp(42f),
                    )
                    Spacer(Modifier.height(u * 4f))
                    Text(
                        text = profile.moodLabel ?: t("Tempo moyen", "Average Tempo"),
                        color = ink.title,
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = designSp(42f),
                        lineHeight = designSp(50f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                profile.avgBpm?.let { bpm ->
                    Spacer(Modifier.width(u * 16f))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$bpm",
                            color = brightAccent,
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = designSp(64f),
                                lineHeight = designSp(66f),
                                fontFeatureSettings = TABULAR_NUMBERS,
                            ),
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(u * 8f))
                        Text(
                            text = "BPM",
                            color = ink.secondary,
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = designSp(TextScale.SUB),
                            lineHeight = designSp(42f),
                            modifier = Modifier.padding(bottom = u * 6f),
                        )
                    }
                }
            }

            // Without a measured energy (the edition for everyone has none), the share of fast songs: told by the tempo alone, which is known.
            (profile.energyPercent ?: profile.fastPercent)?.let { energy ->
                Column(verticalArrangement = Arrangement.spacedBy(u * 10f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (profile.energyPercent != null) t("Énergie moyenne", "Average Energy") else t("Titres rapides", "Fast-Tempo Songs"),
                            color = ink.secondary,
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = designSp(TextScale.SUB),
                            lineHeight = designSp(42f),
                        )
                        Text(
                            text = if (isEnglish) "$energy%" else "$energy %",
                            color = ink.title,
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = designSp(34f),
                                lineHeight = designSp(40f),
                                fontFeatureSettings = TABULAR_NUMBERS,
                            ),
                        )
                    }
                    TranslucentHorizontalMeter(
                        fraction = { (energy / 100f).coerceIn(0f, 1f) * progress() },
                        accent = accent,
                        height = u * 18f,
                    )
                }
            }
        }
    }
}

@Composable
private fun OriginsBarsCard(
    countries: List<CountryStat>,
    accent: Color,
    progress: () -> Float,
    backdrop: Backdrop,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current
    val maxPct = remember(countries) { (countries.maxOfOrNull { it.percent } ?: 1).coerceAtLeast(1) }

    StatsGlassCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = u * 30f, vertical = u * 28f),
            verticalArrangement = Arrangement.spacedBy(u * 22f),
        ) {
            Text(
                text = t("Pays d'origine", "Artist Origins"),
                color = ink.title,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = designSp(46f),
                lineHeight = designSp(54f),
            )

            countries.forEachIndexed { idx, country ->
                val relFrac = (country.percent.toFloat() / maxPct.toFloat()).coerceIn(0.08f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(u * 10f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = country.name,
                            color = ink.title,
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = designSp(TextScale.NAME),
                            lineHeight = designSp(50f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(u * 16f))
                        Text(
                            text = if (isEnglish) "${country.percent}%" else "${country.percent} %",
                            color = if (idx == 0) lerp(accent, Color.White, 0.34f) else ink.secondary,
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = designSp(TextScale.NAME),
                                lineHeight = designSp(50f),
                                fontFeatureSettings = TABULAR_NUMBERS,
                            ),
                        )
                    }
                    TranslucentHorizontalMeter(
                        fraction = { relFrac * progress() },
                        accent = accent,
                        height = u * 16f,
                        prominent = idx == 0,
                    )
                }
            }
        }
    }
}

@Composable
private fun GenresRibbonCard(
    genres: List<GenreStat>,
    accent: Color,
    progress: () -> Float,
    backdrop: Backdrop,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current
    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.34f) }
    val segmentColors = remember(accent, brightAccent) {
        listOf(
            brightAccent.copy(alpha = 0.76f),
            lerp(accent, Color.White, 0.56f).copy(alpha = 0.58f),
            Color.White.copy(alpha = 0.42f),
            Color.White.copy(alpha = 0.28f),
            Color.White.copy(alpha = 0.18f),
        )
    }

    StatsGlassCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = u * 30f, vertical = u * 28f),
            verticalArrangement = Arrangement.spacedBy(u * 22f),
        ) {
            Text(
                text = t("Styles", "Genres"),
                color = ink.title,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = designSp(46f),
                lineHeight = designSp(54f),
            )

            // Proportional translucent ribbon splitting the width across top genres.
            val totalWeight = remember(genres) { genres.sumOf { it.percent.coerceAtLeast(1) }.toFloat().coerceAtLeast(1f) }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(u * 26f),
            ) {
                val gapPx = 4.dp.toPx()
                val radiusPx = size.height * 0.5f
                val rimStroke = Stroke(width = 0.85.dp.toPx())
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.08f),
                    size = size,
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )
                val totalGap = gapPx * (genres.size - 1).coerceAtLeast(0)
                val availW = ((size.width - totalGap).coerceAtLeast(0f)) * progress().coerceIn(0f, 1f)
                var x = 0f
                genres.forEachIndexed { idx, genre ->
                    val segW = (availW * (genre.percent.coerceAtLeast(1) / totalWeight)).coerceAtLeast(0f)
                    if (segW > 1f) {
                        val c = segmentColors[idx % segmentColors.size]
                        val segRadius = (segW * 0.45f).coerceAtMost(radiusPx)
                        drawRoundRect(
                            color = c,
                            topLeft = Offset(x, 0f),
                            size = Size(segW, size.height),
                            cornerRadius = CornerRadius(segRadius, segRadius),
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = if (idx == 0) 0.42f else 0.20f),
                            topLeft = Offset(x, 0f),
                            size = Size(segW, size.height),
                            cornerRadius = CornerRadius(segRadius, segRadius),
                            style = rimStroke,
                        )
                    }
                    x += segW + gapPx
                }
            }

            // Clean readable legend rows with Home-scale typography.
            Column(verticalArrangement = Arrangement.spacedBy(u * 14f)) {
                genres.forEachIndexed { idx, genre ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(u * 16f),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                Modifier
                                    .size(u * 18f)
                                    .clip(CircleShape)
                                    .background(segmentColors[idx % segmentColors.size]),
                            )
                            Text(
                                text = genre.name,
                                color = ink.title,
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = designSp(TextScale.NAME),
                                lineHeight = designSp(50f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(u * 16f))
                        Text(
                            text = if (isEnglish) "${genre.percent}%" else "${genre.percent} %",
                            color = if (idx == 0) brightAccent else ink.secondary,
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = designSp(TextScale.NAME),
                                lineHeight = designSp(50f),
                                fontFeatureSettings = TABULAR_NUMBERS,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslucentHorizontalMeter(
    fraction: () -> Float,
    accent: Color,
    height: Dp,
    prominent: Boolean = true,
) {
    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.34f) }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val radiusPx = size.height * 0.5f
        val rimStroke = Stroke(width = 0.85.dp.toPx())
        drawRoundRect(
            color = Color.White.copy(alpha = 0.09f),
            size = size,
            cornerRadius = CornerRadius(radiusPx, radiusPx),
        )
        val fillW = (size.width * fraction().coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (fillW > 1f) {
            val fillStart = if (prominent) accent.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.16f)
            val fillEnd = if (prominent) brightAccent.copy(alpha = 0.82f) else lerp(Color.White, accent, 0.32f).copy(alpha = 0.50f)
            val fillRadius = (fillW * 0.5f).coerceAtMost(radiusPx)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(fillStart, fillEnd),
                    startX = 0f,
                    endX = fillW,
                ),
                size = Size(fillW, size.height),
                cornerRadius = CornerRadius(fillRadius, fillRadius),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = if (prominent) 0.44f else 0.24f),
                size = Size(fillW, size.height),
                cornerRadius = CornerRadius(fillRadius, fillRadius),
                style = rimStroke,
            )
        }
    }
}

@Composable
private fun TopArtistsRow(
    artists: List<RankedArtistStat>,
    emptyNote: String,
    pageKey: String?,
    hero: HeroState,
    navController: NavHostController,
) {
    val u = designUnit()
    val ink = rememberListInk()
    val isEnglish = LocalIsEnglish.current
    val density = LocalDensity.current
    if (artists.isEmpty()) {
        EmptyTopNote(emptyNote)
        return
    }
    val nameStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = designSp(TextScale.NAME),
        lineHeight = designSp(50f),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = u * 40f),
        horizontalArrangement = Arrangement.spacedBy(u * 28f),
        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
    ) {
        itemsIndexed(artists, key = { _, a -> "artist:${a.name}" }, contentType = { _, _ -> "artist_card" }) { _, artist ->
            val photo = rememberArtistImage(artist.name)
            val avatarSize = u * 290f
            val isLocal = artist.localArtistId != null && artist.localArtistId > 0L
            val heroKey = if (isLocal) "artist:${artist.localArtistId}" else "artist:${artist.name}"
            val coverAnchor = remember(heroKey) { HeroAnchor() }
            val titleAnchor = remember(heroKey) { HeroAnchor() }
            Column(
                modifier = Modifier
                    .width(avatarSize)
                    .heroRipple(heroKey, pageKey = pageKey)
                    .warmsArtistPage(artist.name)
                    .pressBeforeWindow(heroKey, hero)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (hero.begin(
                                key = heroKey,
                                uri = null,
                                cacheKey = null,
                                cover = coverAnchor,
                                radiusPx = with(density) { (avatarSize / 2f).toPx() },
                                title = titleAnchor to HeroText(com.ikko.aura.reco.TrackCredits.shownArtist(artist.name), Rect.Zero, nameStyle, ink.title),
                                sub = null,
                                drawCover = false,
                                anyOfKind = !isLocal,
                                window = WindowStart(WindowKind.Round, with(density) { avatarSize.toPx().toInt() }, photo, photo?.toString()),
                            )
                        ) {
                            val route = if (isLocal) AuraDestination.ArtistPattern.route(artist.localArtistId.toString())
                            else AuraDestination.YtmArtistPattern.route(artist.name)
                            navController.navigate(route)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val under = com.ikko.aura.ui.components.rememberUnderPicture()
                Box(
                    modifier = Modifier
                        .size(avatarSize)
                        .heroAnchor(heroKey, coverAnchor)
                        .windowElement(heroKey, coverAnchor, hero)
                        .clip(CircleShape)
                        .groundUnderPicture(under, Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = artist.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                        color = Color(0xFFD6D6DF),
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = designSp(88f),
                        modifier = Modifier.underPicture(under),
                    )
                    if (photo != null) {
                        AlbumArt(
                            uri = photo,
                            contentDescription = artist.name,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxSize(),
                            targetSizeDp = avatarSize,
                            cacheKey = photo.toString(),
                            under = under,
                        )
                    }
                }
                Spacer(Modifier.height(u * 14f))
                Text(
                    text = com.ikko.aura.reco.TrackCredits.shownArtist(artist.name),
                    color = ink.title,
                    style = nameStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                )
                Text(
                    text = ListeningStatsCalculator.formatListeningTime(artist.playedMs, isEnglish),
                    color = ink.secondary,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = designSp(TextScale.SUB),
                        lineHeight = designSp(42f),
                        fontFeatureSettings = TABULAR_NUMBERS,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TopAlbumsRow(
    albums: List<RankedAlbumStat>,
    emptyNote: String,
    pageKey: String?,
    navController: NavHostController,
    onLongClick: (LibraryContextTarget) -> Unit,
) {
    val u = designUnit()
    val isEnglish = LocalIsEnglish.current
    val tracksOf = rememberAlbumTracks()
    if (albums.isEmpty()) {
        EmptyTopNote(emptyNote)
        return
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = u * 40f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
    ) {
        itemsIndexed(albums, key = { _, a -> "album:${a.album.id}" }, contentType = { _, _ -> "album_card" }) { index, item ->
            ArtistAlbumCard(
                album = item.album,
                index = index + 1,
                artistHeroKey = pageKey ?: "stats:",
                navController = navController,
                subtitle = ListeningStatsCalculator.formatListeningTime(item.playedMs, isEnglish),
                onLongClick = { onLongClick(statsAlbumTarget(item.album, tracksOf)) },
            )
        }
    }
}

@Composable
private fun TopTracksColumn(
    tracks: List<RankedTrackStat>,
    allTopTracks: List<Track>,
    emptyNote: String,
    nowPlayingProvider: () -> Pair<String?, Boolean>,
    accent: Color,
    pageKey: String?,
    hero: com.ikko.aura.ui.components.HeroState,
    playerViewModel: PlayerViewModel,
    onLongClick: (Track) -> Unit,
) {
    val u = designUnit()
    val isEnglish = LocalIsEnglish.current
    if (tracks.isEmpty()) {
        EmptyTopNote(emptyNote)
        return
    }
    val markSpace = remember(tracks) { com.ikko.aura.ui.components.hasSongMarks(tracks.map { it.track }) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = u * 40f)) {
        tracks.forEachIndexed { index, item ->
            val track = item.track
            val isPlayingTrack by remember(track.id) { derivedStateOf { nowPlayingProvider().first == track.id } }
            val isPlayingAudio by remember(track.id) {
                derivedStateOf { nowPlayingProvider().let { it.first == track.id && it.second } }
            }
            val trailing = remember(item.listenCount, item.playedMs, isEnglish) {
                "${item.listenCount}× · ${ListeningStatsCalculator.formatListeningTime(item.playedMs, isEnglish)}"
            }
            Box(Modifier.heroRipple(pageKey = pageKey)) {
                LibraryListRow(
                    coverUri = track.artworkUri,
                    coverKey = track.albumId.toString(),
                    coverDescription = track.album,
                    title = remember(track.title) { com.ikko.aura.reco.TrackCredits.cleanTitle(track.title) },
                    subtitle = track.artist,
                    trailingText = trailing,
                    trackId = track.id, markSpace = markSpace,
                    playing = isPlayingTrack,
                    isPlayingAudio = isPlayingAudio,
                    accent = accent,
                    compact = false,
                    scaled = true,
                    onClick = {
                        if (hero.phase != HeroPhase.Closing) {
                            playerViewModel.playQueue(allTopTracks, index)
                        }
                    },
                    onLongClick = {
                        if (hero.phase != HeroPhase.Closing) onLongClick(track)
                    },
                )
            }
        }
    }
}

@Composable
private fun EmptyTopNote(text: String) {
    val u = designUnit()
    val ink = rememberListInk()
    Text(
        text = text,
        color = ink.secondary,
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = designSp(34f),
        lineHeight = designSp(44f),
        modifier = Modifier.padding(horizontal = u * 40f, vertical = u * 16f),
    )
}

/** One line, as a row of the settings: what it is, and its figure at the right. */
@Composable
private fun StatEditorialRow(
    label: String,
    value: String,
) {
    val u = designUnit()
    val ink = rememberListInk()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = u * 30f, vertical = u * 26f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                color = ink.title,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = designSp(42f),
                lineHeight = designSp(50f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(u * 16f))
            Text(
                text = value,
                color = ink.title,
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = designSp(TextScale.NAME),
                    lineHeight = designSp(50f),
                    fontFeatureSettings = TABULAR_NUMBERS,
                ),
                maxLines = 1,
            )
        }
    }
}

/** Clickable native row for the "En boucle" obsession track inside StatsGlassCard. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ObsessionRow(
    track: Track,
    detail: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val u = designUnit()
    val ink = rememberListInk()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(
                pressedScale = 0.975f,
                highlightAlpha = LIST_ROW_PRESS_ALPHA,
                highlightRadius = LIST_ROW_PRESS_RADIUS,
                highlightOutset = (-4).dp,
                highlightInsetY = 2.dp,
            )
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = u * 30f, vertical = u * 24f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * (ImageRowSize.WORDS - ImageRowSize.IMAGE)),
    ) {
        val coverSize = u * ImageRowSize.IMAGE
        AlbumArt(
            uri = track.artworkUri,
            contentDescription = track.album,
            shape = AuraShapes.AlbumCover,
            modifier = Modifier.size(coverSize),
            targetSizeDp = coverSize,
            cacheKey = track.albumId.toString(),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = remember(track.title) { com.ikko.aura.reco.TrackCredits.cleanTitle(track.title) },
                color = ink.title,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = designSp(TextScale.NAME),
                lineHeight = designSp(50f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(u * 4f))
            Text(
                text = "${track.artist} · $detail",
                color = ink.secondary,
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = designSp(TextScale.SUB),
                lineHeight = designSp(42f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun statsAlbumTarget(album: Album, tracksOf: (Long) -> List<Track>): LibraryContextTarget =
    if (album.remoteId != null) {
        LibraryContextTarget.RemoteAlbumTarget(album.remoteId, album.title, album.artist, album.artworkUri?.toString())
    } else {
        LibraryContextTarget.AlbumTarget(album, tracksOf(album.id))
    }
