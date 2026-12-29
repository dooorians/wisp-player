package com.ikko.aura.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ikko.aura.i18n.t
import com.ikko.aura.i18n.tCount
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight

/**
 * Floating dark liquid-glass batch action bar shown above the mini-player while multi-select mode is active.
 */
@Composable
fun MultiSelectBar(
    visible: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    hasStreamed: Boolean,
    onToggleSelectAll: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = visible) { onClose() }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = LocalPlayerPillHeight.current + 10.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xEB15151B))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tCount(selectedCount, "$selectedCount sélectionné", "$selectedCount sélectionnés", "$selectedCount selected", "$selectedCount selected"),
                    color = Color.White,
                    style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(34f)),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (allSelected) t("Tout désél.", "Deselect All") else t("Tout sél.", "Select All"),
                        color = Color.White.copy(alpha = 0.85f),
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(28f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(onClick = onToggleSelectAll)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    Icon(
                        CupertinoIcons.Close,
                        contentDescription = t("Fermer la sélection", "Close Selection"),
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClose)
                            .padding(4.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BatchAction(CupertinoIcons.PlayNext, t("Ensuite", "Next"), selectedCount > 0, onPlayNext)
                BatchAction(CupertinoIcons.Queue, t("File", "Queue"), selectedCount > 0, onAddToQueue)
                BatchAction(CupertinoIcons.PlaylistAdd, "Playlist", selectedCount > 0, onAddToPlaylist)
                if (hasStreamed) {
                    BatchAction(CupertinoIcons.ArrowDownCircle, t("Téléch.", "Download"), selectedCount > 0, onDownload)
                }
                BatchAction(CupertinoIcons.Delete, t("Suppr.", "Delete"), selectedCount > 0, onDelete, danger = true)
            }
        }
    }
}

@Composable
private fun BatchAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    val tint = when {
        !enabled -> Color.White.copy(alpha = 0.3f)
        danger -> Color(0xFFFF6B6B)
        else -> Color.White.copy(alpha = 0.92f)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = tint,
            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(24f)),
        )
    }
}
