package com.ikko.aura.ui.screens.settings

import com.ikko.aura.ui.components.underPicture
import com.ikko.aura.ui.components.groundUnderPicture
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.rememberArtistImage
import com.ikko.aura.i18n.LocalIsEnglish
import com.ikko.aura.i18n.formatArtistCount
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tCount
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.windowButton
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.RecoSettingsViewModel

@Composable
fun LikedArtistsScreen(navController: NavHostController, vm: RecoSettingsViewModel = hiltViewModel()) {
    val seeds = vm.seeds.collectAsStateWithLifecycle().value
    val isEnglish = LocalIsEnglish.current
    ArtistListPage(
        title = t("Artistes aimés", "Liked Artists"),
        subtitle = if (seeds.isEmpty()) t("Aucun artiste sélectionné", "No artists selected") else formatArtistCount(seeds.size, isEnglish),
        empty = t("Aucun artiste sélectionné pour l'instant.", "No artists selected yet."),
        entries = seeds.map { ArtistEntry(it, it) },
        removeLabel = t("Retirer", "Remove"),
        onRemove = { entry -> vm.setSeeds(seeds.filterNot { it == entry.id }) },
        onAddRoute = AuraDestination.TastePicker.route,
        onAdd = { navController.navigate(AuraDestination.TastePicker.route) },
        addLabel = t("Choisir d'autres artistes", "Choose More Artists"),
        onBack = { navController.popBackStack() },
    )
}

@Composable
fun BlockedArtistsScreen(navController: NavHostController, vm: RecoSettingsViewModel = hiltViewModel()) {
    val blocked = vm.blocked.collectAsStateWithLifecycle().value
    ArtistListPage(
        title = t("Artistes bloqués", "Blocked Artists"),
        subtitle = if (blocked.isEmpty()) t("Aucun artiste bloqué", "No blocked artists") else tCount(blocked.size, "${blocked.size} exclu", "${blocked.size} exclus", "1 blocked", "${blocked.size} blocked"),
        empty = t("Maintiens un artiste pour le bloquer.", "Press and hold an artist to block them."),
        entries = blocked.map { ArtistEntry(it.key, it.name) },
        removeLabel = t("Débloquer", "Unblock"),
        onRemove = { entry -> vm.unblock(entry.id) },
        onBack = { navController.popBackStack() },
    )
}

private data class ArtistEntry(val id: String, val name: String)

@Composable
private fun ArtistListPage(
    title: String,
    subtitle: String,
    empty: String,
    entries: List<ArtistEntry>,
    removeLabel: String,
    onRemove: (ArtistEntry) -> Unit,
    onAddRoute: String? = null,
    onAdd: (() -> Unit)? = null,
    addLabel: String = "",
    onBack: () -> Unit,
) {
    val u = designUnit()
    val ink = rememberListInk()

    val pageKey = rememberSettingsPageKey()
    val rise = remember { SettingsRise() }

    // Only the rows in sight are made: all of them at once (their glass and their photos, two hundred times over) held the page for seconds.
    CompositionLocalProvider(LocalSettingsRise provides rise) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().settingsPageBody(),
            contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + u * 64f),
            flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
        ) {
            item(key = "header", contentType = "header") { SettingsHeader(title = title, subtitle = subtitle, onBack = onBack) }
            if (onAdd != null) item(key = "add", contentType = "add") {
                SettingsGroup {
                    SettingsRow(
                        title = addLabel,
                        icon = CupertinoIcons.Person,
                        tripRoute = onAddRoute,
                        onClick = onAdd,
                        trailing = { ChevronTrailing() },
                    )
                }
            }
            if (entries.isEmpty()) item(key = "empty", contentType = "empty") {
                SettingsGroup {
                    Text(
                        text = empty,
                        color = ink.secondary,
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(35f), lineHeight = designSp(46f)),
                        modifier = Modifier.padding(u * 30f),
                    )
                }
            }
            itemsIndexed(entries, key = { _, entry -> "a:${entry.id}" }, contentType = { _, _ -> "artist" }) { i, entry ->
                // Each row is a slice of one card: its corners are the first row's and the last one's.
                val top = if (i == 0) u * SETTINGS_CARD_RADIUS_U else 0.dp
                val foot = if (i == entries.lastIndex) u * SETTINGS_CARD_RADIUS_U else 0.dp
                Column(
                    Modifier
                        .padding(start = u * 40f, end = u * 40f, top = if (i == 0) u * 26f else 0.dp)
                        .heroRise(i.coerceAtMost(8) + 1)
                        .heroRipple(pageKey = pageKey)
                        .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = foot, bottomEnd = foot))
                        .background(com.ikko.aura.ui.screens.library.FolderBack),
                ) {
                    if (i > 0) SettingsDivider()
                    ArtistRow(entry, removeLabel) { onRemove(entry) }
                }
            }
        }
    }
}

@Composable
private fun ArtistRow(entry: ArtistEntry, removeLabel: String, onRemove: () -> Unit) {
    val u = designUnit()
    val photo = rememberArtistImage(entry.name)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = u * 30f, vertical = u * 22f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        val under = com.ikko.aura.ui.components.rememberUnderPicture()
        Box(Modifier.size(u * 108f).clip(CircleShape).groundUnderPicture(under, Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Text(
                text = entry.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                color = Color(0xFFD6D6DF),
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = designSp(44f),
                modifier = Modifier.underPicture(under),
            )
            photo?.let {
                AlbumArt(
                    uri = it,
                    contentDescription = entry.name,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxSize(),
                    targetSizeDp = u * 108f,
                    cacheKey = it.toString(),
                    under = under,
                )
            }
        }
        Text(
            text = entry.name,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(SETTINGS_TITLE_SIZE_U), lineHeight = designSp(SETTINGS_TITLE_LINE_U)),
        )
        Box(
            Modifier
                .size(u * 84f)
                .pressScale(pressedScale = 0.90f)
                .windowButton(com.ikko.aura.ui.components.Sheet.Fill)
                .clickable(remember { MutableInteractionSource() }, null, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(CupertinoIcons.Close, removeLabel, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(u * 40f))
        }
    }
}
