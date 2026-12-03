package dev.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

data class HomeShortcut(val title: String, val track: Song?, val icon: String, val open: () -> Unit)

@Composable
fun CompactShortcut(shortcut: HomeShortcut, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(9.dp)).background(LocalPanel.current).clickable(onClick = shortcut.open),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (shortcut.track != null) {
            Cover(shortcut.track, Modifier.size(49.dp), 120, 0)
        } else {
            Box(
                Modifier.size(49.dp).background(LocalAccent.current.copy(alpha = .19f)),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(shortcut.icon, null, Modifier.size(20.dp), LocalAccent.current)
            }
        }
        Text(
            shortcut.title,
            Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
