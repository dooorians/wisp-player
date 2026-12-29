package com.ikko.aura.ui.screens.settings

import com.ikko.aura.ui.components.WindowKind
import com.ikko.aura.ui.components.WindowStart
import com.ikko.aura.ui.components.windowElement
import com.ikko.aura.ui.components.pressBeforeWindow
import com.ikko.aura.data.ArtistLayoutMode
import com.ikko.aura.ui.screens.artist.TouchedArtistPhotos
import com.ikko.aura.ui.screens.artist.rememberListedArtistPhoto
import com.ikko.aura.ui.screens.artist.warmsArtistPage
import com.ikko.aura.viewmodel.SettingsViewModel
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavHostController
import com.ikko.aura.i18n.t
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.GridCellSize
import com.ikko.aura.ui.components.ImageRow
import com.ikko.aura.ui.components.ImageRowSize
import com.ikko.aura.ui.components.rowHairline
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.viewmodel.SimilarArtist

/** What an artist's page hands to the page of similar artists it opens (held for the one page that follows). */
object SimilarArtists {
    @Volatile var list: List<SimilarArtist> = emptyList()
}

/** "Artistes similaires": every artist close to the one the page was about, laid out as the artists of the library are (a list, two or three columns). */
@Composable
fun SimilarArtistsScreen(navController: NavHostController, settingsViewModel: SettingsViewModel = hiltViewModel()) {
    val artists = remember { SimilarArtists.list }
    if (artists.isEmpty()) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }
    val ui by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val columns = when (ui.artistLayoutMode) {
        ArtistLayoutMode.LIST -> 1
        ArtistLayoutMode.GRID_2 -> 2
        ArtistLayoutMode.GRID_3 -> 3
    }
    val isList = columns == 1
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val ink = com.ikko.aura.ui.theme.rememberListInk()
    // The sizes of the library's: its two pages of artists are the same page.
    val face = TextStyle(
        fontFamily = AuraFontFamily, fontWeight = GridCellSize.weight(if (isList) 2 else columns),
        fontSize = designSp(GridCellSize.name(if (isList) 2 else columns)), lineHeight = designSp(GridCellSize.nameLine(if (isList) 2 else columns)),
    )
    val round = u * when (columns) { 1 -> ImageRowSize.IMAGE; 2 -> 487f; else -> 316f }
    GradientScreenScaffold(applyStatusBarInset = false) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().settingsPageBody(),
            contentPadding = PaddingValues(start = u * 40f, end = u * 40f, bottom = LocalPlayerPillHeight.current + u * 60f),
            horizontalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 26f),
            verticalArrangement = Arrangement.spacedBy(if (isList) 0.dp else u * 32f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            item(key = "similar_header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                Box(Modifier.layoutNoPadding(u * 40f)) { SettingsHeader(t("Artistes similaires", "Similar Artists")) {} }
            }
            itemsIndexed(artists, key = { _, it -> it.name }, contentType = { _, _ -> if (isList) "artist_row" else "artist_cell" }) { index, artist ->
                val hero = com.ikko.aura.ui.components.LocalHero.current
                val tripKey = "artist:${artist.name}"
                val coverAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                val titleAnchor = remember { com.ikko.aura.ui.components.HeroAnchor() }
                val density = androidx.compose.ui.platform.LocalDensity.current
                val photo = rememberListedArtistPhoto(artist.name, artist.pictureUrl)
                val name = com.ikko.aura.reco.TrackCredits.shownArtist(artist.name)
                val open = {
                    TouchedArtistPhotos.tell(artist.name, photo)
                    if (hero.begin(
                            key = tripKey, uri = null, cacheKey = null, cover = coverAnchor,
                            radiusPx = with(density) { (round / 2f).toPx() },
                            title = titleAnchor to com.ikko.aura.ui.components.HeroText(name, androidx.compose.ui.geometry.Rect.Zero, face, ink.title),
                            sub = null, drawCover = false,
                            window = WindowStart(WindowKind.Round, with(density) { round.toPx().toInt() }, photo, photo?.toString() ?: artist.name),
                        )
                    ) navController.navigate(AuraDestination.YtmArtistPattern.route(artist.name))
                }
                val art: @Composable (Modifier) -> Unit = { modifier ->
                    AlbumArt(
                        uri = photo, contentDescription = artist.name, shape = CircleShape, targetSizeDp = round, cacheKey = photo?.toString() ?: artist.name,
                        modifier = modifier.heroAnchor(tripKey, coverAnchor).windowElement(tripKey, coverAnchor, hero),
                    )
                }
                val title: @Composable (Modifier) -> Unit = { modifier ->
                    Text(
                        name, color = ink.title, style = face, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = modifier.heroAnchor(tripKey, titleAnchor, com.ikko.aura.ui.components.HeroState.ROLE_TITLE),
                    )
                }
                val touched = Modifier
                    .then(if (isList) Modifier.rowHairline(u) else Modifier)
                    .pressBeforeWindow(tripKey, hero, row = isList)
                    .heroRipple(tripKey, pageKey = pageKey)
                    .warmsArtistPage(artist.name, photo)
                    .heroRise(index, rows = true)
                    .fillMaxWidth()
                    .clickable(interactionSource = null, indication = null, onClick = open)
                if (isList) {
                    ImageRow(lined = true, modifier = touched, image = { art(Modifier.fillMaxSize()) }, name = { title(Modifier) })
                } else {
                    Column(touched, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * GridCellSize.gap(columns))) {
                        art(Modifier.fillMaxWidth().aspectRatio(1f))
                        title(Modifier)
                    }
                }
            }
        }
    }
}
