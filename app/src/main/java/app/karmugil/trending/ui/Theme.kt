package app.karmugil.trending.ui

import android.content.Context
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.karmugil.trending.data.Settings
import app.karmugil.trending.data.ThemeMode
import app.karmugil.trending.logic.FeedId
import app.karmugil.trending.ui.motion.MotionDuration
import app.karmugil.trending.ui.motion.MotionSpecs
import app.karmugil.trending.ui.motion.isLowChromaRgb
import kotlin.math.abs

/** Consistent 4dp-grid spacing scale shared across all screens, cards, and sheets. */
object TrendingSpacing {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 24.dp

    val screenHorizontal: Dp = 16.dp
    val feedHorizontal: Dp = 14.dp
    val cardPadding: Dp = 12.dp
    val cardPaddingCompact: Dp = 10.dp
    val sectionGap: Dp = 16.dp
    val itemGap: Dp = 8.dp
    val chipGap: Dp = 8.dp
}

/** Consistent corner radii and shapes across cards, chips, banners, and sheets. */
object TrendingCorners {
    val xs: Dp = 6.dp
    val sm: Dp = 10.dp
    val md: Dp = 14.dp
    val lg: Dp = 18.dp
    val sheetTop: Dp = 20.dp
    val pillRadius: Dp = 999.dp

    val small = RoundedCornerShape(xs)
    val chip = RoundedCornerShape(sm)
    val banner = RoundedCornerShape(12.dp)
    val card = RoundedCornerShape(md)
    val section = RoundedCornerShape(lg)
    val sheet = RoundedCornerShape(topStart = sheetTop, topEnd = sheetTop)
    val pill = RoundedCornerShape(pillRadius)
}

/**
 * Fixed chromatic accent palette matching the growth-chart speed ramp so active tabs,
 * badges, progress indicators, and highlights remain vibrant and high-contrast even
 * when the device wallpaper palette is monochrome/grey.
 */
@Immutable
data class TrendingAccents(
    /** Hacker News feed accent (warm orange-amber). */
    val hn: Color,
    val hnContainer: Color,
    val onHnContainer: Color,
    /** GitHub feed accent (crisp cyan-teal). */
    val github: Color,
    val githubContainer: Color,
    val onGithubContainer: Color,
    /** Optional World feed accent (calm indigo). */
    val world: Color,
    val worldContainer: Color,
    val onWorldContainer: Color,
    /** General active chrome (bottom nav, switches, loading, default highlights). */
    val active: Color,
    val activeContainer: Color,
    val onActiveContainer: Color,
    /** Burst / spike / alert badges (matches chart BURST). */
    val badge: Color,
    val badgeContainer: Color,
    val onBadgeContainer: Color,
    /** Read-progress & completion indicators. */
    val progress: Color,
    /** Positive climb / momentum indicator. */
    val positive: Color,
    /** Warm highlight for callouts and selections. */
    val highlight: Color,
    /** Chart speed ramp stops (slow -> medium -> fast -> burst). */
    val speedSlow: Color,
    val speedMedium: Color,
    val speedFast: Color,
    val speedBurst: Color,
    val isDark: Boolean,
) {
    fun forFeed(feedId: FeedId): Color = when (feedId) {
        FeedId.HN -> hn
        FeedId.GITHUB -> github
        FeedId.WORLD -> world
    }

    fun containerForFeed(feedId: FeedId): Color = when (feedId) {
        FeedId.HN -> hnContainer
        FeedId.GITHUB -> githubContainer
        FeedId.WORLD -> worldContainer
    }

    fun onContainerForFeed(feedId: FeedId): Color = when (feedId) {
        FeedId.HN -> onHnContainer
        FeedId.GITHUB -> onGithubContainer
        FeedId.WORLD -> onWorldContainer
    }
}

/** High-contrast accents for Dark and True-Black themes. */
val DarkTrendingAccents = TrendingAccents(
    hn = Color(0xFFFF9238),
    hnContainer = Color(0xFF331B06),
    onHnContainer = Color(0xFFFFDCBC),
    github = Color(0xFF36D1E4),
    githubContainer = Color(0xFF092A30),
    onGithubContainer = Color(0xFFBCF3FA),
    world = Color(0xFF9EA8FF),
    worldContainer = Color(0xFF1C2144),
    onWorldContainer = Color(0xFFDFE3FF),
    active = Color(0xFFFF9B2E),
    activeContainer = Color(0xFF341F06),
    onActiveContainer = Color(0xFFFFE1BE),
    badge = Color(0xFFFF5A8F),
    badgeContainer = Color(0xFF3A0E1E),
    onBadgeContainer = Color(0xFFFFD6E3),
    progress = Color(0xFF36D1E4),
    positive = Color(0xFF7FD184),
    highlight = Color(0xFFFFB54C),
    speedSlow = Color(0xFF26C6DA),
    speedMedium = Color(0xFFC0CA33),
    speedFast = Color(0xFFFF9800),
    speedBurst = Color(0xFFFF4081),
    isDark = true,
)

/** High-contrast saturated accents for Light theme surfaces. */
val LightTrendingAccents = TrendingAccents(
    hn = Color(0xFFC64D00),
    hnContainer = Color(0xFFFFE5D0),
    onHnContainer = Color(0xFF421600),
    github = Color(0xFF00756B),
    githubContainer = Color(0xFFCFF0EC),
    onGithubContainer = Color(0xFF002B27),
    world = Color(0xFF3949AB),
    worldContainer = Color(0xFFE0E4FA),
    onWorldContainer = Color(0xFF121A4D),
    active = Color(0xFFC75E00),
    activeContainer = Color(0xFFFFE6CC),
    onActiveContainer = Color(0xFF3D1900),
    badge = Color(0xFFC2185B),
    badgeContainer = Color(0xFFFCE0EB),
    onBadgeContainer = Color(0xFF47001E),
    progress = Color(0xFF00756B),
    positive = Color(0xFF2E7D32),
    highlight = Color(0xFFD45A00),
    speedSlow = Color(0xFF00796B),
    speedMedium = Color(0xFF558B2F),
    speedFast = Color(0xFFE65100),
    speedBurst = Color(0xFFD81B60),
    isDark = false,
)

/** Active [TrendingAccents] for the current theme polarity (Light, Dark, or Black). */
val LocalTrendingAccents = staticCompositionLocalOf { DarkTrendingAccents }

/** Returns the fixed accent palette for [dark]. */
fun trendingAccentsFor(dark: Boolean): TrendingAccents =
    if (dark) DarkTrendingAccents else LightTrendingAccents

data class PaletteOption(val name: String, val seed: Color)

val Palettes: List<PaletteOption> = listOf(
    PaletteOption("amber", Color(0xFFE68E0D)),
    PaletteOption("blue", Color(0xFF1E88E5)),
    PaletteOption("teal", Color(0xFF00897B)),
    PaletteOption("green", Color(0xFF43A047)),
    PaletteOption("purple", Color(0xFF8E24AA)),
    PaletteOption("pink", Color(0xFFD81B60)),
    PaletteOption("red", Color(0xFFE53935)),
    PaletteOption("indigo", Color(0xFF3949AB)),
)

val TrendingTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.5).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.15.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    ),
)

/** Apply true-black OLED surfaces while preserving accents and contrast. */
private fun ColorScheme.withTrueBlackSurfaces(): ColorScheme = copy(
    background = Color.Black,
    onBackground = Color(0xFFF2F2F5),
    surface = Color.Black,
    onSurface = Color(0xFFECECF0),
    surfaceVariant = Color(0xFF17171A),
    onSurfaceVariant = Color(0xFFA2A2AA),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0B),
    surfaceContainer = Color(0xFF121214),
    surfaceContainerHigh = Color(0xFF1A1A1D),
    surfaceContainerHighest = Color(0xFF232327),
    outline = Color(0xFF6E6E77),
    outlineVariant = Color(0xFF2A2A30),
)

/**
 * When Material You produces a grey/achromatic palette (such as on black-and-white
 * wallpapers), keep its calm neutral surfaces but restore crisp chromatic accents
 * matching the fixed chart palette so the app never looks colourless.
 */
private fun ColorScheme.withChromaticFallbackIfGrey(accents: TrendingAccents): ColorScheme {
    if (!isLowChromaRgb(primary.red, primary.green, primary.blue)) return this
    return copy(
        primary = accents.active,
        onPrimary = if (accents.isDark) Color(0xFF241200) else Color.White,
        primaryContainer = accents.activeContainer,
        onPrimaryContainer = accents.onActiveContainer,
        secondary = accents.github,
        onSecondary = if (accents.isDark) Color(0xFF002024) else Color.White,
        secondaryContainer = accents.githubContainer,
        onSecondaryContainer = accents.onGithubContainer,
        tertiary = accents.badge,
        onTertiary = if (accents.isDark) Color(0xFF3A0015) else Color.White,
        tertiaryContainer = accents.badgeContainer,
        onTertiaryContainer = accents.onBadgeContainer,
    )
}

fun colorSchemeFor(seed: Color, dark: Boolean, black: Boolean): ColorScheme {
    val (h, s, _) = colorToHsl(seed)
    val isAmber = seed == Palettes[0].seed || (h in 25f..48f)

    return if (dark) {
        val tertiaryColor = if (isAmber) Color(0xFFFF5A8F) else hslToColor((h + 60f) % 360f, 0.65f, 0.64f)
        val tertiaryContainerColor = if (isAmber) Color(0xFF3A0E1E) else hslToColor((h + 60f) % 360f, 0.65f, 0.20f)
        val onTertiaryColor = if (isAmber) Color(0xFF3A0015) else hslToColor((h + 60f) % 360f, 0.80f, 0.12f)
        val onTertiaryContainerColor = if (isAmber) Color(0xFFFFD6E3) else hslToColor((h + 60f) % 360f, 0.70f, 0.86f)

        val primaryColor = if (isAmber) Color(0xFFFF9B2E) else hslToColor(h, (s * 0.9f).coerceAtLeast(0.62f), 0.66f)
        val primaryContainerColor = if (isAmber) Color(0xFF341F06) else hslToColor(h, 0.7f, 0.20f)
        val onPrimaryColor = if (isAmber) Color(0xFF241200) else hslToColor(h, 0.8f, 0.12f)
        val onPrimaryContainerColor = if (isAmber) Color(0xFFFFE1BE) else hslToColor(h, 0.8f, 0.86f)

        val secHue = (h + 15f) % 360f
        val secondaryColor = if (isAmber) Color(0xFF36D1E4) else hslToColor(secHue, (s * 0.55f).coerceAtLeast(0.45f), 0.66f)
        val secondaryContainerColor = if (isAmber) Color(0xFF092A30) else hslToColor(secHue, 0.5f, 0.20f)
        val onSecondaryColor = if (isAmber) Color(0xFF002024) else hslToColor(secHue, 0.7f, 0.12f)
        val onSecondaryContainerColor = if (isAmber) Color(0xFFBCF3FA) else hslToColor(secHue, 0.7f, 0.86f)

        val base = darkColorScheme(
            primary = primaryColor,
            onPrimary = onPrimaryColor,
            primaryContainer = primaryContainerColor,
            onPrimaryContainer = onPrimaryContainerColor,
            secondary = secondaryColor,
            onSecondary = onSecondaryColor,
            secondaryContainer = secondaryContainerColor,
            onSecondaryContainer = onSecondaryContainerColor,
            tertiary = tertiaryColor,
            onTertiary = onTertiaryColor,
            tertiaryContainer = tertiaryContainerColor,
            onTertiaryContainer = onTertiaryContainerColor,
            background = Color(0xFF101114),
            onBackground = Color(0xFFECECF0),
            surface = Color(0xFF101114),
            onSurface = Color(0xFFECECF0),
            surfaceVariant = Color(0xFF23262C),
            onSurfaceVariant = Color(0xFFA4A6AE),
            surfaceContainerLowest = Color(0xFF0B0C0E),
            surfaceContainerLow = Color(0xFF15171B),
            surfaceContainer = Color(0xFF1B1D22),
            surfaceContainerHigh = Color(0xFF23262C),
            surfaceContainerHighest = Color(0xFF2C3038),
            outline = Color(0xFF747680),
            outlineVariant = Color(0xFF32353E),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        )
        if (black) base.withTrueBlackSurfaces() else base
    } else {
        val tertiaryHue = if (isAmber) 338f else (h + 60f) % 360f
        val tertiaryColor = if (isAmber) Color(0xFFC2185B) else hslToColor(tertiaryHue, 0.62f, 0.40f)
        val tertiaryContainerColor = if (isAmber) Color(0xFFFCE0EB) else hslToColor(tertiaryHue, 0.50f, 0.91f)
        val onTertiaryColor = Color.White
        val onTertiaryContainerColor = if (isAmber) Color(0xFF47001E) else hslToColor(tertiaryHue, 0.72f, 0.15f)

        val primaryColor = if (isAmber) Color(0xFFC75E00) else hslToColor(h, (s * 0.9f).coerceAtLeast(0.62f), 0.37f)
        val primaryContainerColor = if (isAmber) Color(0xFFFFE6CC) else hslToColor(h, 0.6f, 0.91f)
        val onPrimaryColor = Color.White
        val onPrimaryContainerColor = if (isAmber) Color(0xFF3D1900) else hslToColor(h, 0.8f, 0.15f)

        val secHue = (h + 15f) % 360f
        val secondaryColor = if (isAmber) Color(0xFF00756B) else hslToColor(secHue, 0.45f, 0.38f)
        val secondaryContainerColor = if (isAmber) Color(0xFFCFF0EC) else hslToColor(secHue, 0.42f, 0.91f)
        val onSecondaryColor = Color.White
        val onSecondaryContainerColor = if (isAmber) Color(0xFF002B27) else hslToColor(secHue, 0.65f, 0.15f)

        val bgColor = if (isAmber) Color(0xFFFAF9F7) else hslToColor(h, 0.06f, 0.985f)
        val surfaceColor = bgColor
        val surfaceVariantColor = if (isAmber) Color(0xFFECE9E3) else hslToColor(h, 0.08f, 0.91f)
        val onSurfaceColor = Color(0xFF1A1917)
        val onSurfaceVariantColor = Color(0xFF524E47)
        val outlineColor = Color(0xFF7D7870)
        val outlineVariantColor = Color(0xFFD8D3CA)

        val lowest = Color(0xFFFFFFFF)
        val low = if (isAmber) Color(0xFFF4F2EE) else hslToColor(h, 0.06f, 0.96f)
        val cont = if (isAmber) Color(0xFFEFEDE8) else hslToColor(h, 0.06f, 0.935f)
        val high = if (isAmber) Color(0xFFE8E5DF) else hslToColor(h, 0.06f, 0.905f)
        val highest = if (isAmber) Color(0xFFE1DDD6) else hslToColor(h, 0.06f, 0.875f)

        lightColorScheme(
            primary = primaryColor,
            onPrimary = onPrimaryColor,
            primaryContainer = primaryContainerColor,
            onPrimaryContainer = onPrimaryContainerColor,
            secondary = secondaryColor,
            onSecondary = onSecondaryColor,
            secondaryContainer = secondaryContainerColor,
            onSecondaryContainer = onSecondaryContainerColor,
            tertiary = tertiaryColor,
            onTertiary = onTertiaryColor,
            tertiaryContainer = tertiaryContainerColor,
            onTertiaryContainer = onTertiaryContainerColor,
            background = bgColor,
            onBackground = onSurfaceColor,
            surface = surfaceColor,
            onSurface = onSurfaceColor,
            surfaceVariant = surfaceVariantColor,
            onSurfaceVariant = onSurfaceVariantColor,
            surfaceContainerLowest = lowest,
            surfaceContainerLow = low,
            surfaceContainer = cont,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest,
            outline = outlineColor,
            outlineVariant = outlineVariantColor,
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        )
    }
}

@Composable
fun isDarkTheme(settings: Settings): Boolean = when (settings.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.BLACK -> true
}

@Composable
fun TrendingTheme(
    settings: Settings,
    content: @Composable () -> Unit,
) {
    val dark = isDarkTheme(settings)
    val black = settings.themeMode == ThemeMode.BLACK
    val context = LocalContext.current
    val accents = remember(dark) { trendingAccentsFor(dark) }

    val rawScheme = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dynamicScheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        val surfaceAdjusted = if (black) dynamicScheme.withTrueBlackSurfaces() else dynamicScheme
        surfaceAdjusted.withChromaticFallbackIfGrey(accents)
    } else {
        val palette = Palettes[settings.palette.coerceIn(Palettes.indices)]
        colorSchemeFor(seed = palette.seed, dark = dark, black = black)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var systemReduceMotion by remember(context) { mutableStateOf(isSystemReduceMotion(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemReduceMotion = isSystemReduceMotion(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val reduceMotion = settings.reduceMotion || systemReduceMotion
    val animatedScheme = animateColorScheme(rawScheme, reduceMotion = reduceMotion)

    CompositionLocalProvider(
        LocalReduceMotion provides reduceMotion,
        LocalTrendingAccents provides accents,
    ) {
        MaterialTheme(
            colorScheme = animatedScheme,
            typography = TrendingTypography,
            content = content,
        )
    }
}

private fun isSystemReduceMotion(context: Context): Boolean = runCatching {
    AndroidSettings.Global.getFloat(
        context.contentResolver,
        AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

@Composable
private fun animateColorScheme(scheme: ColorScheme, reduceMotion: Boolean): ColorScheme {
    if (reduceMotion) return scheme
    val animSpec = MotionSpecs.smoothTweenOrSnap<Color>(MotionDuration.ThemeSwap, reduceMotion = false)
    val primary by animateColorAsState(scheme.primary, animSpec, label = "primary")
    val onPrimary by animateColorAsState(scheme.onPrimary, animSpec, label = "onPrimary")
    val primaryContainer by animateColorAsState(scheme.primaryContainer, animSpec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(scheme.onPrimaryContainer, animSpec, label = "onPrimaryContainer")
    val secondary by animateColorAsState(scheme.secondary, animSpec, label = "secondary")
    val onSecondary by animateColorAsState(scheme.onSecondary, animSpec, label = "onSecondary")
    val secondaryContainer by animateColorAsState(scheme.secondaryContainer, animSpec, label = "secondaryContainer")
    val onSecondaryContainer by animateColorAsState(scheme.onSecondaryContainer, animSpec, label = "onSecondaryContainer")
    val tertiary by animateColorAsState(scheme.tertiary, animSpec, label = "tertiary")
    val onTertiary by animateColorAsState(scheme.onTertiary, animSpec, label = "onTertiary")
    val tertiaryContainer by animateColorAsState(scheme.tertiaryContainer, animSpec, label = "tertiaryContainer")
    val onTertiaryContainer by animateColorAsState(scheme.onTertiaryContainer, animSpec, label = "onTertiaryContainer")
    val background by animateColorAsState(scheme.background, animSpec, label = "background")
    val onBackground by animateColorAsState(scheme.onBackground, animSpec, label = "onBackground")
    val surface by animateColorAsState(scheme.surface, animSpec, label = "surface")
    val onSurface by animateColorAsState(scheme.onSurface, animSpec, label = "onSurface")
    val surfaceVariant by animateColorAsState(scheme.surfaceVariant, animSpec, label = "surfaceVariant")
    val onSurfaceVariant by animateColorAsState(scheme.onSurfaceVariant, animSpec, label = "onSurfaceVariant")
    val surfaceContainerLowest by animateColorAsState(scheme.surfaceContainerLowest, animSpec, label = "surfaceContainerLowest")
    val surfaceContainerLow by animateColorAsState(scheme.surfaceContainerLow, animSpec, label = "surfaceContainerLow")
    val surfaceContainer by animateColorAsState(scheme.surfaceContainer, animSpec, label = "surfaceContainer")
    val surfaceContainerHigh by animateColorAsState(scheme.surfaceContainerHigh, animSpec, label = "surfaceContainerHigh")
    val surfaceContainerHighest by animateColorAsState(scheme.surfaceContainerHighest, animSpec, label = "surfaceContainerHighest")
    val outline by animateColorAsState(scheme.outline, animSpec, label = "outline")
    val outlineVariant by animateColorAsState(scheme.outlineVariant, animSpec, label = "outlineVariant")

    return scheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant,
    )
}

private fun colorToHsl(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    if (max == min) {
        return floatArrayOf(0f, 0f, l)
    }
    val d = max - min
    val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
    val h = when (max) {
        r -> (g - b) / d + (if (g < b) 6f else 0f)
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return floatArrayOf(h, s, l)
}

private fun hslToColor(h: Float, s: Float, l: Float, a: Float = 1f): Color {
    val normH = ((h % 360f) + 360f) % 360f
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((normH / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        normH < 60f -> Triple(c, x, 0f)
        normH < 120f -> Triple(x, c, 0f)
        normH < 180f -> Triple(0f, c, x)
        normH < 240f -> Triple(0f, x, c)
        normH < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = a,
    )
}
