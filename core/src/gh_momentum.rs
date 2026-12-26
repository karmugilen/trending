//! On-device GitHub engagement ranking (Trendshift-style, no middleman).
//!
//! The Trending tab no longer uses github.com/trending HTML order. It ranks by
//! **gained** engagement (star velocity / stars-per-age, forks weighted) and
//! always merges rising Search + New Repos + HN→GitHub links already on device.

use std::collections::{HashMap, HashSet};

use crate::signals::{self, MetricSample};
use crate::store::{self, Snapshot};
use crate::{canonical_repo, FeedOptions, Shown, Source, Story, SlotFeed};

/// Fork gains count at this weight relative to star gains (Trendshift-style multi-signal).
const FORK_WEIGHT: f64 = 0.35;

/// How many non-primary breakouts to weave into the Trending list.
const SUPPLEMENT_MAX: usize = 16;

/// Minimum engagement (or star count) to accept a New Repos supplement.
const NEW_MIN_ENGAGEMENT: f64 = 5.0;
const NEW_MIN_STARS: f64 = 40.0;

/// Minimum HN points (or engagement) to accept an HN→GitHub supplement.
const HN_MIN_SCORE: f64 = 25.0;

/// Stable fingerprint of a repo set (order-independent). Used when legacy HTML
/// trending rows are still in a slot from an older install.
pub fn set_fingerprint(stories: &[Story]) -> String {
    let mut ids: Vec<&str> = stories
        .iter()
        .filter(|s| s.id.starts_with("gh:trending:"))
        .map(|s| s.id.as_str())
        .collect();
    if ids.is_empty() {
        // Search-backed slots: fingerprint by canonical repo title.
        ids = stories.iter().map(|s| s.title.as_str()).collect();
        if ids.is_empty() {
            return String::new();
        }
    }
    ids.sort_unstable();
    ids.join("\n")
}

/// Official Trending slot: either legacy HTML (`gh:trending:`) or Search-backed
/// `ui:gh:off:*` content.
pub fn is_engagement_slot(slot: &str, snap: &Snapshot) -> bool {
    slot.contains(":gh:off:")
        || (snap.source() == Source::Gh
            && snap
                .stories
                .first()
                .is_some_and(|s| s.id.starts_with("gh:trending:")))
}

/// Trendshift-inspired engagement: period star gains, else star velocity, else
/// stars / age since push (or create); forks add a smaller term.
pub fn engagement(story: &Story, samples: &[MetricSample], now: i64) -> f64 {
    let html_trending = story.id.starts_with("gh:trending:");
    let stars_gained = if html_trending && story.extra > 0.0 {
        story.extra
    } else if signals::has_recent_velocity(samples, now, signals::VELOCITY_WINDOW_SECS) {
        signals::kinetic_velocity(samples, now, signals::VELOCITY_WINDOW_SECS) * 24.0
    } else {
        // Search rows (rising + new): stars relative to age since push/create.
        let age_h = ((now - story.t).max(0) as f64 / 3600.0).max(1.0);
        (story.score / age_h).min(story.score)
    };
    let forks_term = if html_trending {
        0.0 // HTML parser stores period stars in extra; forks are not kept separately
    } else if signals::has_recent_velocity(samples, now, signals::VELOCITY_WINDOW_SECS) {
        fork_velocity(samples, now) * 24.0 * FORK_WEIGHT
    } else {
        story.extra.max(0.0) * FORK_WEIGHT * 0.05
    };
    stars_gained + forks_term
}

fn fork_velocity(samples: &[MetricSample], now: i64) -> f64 {
    let window = signals::VELOCITY_WINDOW_SECS;
    let cutoff = now - window;
    let oldest = samples.iter().filter(|s| s.t >= cutoff).min_by_key(|s| s.t);
    let newest = samples.iter().max_by_key(|s| s.t);
    match (oldest, newest) {
        (Some(o), Some(n)) if n.t > o.t => {
            let delta = (n.extra - o.extra).max(0.0);
            let hours = ((n.t - o.t) as f64 / 3600.0).max(0.25);
            delta / hours
        }
        _ => 0.0,
    }
}

fn repo_key(story: &Story) -> String {
    if let Some((o, r)) = canonical_repo(&story.url, &story.title) {
        return format!("{o}/{r}");
    }
    story.title.trim().to_ascii_lowercase()
}

/// Re-rank the Trending slot by engagement and always merge New + HN→GitHub.
pub fn apply_to_engagement(
    slot: &str,
    hours: i32,
    now: i64,
    opts: &FeedOptions,
    mut slot_feed: SlotFeed,
) -> SlotFeed {
    let _ = slot; // slot identity already gated by caller

    for row in &mut slot_feed.feed.shown {
        let samples = store::get_history(&row.id);
        row.heat = engagement(row, &samples, now);
    }
    slot_feed
        .feed
        .shown
        .sort_by(|a, b| b.heat.total_cmp(&a.heat).then(b.score.total_cmp(&a.score)));

    let mut seen: HashSet<String> = slot_feed.feed.shown.iter().map(|s| repo_key(s)).collect();
    let mut extras: Vec<Shown> = Vec::new();

    for candidate in supplement_candidates(hours, now, opts) {
        let key = repo_key(&candidate);
        if !seen.insert(key) {
            continue;
        }
        extras.push(candidate);
        if extras.len() >= SUPPLEMENT_MAX {
            break;
        }
    }

    if extras.is_empty() {
        return slot_feed;
    }

    slot_feed.feed.shown.extend(extras);
    slot_feed
        .feed
        .shown
        .sort_by(|a, b| b.heat.total_cmp(&a.heat).then(b.score.total_cmp(&a.score)));
    let limit = opts.limit.clamp(1, 80);
    if slot_feed.feed.shown.len() > limit {
        slot_feed.feed.shown.truncate(limit);
    }
    slot_feed.feed.matching = slot_feed.feed.matching.max(slot_feed.feed.shown.len());
    slot_feed.feed.total = slot_feed.feed.total.max(slot_feed.feed.shown.len() as i64);
    slot_feed.notice = Some(
        "Ranked by engagement · rising Search + New + HN→GitHub".into(),
    );
    slot_feed
}

fn supplement_candidates(hours: i32, now: i64, opts: &FeedOptions) -> Vec<Shown> {
    let mut scored: Vec<(f64, Shown)> = Vec::new();

    // New Repos slots: same window first, then wider previews.
    let mut new_slots = vec![format!("ui:gh:{hours}")];
    for h in [24, 12, 6, 1] {
        let key = format!("ui:gh:{h}");
        if !new_slots.contains(&key) {
            new_slots.push(key);
        }
    }
    for slot in new_slots {
        let Some(stories) = store::with_slot(&slot, |s| s.stories.clone()) else {
            continue;
        };
        for story in stories {
            if opts.hide_spam {
                let pre = crate::topics::prepare(&story, Source::Gh);
                if pre.spam {
                    continue;
                }
            }
            if !opts.lang.is_empty() && !story.meta.eq_ignore_ascii_case(&opts.lang) {
                continue;
            }
            let samples = store::get_history(&story.id);
            let score = engagement(&story, &samples, now);
            if score < NEW_MIN_ENGAGEMENT && story.score < NEW_MIN_STARS {
                continue;
            }
            let spark = signals::spark_scores_for_samples(&samples, 8);
            let sparkline = signals::sparkline_for_samples(&samples, 8);
            scored.push((
                score,
                Shown {
                    story,
                    heat: score,
                    flags: 0,
                    tag: String::new(),
                    matched: String::new(),
                    domain: String::new(),
                    sparkline,
                    spark,
                    affects_stack: String::new(),
                    cross_source: false,
                },
            ));
        }
    }

    // HN stories that link a GitHub repo — catches old repos going viral on HN.
    if let Some(hn) = store::with_slot("ui:hn", |s| s.stories.clone()) {
        let mut best_by_repo: HashMap<String, (f64, Shown)> = HashMap::new();
        for story in hn {
            let Some((owner, repo)) = canonical_repo(&story.url, &story.title) else {
                continue;
            };
            let full = format!("{owner}/{repo}");
            let samples = store::get_history(&story.id);
            let score = story.score.max(engagement(&story, &samples, now));
            if score < HN_MIN_SCORE {
                continue;
            }
            let gh_story = Story {
                id: format!("gh:hn:{}", full.replace('/', "_")),
                title: full.clone(),
                url: format!("https://github.com/{full}"),
                talk: format!("https://github.com/{full}"),
                score: story.score,
                extra: story.score, // treat HN points as a gained-attention proxy
                meta: String::new(),
                blurb: story.title.clone(),
                t: story.t,
                created_at: 0,
            };
            let spark = signals::spark_scores_for_samples(&samples, 8);
            let sparkline = signals::sparkline_for_samples(&samples, 8);
            let row = Shown {
                story: gh_story,
                heat: score,
                flags: signals::FLAG_CROSS_SOURCE,
                tag: String::new(),
                matched: String::new(),
                domain: String::new(),
                sparkline,
                spark,
                affects_stack: String::new(),
                cross_source: true,
            };
            let entry = best_by_repo.entry(full).or_insert((score, row.clone()));
            if score > entry.0 {
                *entry = (score, row);
            }
        }
        for (_, (score, row)) in best_by_repo {
            scored.push((score, row));
        }
    }

    scored.sort_by(|a, b| b.0.total_cmp(&a.0));
    // Dedupe by repo across sources, keep highest engagement.
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    for (_, row) in scored {
        if seen.insert(repo_key(&row)) {
            out.push(row);
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::store;

    #[test]
    fn engagement_prefers_stars_today_on_html_trending() {
        let story = Story {
            id: "gh:trending:a_b".into(),
            title: "a/b".into(),
            url: "https://github.com/a/b".into(),
            talk: "https://github.com/a/b".into(),
            score: 5000.0,
            extra: 900.0,
            meta: "Rust".into(),
            blurb: String::new(),
            t: 0,
            created_at: 0,
        };
        assert!(engagement(&story, &[], 10_000) >= 900.0);
    }

    #[test]
    fn engagement_slot_merges_new_repos_and_reranks() {
        store::with_exclusive(|| {
            let now = 1_700_000_000_i64;
            let origin = crate::window_for(now, 1).origin;
            // Rising Search into the official engagement slot.
            let rising = format!(
                r#"{{"total_count":2,"items":[
              {{"id":1,"full_name":"stuck/one","html_url":"https://github.com/stuck/one",
               "stargazers_count":100,"forks_count":5,"language":"Rust",
               "description":"older","created_at":"2020-01-01T00:00:00Z",
               "pushed_at":"2026-11-28T00:00:00Z"}},
              {{"id":2,"full_name":"stuck/two","html_url":"https://github.com/stuck/two",
               "stargazers_count":50,"forks_count":2,"language":"Rust",
               "description":"older","created_at":"2020-01-01T00:00:00Z",
               "pushed_at":"2026-11-28T00:00:00Z"}}
            ]}}"#
            );
            store::ingest("ui:gh:off:1", Source::Gh, origin, now, &rising, false).unwrap();

            let new_json = r#"{"total_count":1,"items":[
              {"id":99,"full_name":"fresh/breakout","html_url":"https://github.com/fresh/breakout",
               "stargazers_count":500,"forks_count":40,"language":"Rust",
               "description":"new breakout","created_at":"2026-11-28T00:00:00Z",
               "pushed_at":"2026-11-28T12:00:00Z"}
            ]}"#;
            store::ingest("ui:gh:1", Source::Gh, now - 3600, now, new_json, false).unwrap();

            let opts = FeedOptions {
                hide_spam: false,
                interests: vec![],
                sensitivity: 1,
                query: vec![],
                limit: 30,
                topic: String::new(),
                lang: String::new(),
                bar: -1,
                only: 0,
                seen: HashSet::new(),
                unread_only: false,
            };
            let base = crate::feed_for_slot("ui:gh:off:1", crate::Mode::Hot, 1, now, &opts).unwrap();
            assert!(
                base.notice.as_deref().is_some_and(|n| n.contains("engagement")),
                "notice={:?}",
                base.notice
            );
            let titles: Vec<_> = base.feed.shown.iter().map(|s| s.title.as_str()).collect();
            assert!(
                titles.iter().any(|t| t.contains("fresh/breakout")),
                "titles={titles:?}"
            );
            // Higher engagement (fresh/breakout) should outrank quieter rising rows.
            let i_fresh = titles.iter().position(|t| t.contains("fresh/breakout"));
            let i_two = titles.iter().position(|t| *t == "stuck/two");
            assert!(
                i_fresh.is_some() && i_two.is_some() && i_fresh.unwrap() < i_two.unwrap(),
                "titles={titles:?}"
            );
        });
    }

    #[test]
    fn fingerprint_works_for_search_titles() {
        let stories = vec![
            Story {
                id: "gh:1".into(),
                title: "b/two".into(),
                url: "https://github.com/b/two".into(),
                talk: String::new(),
                score: 1.0,
                extra: 0.0,
                meta: String::new(),
                blurb: String::new(),
                t: 0,
                created_at: 0,
            },
            Story {
                id: "gh:2".into(),
                title: "a/one".into(),
                url: "https://github.com/a/one".into(),
                talk: String::new(),
                score: 1.0,
                extra: 0.0,
                meta: String::new(),
                blurb: String::new(),
                t: 0,
                created_at: 0,
            },
        ];
        assert_eq!(set_fingerprint(&stories), "a/one\nb/two");
    }
}
