//! On-device GitHub Trending momentum when github.com/trending freezes.
//!
//! Inspired by Trendshift's repository-engagements idea: rank by **gained**
//! engagement over a window (stars first, forks second), not by a stuck HTML
//! order. Discovery supplements come from New Repos + HN→GitHub links already
//! on the device — no third-party middleman.

use std::collections::{HashMap, HashSet};

use crate::signals::{self, MetricSample};
use crate::store::{self, Snapshot};
use crate::{canonical_repo, FeedOptions, Shown, Source, Story, SlotFeed};

/// Same official repo set for this long → treat the list as frozen.
pub const FREEZE_AFTER_SECS: i64 = 20 * 3600;

/// Fork gains count at this weight relative to star gains (Trendshift-style multi-signal).
const FORK_WEIGHT: f64 = 0.35;

/// How many non-official breakouts to weave into a frozen Trending list.
const SUPPLEMENT_MAX: usize = 12;

/// Stable fingerprint of the official selection (order-independent).
pub fn set_fingerprint(stories: &[Story]) -> String {
    let mut ids: Vec<&str> = stories
        .iter()
        .filter(|s| s.id.starts_with("gh:trending:"))
        .map(|s| s.id.as_str())
        .collect();
    if ids.is_empty() {
        return String::new();
    }
    ids.sort_unstable();
    ids.join("\n")
}

pub fn is_official_trending(snap: &Snapshot) -> bool {
    snap.source() == Source::Gh
        && snap
            .stories
            .first()
            .is_some_and(|s| s.id.starts_with("gh:trending:"))
}

pub fn list_frozen(snap: &Snapshot, now: i64) -> bool {
    !snap.set_sig.is_empty()
        && snap.set_sig_since > 0
        && now.saturating_sub(snap.set_sig_since) >= FREEZE_AFTER_SECS
}

/// Trendshift-inspired engagement: period star gains, else star velocity, else heat;
/// forks (or fork velocity) add a smaller term.
pub fn engagement(story: &Story, samples: &[MetricSample], now: i64) -> f64 {
    let official = story.id.starts_with("gh:trending:");
    let stars_gained = if official && story.extra > 0.0 {
        story.extra
    } else if signals::has_recent_velocity(samples, now, signals::VELOCITY_WINDOW_SECS) {
        signals::kinetic_velocity(samples, now, signals::VELOCITY_WINDOW_SECS) * 24.0
    } else if !official {
        // New-repos Search rows: no period stars; prefer young high-star repos.
        let age_h = ((now - story.t).max(0) as f64 / 3600.0).max(1.0);
        (story.score / age_h).min(story.score)
    } else {
        0.0
    };
    let forks_term = if official {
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

/// Re-rank an official Trending feed by engagement; when frozen, merge New + HN→GitHub.
pub fn apply_to_official(
    slot: &str,
    hours: i32,
    now: i64,
    opts: &FeedOptions,
    mut slot_feed: SlotFeed,
) -> SlotFeed {
    let frozen = store::with_slot(slot, |snap| list_frozen(snap, now)).unwrap_or(false);

    // Always re-rank the official selection by gained engagement (stars today still move).
    for row in &mut slot_feed.feed.shown {
        let samples = store::get_history(&row.id);
        row.heat = engagement(row, &samples, now);
    }
    slot_feed
        .feed
        .shown
        .sort_by(|a, b| b.heat.total_cmp(&a.heat).then(b.extra.total_cmp(&a.extra)));

    if !frozen {
        return slot_feed;
    }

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
        slot_feed.notice = Some(
            "GitHub Trending selection looks stuck; ranked by stars gained today."
                .into(),
        );
        return slot_feed;
    }

    slot_feed.feed.shown.extend(extras);
    slot_feed
        .feed
        .shown
        .sort_by(|a, b| b.heat.total_cmp(&a.heat).then(b.extra.total_cmp(&a.extra)));
    let limit = opts.limit.clamp(1, 80);
    if slot_feed.feed.shown.len() > limit {
        slot_feed.feed.shown.truncate(limit);
    }
    slot_feed.feed.matching = slot_feed.feed.matching.max(slot_feed.feed.shown.len());
    slot_feed.feed.total = slot_feed.feed.total.max(slot_feed.feed.shown.len() as i64);
    slot_feed.notice = Some(
        "GitHub Trending selection looks stuck; ranked by engagement and filled from New + HN."
            .into(),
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
            if score < 8.0 && story.score < 80.0 {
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
            if score < 40.0 {
                continue;
            }
            let gh_story = Story {
                id: format!("gh:trending:{}", full.replace('/', "_")),
                title: full.clone(),
                url: format!("https://github.com/{full}"),
                talk: format!("https://github.com/{full}"),
                score: story.score,
                extra: story.score, // treat HN points as a gained-attention proxy
                meta: String::new(),
                blurb: story.title.clone(),
                t: story.t,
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

    fn trending_html(repos: &[(&str, f64)]) -> String {
        let mut out = String::new();
        for (path, stars_today) in repos {
            out.push_str(&format!(
                r#"<article class="Box-row">
            <h2 class="h3 lh-condensed"><a href="/{path}">x</a></h2>
            <p class="col-9">blurb</p>
            <div>
              <span itemprop="programmingLanguage">Rust</span>
              <a href="/{path}/stargazers">1,000</a>
              <a href="/{path}/forks">10</a>
              <span class="float-sm-right">{stars_today} stars today</span>
            </div>
          </article>"#
            ));
        }
        out
    }

    #[test]
    fn fingerprint_ignores_order_and_detects_freeze() {
        store::with_exclusive(|| {
            let a = trending_html(&[("a/one", 100.0), ("b/two", 50.0)]);
            let b = trending_html(&[("b/two", 80.0), ("a/one", 120.0)]);
            store::ingest("ui:gh:off:1", Source::Gh, 0, 1_000, &a, false).unwrap();
            let sig1 = store::with_slot("ui:gh:off:1", |s| s.set_sig.clone()).unwrap();
            store::ingest("ui:gh:off:1", Source::Gh, 0, 1_000 + FREEZE_AFTER_SECS + 10, &b, false)
                .unwrap();
            let (sig2, since, frozen) = store::with_slot("ui:gh:off:1", |s| {
                (s.set_sig.clone(), s.set_sig_since, list_frozen(s, 1_000 + FREEZE_AFTER_SECS + 10))
            })
            .unwrap();
            assert_eq!(sig1, sig2);
            assert_eq!(1_000, since);
            assert!(frozen);
        });
    }

    #[test]
    fn engagement_prefers_stars_today_on_official() {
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
        };
        assert!(engagement(&story, &[], 10_000) >= 900.0);
    }

    #[test]
    fn frozen_feed_merges_new_repos_and_reranks() {
        store::with_exclusive(|| {
            let official = trending_html(&[("stuck/one", 10.0), ("stuck/two", 5.0)]);
            let t0 = 1_000_000_i64;
            let origin0 = crate::window_for(t0, 1).origin;
            store::ingest("ui:gh:off:1", Source::Gh, origin0, t0, &official, false).unwrap();
            let now = t0 + FREEZE_AFTER_SECS + 60;
            let origin = crate::window_for(now, 1).origin;
            store::ingest("ui:gh:off:1", Source::Gh, origin, now, &official, false).unwrap();

            let new_json = r#"{"total_count":1,"items":[
              {"id":99,"full_name":"fresh/breakout","html_url":"https://github.com/fresh/breakout",
               "stargazers_count":500,"forks_count":40,"language":"Rust",
               "description":"new breakout","created_at":"2026-11-28T00:00:00Z"}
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
                gh_engagement: true,
            };
            let base = crate::feed_for_slot("ui:gh:off:1", crate::Mode::Hot, 1, now, &opts).unwrap();
            assert!(
                base.notice.as_deref().is_some_and(|n| n.contains("stuck")),
                "notice={:?}",
                base.notice
            );
            let titles: Vec<_> = base.feed.shown.iter().map(|s| s.title.as_str()).collect();
            assert!(
                titles.iter().any(|t| t.contains("fresh/breakout")),
                "titles={titles:?}"
            );
            let i1 = titles.iter().position(|t| *t == "stuck/one");
            let i2 = titles.iter().position(|t| *t == "stuck/two");
            assert!(
                i1.is_some() && i2.is_some() && i1.unwrap() < i2.unwrap(),
                "titles={titles:?}"
            );

            // Traditional mode: setting off → raw HTML order, no notice / New fill.
            let traditional = FeedOptions { gh_engagement: false, ..opts };
            let raw = crate::feed_for_slot("ui:gh:off:1", crate::Mode::Hot, 1, now, &traditional)
                .unwrap();
            assert!(raw.notice.is_none(), "notice={:?}", raw.notice);
            let raw_titles: Vec<_> = raw.feed.shown.iter().map(|s| s.title.as_str()).collect();
            assert_eq!(raw_titles, vec!["stuck/one", "stuck/two"]);
        });
    }
}
