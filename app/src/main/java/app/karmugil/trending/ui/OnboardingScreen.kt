@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
package app.karmugil.trending.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.karmugil.trending.R
import app.karmugil.trending.logic.FeedVisibility

// Private until Agent M lands shared accent/motion helpers — easy to swap at merge.
private val OnboardCardShape = RoundedCornerShape(14.dp)
private val ChartAccentTeal = Color(0xFF00897B)
private val ChartAccentBlue = Color(0xFF1E88E5)
private const val OnboardAnimMs = 220
private const val TOTAL_STEPS = 3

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
    val showNew: Boolean = true,
)

@Composable
private fun Modifier.onboardChipScale(selected: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (!reduce && selected) 1.04f else 1f,
        animationSpec = tween(if (reduce) 0 else OnboardAnimMs, easing = FastOutSlowInEasing),
        label = "onboardChip",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * First-run walkthrough: welcome → feeds & interests → getting around.
 * At most three short steps matching the two main tabs (HN + GitHub).
 * People already onboarded never see this screen again.
 */
@Composable
fun OnboardingScreen(
    onFinished: (OnboardingResult) -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    // Defaults: HN + GitHub (Trending, Trendshift & New) on; World optional and off.
    var showHn by remember { mutableStateOf(true) }
    var showGithub by remember { mutableStateOf(true) }
    var showWorld by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    fun finish() {
        val v = FeedVisibility(
            showHn = showHn,
            showTrending = showGithub,
            showTrendshift = showGithub,
            showNew = showGithub,
            showWorld = showWorld,
        ).withAtLeastOne()
        onFinished(
            OnboardingResult(
                interests = selected.toList(),
                showWorld = v.showWorld,
                showHn = v.showHn,
                showTrending = v.showTrending,
                showTrendshift = v.showTrendshift,
                showNew = v.showNew,
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = { finish() },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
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
                    0 -> WelcomeStep(movingDots = true)
                    1 -> FeedsAndInterestsStep(
                        selected = selected,
                        onToggleInterest = { key ->
                            selected = if (key in selected) selected - key else selected + key
                        },
                        showHn = showHn,
                        showGithub = showGithub,
                        showWorld = showWorld,
                        onToggleHn = { showHn = !showHn },
                        onToggleGithub = { showGithub = !showGithub },
                        onToggleWorld = { showWorld = !showWorld },
                    )
                    else -> GesturesAndNavStep()
                }
            }

            Spacer(Modifier.height(12.dp))
            PageDots(count = TOTAL_STEPS, current = step)
            Spacer(Modifier.height(14.dp))

            if (step == 0) {
                Button(
                    onClick = { step = 1 },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = OnboardCardShape,
                ) {
                    Text(stringResource(R.string.onboard_next), style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = { step = (step - 1).coerceAtLeast(0) },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = OnboardCardShape,
                    ) {
                        Text(stringResource(R.string.onboard_back))
                    }
                    Button(
                        onClick = { if (step < TOTAL_STEPS - 1) step++ else finish() },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = OnboardCardShape,
                    ) {
                        Text(
                            text = if (step < TOTAL_STEPS - 1) {
                                stringResource(R.string.onboard_next)
                            } else {
                                stringResource(R.string.onboard_done)
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun WelcomeStep(movingDots: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Quiet scene: stops when this step leaves composition (other steps / finish).
        DotLandscape(
            moving = movingDots,
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(16.dp))
                .semantics { contentDescription = "Quiet welcome dots" },
        )
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = ChartAccentTeal,
        )
        Text(
            text = stringResource(R.string.onboard_welcome_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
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
                .size(7.dp)
                .clip(CircleShape)
                .background(ChartAccentTeal),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Step 2: the two main tabs (HN + GitHub) plus optional World and interest chips. */
@Composable
private fun FeedsAndInterestsStep(
    selected: Set<String>,
    onToggleInterest: (String) -> Unit,
    showHn: Boolean,
    showGithub: Boolean,
    showWorld: Boolean,
    onToggleHn: () -> Unit,
    onToggleGithub: () -> Unit,
    onToggleWorld: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val feeds = listOf(
        Triple(R.string.onboard_feed_hn, R.string.onboard_feed_hn_sub, showHn to onToggleHn),
        Triple(R.string.onboard_feed_github, R.string.onboard_feed_github_sub, showGithub to onToggleGithub),
        Triple(R.string.onboard_feed_world, R.string.onboard_feed_world_sub, showWorld to onToggleWorld),
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .onboardChipScale(on),
                    shape = OnboardCardShape,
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
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.onboard_interests_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.onboard_interests_subtitle),
            style = MaterialTheme.typography.bodySmall,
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
                    onClick = { onToggleInterest(key) },
                    modifier = Modifier.onboardChipScale(on),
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

/** Short onboarding page illustrating card swipes and the bottom bar. */
@Composable
private fun GesturesAndNavStep() {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "Getting around",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Quick swipes on cards and three tabs at the bottom.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = OnboardCardShape,
            color = colors.surfaceContainer,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = NavIcons.Swipe,
                        contentDescription = null,
                        tint = ChartAccentBlue,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Swipe cards",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = colors.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Bookmark,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Save",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = colors.secondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = colors.onSecondaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Mark read",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSecondaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Text(
                    text = "Swipe stories to save or mark read, and swipe saved items to remove. Turn off anytime in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = OnboardCardShape,
            color = colors.surfaceContainer,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Bottom bar",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PreviewNavChip(NavIcons.Feed, "Feed", selected = true)
                        PreviewNavChip(AppIcons.BookmarkBorder, "Saved", selected = false)
                        PreviewNavChip(Icons.Filled.Settings, "Settings", selected = false)
                    }
                }
                Text(
                    text = "Feed to browse and catch up, Saved for later, and Settings to tune feeds, mutes, and backups.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PreviewNavChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) ChartAccentTeal else colors.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Canvas(Modifier.width(18.dp).height(4.dp)) {
            if (!selected) return@Canvas
            val r = 1.5.dp.toPx()
            val cy = size.height / 2f
            val cx = size.width / 2f
            val gap = 5.5.dp.toPx()
            drawCircle(ChartAccentTeal.copy(alpha = 0.55f), r * 0.85f, Offset(cx - gap, cy))
            drawCircle(ChartAccentTeal, r, Offset(cx, cy))
            drawCircle(ChartAccentTeal.copy(alpha = 0.55f), r * 0.85f, Offset(cx + gap, cy))
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    val reduce = LocalReduceMotion.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Step ${current + 1} of $count" },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val selected = i == current
            val size by animateFloatAsState(
                targetValue = if (selected) 8f else 6f,
                animationSpec = tween(if (reduce) 0 else OnboardAnimMs),
                label = "pageDot",
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(size.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) ChartAccentTeal else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                    ),
            )
        }
    }
}
