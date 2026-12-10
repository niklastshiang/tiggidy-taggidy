//! The name table (SPEC-genre-mood 5): for each of the 400 styles of MAEST, whether the app writes
//! a genre for it, and which; which genres of `MusicBrainz` the owner's music adds; and the names
//! that are never taken from any source. The table is `names.tsv`, written by
//! `spikes/genre-mood/names.py` (the same script that wrote the proposal the owner approved on
//! 2026-12-10), and read here once. The top categories are not in it: their one list is
//! `tags::top_categories`.
//!
//! One line is `style`, the model's style (`Parent---Name`), its kind (`genre`, `top` or `none`)
//! and the name, with tabs between; `added` and `never` a name each. Lines that start with `#`
//! are comments.

use std::collections::{HashMap, HashSet};
use std::sync::OnceLock;

use super::hear::{GenreError, choose_genres};

const DATA: &str = include_str!("names.tsv");

/// What the table says of one style.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Kind {
    /// A genre, with the one name the app writes for it.
    Genre(&'static str),
    /// A top category, never written; the name that was found to be one.
    Top(&'static str),
    /// No genre to write.
    None,
}

/// One style of the model.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Style {
    /// The model's name: the group and the style, `Rock---Punk`.
    pub style: &'static str,
    pub kind: Kind,
}

struct Table {
    styles: Vec<Style>,
    added: Vec<&'static str>,
    never: Vec<&'static str>,
    never_keys: HashSet<String>,
    /// The table's spelling of every genre it writes or adds, by its key.
    spelt: HashMap<String, &'static str>,
}

/// Reads `names.tsv`.
fn table() -> &'static Table {
    static TABLE: OnceLock<Table> = OnceLock::new();
    TABLE.get_or_init(|| parse(DATA))
}

/// Reads the text of a table.
///
/// # Panics
///
/// When it is not in the form above: it is part of the build, and a test reads it.
fn parse(data: &'static str) -> Table {
    let (mut styles, mut added, mut never) = (Vec::new(), Vec::new(), Vec::new());
    for line in data.lines().filter(|line| !line.starts_with('#')) {
        let fields: Vec<&'static str> = line.split('\t').collect();
        let field = |at: usize| fields.get(at).copied().unwrap_or_default();
        let named = |at: usize| {
            let name = field(at);
            assert!(!name.trim().is_empty(), "names.tsv: an empty name: {line}");
            name
        };
        match field(0) {
            "style" => styles.push(Style {
                style: field(1),
                kind: match field(2) {
                    "genre" => Kind::Genre(named(3)),
                    "top" => Kind::Top(named(3)),
                    "none" => Kind::None,
                    other => panic!("names.tsv: a style of kind {other:?}"),
                },
            }),
            "added" => added.push(named(1)),
            "never" => never.push(named(1)),
            _ => panic!("names.tsv: a line that is none of style, added, never: {line}"),
        }
    }
    let written = styles.iter().filter_map(|row| match row.kind {
        Kind::Genre(name) => Some(name),
        Kind::Top(_) | Kind::None => None,
    });
    let spelt = written
        .chain(added.iter().copied())
        .map(|name| (key(name), name))
        .collect();
    let never_keys = never.iter().map(|name| key(name)).collect();
    Table {
        styles,
        added,
        never,
        never_keys,
        spelt,
    }
}

/// The 400 styles of the model, in its order.
#[must_use]
pub fn styles() -> &'static [Style] {
    &table().styles
}

/// The genres of the owner's music that `MusicBrainz` has and the model has not.
#[must_use]
pub fn added() -> &'static [&'static str] {
    &table().added
}

/// The names that are never taken from any source.
#[must_use]
pub fn never() -> &'static [&'static str] {
    &table().never
}

/// What two spellings of one genre have in common: lower case, every run of characters that are
/// no letters or digits one space, "&" and "n" as "and".
#[must_use]
pub fn key(name: &str) -> String {
    let spaced = name
        .to_lowercase()
        .replace('&', " and ")
        .replace(" n ", " and ");
    spaced
        .split(|c: char| !(c.is_alphanumeric() || c == '_'))
        .filter(|word| !word.is_empty())
        .collect::<Vec<_>>()
        .join(" ")
}

/// The table's spelling of a genre `MusicBrainz` names, when the table writes it or adds it.
#[must_use]
pub fn spelling_of(name: &str) -> Option<&'static str> {
    table().spelt.get(&key(name)).copied()
}

/// Whether `name` is one that is never taken.
#[must_use]
pub fn is_never(name: &str) -> bool {
    table().never_keys.contains(&key(name))
}

/// The one to three names of what MAEST heard (rule 4): `scores` are its 400, in the model's
/// order. A style that is none or a top category is passed over, so the next is taken. Styles that
/// stand for one name (Gangsta and Thug Rap) count by the best of them, as `choose.py` does.
///
/// # Errors
///
/// `Model` when there are not 400 scores.
pub fn name_styles(scores: &[f32]) -> Result<Vec<String>, GenreError> {
    let styles = styles();
    if scores.len() != styles.len() {
        return Err(GenreError::Model(format!(
            "{} scores, and the table has {} styles",
            scores.len(),
            styles.len()
        )));
    }
    let mut best: Vec<(&'static str, f32)> = Vec::new();
    for (row, score) in styles.iter().zip(scores) {
        let Kind::Genre(name) = row.kind else {
            continue;
        };
        match best.iter_mut().find(|(known, _)| *known == name) {
            Some(known) => known.1 = known.1.max(*score),
            None => best.push((name, *score)),
        }
    }
    Ok(choose_genres(best).into_iter().map(str::to_owned).collect())
}

#[cfg(test)]
mod tests {
    use super::{Kind, parse};

    #[test]
    fn a_well_formed_table_is_read() {
        let table =
            parse("# c\nstyle\tA---B\tgenre\tBee\nstyle\tA---C\tnone\t\nadded\tX\nnever\tY\n");
        assert_eq!(table.styles[0].kind, Kind::Genre("Bee"));
        assert_eq!(table.styles[1].kind, Kind::None);
        assert_eq!((table.added, table.never), (vec!["X"], vec!["Y"]));
    }

    #[test]
    #[should_panic(expected = "an empty name")]
    fn a_genre_without_a_name_is_refused() {
        parse("style\tA---B\tgenre\t\n");
    }

    #[test]
    #[should_panic(expected = "an empty name")]
    fn a_top_category_without_a_name_is_refused() {
        parse("style\tA---B\ttop\n");
    }

    #[test]
    #[should_panic(expected = "an empty name")]
    fn an_added_genre_without_a_name_is_refused() {
        parse("added\t\n");
    }

    #[test]
    #[should_panic(expected = "an empty name")]
    fn a_never_taken_name_without_a_name_is_refused() {
        parse("never\t \n");
    }
}
