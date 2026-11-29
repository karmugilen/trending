@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
package app.karmugil.trending.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.karmugil.trending.R
import app.karmugil.trending.logic.FeedVisibility

private val InterestChips = listOf(
    R.string.onboard_chip_world_news to "world news",
    R.string.onboard_chip_ai to "ai",
    R.string.onboard_chip_science to "science",
    R.string.onboard_chip_programming to "programming",
    R.string.onboard_chip_open_source to "open source",
    R.string.onboard_chip_security to "security",
    R.string.onboard_chip_startups to "startups",
    R.string.onboard_chip_gadgets to "gadgets",
    R.string.onboard_chip_linux to "linux",
    R.string.onboard_chip_gaming to "gaming",
    R.string.onboard_chip_privacy to "privacy",
    R.string.onboard_chip_space to "space",
)

/** Choices collected during first-run onboarding. */
data class OnboardingResult(
    val interests: List<String>,
    val showWorld: Boolean = false,
    val showHn: Boolean = true,
    val showTrending: Boolean = true,
    val showTrendshift: Boolean = true,
    val showNew: Boolean = false,
    val showSpikes: Boolean = false,
)

/**
 * First-run walkthrough: welcome → interests → feeds.
 * [onFinished] receives interests and which top tabs to show.
 */
@Composable
fun OnboardingScreen(
    onFinished: (OnboardingResult) -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    // Defaults: HN + Trending + Shift on; others off until chosen.
    var showWorld by remember { mutableStateOf(false) }
    var showHn by remember { mutableStateOf(true) }
    var showTrending by remember { mutableStateOf(true) }
    var showTrendshift by remember { mutableStateOf(true) }
    var showNew by remember { mutableStateOf(false) }
    var showSpikes by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    fun finish() {
        val v = FeedVisibility(
            showWorld = showWorld,
            showHn = showHn,
            showTrending = showTrending,
            showTrendshift = showTrendshift,
            showNew = showNew,
            showSpikes = showSpikes,
        ).withAtLeastOne()
        onFinished(
            OnboardingResult(
                interests = selected.toList(),
                showWorld = v.showWorld,
                showHn = v.showHn,
                showTrending = v.showTrending,
                showTrendshift = v.showTrendshift,
                showNew = v.showNew,
                showSpikes = v.showSpikes,
            ),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = { finish() },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(stringResource(R.string.onboard_skip))
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (step) {
                0 -> WelcomeStep()
                1 -> InterestsStep(
                    selected = selected,
                    onToggle = { key ->
                        selected = if (key in selected) selected - key else selected + key
                    },
                )
                else -> FeedsStep(
                    showWorld = showWorld,
                    showHn = showHn,
                    showTrending = showTrending,
                    showTrendshift = showTrendshift,
                    showNew = showNew,
                    showSpikes = showSpikes,
                    onToggleWorld = { showWorld = !showWorld },
                    onToggleHn = { showHn = !showHn },
                    onToggleTrending = { showTrending = !showTrending },
                    onToggleTrendshift = { showTrendshift = !showTrendshift },
                    onToggleNew = { showNew = !showNew },
                    onToggleSpikes = { showSpikes = !showSpikes },
                )
            }
        }

        PageDots(count = 3, current = step)

        Spacer(Modifier.height(16.dp))

        when (step) {
            0 -> {
                Button(
                    onClick = { step = 1 },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(stringResource(R.string.onboard_next), style = MaterialTheme.typography.titleMedium)
                }
            }
            1 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = { step = 0 },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(stringResource(R.string.onboard_back))
                    }
                    Button(
                        onClick = { step = 2 },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(stringResource(R.string.onboard_next))
                    }
                }
            }
            else -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = { step = 1 },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(stringResource(R.string.onboard_back))
                    }
                    Button(
                        onClick = { finish() },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(stringResource(R.string.onboard_done), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun WelcomeStep() {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = colors.primary,
        )
        Text(
            text = stringResource(R.string.onboard_welcome_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.onboard_welcome_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        BenefitBullet(stringResource(R.string.onboard_benefit_1))
        BenefitBullet(stringResource(R.string.onboard_benefit_2))
        BenefitBullet(stringResource(R.string.onboard_benefit_3))
    }
}

@Composable
private fun BenefitBullet(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun InterestsStep(
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.onboard_interests_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.onboard_interests_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            for ((labelRes, key) in InterestChips) {
                val on = key in selected
                FilterChip(
                    selected = on,
                    onClick = { onToggle(key) },
                    label = {
                        Text(
                            text = stringResource(labelRes),
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primaryContainer,
                        selectedLabelColor = colors.onPrimaryContainer,
                    ),
                )
            }
        }
    }
}

@Composable
private fun FeedsStep(
    showWorld: Boolean,
    showHn: Boolean,
    showTrending: Boolean,
    showTrendshift: Boolean,
    showNew: Boolean,
    showSpikes: Boolean,
    onToggleWorld: () -> Unit,
    onToggleHn: () -> Unit,
    onToggleTrending: () -> Unit,
    onToggleTrendshift: () -> Unit,
    onToggleNew: () -> Unit,
    onToggleSpikes: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val feeds = listOf(
        Triple(R.string.onboard_feed_world, R.string.onboard_feed_world_sub, showWorld to onToggleWorld),
        Triple(R.string.onboard_feed_hn, R.string.onboard_feed_hn_sub, showHn to onToggleHn),
        Triple(R.string.onboard_feed_trending, R.string.onboard_feed_trending_sub, showTrending to onToggleTrending),
        Triple(R.string.onboard_feed_trendshift, R.string.onboard_feed_trendshift_sub, showTrendshift to onToggleTrendshift),
        Triple(R.string.onboard_feed_new, R.string.onboard_feed_new_sub, showNew to onToggleNew),
        Triple(R.string.onboard_feed_spikes, R.string.onboard_feed_spikes_sub, showSpikes to onToggleSpikes),
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.onboard_feeds_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.onboard_feeds_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            for ((titleRes, subRes, state) in feeds) {
                val (on, toggle) = state
                FilterChip(
                    selected = on,
                    onClick = toggle,
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(titleRes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(subRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (on) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            )
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primaryContainer,
                        selectedLabelColor = colors.onPrimaryContainer,
                    ),
                )
            }
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(if (i == current) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(
                        if (i == current) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                    ),
            )
        }
    }
}
