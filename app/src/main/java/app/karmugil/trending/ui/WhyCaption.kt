package app.karmugil.trending.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import app.karmugil.trending.R
import app.karmugil.trending.core.TrendingCore
import app.karmugil.trending.logic.Period
import app.karmugil.trending.logic.Span
import app.karmugil.trending.logic.SpanUnit
import app.karmugil.trending.logic.Story
import app.karmugil.trending.logic.StoryKind
import app.karmugil.trending.logic.Why
import app.karmugil.trending.logic.explain
import app.karmugil.trending.logic.periodForHours

@Composable
private fun spanLabel(span: Span): String = when (span.unit) {
    SpanUnit.MINUTES -> if (span.amount == 1) {
        stringResource(R.string.ui_why_span_minute)
    } else {
        stringResource(R.string.ui_why_span_minutes, span.amount)
    }
    SpanUnit.HOURS -> if (span.amount == 1) {
        stringResource(R.string.ui_why_span_hour)
    } else {
        stringResource(R.string.ui_why_span_hours, span.amount)
    }
    SpanUnit.DAYS -> if (span.amount == 1) {
        stringResource(R.string.ui_why_span_day)
    } else {
        stringResource(R.string.ui_why_span_days, span.amount)
    }
}

@Composable
private fun whyPartLabel(part: Why): String {
    val n = { v: Long -> TrendingCore.fmtCompact(v.toDouble()) }
    return when (part) {
        is Why.Points -> stringResource(R.string.ui_why_points, n(part.amount), spanLabel(part.span))
        is Why.NewStars -> stringResource(R.string.ui_why_new_stars, n(part.amount), spanLabel(part.span))
        is Why.PeriodStars -> when (part.period) {
            Period.TODAY -> stringResource(R.string.ui_why_period_stars_today, n(part.amount))
            Period.WEEK -> stringResource(R.string.ui_why_period_stars_week, n(part.amount))
            Period.MONTH -> stringResource(R.string.ui_why_period_stars_month, n(part.amount))
        }
        is Why.TotalStars -> stringResource(R.string.ui_why_total_stars, n(part.amount))
        is Why.Comments -> if (part.count == 1) {
            stringResource(R.string.ui_why_comment)
        } else {
            stringResource(R.string.ui_why_comments, part.count)
        }
        is Why.AffectsYou -> stringResource(R.string.ui_why_affects_you, part.name)
        is Why.Security -> {
            val tag = if (part.tag.isEmpty()) {
                ""
            } else {
                stringResource(R.string.ui_why_security_tag, part.tag)
            }
            stringResource(R.string.ui_why_security, tag)
        }
        is Why.Interest -> stringResource(R.string.ui_why_interest, part.word)
        Why.BothSites -> stringResource(R.string.ui_why_both_sites)
    }
}

/** Localized "why it's trending" line for a story card; empty when nothing worth saying. */
@Composable
fun whyCaption(
    story: Story,
    nowSec: Long,
    hours: Int,
    spikes: Boolean,
): String {
    val kind = remember(story.id) { StoryKind.of(story) }
    val period = remember(hours, spikes, kind) {
        if (kind == StoryKind.GH_TRENDING && !spikes) periodForHours(hours) else Period.TODAY
    }
    val parts = remember(
        story.id, story.score, story.extra, story.t, story.flags, story.tag,
        story.matched, story.affectsStack, story.crossSource, nowSec / 60, kind, period,
    ) {
        explain(story, nowSec, kind = kind, period = period)
    }
    if (parts.isEmpty()) return ""
    val joiner = stringResource(R.string.ui_why_joiner)
    val labels = ArrayList<String>(parts.size)
    for (part in parts) {
        labels += whyPartLabel(part)
    }
    return labels.joinToString(joiner)
}
