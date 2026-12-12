package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RectangleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.navigation.Destination
import dev.benyamin.lethe.navigation.topLevelDestinations
import dev.benyamin.lethe.ui.theme.GlassSurface
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.LocalLetheSpacing

@Composable
fun BottomNav(
    currentRoute: String?,
    conflictCount: Int = 0,
    onNavigate: (Destination) -> Unit,
) {
    val colors = LocalLetheColors.current
    val spacing = LocalLetheSpacing.current

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RectangleShape,
        solidColor = colors.surface1,
        border = false,
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = spacing.sm, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                topLevelDestinations.forEach { destination ->
                    NavItem(
                        destination = destination,
                        selected = currentRoute == destination.route,
                        badge = if (
                            destination == Destination.Settings && conflictCount > 0
                        ) {
                            conflictCount
                        } else {
                            0
                        },
                        onClick = { onNavigate(destination) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun NavItem(
    destination: Destination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Int = 0,
) {
    val colors = LocalLetheColors.current
    val contentColor = if (selected) colors.onPrimary else colors.textSecondary
    val icon = destination.icon()
    val label = destination.label()

    Column(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.primary else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .testTag("nav-${destination.route}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(
                painter = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .size(20.dp)
                    .testTag("nav-icon-${destination.route}"),
            )
            if (badge > 0) {
                Box(
                    modifier = Modifier
                        .offset(x = 4.dp, y = (-2).dp)
                        .size(8.dp)
                        .background(if (selected) colors.onPrimary else colors.warning, CircleShape)
                        .testTag("nav-badge-${destination.route}"),
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Destination.label(): String = when (this) {
    Destination.Library -> stringResource(R.string.nav_library)
    Destination.Queue -> stringResource(R.string.nav_queue)
    Destination.Stats -> stringResource(R.string.nav_stats)
    Destination.Settings -> stringResource(R.string.nav_settings)
    else -> route
}

@Composable
private fun Destination.icon(): Painter = when (this) {
    Destination.Library -> painterResource(R.drawable.ic_nav_library)
    Destination.Queue -> painterResource(R.drawable.ic_nav_queue)
    Destination.Stats -> painterResource(R.drawable.ic_nav_stats)
    else -> painterResource(R.drawable.ic_nav_settings)
}
