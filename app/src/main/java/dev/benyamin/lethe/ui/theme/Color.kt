package dev.benyamin.lethe.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class Accent { Blue, Teal, Green, Orange, Rose, Violet }

@Immutable
data class LetheColors(
    val background: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val surface4: Color,
    val surface5: Color,
    val onSurface: Color,
    val textSecondary: Color,
    val textBody: Color,
    val outline: Color,
    val outlineVariant: Color,
    val outlineSoft: Color,
    val primary: Color,
    val onPrimary: Color,
    val primarySurface: Color,
    val primaryLine: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val profit: Color,
    val loss: Color,
    val warning: Color,
    val scrim: Color,
)

private data class AccentRoles(
    val primary: Color,
    val onPrimary: Color,
    val primarySurface: Color,
    val primaryLine: Color,
    val secondary: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val onTertiary: Color,
)

private fun color(hex: Int): Color = Color(hex.toLong())
private fun color(hex: Long): Color = Color(hex)

private fun scheme(
    background: Color,
    surface1: Color,
    surface2: Color,
    surface3: Color,
    surface4: Color,
    surface5: Color,
    onSurface: Color,
    textSecondary: Color,
    textBody: Color,
    outline: Color,
    outlineVariant: Color,
    outlineSoft: Color,
    profit: Color,
    loss: Color,
    warning: Color,
    scrim: Color,
    roles: AccentRoles,
): LetheColors = LetheColors(
    background = background,
    surface1 = surface1,
    surface2 = surface2,
    surface3 = surface3,
    surface4 = surface4,
    surface5 = surface5,
    onSurface = onSurface,
    textSecondary = textSecondary,
    textBody = textBody,
    outline = outline,
    outlineVariant = outlineVariant,
    outlineSoft = outlineSoft,
    primary = roles.primary,
    onPrimary = roles.onPrimary,
    primarySurface = roles.primarySurface,
    primaryLine = roles.primaryLine,
    secondary = roles.secondary,
    onSecondary = roles.onSecondary,
    secondaryContainer = roles.primarySurface,
    onSecondaryContainer = onSurface,
    tertiary = roles.tertiary,
    onTertiary = roles.onTertiary,
    tertiaryContainer = roles.primarySurface,
    onTertiaryContainer = onSurface,
    profit = profit,
    loss = loss,
    warning = warning,
    scrim = scrim,
)

private val accents: Map<Pair<ThemeMode, Accent>, AccentRoles> = mapOf(
    (ThemeMode.Light to Accent.Blue) to AccentRoles(primary = color(0xFF35639C), onPrimary = color(0xFFFFFFFF), primarySurface = color(0xFFECF4FF), primaryLine = color(0xFFB0C6E4), secondary = color(0xFF336099), onSecondary = color(0xFFFFFFFF), tertiary = color(0xFF8B25AF), onTertiary = color(0xFFFFFFFF)),
    (ThemeMode.Light to Accent.Teal) to AccentRoles(primary = color(0xFF127070), onPrimary = color(0xFFFFFFFF), primarySurface = color(0xFFE8F7F7), primaryLine = color(0xFFA9CCCB), secondary = color(0xFF0C6D6D), onSecondary = color(0xFFFFFFFF), tertiary = color(0xFF035EB8), onTertiary = color(0xFFFFFFFF)),
    (ThemeMode.Light to Accent.Green) to AccentRoles(primary = color(0xFF3C703F), onPrimary = color(0xFFFFFFFF), primarySurface = color(0xFFECF7EC), primaryLine = color(0xFFB3CCB3), secondary = color(0xFF396D3C), onSecondary = color(0xFFFFFFFF), tertiary = color(0xFF3E696D), onTertiary = color(0xFFFFFFFF)),
    (ThemeMode.Light to Accent.Orange) to AccentRoles(primary = color(0xFF924C2B), onPrimary = color(0xFFFFFFFF), primarySurface = color(0xFFFAF1EE), primaryLine = color(0xFFE0BBAB), secondary = color(0xFF8F4928), onSecondary = color(0xFFFFFFFF), tertiary = color(0xFF65623F), onTertiary = color(0xFFFFFFFF)),
    (ThemeMode.Light to Accent.Rose) to AccentRoles(primary = color(0xFF94464E), onPrimary = color(0xFFFFFFFF), primarySurface = color(0xFFFAF1F1), primaryLine = color(0xFFE2B8BA), secondary = color(0xFF91434C), onSecondary = color(0xFFFFFFFF), tertiary = color(0xFF725C3E), onTertiary = color(0xFFFFFFFF)),
    (ThemeMode.Light to Accent.Violet) to AccentRoles(primary = color(0xFF7638C0), onPrimary = color(0xFFFFFFFF), primarySurface = color(0xFFF4F2F9), primaryLine = color(0xFFC8BEDE), secondary = color(0xFF7335BD), onSecondary = color(0xFFFFFFFF), tertiary = color(0xFF8D465E), onTertiary = color(0xFFFFFFFF)),
    (ThemeMode.Dark to Accent.Blue) to AccentRoles(primary = color(0xFF7DAEEC), onPrimary = color(0xFF203550), primarySurface = color(0xFF161D27), primaryLine = color(0xFF2C3E56), secondary = color(0xFFB0CAEB), onSecondary = color(0xFF1E324B), tertiary = color(0xFFE6B3FD), onTertiary = color(0xFF441F54)),
    (ThemeMode.Dark to Accent.Teal) to AccentRoles(primary = color(0xFF69BBBA), onPrimary = color(0xFF163B3B), primarySurface = color(0xFF141F1F), primaryLine = color(0xFF244343), secondary = color(0xFF83D9D8), onSecondary = color(0xFF143737), tertiary = color(0xFFB7CBE6), onTertiary = color(0xFF143257)),
    (ThemeMode.Dark to Accent.Green) to AccentRoles(primary = color(0xFF4BC957), onPrimary = color(0xFF04400E), primarySurface = color(0xFF171F17), primaryLine = color(0xFF2E432F), secondary = color(0xFF66E870), onSecondary = color(0xFF023D0C), tertiary = color(0xFF6CDDEA), onTertiary = color(0xFF10393D)),
    (ThemeMode.Dark to Accent.Orange) to AccentRoles(primary = color(0xFFE29572), onPrimary = color(0xFF4B2B1C), primarySurface = color(0xFF251A15), primaryLine = color(0xFF523528), secondary = color(0xFFE7BDAB), onSecondary = color(0xFF472819), tertiary = color(0xFFD4CE71), onTertiary = color(0xFF363313)),
    (ThemeMode.Dark to Accent.Rose) to AccentRoles(primary = color(0xFFE58F95), onPrimary = color(0xFF601221), primarySurface = color(0xFF26191A), primaryLine = color(0xFF543235), secondary = color(0xFFE9BABC), onSecondary = color(0xFF5B101F), tertiary = color(0xFFF6BF70), onTertiary = color(0xFF412E13)),
    (ThemeMode.Dark to Accent.Violet) to AccentRoles(primary = color(0xFFB49CE1), onPrimary = color(0xFF3D2460), primarySurface = color(0xFF1E1B25), primaryLine = color(0xFF413852), secondary = color(0xFFCCC0E5), onSecondary = color(0xFF3A215B), tertiary = color(0xFFE9BBC8), onTertiary = color(0xFF561830)),
    (ThemeMode.Oled to Accent.Blue) to AccentRoles(primary = color(0xFF7DAEEC), onPrimary = color(0xFF203550), primarySurface = color(0xFF0A1019), primaryLine = color(0xFF25384F), secondary = color(0xFFB0CAEB), onSecondary = color(0xFF1E324B), tertiary = color(0xFFE6B3FD), onTertiary = color(0xFF441F54)),
    (ThemeMode.Oled to Accent.Teal) to AccentRoles(primary = color(0xFF69BBBA), onPrimary = color(0xFF163B3B), primarySurface = color(0xFF071212), primaryLine = color(0xFF1E3D3C), secondary = color(0xFF83D9D8), onSecondary = color(0xFF143737), tertiary = color(0xFFB7CBE6), onTertiary = color(0xFF143257)),
    (ThemeMode.Oled to Accent.Green) to AccentRoles(primary = color(0xFF4BC957), onPrimary = color(0xFF04400E), primarySurface = color(0xFF0B120B), primaryLine = color(0xFF283D29), secondary = color(0xFF66E870), onSecondary = color(0xFF023D0C), tertiary = color(0xFF6CDDEA), onTertiary = color(0xFF10393D)),
    (ThemeMode.Oled to Accent.Orange) to AccentRoles(primary = color(0xFFE29572), onPrimary = color(0xFF4B2B1C), primarySurface = color(0xFF180D08), primaryLine = color(0xFF4B2E21), secondary = color(0xFFE7BDAB), onSecondary = color(0xFF472819), tertiary = color(0xFFD4CE71), onTertiary = color(0xFF363313)),
    (ThemeMode.Oled to Accent.Rose) to AccentRoles(primary = color(0xFFE58F95), onPrimary = color(0xFF601221), primarySurface = color(0xFF180C0D), primaryLine = color(0xFF4D2C2F), secondary = color(0xFFE9BABC), onSecondary = color(0xFF5B101F), tertiary = color(0xFFF6BF70), onTertiary = color(0xFF412E13)),
    (ThemeMode.Oled to Accent.Violet) to AccentRoles(primary = color(0xFFB49CE1), onPrimary = color(0xFF3D2460), primarySurface = color(0xFF110E17), primaryLine = color(0xFF3A314B), secondary = color(0xFFCCC0E5), onSecondary = color(0xFF3A215B), tertiary = color(0xFFE9BBC8), onTertiary = color(0xFF561830)),
)

fun letheColors(mode: ThemeMode, accent: Accent = Accent.Blue): LetheColors {
    val resolved = when (mode) {
        ThemeMode.System, ThemeMode.Light -> ThemeMode.Light
        ThemeMode.Dark -> ThemeMode.Dark
        ThemeMode.Oled -> ThemeMode.Oled
    }
    val roles = accents.getValue(resolved to accent)
    return when (resolved) {
        ThemeMode.Light -> scheme(
            background = color(0xFFFCFCFC),
            surface1 = color(0xFFFFFFFF),
            surface2 = color(0xFFF5F5F5),
            surface3 = color(0xFFEEEEEE),
            surface4 = color(0xFFE7E7E7),
            surface5 = color(0xFFE2E2E2),
            onSurface = color(0xFF1C1C1C),
            textSecondary = color(0xFF5C5C5C),
            textBody = color(0xFF383838),
            outline = color(0xFF767676),
            outlineVariant = color(0xFFC7C7C7),
            outlineSoft = color(0xFFE8E8E8),
            profit = color(0xFF146C2E),
            loss = color(0xFFB3261E),
            warning = color(0xFF7A5900),
            scrim = color(0x611C1C1C),
            roles = roles,
        )
        ThemeMode.Dark -> scheme(
            background = color(0xFF141414),
            surface1 = color(0xFF171717),
            surface2 = color(0xFF1A1A1A),
            surface3 = color(0xFF1D1D1D),
            surface4 = color(0xFF202020),
            surface5 = color(0xFF232323),
            onSurface = color(0xFFE3E3E3),
            textSecondary = color(0xFFA6A6A6),
            textBody = color(0xFFC5C5C5),
            outline = color(0xFF919191),
            outlineVariant = color(0xFF343434),
            outlineSoft = color(0xFF232323),
            profit = color(0xFF6DD58C),
            loss = color(0xFFF2B8B5),
            warning = color(0xFFFFDF9E),
            scrim = color(0x9E000000),
            roles = roles,
        )
        ThemeMode.Oled -> scheme(
            background = color(0xFF000000),
            surface1 = color(0xFF060606),
            surface2 = color(0xFF0A0A0A),
            surface3 = color(0xFF0E0E0E),
            surface4 = color(0xFF121212),
            surface5 = color(0xFF161616),
            onSurface = color(0xFFE7E7E7),
            textSecondary = color(0xFFA5A5A5),
            textBody = color(0xFFC6C6C6),
            outline = color(0xFF6C6C6C),
            outlineVariant = color(0xFF232323),
            outlineSoft = color(0xFF171717),
            profit = color(0xFF6DD58C),
            loss = color(0xFFFFB4AB),
            warning = color(0xFFFFDF9E),
            scrim = color(0xAD000000),
            roles = roles,
        )
        ThemeMode.System -> error("Unresolved theme")
    }
}

val lightColors = letheColors(ThemeMode.Light, Accent.Blue)
val darkColors = letheColors(ThemeMode.Dark, Accent.Blue)
val oledColors = letheColors(ThemeMode.Oled, Accent.Blue)
