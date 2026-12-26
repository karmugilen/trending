package app.karmugil.trending.ui.motion

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karmugil.trending.ui.LocalReduceMotion
import app.karmugil.trending.ui.LocalTrendingAccents
import app.karmugil.trending.ui.TrendingCorners

/**
 * Fast (~200ms) fade-through with a small directional slide for top-level screen
 * switches (Feed, Saved, Settings).
 *
 * Keeps a single active subtree and animates strictly in `graphicsLayer`, so it
 * never blocks touch, never double-composes heavy lists, and never recomposes
 * per frame. Instant when [LocalReduceMotion] is on.
 */
@Composable
fun <T> ScreenFadeThroughContainer(
    targetKey: T,
    direction: Int,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    slideDistance: Dp = 14.dp,
    content: @Composable () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val progress = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }
    var activeDirection by remember { mutableStateOf(0) }

    LaunchedEffect(targetKey, reduceMotion) {
        if (!initialized) {
            initialized = true
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (reduceMotion) {
            activeDirection = 0
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        activeDirection = direction.coerceIn(-1, 1)
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = MotionDuration.ScreenSwitch, easing = LinearEasing),
        )
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            if (p >= 0.999f) return@graphicsLayer
            val state = screenFadeThrough(
                progress = p,
                direction = activeDirection,
                slideDistance = slideDistance.toPx(),
            )
            alpha = state.alpha
            scaleX = state.scale
            scaleY = state.scale
            if (vertical) {
                translationY = state.translation
            } else {
                translationX = state.translation
            }
        },
    ) {
        content()
    }
}

/**
 * Single finite progress driver (`0f -> 1f`) for staggering sections inside a modal sheet.
 * Stops completely when finished and snaps immediately when [LocalReduceMotion] is on.
 */
@Composable
fun rememberSheetStaggerProgress(key: Any = Unit): State<Float> {
    val reduceMotion = LocalReduceMotion.current
    val anim = remember(key) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(key, reduceMotion) {
        if (reduceMotion) {
            anim.snapTo(1f)
        } else {
            anim.snapTo(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = MotionDuration.SheetStagger, easing = LinearEasing),
            )
        }
    }
    return anim.asState()
}

/**
 * Staggers a sheet section's entrance strictly in `graphicsLayer` using [progress]
 * from [rememberSheetStaggerProgress]. Zero recomposition per frame.
 */
fun Modifier.staggeredEntrance(
    index: Int,
    progress: State<Float>,
    slideDistance: Dp = 10.dp,
): Modifier = this.graphicsLayer {
    val total = progress.value
    if (total >= 0.999f) return@graphicsLayer
    val p = staggerFraction(index = index, totalProgress = total)
    alpha = p
    translationY = (1f - p) * slideDistance.toPx()
}

/**
 * FilterChip with animated selected colors, subtle selection settle pop in
 * `graphicsLayer`, 1-frame press feedback, and consistent corners/accents.
 */
@Composable
fun AnimatedFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showCheckWhenSelected: Boolean = false,
    leadingIcon: @Composable (() -> Unit)? = null,
    selectedContainerColor: Color = LocalTrendingAccents.current.activeContainer,
    selectedLabelColor: Color = LocalTrendingAccents.current.onActiveContainer,
    selectedBorderColor: Color = LocalTrendingAccents.current.active.copy(alpha = 0.55f),
    shape: Shape = TrendingCorners.chip,
    haptic: HapticKind? = HapticKind.TOGGLE,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val performHaptic = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }

    val colorSpec = MotionSpecs.tweenOrSnap<Color>(MotionDuration.Quick, reduceMotion)
    val containerColor by animateColorAsState(
        targetValue = if (selected) selectedContainerColor else Color.Transparent,
        animationSpec = colorSpec,
        label = "chipBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) selectedLabelColor else colors.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "chipFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) selectedBorderColor else colors.outlineVariant.copy(alpha = 0.72f),
        animationSpec = colorSpec,
        label = "chipBorder",
    )

    // Subtle selection settle bump strictly in graphicsLayer.
    val selectBump = remember { Animatable(1f) }
    var seenInitial by remember { mutableStateOf(false) }
    LaunchedEffect(selected, reduceMotion) {
        if (!seenInitial) {
            seenInitial = true
            return@LaunchedEffect
        }
        if (reduceMotion) {
            selectBump.snapTo(1f)
            return@LaunchedEffect
        }
        selectBump.snapTo(if (selected) 0.94f else 0.97f)
        selectBump.animateTo(1f, MotionSpecs.popSpring(reduceMotion = false))
    }

    val resolvedLeading: (@Composable () -> Unit)? = when {
        leadingIcon != null -> leadingIcon
        showCheckWhenSelected && selected -> ({
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        })
        else -> null
    }

    FilterChip(
        selected = selected,
        onClick = {
            if (haptic != null) performHaptic(haptic)
            onClick()
        },
        label = label,
        enabled = enabled,
        leadingIcon = resolvedLeading,
        shape = shape,
        interactionSource = interactionSource,
        border = BorderStroke(if (selected) 1.dp else 0.85.dp, borderColor),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = containerColor,
            labelColor = contentColor,
            iconColor = contentColor,
            selectedContainerColor = containerColor,
            selectedLabelColor = contentColor,
            selectedLeadingIconColor = contentColor,
        ),
        modifier = modifier
            .pressScale(interactionSource, pressedScale = 0.94f, enabled = enabled)
            .graphicsLayer {
                val b = selectBump.value
                scaleX = b
                scaleY = b
            },
    )
}

/**
 * Material 3 Switch with fixed chromatic accents (so toggles stay colourful even on
 * monochrome wallpapers), light toggle haptic, and 1-frame layer-phase press feedback.
 */
@Composable
fun AnimatedSelectionSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = LocalTrendingAccents.current.active,
) {
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val performHaptic = rememberHapticFeedback()
    val interactionSource = remember { MutableInteractionSource() }

    val colorSpec = MotionSpecs.tweenOrSnap<Color>(MotionDuration.Quick, reduceMotion)
    val trackColor by animateColorAsState(
        targetValue = if (checked) accentColor else colors.surfaceContainerHighest,
        animationSpec = colorSpec,
        label = "switchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) colors.surfaceContainerLowest else colors.outline,
        animationSpec = colorSpec,
        label = "switchThumb",
    )

    val toggleBump = remember { Animatable(1f) }
    var seenInitial by remember { mutableStateOf(false) }
    LaunchedEffect(checked, reduceMotion) {
        if (!seenInitial) {
            seenInitial = true
            return@LaunchedEffect
        }
        if (reduceMotion) {
            toggleBump.snapTo(1f)
            return@LaunchedEffect
        }
        toggleBump.snapTo(0.92f)
        toggleBump.animateTo(1f, MotionSpecs.popSpring(reduceMotion = false))
    }

    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange?.let { cb ->
            { next ->
                performHaptic(HapticKind.TOGGLE)
                cb(next)
            }
        },
        enabled = enabled,
        interactionSource = interactionSource,
        colors = SwitchDefaults.colors(
            checkedThumbColor = thumbColor,
            checkedTrackColor = trackColor,
            checkedBorderColor = accentColor,
            uncheckedThumbColor = thumbColor,
            uncheckedTrackColor = trackColor,
            uncheckedBorderColor = colors.outlineVariant,
        ),
        modifier = modifier
            .pressScale(interactionSource, pressedScale = 0.94f, enabled = enabled && onCheckedChange != null)
            .graphicsLayer {
                val b = toggleBump.value
                scaleX = b
                scaleY = b
            },
    )
}
