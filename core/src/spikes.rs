//! Spikes: Hacker News, GitHub Trending and New Repos merged into one list,
//! ranked by how hard each row is spiking right now, plus the Breakout pick
//! the home-screen widget shows.
//!
//! Callers name the slots to read; this module owns everything after that:
//! merging, the created-within and family filters, cross-source dedupe,
//! spike ranking, and the Spikes Words topics.

use std::collections::{HashMap, HashSet};

use crate::signals::{
    FLAG_ACCELERATING, FLAG_BREAKOUT, FLAG_CROSS_SOURCE, FLAG_NEW_AND_TRENDING, FLAG_RISING,
};
use crate::topics::{stem, topic_word, Lang, Topic};
use crate::{canonical_repo, feed_for_slot, Counts, Feed, FeedOptions, Mode, Shown, SlotFeed};

/// Which feed family the Spikes list keeps.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub enum Family {
    #[default]
    All,
    Hn,
    Trending,
    New,
}

impl Family {
    pub fn from_key(key: &str) -> Family {
        match key {
            "hn" => Family::Hn,
            "trending" => Family::Trending,
            "new" => Family::New,
            _ => Family::All,
        }
    }
}

/// Slots to try in order (the first one stored wins) and the window to cut from it.
#[derive(Clone, Debug, Default, PartialEq)]
pub struct Input {
    pub slots: Vec<String>,
    pub hours: i32,
}

#[derive(Clone, Debug, Default, PartialEq)]
pub struct Request {
    pub hn: Input,
    pub trending: Input,
    pub new_repos: Input,
    /// Keep rows created within this many hours (6, 12 or 24).
    pub created_within: i32,
    pub family: Family,
}

/// Rows each part contributes before the merge.
const PART_LIMIT: usize = 80;
const TOPICS_MAX: usize = 20;
const BREAKOUT_LIMIT: usize = 40;

/// Words that are fine topics on one feed but only noise once news and repos mix.
const SPIKES_STOP: &[&str] = &[
    "amid", "another", "became", "become", "becomes", "business", "case", "cases", "city", "code",
    "companies", "company", "country", "court", "data", "deal", "deals", "file", "files", "fine",
    "fines", "government", "italy", "law", "market", "money", "name", "names", "page", "pages",
    "police", "price", "prices", "read", "reading", "site", "sites", "state", "states", "stock",
    "supporting", "team", "teams", "type", "types", "web", "writes",
];

#[derive(Clone, Copy, PartialEq, Eq)]
enum Kind {
    Hn,
    Trending,
    New,
}

fn kind(row: &Shown) -> Kind {
    if row.id.starts_with("gh:trending:") {
        Kind::Trending
    } else if row.id.starts_with("gh:") {
        Kind::New
    } else {
        Kind::Hn
    }
}

fn first_feed(input: &Input, mode: Mode, now: i64, opts: &FeedOptions) -> Option<SlotFeed> {
    input.slots.iter().find_map(|slot| feed_for_slot(slot, mode, input.hours, now, opts))
}

/// The merged Spikes feed, or None when none of its slots are stored yet.
pub fn spikes_feed(req: &Request, now: i64, opts: &FeedOptions) -> Option<SlotFeed> {
    // Every part is read wide and unfiltered by language, so the merge has
    // enough rows to rank; the language chip applies after the merge.
    let wide = FeedOptions { limit: PART_LIMIT, bar: -1, lang: String::new(), ..opts.clone() };
    let hn = first_feed(&req.hn, Mode::Rising, now, &wide);
    let trending = first_feed(&req.trending, Mode::Hot, now, &wide);
    let new_repos = first_feed(&req.new_repos, Mode::Rising, now, &wide);
    let parts: Vec<&SlotFeed> = [&hn, &trending, &new_repos].into_iter().flatten().collect();
    if parts.is_empty() {
        return None;
    }

    let max_age = req.created_within.clamp(6, 24) as i64 * 3600;
    let mut ids = HashSet::new();
    let mut pool: Vec<(Shown, f64)> = parts
        .iter()
        .flat_map(|part| part.feed.shown.iter())
        .filter(|row| ids.insert(row.id.clone()))
        .filter(|row| in_family(row, req.family) && created_within(row, now, max_age))
        .map(|row| (row.clone(), spike_score(row, now)))
        .collect();
    pool.sort_by(|a, b| b.1.total_cmp(&a.1));
    let pool = dedupe_cross_source(pool.into_iter().map(|(row, _)| row).collect());

    let langs = langs_of(&pool);
    let ranked: Vec<Shown> = if opts.lang.is_empty() {
        pool
    } else {
        pool.into_iter().filter(|row| row.meta.eq_ignore_ascii_case(&opts.lang)).collect()
    };
    let feed_topics: Vec<Topic> = parts.iter().flat_map(|part| part.feed.topics.iter().cloned()).collect();
    let topics = merge_topics(feed_topics, &ranked, now);

    let counts = parts.iter().fold(Counts::default(), |a, part| Counts {
        security: a.security + part.feed.counts.security,
        interest: a.interest + part.feed.counts.interest,
        rising: a.rising + part.feed.counts.rising,
        unread: a.unread + part.feed.counts.unread,
    });
    let (hot_bars, new_bars) = match &hn {
        Some(hn) => (hn.feed.hot_bars.clone(), hn.feed.new_bars.clone()),
        None => (vec![0.0; 24], vec![0.0; 24]),
    };
    let peak_fallback = parts.iter().map(|p| p.feed.peak).fold(f64::MIN, f64::max);
    let peak_heat_fallback = parts.iter().map(|p| p.feed.peak_heat).fold(f64::MIN, f64::max);
    let matching = ranked.len();
    let shown: Vec<Shown> = ranked.into_iter().take(opts.limit.max(1)).collect();
    let peak = shown.iter().map(|r| r.score).reduce(f64::max).unwrap_or(peak_fallback);
    let peak_heat = shown.iter().map(|r| r.heat).reduce(f64::max).unwrap_or(peak_heat_fallback);

    Some(SlotFeed {
        feed: Feed {
            hot_bars,
            new_bars,
            shown,
            peak,
            peak_heat,
            total: parts.iter().map(|p| p.feed.total).sum(),
            hidden: parts.iter().map(|p| p.feed.hidden).sum(),
            matching,
            topics,
            langs,
            counts,
        },
        fetched: parts.iter().map(|p| p.fetched).max().unwrap_or(0),
        stale: parts.iter().any(|p| p.stale),
        derived: parts.iter().any(|p| p.derived),
        notice: None,
    })
}

/// Rows breaking out across `inputs`, strongest first, at most `max`.
pub fn breakouts(inputs: &[Input], now: i64, opts: &FeedOptions, max: usize) -> Vec<Shown> {
    let opts = FeedOptions { limit: BREAKOUT_LIMIT, ..opts.clone() };
    let mut best: Vec<(Shown, f64)> = Vec::new();
    for input in inputs {
        let Some(part) = first_feed(input, Mode::Rising, now, &opts) else { continue };
        for row in part.feed.shown {
            let trending = kind(&row) == Kind::Trending;
            let breaking = row.flags & FLAG_BREAKOUT != 0;
            if !(breaking || (row.flags & FLAG_RISING != 0 && row.heat >= 25.0) || (trending && row.extra >= 200.0)) {
                continue;
            }
            let score = row.heat.max(0.0)
                + if breaking { 40.0 } else { 0.0 }
                + if trending { row.extra / 50.0 } else { 0.0 };
            match best.iter_mut().find(|(seen, _)| seen.id == row.id) {
                Some(slot) if score > slot.1 => *slot = (row, score),
                Some(_) => {}
                None => best.push((row, score)),
            }
        }
    }
    best.sort_by(|a, b| b.1.total_cmp(&a.1));
    best.into_iter().take(max).map(|(row, _)| row).collect()
}

/// Higher is a stronger recent spike.
pub fn spike_score(row: &Shown, now: i64) -> f64 {
    let mut score = row.heat.max(0.0);
    for (flag, boost) in [
        (FLAG_BREAKOUT, 2.6),
        (FLAG_ACCELERATING, 2.1),
        (FLAG_RISING, 1.45),
        (FLAG_NEW_AND_TRENDING, 1.35),
    ] {
        if row.flags & flag != 0 {
            score *= boost;
        }
    }
    if kind(row) == Kind::Trending {
        // Stars this period against all stars: a young repo bursting scores high.
        let period = row.extra.max(0.0);
        let burst = (period / row.score.max(1.0)).clamp(0.0, 2.0);
        score = score.max(period / 12.0) * (1.0 + burst * 2.0) + period * 0.02;
    }
    if row.t > 0 {
        let age_h = ((now - row.t) as f64 / 3600.0).max(0.2);
        if age_h <= 3.0 {
            score *= 1.45;
        } else if age_h <= 8.0 {
            score *= 1.2;
        } else if age_h >= 36.0 {
            score *= 0.75;
        }
    }
    if row.spark.len() >= 2 {
        let last = row.spark[row.spark.len() - 1];
        let mid = row.spark[row.spark.len() / 2];
        score += (last - mid).max(0.0) * 1.8;
    }
    score
}

fn in_family(row: &Shown, family: Family) -> bool {
    match family {
        Family::All => true,
        Family::Hn => kind(row) == Kind::Hn,
        Family::Trending => kind(row) == Kind::Trending,
        Family::New => kind(row) == Kind::New,
    }
}

/// Rows created within the window. Trending rows carry no creation time and always stay.
fn created_within(row: &Shown, now: i64, max_age: i64) -> bool {
    if row.t <= 0 {
        return kind(row) == Kind::Trending;
    }
    now - row.t <= max_age
}

/// Collapse rows about the same repo or link onto the best-ranked one, and
/// mark it cross-source when Hacker News and GitHub both had it.
fn dedupe_cross_source(ranked: Vec<Shown>) -> Vec<Shown> {
    let mut seen: HashMap<String, usize> = HashMap::new();
    let mut out: Vec<Shown> = Vec::with_capacity(ranked.len());
    for row in ranked {
        let Some(key) = identity(&row) else {
            out.push(row);
            continue;
        };
        match seen.get(&key) {
            None => {
                seen.insert(key, out.len());
                out.push(row);
            }
            Some(&index) => {
                let winner = &mut out[index];
                let loser_cross = row.cross_source || row.flags & FLAG_CROSS_SOURCE != 0;
                let winner_cross = winner.cross_source || winner.flags & FLAG_CROSS_SOURCE != 0;
                if (kind(winner) != kind(&row) || loser_cross) && !winner_cross {
                    winner.cross_source = true;
                    winner.flags |= FLAG_CROSS_SOURCE;
                }
            }
        }
    }
    out
}

/// `repo:owner/repo` or `url:host/path`. None for rows with nothing to share,
/// like a plain Hacker News link to a one-off article.
fn identity(row: &Shown) -> Option<String> {
    if let Some((owner, repo)) = canonical_repo(&row.url, &row.title) {
        return Some(format!("repo:{owner}/{repo}"));
    }
    if row.id.starts_with("gh:") {
        if let Some(key) = bare_owner_repo(&row.title) {
            return Some(format!("repo:{key}"));
        }
    }
    url_key(&row.url).map(|key| format!("url:{key}"))
}

/// `owner/repo` from a title that starts with it, as GitHub rows do.
fn bare_owner_repo(title: &str) -> Option<String> {
    let head = title.trim().split(' ').next()?.split(':').next()?;
    let (owner, repo) = head.split_once('/')?;
    let repo = repo.split(['#', '?']).next()?;
    let repo = repo.strip_suffix(".git").unwrap_or(repo);
    let ok = |s: &str| !s.is_empty() && s.chars().all(|c| c.is_alphanumeric() || matches!(c, '-' | '_' | '.'));
    if !ok(owner) || !ok(repo) {
        return None;
    }
    Some(format!("{}/{}", owner.to_lowercase(), repo.to_lowercase()))
}

fn url_key(url: &str) -> Option<String> {
    let lower = url.trim().to_lowercase();
    let s = lower.strip_prefix("https://").or_else(|| lower.strip_prefix("http://")).unwrap_or(&lower);
    let s = s.strip_prefix("www.").unwrap_or(s);
    let s = s.split(['#', '?']).next().unwrap_or("").trim_end_matches('/');
    if s.is_empty() || s == "github.com" || s == "news.ycombinator.com" {
        return None;
    }
    Some(s.to_string())
}

/// GitHub languages across the merged rows.
fn langs_of(rows: &[Shown]) -> Vec<Lang> {
    let mut count: HashMap<&str, usize> = HashMap::new();
    for row in rows.iter().filter(|r| kind(r) != Kind::Hn) {
        let name = row.meta.trim();
        if !name.is_empty() {
            *count.entry(name).or_insert(0) += 1;
        }
    }
    let mut out: Vec<Lang> = count.into_iter().map(|(name, count)| Lang { name: name.to_string(), count }).collect();
    out.sort_by(|a, b| b.count.cmp(&a.count).then(a.name.cmp(&b.name)));
    out.truncate(12);
    out
}

/// The feeds' own topics first, then words the merged rows repeat.
fn merge_topics(from_feeds: Vec<Topic>, rows: &[Shown], now: i64) -> Vec<Topic> {
    let mut order: Vec<String> = Vec::new();
    let mut groups: HashMap<String, Vec<Topic>> = HashMap::new();
    for topic in from_feeds {
        let key = topic.word.to_lowercase();
        if !groups.contains_key(&key) {
            order.push(key.clone());
        }
        groups.entry(key).or_default().push(topic);
    }
    let mut merged: Vec<Topic> = order
        .iter()
        .map(|key| {
            let list = &groups[key];
            let weight = |t: &Topic| t.count + if t.fresh { 2 } else { 0 };
            // First of the heaviest, as Kotlin's maxBy picked.
            let best = list.iter().fold(&list[0], |b, t| if weight(t) > weight(b) { t } else { b });
            let sum: usize = list.iter().map(|t| t.count).sum();
            Topic { count: sum.max(best.count), ..best.clone() }
        })
        .collect();
    merged.extend(repeated_words(rows, now).into_iter().filter(|t| !groups.contains_key(&t.word.to_lowercase())));
    merged.sort_by(|a, b| {
        b.fresh.cmp(&a.fresh).then(b.count.cmp(&a.count)).then(b.lift.total_cmp(&a.lift))
    });
    merged.truncate(TOPICS_MAX);
    merged
}

fn spikes_word(word: &str) -> bool {
    topic_word(word) && !SPIKES_STOP.contains(&word)
}

/// Lowercase words, split on anything but letters, digits, `+` and `#`, so
/// `owner/agent-desktop` gives `owner`, `agent`, `desktop` and `c++` survives.
fn words(text: &str) -> Vec<String> {
    text.to_lowercase()
        .split(|c: char| !(c.is_alphanumeric() || c == '+' || c == '#'))
        .filter(|w| !w.is_empty() && spikes_word(w))
        .map(str::to_string)
        .collect()
}

/// Words and two-word phrases ranked by how many rows mention them and how hard those rows spike.
fn repeated_words(rows: &[Shown], now: i64) -> Vec<Topic> {
    if rows.is_empty() {
        return Vec::new();
    }
    let mut stories: HashMap<String, HashSet<&str>> = HashMap::new();
    let mut heat: HashMap<String, f64> = HashMap::new();
    let mut forms: HashMap<String, HashMap<String, usize>> = HashMap::new();
    for row in rows {
        // Hacker News keeps the author in meta; only GitHub's language is a topic.
        // On GitHub the owner is noise too; the repo name says what it is.
        let (title, meta) = match kind(row) {
            Kind::Hn => (row.title.as_str(), ""),
            _ => (row.title.split_once('/').map_or(row.title.as_str(), |(_, repo)| repo), row.meta.as_str()),
        };
        let words = words(&format!("{title} {} {meta}", row.blurb));
        let row_heat = spike_score(row, now).max(0.0);
        let mut counted = HashSet::new();
        let mut add = |key: String, form: String| {
            if !counted.insert(key.clone()) {
                return;
            }
            stories.entry(key.clone()).or_default().insert(row.id.as_str());
            *heat.entry(key.clone()).or_insert(0.0) += row_heat;
            *forms.entry(key).or_default().entry(form).or_insert(0) += 1;
        };
        for word in &words {
            add(stem(word).to_string(), word.clone());
        }
        for pair in words.windows(2) {
            if pair[0] != pair[1] {
                add(format!("{} {}", stem(&pair[0]), stem(&pair[1])), format!("{} {}", pair[0], pair[1]));
            }
        }
    }
    let total = rows.len() as f64;
    let mut ranked: Vec<(f64, Topic)> = stories
        .into_iter()
        .filter_map(|(key, ids)| {
            let count = ids.len();
            let h = heat[&key];
            if count == 1 && h < 8.0 {
                return None;
            }
            // Most common spelling, ties to the alphabetically first for a stable label.
            let label = forms[&key]
                .iter()
                .max_by(|a, b| a.1.cmp(b.1).then(b.0.cmp(a.0)))
                .map(|(form, _)| form.clone())
                .unwrap_or(key);
            let lift = if count >= 2 { count as f64 / total * 20.0 } else { 0.0 };
            let topic = Topic {
                word: label,
                count,
                lift: (lift * 100.0).round() / 10.0,
                fresh: count >= 2 && h >= 25.0,
            };
            Some((count as f64 * 100.0 + h, topic))
        })
        .collect();
    ranked.sort_by(|a, b| {
        b.0.total_cmp(&a.0).then(b.1.fresh.cmp(&a.1.fresh)).then(a.1.word.cmp(&b.1.word))
    });
    ranked.into_iter().take(TOPICS_MAX).map(|(_, t)| t).collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::{store, window_for, Source, Story};

    const NOW: i64 = 1_700_000_000;

    fn row(id: &str, title: &str, url: &str, heat: f64, t: i64) -> Shown {
        Shown {
            story: Story {
                id: id.into(),
                title: title.into(),
                url: url.into(),
                talk: String::new(),
                score: 10.0,
                extra: 0.0,
                meta: String::new(),
                blurb: String::new(),
                t,
                created_at: t,
            },
            heat,
            flags: 0,
            tag: String::new(),
            matched: String::new(),
            domain: String::new(),
            sparkline: String::new(),
            spark: Vec::new(),
            affects_stack: String::new(),
            cross_source: false,
        }
    }

    fn ids(rows: &[Shown]) -> Vec<&str> {
        rows.iter().map(|r| r.id.as_str()).collect()
    }

    #[test]
    fn flags_youth_and_period_stars_raise_the_spike_score() {
        let plain = row("hn:1", "a", "", 10.0, NOW - 20 * 3600);
        let breaking = Shown { flags: FLAG_BREAKOUT, ..plain.clone() };
        assert!(spike_score(&breaking, NOW) > spike_score(&plain, NOW) * 2.5);
        let young = row("hn:2", "a", "", 10.0, NOW - 3600);
        assert_eq!(14.5, spike_score(&young, NOW));
        let old = row("hn:3", "a", "", 10.0, NOW - 40 * 3600);
        assert_eq!(7.5, spike_score(&old, NOW));
        let mut trending = row("gh:trending:a_b", "a/b", "", 0.0, 0);
        trending.story.extra = 600.0;
        trending.story.score = 300.0;
        // 600 period stars on 300 total: burst capped at 2, so (600/12) * 5 + 12.
        assert_eq!(262.0, spike_score(&trending, NOW));
    }

    #[test]
    fn same_repo_from_hn_and_github_collapses_and_is_marked_cross_source() {
        let ranked = vec![
            row("gh:1", "Owner/Tool", "https://github.com/owner/tool", 50.0, NOW),
            row("hn:9", "Show HN: Tool", "https://GitHub.com/owner/tool#readme", 30.0, NOW),
            row("hn:10", "Unrelated", "https://example.com/a", 20.0, NOW),
            row("hn:11", "Same link", "http://www.example.com/a/?x=1", 10.0, NOW),
            row("hn:12", "Ask HN: no link", "", 5.0, NOW),
        ];
        let out = dedupe_cross_source(ranked);
        assert_eq!(vec!["gh:1", "hn:10", "hn:12"], ids(&out));
        assert!(out[0].cross_source && out[0].flags & FLAG_CROSS_SOURCE != 0);
        // Two Hacker News posts of one link are not cross-source.
        assert!(!out[1].cross_source);
    }

    #[test]
    fn created_within_and_family_filters() {
        let fresh = row("hn:1", "a", "", 1.0, NOW - 3600);
        let old = row("gh:2", "a/b", "", 1.0, NOW - 30 * 3600);
        let trending = row("gh:trending:a_c", "a/c", "", 1.0, 0);
        let unknown = row("gh:3", "a/d", "", 1.0, 0);
        assert!(created_within(&fresh, NOW, 6 * 3600));
        assert!(!created_within(&old, NOW, 24 * 3600));
        assert!(created_within(&trending, NOW, 6 * 3600));
        assert!(!created_within(&unknown, NOW, 6 * 3600));
        assert!(in_family(&trending, Family::Trending) && !in_family(&trending, Family::New));
        assert!(in_family(&old, Family::New) && !in_family(&old, Family::Hn));
        assert!(in_family(&fresh, Family::Hn) && in_family(&fresh, Family::All));
    }

    #[test]
    fn spikes_words_skip_noise_split_repo_names_and_keep_cpp() {
        assert_eq!(vec!["agent", "desktop", "c++", "compiler"], words("agent-desktop: the C++ compiler for web data"));
        let mut a = row("hn:1", "Agent desktop launches", "", 30.0, NOW - 3600);
        a.story.meta = "someauthor".into();
        let b = row("gh:2", "vercel/agent-desktop", "", 30.0, NOW - 3600);
        let topics = repeated_words(&[a, b], NOW);
        assert_eq!("agent desktop", topics.iter().find(|t| t.count == 2 && t.word.contains(' ')).unwrap().word);
        assert!(topics.iter().all(|t| t.word != "someauthor"));
        assert!(topics.iter().all(|t| t.word != "vercel"));
    }

    #[test]
    fn feed_topics_merge_case_insensitively_and_lead() {
        let feed = vec![
            Topic { word: "Rust".into(), count: 3, lift: 0.0, fresh: false },
            Topic { word: "rust".into(), count: 2, lift: 0.0, fresh: true },
        ];
        let merged = merge_topics(feed, &[], NOW);
        assert_eq!(1, merged.len());
        assert_eq!(("rust", 5, true), (merged[0].word.as_str(), merged[0].count, merged[0].fresh));
    }

    #[test]
    fn spikes_feed_merges_slots_falls_back_and_ranks() {
        store::with_exclusive(|| {
            let hn_origin = window_for(NOW, 24).origin;
            let hn = format!(
                r#"{{"nbHits":2,"hits":[
              {{"objectID":"1","title":"Show HN: Tool","url":"https://github.com/owner/tool","points":40,"created_at_i":{a}}},
              {{"objectID":"2","title":"Old news","url":"https://example.com/old","points":400,"created_at_i":{b}}}]}}"#,
                a = NOW - 3600,
                b = NOW - 20 * 3600,
            );
            store::ingest("spikes:hn", Source::Hn, hn_origin, NOW, &hn, false).unwrap();
            let gh = format!(
                r#"{{"total_count":3,"items":[
              {{"id":7,"full_name":"owner/tool","html_url":"https://github.com/owner/tool","stargazers_count":90,"language":"Rust","created_at":"{c}"}},
              {{"id":8,"full_name":"fork/tool","html_url":"https://github.com/fork/tool","stargazers_count":5,"language":"Rust","created_at":"{c}"}},
              {{"id":9,"full_name":"x/other","html_url":"https://github.com/x/other","stargazers_count":50,"language":"Go","created_at":"{c}"}}]}}"#,
                c = crate::github_stamp(NOW - 2 * 3600),
            );
            store::ingest("spikes:gh:24", Source::Gh, window_for(NOW, 24).origin, NOW, &gh, false).unwrap();
            let req = Request {
                hn: Input { slots: vec!["spikes:hn".into()], hours: 6 },
                trending: Input { slots: vec!["spikes:missing".into()], hours: 6 },
                // The exact 6h slot is missing, so the 24h download stands in.
                new_repos: Input { slots: vec!["spikes:gh:6".into(), "spikes:gh:24".into()], hours: 6 },
                created_within: 6,
                family: Family::All,
            };
            let got = spikes_feed(&req, NOW, &FeedOptions::default()).unwrap();
            let shown = ids(&got.feed.shown);
            // Old HN row is outside 6h; fork/tool loses the repo-name dedupe to owner/tool;
            // HN and GitHub owner/tool collapse onto one cross-source row.
            assert_eq!(2, shown.len(), "{shown:?}");
            assert!(shown.contains(&"gh:9"));
            let tool = got.feed.shown.iter().find(|r| r.id != "gh:9").unwrap();
            assert!(tool.cross_source);
            assert_eq!(vec![("Go", 1), ("Rust", 1)], got.feed.langs.iter().map(|l| (l.name.as_str(), l.count)).collect::<Vec<_>>());
            let go_only = FeedOptions { lang: "go".into(), ..FeedOptions::default() };
            assert_eq!(vec!["gh:9"], ids(&spikes_feed(&req, NOW, &go_only).unwrap().feed.shown));
            let hn_only = Request { family: Family::Hn, ..req.clone() };
            assert_eq!(vec!["hn:1"], ids(&spikes_feed(&hn_only, NOW, &FeedOptions::default()).unwrap().feed.shown));
            let nothing = Request { hn: Input::default(), new_repos: Input::default(), ..req };
            assert!(spikes_feed(&nothing, NOW, &FeedOptions::default()).is_none());
        });
    }
}
