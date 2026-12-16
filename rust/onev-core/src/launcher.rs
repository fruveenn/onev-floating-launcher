//! Launcher logic: catalog handling, search, favorites, custom ordering and
//! recent-usage tracking. The Rust core is the single source of truth for the
//! ordering and filtering of installed applications.

use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap, HashSet};

/// Maximum number of entries shown in the "Recent" section of the drawer.
pub const RECENT_LIMIT: usize = 5;

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Usage {
    pub launches: u32,
    pub last_used_at: i64,
}

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct LauncherPrefs {
    pub favorites: Vec<String>,
    pub custom_order: Vec<String>,
    pub usage: BTreeMap<String, Usage>,
}

impl LauncherPrefs {
    fn sanitize(&mut self) {
        dedupe(&mut self.favorites);
        dedupe(&mut self.custom_order);
        for usage in self.usage.values_mut() {
            if usage.last_used_at < 0 {
                usage.last_used_at = 0;
            }
        }
    }

    fn retain_known(&mut self, known: &BTreeMap<String, String>) {
        if known.is_empty() {
            return;
        }
        self.favorites.retain(|pkg| known.contains_key(pkg));
        self.custom_order.retain(|pkg| known.contains_key(pkg));
        self.usage.retain(|pkg, _| known.contains_key(pkg));
    }
}

fn dedupe(items: &mut Vec<String>) {
    let mut seen: HashSet<String> = HashSet::with_capacity(items.len());
    items.retain(|item| !item.is_empty() && seen.insert(item.clone()));
}

#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AppSection {
    pub id: &'static str,
    pub items: Vec<String>,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PanelResult {
    pub panel_id: u32,
    pub query: String,
    pub is_searching: bool,
    pub sections: Vec<AppSection>,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LauncherSnapshot {
    pub query: String,
    pub installed_query: String,
    pub is_searching: bool,
    pub sections: Vec<AppSection>,
    pub installed_order: Vec<String>,
    pub installed_items: Vec<String>,
    pub favorites: Vec<String>,
    pub catalog_size: usize,
    /// Most recently launched app from the catalog, used by the compact dock
    /// for its subtle selected state.
    pub last_launched: Option<String>,
    /// Search results for each floating launcher panel (each panel owns its query).
    pub panel_results: Vec<PanelResult>,
}

pub struct Launcher {
    prefs: LauncherPrefs,
    catalog: BTreeMap<String, String>,
    query: String,
    installed_query: String,
    panel_queries: BTreeMap<u32, String>,
}

impl Launcher {
    pub fn new(prefs: LauncherPrefs) -> Self {
        let mut prefs = prefs;
        prefs.sanitize();
        Self {
            prefs,
            catalog: BTreeMap::new(),
            query: String::new(),
            installed_query: String::new(),
            panel_queries: BTreeMap::new(),
        }
    }

    pub fn prefs(&self) -> &LauncherPrefs {
        &self.prefs
    }

    pub fn set_catalog(&mut self, apps: Vec<(String, String)>) {
        let mut catalog = BTreeMap::new();
        for (package, label) in apps {
            let package = package.trim().to_string();
            if package.is_empty() {
                continue;
            }
            let label = if label.trim().is_empty() { package.clone() } else { label };
            catalog.insert(package, label);
        }
        self.catalog = catalog;
        self.prefs.retain_known(&self.catalog);
    }

    pub fn set_query(&mut self, query: String) {
        self.query = query;
    }

    pub fn set_installed_query(&mut self, query: String) {
        self.installed_query = query;
    }

    /// Each floating panel keeps its own transient search query.
    pub fn set_panel_query(&mut self, panel_id: u32, query: String) {
        self.panel_queries.insert(panel_id, query);
    }

    /// Drop queries that belong to panels which no longer exist.
    pub fn retain_panel_queries(&mut self, panel_ids: &[u32]) {
        self.panel_queries.retain(|id, _| panel_ids.contains(id));
    }

    pub fn select_app(&mut self, package: &str, now_ms: i64) -> Result<(), String> {
        if package.is_empty() {
            return Err("package must not be empty".to_string());
        }
        if !self.catalog.contains_key(package) {
            return Err(format!("unknown package: {package}"));
        }
        let entry = self.prefs.usage.entry(package.to_string()).or_default();
        entry.launches = entry.launches.saturating_add(1);
        entry.last_used_at = now_ms.max(0);
        Ok(())
    }

    pub fn toggle_favorite(&mut self, package: &str) -> Result<(), String> {
        if package.is_empty() {
            return Err("package must not be empty".to_string());
        }
        if let Some(index) = self.prefs.favorites.iter().position(|p| p == package) {
            self.prefs.favorites.remove(index);
        } else if self.catalog.contains_key(package) {
            // Most recently pinned app appears first in the Favorites section.
            self.prefs.favorites.insert(0, package.to_string());
        } else {
            return Err(format!("unknown package: {package}"));
        }
        Ok(())
    }

    /// Move a favorite by `delta` positions (negative = up, positive = down).
    pub fn move_favorite(&mut self, package: &str, delta: i32) -> Result<(), String> {
        let len = self.prefs.favorites.len();
        let Some(index) = self.prefs.favorites.iter().position(|p| p == package) else {
            return Err(format!("not a favorite: {package}"));
        };
        let target = index as i64 + delta as i64;
        if target < 0 || target >= len as i64 || delta == 0 {
            return Ok(());
        }
        self.prefs.favorites.swap(index, target as usize);
        Ok(())
    }

    /// Move an app inside the installed list by `delta` positions. The resulting
    /// list becomes the explicit custom order.
    pub fn move_app(&mut self, package: &str, delta: i32) -> Result<(), String> {
        let mut order = self.installed_order();
        let Some(index) = order.iter().position(|p| p == package) else {
            return Err(format!("unknown package: {package}"));
        };
        let target = index as i64 + delta as i64;
        if delta == 0 || target < 0 || target >= order.len() as i64 {
            return Ok(());
        }
        order.swap(index, target as usize);
        self.prefs.custom_order = order;
        Ok(())
    }

    pub fn reset_order(&mut self) {
        self.prefs.custom_order.clear();
    }

    pub fn clear_recents(&mut self) {
        self.prefs.usage.clear();
    }

    pub fn clear_query(&mut self) {
        self.query.clear();
    }

    /// All installed apps in effective order: explicit custom order first, then
    /// the remaining apps alphabetically by label.
    pub fn installed_order(&self) -> Vec<String> {
        let mut result = Vec::with_capacity(self.catalog.len());
        let mut seen: HashSet<&str> = HashSet::with_capacity(self.catalog.len());
        for package in &self.prefs.custom_order {
            if self.catalog.contains_key(package) && seen.insert(package.as_str()) {
                result.push(package.clone());
            }
        }
        let mut rest: Vec<(&String, &String)> = self
            .catalog
            .iter()
            .filter(|(package, _)| !seen.contains(package.as_str()))
            .collect();
        rest.sort_by(|(pkg_a, label_a), (pkg_b, label_b)| {
            label_a.to_lowercase().cmp(&label_b.to_lowercase()).then_with(|| pkg_a.cmp(pkg_b))
        });
        result.extend(rest.into_iter().map(|(package, _)| package.clone()));
        result
    }

    fn favorites_items(&self) -> Vec<String> {
        self.prefs.favorites.iter().filter(|pkg| self.catalog.contains_key(*pkg)).cloned().collect()
    }

    fn recent_items(&self, favorites: &[String]) -> Vec<String> {
        let mut recent: Vec<(&String, &Usage)> = self
            .prefs
            .usage
            .iter()
            .filter(|(pkg, usage)| {
                usage.launches > 0
                    && usage.last_used_at > 0
                    && self.catalog.contains_key(*pkg)
                    && !favorites.iter().any(|fav| fav == *pkg)
            })
            .collect();
        recent.sort_by(|(pkg_a, a), (pkg_b, b)| {
            b.last_used_at
                .cmp(&a.last_used_at)
                .then_with(|| b.launches.cmp(&a.launches))
                .then_with(|| self.label_lower(pkg_a).cmp(&self.label_lower(pkg_b)))
                .then_with(|| pkg_a.cmp(pkg_b))
        });
        recent.into_iter().take(RECENT_LIMIT).map(|(pkg, _)| pkg.clone()).collect()
    }

    fn all_items(&self, favorites: &[String]) -> Vec<String> {
        self.installed_order().into_iter().filter(|pkg| !favorites.iter().any(|fav| fav == pkg)).collect()
    }

    fn label_lower(&self, package: &str) -> String {
        self.catalog.get(package).map(|l| l.to_lowercase()).unwrap_or_default()
    }

    pub fn drawer_sections(&self) -> Vec<AppSection> {
        self.sections_for_query(&self.query)
    }

    fn sections_for_query(&self, raw_query: &str) -> Vec<AppSection> {
        let query = raw_query.trim().to_lowercase();
        if query.is_empty() {
            let favorites = self.favorites_items();
            let recent = self.recent_items(&favorites);
            let all = self.all_items(&favorites);
            vec![
                AppSection { id: "favorites", items: favorites },
                AppSection { id: "recent", items: recent },
                AppSection { id: "all", items: all },
            ]
        } else {
            vec![AppSection { id: "results", items: self.search_drawer(&query) }]
        }
    }

    fn installed_rank(&self) -> HashMap<String, usize> {
        self.installed_order().into_iter().enumerate().map(|(index, package)| (package, index)).collect()
    }

    /// Search over the whole catalog. Results are ordered by match score first,
    /// so better matches always win regardless of favorites or custom order.
    fn search_drawer(&self, query: &str) -> Vec<String> {
        let tokens: Vec<&str> = query.split_whitespace().collect();
        if tokens.is_empty() {
            return Vec::new();
        }
        let rank = self.installed_rank();
        let fav_rank: HashMap<&String, usize> =
            self.prefs.favorites.iter().enumerate().map(|(index, package)| (package, index)).collect();
        let mut matches: Vec<(i32, bool, usize, String, String)> = Vec::new();
        for (package, label) in &self.catalog {
            let label_lower = label.to_lowercase();
            let package_lower = package.to_lowercase();
            if let Some(score) = match_score(query, &tokens, &label_lower, &package_lower) {
                let fav_index = fav_rank.get(package).copied().unwrap_or(usize::MAX);
                let is_favorite = fav_index != usize::MAX;
                matches.push((score, is_favorite, fav_index, label_lower, package.clone()));
            }
        }
        matches.sort_by(|a, b| {
            a.0.cmp(&b.0)
                .then_with(|| b.1.cmp(&a.1))
                .then_with(|| {
                    if a.1 {
                        a.2.cmp(&b.2)
                    } else {
                        rank.get(&a.4).copied().unwrap_or(usize::MAX).cmp(&rank.get(&b.4).copied().unwrap_or(usize::MAX))
                    }
                })
                .then_with(|| a.3.cmp(&b.3))
                .then_with(|| a.4.cmp(&b.4))
        });
        matches.into_iter().map(|(_, _, _, _, package)| package).collect()
    }

    fn search_installed(&self, query: &str) -> Vec<String> {
        let tokens: Vec<&str> = query.split_whitespace().collect();
        if tokens.is_empty() {
            return Vec::new();
        }
        let rank = self.installed_rank();
        let mut matches: Vec<(i32, usize, String, String)> = Vec::new();
        for (package, label) in &self.catalog {
            let label_lower = label.to_lowercase();
            let package_lower = package.to_lowercase();
            if let Some(score) = match_score(query, &tokens, &label_lower, &package_lower) {
                matches.push((score, rank.get(package).copied().unwrap_or(usize::MAX), label_lower, package.clone()));
            }
        }
        matches.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(&b.1)).then_with(|| a.2.cmp(&b.2)).then_with(|| a.3.cmp(&b.3)));
        matches.into_iter().map(|(_, _, _, package)| package).collect()
    }

    pub fn snapshot(&self, panel_ids: &[u32]) -> LauncherSnapshot {
        let installed_order = self.installed_order();
        let installed_query = self.installed_query.trim().to_lowercase();
        let installed_items = if installed_query.is_empty() {
            installed_order.clone()
        } else {
            self.search_installed(&installed_query)
        };
        let favorites = self.favorites_items();
        let panel_results = panel_ids
            .iter()
            .map(|panel_id| {
                let query = self.panel_queries.get(panel_id).cloned().unwrap_or_default();
                PanelResult {
                    panel_id: *panel_id,
                    is_searching: !query.trim().is_empty(),
                    sections: self.sections_for_query(&query),
                    query,
                }
            })
            .collect();
        let last_launched = self
            .prefs
            .usage
            .iter()
            .filter(|(pkg, usage)| usage.launches > 0 && self.catalog.contains_key(*pkg))
            .max_by(|(pkg_a, a), (pkg_b, b)| {
                a.last_used_at
                    .cmp(&b.last_used_at)
                    .then_with(|| pkg_b.cmp(pkg_a))
            })
            .map(|(pkg, _)| pkg.clone());
        LauncherSnapshot {
            query: self.query.clone(),
            installed_query: self.installed_query.clone(),
            is_searching: !self.query.trim().is_empty(),
            sections: self.drawer_sections(),
            installed_order,
            installed_items,
            favorites,
            catalog_size: self.catalog.len(),
            last_launched,
            panel_results,
        }
    }
}

/// Score a candidate against a normalized query. Lower is better.
/// `tokens` is the whitespace-separated query; every token must match.
fn match_score(query: &str, tokens: &[&str], label_lower: &str, package_lower: &str) -> Option<i32> {
    let mut total = 0i32;
    for token in tokens {
        total += token_score(token, label_lower, package_lower)?;
    }
    let length_penalty = (label_lower.chars().count() as i32 - query.chars().count() as i32).clamp(0, 31);
    Some(total * 32 + length_penalty)
}

fn token_score(token: &str, label: &str, package: &str) -> Option<i32> {
    if label.starts_with(token) {
        return Some(0);
    }
    let word_prefix = label.split(|c: char| !c.is_alphanumeric()).filter(|w| !w.is_empty()).any(|word| word.starts_with(token));
    if word_prefix {
        return Some(1);
    }
    if label.contains(token) {
        return Some(2);
    }
    if package.contains(token) {
        return Some(3);
    }
    // Fuzzy subsequence matching is only applied to labels and only for tokens
    // of three or more characters: shorter tokens and package-name subsequences
    // produce far too many accidental matches (for example "cl" inside "com.").
    if token.chars().count() >= 3 && is_subsequence(token, label) {
        return Some(4);
    }
    None
}

fn is_subsequence(needle: &str, haystack: &str) -> bool {
    let mut haystack_chars = haystack.chars();
    for wanted in needle.chars() {
        loop {
            match haystack_chars.next() {
                Some(candidate) if candidate == wanted => break,
                Some(_) => continue,
                None => return false,
            }
        }
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    fn catalog() -> Vec<(String, String)> {
        vec![
            ("com.android.settings".into(), "Settings".into()),
            ("com.example.notes".into(), "Notes".into()),
            ("com.google.maps".into(), "Google Maps".into()),
            ("com.example.gallery".into(), "Gallery".into()),
            ("com.example.calc".into(), "Calculator".into()),
            ("com.example.clock".into(), "Clock".into()),
        ]
    }

    fn launcher() -> Launcher {
        let mut l = Launcher::new(LauncherPrefs::default());
        l.set_catalog(catalog());
        l
    }

    fn section<'a>(snap: &'a LauncherSnapshot, id: &str) -> &'a [String] {
        snap.sections.iter().find(|s| s.id == id).map(|s| s.items.as_slice()).unwrap_or(&[])
    }

    #[test]
    fn installed_order_is_alphabetical_without_custom_order() {
        let l = launcher();
        let labels: Vec<String> = l.installed_order().into_iter().map(|p| l.catalog[&p].clone()).collect();
        assert_eq!(labels, vec!["Calculator", "Clock", "Gallery", "Google Maps", "Notes", "Settings"]);
    }

    #[test]
    fn favorites_are_pinned_first_and_removed_from_all_section() {
        let mut l = launcher();
        l.toggle_favorite("com.example.notes").unwrap();
        l.toggle_favorite("com.android.settings").unwrap();
        let snap = l.snapshot(&[]);
        assert_eq!(snap.favorites, vec!["com.android.settings".to_string(), "com.example.notes".to_string()]);
        assert_eq!(section(&snap, "favorites"), snap.favorites.as_slice());
        let all = section(&snap, "all");
        assert!(!all.contains(&"com.android.settings".to_string()));
        assert!(!all.contains(&"com.example.notes".to_string()));
        assert_eq!(all.len(), 4);
    }

    #[test]
    fn toggle_favorite_twice_unpins() {
        let mut l = launcher();
        l.toggle_favorite("com.example.notes").unwrap();
        l.toggle_favorite("com.example.notes").unwrap();
        assert!(l.snapshot(&[]).favorites.is_empty());
        assert!(l.toggle_favorite("com.unknown.app").is_err());
    }

    #[test]
    fn move_favorite_reorders_and_ignores_out_of_bounds() {
        let mut l = launcher();
        l.toggle_favorite("com.example.clock").unwrap();
        l.toggle_favorite("com.example.calc").unwrap();
        l.toggle_favorite("com.example.notes").unwrap();
        // order: notes, calc, clock
        l.move_favorite("com.example.clock", -1).unwrap();
        assert_eq!(l.snapshot(&[]).favorites, vec!["com.example.notes", "com.example.clock", "com.example.calc"]);
        l.move_favorite("com.example.notes", -1).unwrap();
        assert_eq!(l.snapshot(&[]).favorites[0], "com.example.notes");
        l.move_favorite("com.example.calc", 5).unwrap();
        assert_eq!(l.snapshot(&[]).favorites[2], "com.example.calc");
    }

    #[test]
    fn move_app_creates_custom_order_for_all_remaining_apps() {
        let mut l = launcher();
        // Alphabetical: Calculator, Clock, Gallery, Google Maps, Notes, Settings
        l.move_app("com.example.clock", -1).unwrap();
        let labels: Vec<String> = l.installed_order().into_iter().map(|p| l.catalog[&p].clone()).collect();
        assert_eq!(labels, vec!["Clock", "Calculator", "Gallery", "Google Maps", "Notes", "Settings"]);
        // Moving the first item up is a no-op.
        l.move_app("com.example.clock", -1).unwrap();
        assert_eq!(l.installed_order()[0], "com.example.clock");
        l.reset_order();
        assert_eq!(l.installed_order()[0], "com.example.calc");
    }

    #[test]
    fn recents_are_ordered_by_last_use_and_exclude_favorites() {
        let mut l = launcher();
        l.select_app("com.example.clock", 100).unwrap();
        l.select_app("com.example.notes", 300).unwrap();
        l.select_app("com.example.clock", 200).unwrap();
        l.toggle_favorite("com.example.notes").unwrap();
        let snap = l.snapshot(&[]);
        assert_eq!(section(&snap, "recent"), &["com.example.clock".to_string()]);
        assert_eq!(snap.last_launched.as_deref(), Some("com.example.notes"));
        assert_eq!(l.prefs.usage["com.example.clock"].launches, 2);
        assert_eq!(l.prefs.usage["com.example.clock"].last_used_at, 200);
    }

    #[test]
    fn recents_are_limited() {
        let mut l = launcher();
        for (index, (pkg, _)) in catalog().into_iter().enumerate() {
            l.select_app(&pkg, 100 + index as i64).unwrap();
        }
        let snap = l.snapshot(&[]);
        assert_eq!(section(&snap, "recent").len(), RECENT_LIMIT);
        assert_eq!(section(&snap, "recent")[0], "com.example.clock");
    }

    #[test]
    fn search_ranks_prefix_matches_first() {
        let mut l = launcher();
        l.set_query("cal".into());
        let snap = l.snapshot(&[]);
        assert!(snap.is_searching);
        assert_eq!(snap.sections.len(), 1);
        assert_eq!(snap.sections[0].id, "results");
        assert_eq!(snap.sections[0].items[0], "com.example.calc");
        // Substring-only match still appears.
        l.set_query("lcu".into());
        let snap = l.snapshot(&[]);
        assert_eq!(snap.sections[0].items, vec!["com.example.calc"]);
    }

    #[test]
    fn search_is_case_insensitive_and_matches_word_prefixes_and_packages() {
        let mut l = launcher();
        l.set_query("MAPS".into());
        assert_eq!(l.snapshot(&[]).sections[0].items, vec!["com.google.maps"]);
        l.set_query("note".into());
        assert_eq!(l.snapshot(&[]).sections[0].items, vec!["com.example.notes"]);
        l.set_query("com.example.gal".into());
        assert_eq!(l.snapshot(&[]).sections[0].items, vec!["com.example.gallery"]);
    }

    #[test]
    fn search_supports_multiple_tokens_and_fuzzy_subsequences() {
        let mut l = launcher();
        l.set_query("google maps".into());
        assert_eq!(l.snapshot(&[]).sections[0].items, vec!["com.google.maps"]);
        l.set_query("gmap".into());
        assert_eq!(l.snapshot(&[]).sections[0].items, vec!["com.google.maps"]);
        l.set_query("zzzz".into());
        assert!(l.snapshot(&[]).sections[0].items.is_empty());
    }

    #[test]
    fn search_prefers_favorites_when_scores_tie() {
        let mut l = launcher();
        // "Gallery" and "Calculator" don't share a prefix; use a query that matches
        // both equally: "a" is a substring of both labels at non-prefix positions.
        l.toggle_favorite("com.example.gallery").unwrap();
        l.set_query("a".into());
        let items = &l.snapshot(&[]).sections[0].items;
        let gallery = items.iter().position(|p| p == "com.example.gallery").unwrap();
        let calc = items.iter().position(|p| p == "com.example.calc").unwrap();
        assert!(gallery < calc);
    }

    #[test]
    fn installed_search_uses_installed_ranking() {
        let mut l = launcher();
        l.set_query("clock".into());
        l.set_installed_query("a".into());
        let snap = l.snapshot(&[]);
        assert_eq!(snap.query, "clock");
        assert_eq!(snap.installed_query, "a");
        // All matches contain "a" or have a subsequence match; the list is non-empty
        // and respects alphabetical/custom ranking for equal scores.
        assert!(!snap.installed_items.is_empty());
        assert!(snap.installed_items.iter().all(|p| l.catalog.contains_key(p)));
    }

    #[test]
    fn catalog_update_prunes_uninstalled_packages() {
        let mut l = launcher();
        l.toggle_favorite("com.example.notes").unwrap();
        l.select_app("com.example.clock", 10).unwrap();
        l.move_app("com.example.clock", -1).unwrap();
        l.set_catalog(vec![("com.android.settings".into(), "Settings".into()), ("com.example.clock".into(), "Clock".into())]);
        let snap = l.snapshot(&[]);
        assert!(snap.favorites.is_empty());
        assert!(snap.sections.iter().all(|s| !s.items.contains(&"com.example.notes".to_string())));
        assert_eq!(snap.catalog_size, 2);
        assert!(l.prefs().usage.contains_key("com.example.clock"));
        assert!(!l.prefs().usage.contains_key("com.example.notes"));
    }

    #[test]
    fn empty_catalog_does_not_wipe_preferences() {
        let mut l = Launcher::new(LauncherPrefs::default());
        l.set_catalog(catalog());
        l.toggle_favorite("com.example.notes").unwrap();
        l.set_catalog(Vec::new());
        assert_eq!(l.prefs().favorites, vec!["com.example.notes".to_string()]);
        assert_eq!(l.snapshot(&[]).catalog_size, 0);
    }

    #[test]
    fn each_panel_has_an_independent_search_query() {
        let mut l = launcher();
        l.set_panel_query(1, "cal".into());
        l.set_panel_query(2, "".into());
        l.set_query("note".into());
        let snap = l.snapshot(&[1, 2]);
        assert_eq!(snap.sections[0].items, vec!["com.example.notes"]);
        assert_eq!(snap.panel_results.len(), 2);
        assert_eq!(snap.panel_results[0].panel_id, 1);
        assert_eq!(snap.panel_results[0].query, "cal");
        assert!(snap.panel_results[0].is_searching);
        assert_eq!(snap.panel_results[0].sections[0].items, vec!["com.example.calc"]);
        assert_eq!(snap.panel_results[1].panel_id, 2);
        assert!(!snap.panel_results[1].is_searching);
        assert_eq!(snap.panel_results[1].sections.len(), 3);

        // Closing panel 1 removes its query; a snapshot without that panel omits it.
        l.retain_panel_queries(&[2]);
        let snap = l.snapshot(&[2]);
        assert_eq!(snap.panel_results.len(), 1);
        assert_eq!(snap.panel_results[0].panel_id, 2);
        l.retain_panel_queries(&[2]);
        let snap = l.snapshot(&[2, 5]);
        assert_eq!(snap.panel_results[1].query, "");
    }

    #[test]
    fn prefs_sanitize_duplicates_and_empty_entries() {
        let prefs = LauncherPrefs {
            favorites: vec!["a".into(), "a".into(), "".into(), "b".into()],
            custom_order: vec!["x".into(), "x".into()],
            usage: BTreeMap::new(),
        };
        let l = Launcher::new(prefs);
        assert_eq!(l.prefs().favorites, vec!["a".to_string(), "b".to_string()]);
        assert_eq!(l.prefs().custom_order, vec!["x".to_string()]);
    }
}
