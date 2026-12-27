package app.karmugil.trending.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Show a message that always closes by itself after a few seconds. Material keeps
 * a snackbar with an action open forever unless a duration is given.
 */
internal suspend fun SnackbarHostState.showBrief(message: String, actionLabel: String? = null): SnackbarResult =
    showSnackbar(message, actionLabel = actionLabel, duration = SnackbarDuration.Short)

/** Dark, rounded message bar in the app's own card colours. */
@Composable
internal fun BriefMessageHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    SnackbarHost(state, modifier) { data ->
        Snackbar(
            snackbarData = data,
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .widthIn(max = 480.dp)
                .border(BorderStroke(1.dp, colors.outlineVariant), shape),
            shape = shape,
            containerColor = colors.surfaceContainerHighest,
            contentColor = colors.onSurface,
            actionColor = LocalTrendingAccents.current.active,
        )
    }
}
