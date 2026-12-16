package dev.benyamin.lethe.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.Accent
import dev.benyamin.lethe.ui.theme.AppFontFamily
import dev.benyamin.lethe.ui.theme.FontMode
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.ThemeMode
import dev.benyamin.lethe.ui.theme.glassSub
import dev.benyamin.lethe.ui.theme.letheColors
import dev.benyamin.lethe.ui.theme.resolve

private val ThemeModes = listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.Oled)
private val Accents = listOf(
    Accent.Blue,
    Accent.Teal,
    Accent.Green,
    Accent.Orange,
    Accent.Rose,
    Accent.Violet,
)

@Composable
fun AppearanceInfoAndThemes(
    theme: ThemeMode,
    accent: Accent,
    onTheme: (ThemeMode) -> Unit,
) {
    val colors = LocalLetheColors.current
    val selected = theme.resolve(isSystemInDarkTheme())

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_info),
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(R.string.settings_appearance_info),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Text(
            text = stringResource(R.string.settings_appearance_themes).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ThemeModes.forEach { mode ->
                ThemeCard(
                    mode = mode,
                    accent = accent,
                    selected = selected == mode,
                    onClick = { onTheme(mode) },
                )
            }
        }
    }
}

@Composable
private fun ThemeCard(
    mode: ThemeMode,
    accent: Accent,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)
    val palette = letheColors(mode, accent)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.primarySurface else colors.surface2)
            .border(
                width = 1.dp,
                color = if (selected) colors.primaryLine else colors.outlineVariant,
                shape = shape,
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag("settings-theme-${mode.name.lowercase()}")
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThemePreview(palette = palette)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(mode.labelRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(mode.noteRes()),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier
                    .size(16.dp)
                    .alpha(if (selected) 1f else 0f),
            )
        }
    }
}

@Composable
private fun ThemePreview(palette: dev.benyamin.lethe.ui.theme.LetheColors) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(128.dp)
            .clip(shape)
            .background(palette.background)
            .border(1.dp, palette.outlineVariant, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .background(palette.surface1)
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(palette.primary),
            )
            PreviewLine(palette.outlineVariant, 18.dp)
            PreviewLine(palette.outlineVariant, 12.dp)
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(palette.primary),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.surface2)
                    .border(1.dp, palette.outlineVariant, RoundedCornerShape(4.dp))
                    .padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PreviewLine(palette.outlineVariant, 0.dp)
                PreviewLine(palette.outlineVariant, 0.dp, fraction = 0.44f)
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val bars = listOf(
                        0.45f to palette.primary,
                        0.72f to palette.secondary,
                        0.58f to palette.tertiary,
                        0.88f to palette.primary,
                        0.64f to palette.secondary,
                        0.40f to palette.tertiary,
                    )
                    bars.forEach { (fraction, color) ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp * fraction)
                                .clip(RoundedCornerShape(topStart = 1.dp, topEnd = 1.dp))
                                .background(color),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.width(34.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.surface4),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.surface4),
                )
            }
        }
    }
}

@Composable
private fun PreviewLine(color: Color, width: androidx.compose.ui.unit.Dp, fraction: Float = 1f) {
    Box(
        modifier = Modifier
            .then(
                if (width == 0.dp) {
                    Modifier.fillMaxWidth(fraction * 0.70f)
                } else {
                    Modifier.width(width)
                },
            )
            .height(3.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun AppearanceAccentPanel(
    theme: ThemeMode,
    accent: Accent,
    onAccent: (Accent) -> Unit,
) {
    val colors = LocalLetheColors.current
    val resolved = theme.resolve(isSystemInDarkTheme())
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassSub(shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_appearance_accent),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.settings_appearance_accent_note),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Accents.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { option ->
                        AccentOption(
                            option = option,
                            theme = resolved,
                            selected = accent == option,
                            onClick = { onAccent(option) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccentOption(
    option: Accent,
    theme: ThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val palette = letheColors(theme, option)
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.primarySurface else colors.surface2)
            .border(
                width = 1.dp,
                color = if (selected) colors.primaryLine else colors.outlineVariant,
                shape = shape,
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag("settings-accent-${option.name.lowercase()}")
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.height(24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                SwatchDot(palette.primary, 24.dp)
                SwatchDot(palette.secondary, 14.dp)
                SwatchDot(palette.tertiary, 10.dp)
            }
            Text(
                text = stringResource(option.labelRes()),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(12.dp)
                .alpha(if (selected) 1f else 0f),
        )
    }
}

@Composable
private fun SwatchDot(color: Color, size: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun AppearanceFontPanel(
    fontMode: FontMode,
    onFont: (FontMode) -> Unit,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassSub(shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_appearance_font),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.settings_appearance_font_note),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FontMode.entries.forEach { mode ->
                FontCard(
                    mode = mode,
                    selected = fontMode == mode,
                    onClick = { onFont(mode) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FontCard(
    mode: FontMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)
    val fontFamily = if (mode == FontMode.App) AppFontFamily else FontFamily.Default
    val sample = stringResource(
        if (mode == FontMode.App) {
            R.string.settings_font_app_sample
        } else {
            R.string.settings_font_system_sample
        },
    )

    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.primarySurface else colors.surface2)
            .border(
                width = 1.dp,
                color = if (selected) colors.primaryLine else colors.outlineVariant,
                shape = shape,
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag("settings-font-${mode.name.lowercase()}")
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.surface1)
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = sample,
                fontFamily = fontFamily,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(mode.labelRes()),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier
                    .size(16.dp)
                    .alpha(if (selected) 1f else 0f),
            )
        }
    }
}

@Composable
fun AppearanceGlassPanel(
    enabled: Boolean,
    onGlass: (Boolean) -> Unit,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassSub(shape)
            .toggleable(
                value = enabled,
                role = Role.Switch,
                onValueChange = onGlass,
            )
            .testTag("settings-glass")
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_glass),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.settings_glass_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = null,
        )
    }
}

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.System -> R.string.settings_theme_system
    ThemeMode.Light -> R.string.settings_theme_light
    ThemeMode.Dark -> R.string.settings_theme_dark
    ThemeMode.Oled -> R.string.settings_theme_oled
}

private fun ThemeMode.noteRes(): Int = when (this) {
    ThemeMode.System -> R.string.settings_theme_light_note
    ThemeMode.Light -> R.string.settings_theme_light_note
    ThemeMode.Dark -> R.string.settings_theme_dark_note
    ThemeMode.Oled -> R.string.settings_theme_oled_note
}

private fun FontMode.labelRes(): Int = when (this) {
    FontMode.App -> R.string.settings_font_app
    FontMode.System -> R.string.settings_font_system
}

private fun Accent.labelRes(): Int = when (this) {
    Accent.Blue -> R.string.settings_accent_blue
    Accent.Teal -> R.string.settings_accent_teal
    Accent.Green -> R.string.settings_accent_green
    Accent.Orange -> R.string.settings_accent_orange
    Accent.Rose -> R.string.settings_accent_rose
    Accent.Violet -> R.string.settings_accent_violet
}
