package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun CountChip(text: String, modifier: Modifier = Modifier) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(6.dp)

    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = colors.textSecondary,
        modifier = modifier
            .clip(shape)
            .border(1.dp, colors.outlineVariant, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
