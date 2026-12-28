//! Whether a song meets the owner's bar (SPEC-tags-bar): one state per chosen item.

use super::details::SongDetails;
use super::read::lyrics_done;

/// An item of the bar; the user chooses which of them count (SPEC-app-shell, settings).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, uniffi::Enum)]
pub enum BarItem {
    Title,
    Artist,
    Album,
    AlbumArtist,
    Year,
    TrackNumber,
    DiscNumber,
    Cover,
    Subgenre,
    Mood,
    Bpm,
    Loudness,
    SyncedLyrics,
    Quality,
}

/// Whether one item is met.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum ItemState {
    Met,
    Missing,
}

/// One chosen item and its state.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct ItemCheck {
    pub item: BarItem,
    pub state: ItemState,
}

/// The bar for one song: the chosen items in the order given, and whether all are met.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct BarResult {
    pub items: Vec<ItemCheck>,
    pub meets: bool,
}

/// How far the sides may differ, in percent of the longer one (decision 4a).
const COVER_MAX_SKEW_PERCENT: u64 = 2;

/// Genres that are only a top category (decision 3a): the 15 of Essentia's Discogs400 taxonomy
/// (read on 2026-12-02 from <https://essentia.upf.edu/models.html>), a few broad names, and from
/// release 5 the names that the genre models and the tag databases also use and the categories'
/// names in German and Russian (SPEC-tags-bar), in lower case.
const TOP_CATEGORIES: [&str; 54] = [
    "blues",
    "brass & military",
    "children's",
    "classical",
    "electronic",
    "folk, world, & country",
    "funk / soul",
    "hip hop",
    "jazz",
    "latin",
    "non-music",
    "pop",
    "reggae",
    "rock",
    "stage & screen",
    "dance",
    "electronica",
    "rap",
    "r&b",
    "metal",
    "alternative",
    "indie",
    "edm",
    "hip-hop",
    "rap/hip hop",
    "folk",
    "country",
    "soul",
    "funk",
    "elektronisch",
    "elektronische musik",
    "klassik",
    "klassische musik",
    "volksmusik und country",
    "электронная музыка",
    "электроника",
    "рок",
    "поп",
    "поп-музыка",
    "хип-хоп",
    "рэп",
    "классика",
    "классическая музыка",
    "джаз",
    "блюз",
    "метал",
    "регги",
    "танцевальная музыка",
    "фолк",
    "кантри",
    "соул",
    "фанк",
    "альтернатива",
    "инди",
];

/// The names that are only a top category, in lower case: the one list, which `genre_mood`'s name
/// table is held against (SPEC-genre-mood 5).
#[must_use]
pub fn top_categories() -> &'static [&'static str] {
    &TOP_CATEGORIES
}

/// Whether `name`, in any case and spacing, is a top category and so never written as a genre.
#[must_use]
pub fn is_top_category(name: &str) -> bool {
    TOP_CATEGORIES.contains(&normalise(name).as_str())
}

/// Checks the chosen `items` against a song's details; `quality_met` is `quality`'s answer
/// (green or yellow), passed in so that `tags` does not depend on `quality`. `cover_min_px` is
/// the shorter side a cover needs, in pixels (the owner's setting, SPEC-tags-bar).
#[must_use]
pub fn check_bar(
    details: &SongDetails,
    quality_met: bool,
    items: &[BarItem],
    cover_min_px: u32,
) -> BarResult {
    let items: Vec<ItemCheck> = items
        .iter()
        .map(|&item| ItemCheck {
            item,
            state: if met(details, quality_met, item, cover_min_px) {
                ItemState::Met
            } else {
                ItemState::Missing
            },
        })
        .collect();
    let meets = items.iter().all(|check| check.state == ItemState::Met);
    BarResult { items, meets }
}

/// The items this version of the app can fill in by itself: the basic tags (`identify`), the
/// cover (`cover`), the tempo (`tempo`), the loudness (`loudness`), the genre and the mood (`genre-mood`) and synced lyrics.
#[must_use]
pub fn fillable_items() -> Vec<BarItem> {
    vec![
        BarItem::Title,
        BarItem::Artist,
        BarItem::Album,
        BarItem::AlbumArtist,
        BarItem::Year,
        BarItem::TrackNumber,
        BarItem::DiscNumber,
        BarItem::Cover,
        BarItem::Bpm,
        BarItem::Loudness,
        BarItem::Subgenre,
        BarItem::Mood,
        BarItem::SyncedLyrics,
    ]
}

fn met(details: &SongDetails, quality_met: bool, item: BarItem, cover_min_px: u32) -> bool {
    let filled = |text: Option<&String>| text.is_some_and(|t| !t.trim().is_empty());
    match item {
        BarItem::Title => filled(details.tags.title.as_ref()),
        BarItem::Artist => filled(details.tags.artist.as_ref()),
        BarItem::Album => filled(details.tags.album.as_ref()),
        BarItem::AlbumArtist => filled(details.album_artist.as_ref()),
        BarItem::Year => details.year.is_some(),
        BarItem::TrackNumber => details.track_number.is_some_and(|n| n >= 1),
        BarItem::DiscNumber => details.disc_number.is_some_and(|n| n >= 1),
        BarItem::Cover => details
            .cover
            .as_ref()
            .is_some_and(|c| cover_ok(c.width, c.height, cover_min_px)),
        BarItem::Subgenre => details.genre.as_deref().is_some_and(has_subgenre),
        BarItem::Mood => filled(details.mood.as_ref()),
        BarItem::Bpm => details.bpm.is_some_and(|bpm| bpm > 0),
        BarItem::Loudness => details.track_gain.is_some(),
        BarItem::SyncedLyrics => lyrics_done(&details.tags.lyrics, None),
        BarItem::Quality => quality_met,
    }
}

/// The shorter side at least `min_px`, the sides at most `COVER_MAX_SKEW_PERCENT` apart.
pub(crate) fn cover_ok(width: Option<u32>, height: Option<u32>, min_px: u32) -> bool {
    let (Some(width), Some(height)) = (width, height) else {
        return false;
    };
    let (short, long) = (u64::from(width.min(height)), u64::from(width.max(height)));
    short >= u64::from(min_px) && (long - short) * 100 <= COVER_MAX_SKEW_PERCENT * long
}

/// Whether one of the genre's values is more than a top category. Values are split at `\0` and
/// `;`, then at `/` and `,`, except inside the top categories that contain those characters.
fn has_subgenre(genre: &str) -> bool {
    genre_values(genre)
        .iter()
        .any(|part| !TOP_CATEGORIES.contains(&part.as_str()))
}

/// The values of a genre field, each in lower case with its spacing collapsed: split at `\0` and
/// `;`, then at `/` and `,`, except inside the top categories that contain those characters.
pub(crate) fn genre_values(genre: &str) -> Vec<String> {
    genre
        .split(['\0', ';'])
        .flat_map(|value| {
            let mut rest = normalise(value);
            for name in TOP_CATEGORIES.iter().filter(|n| n.contains(['/', ','])) {
                rest = rest.replace(name, "/");
            }
            rest.split(['/', ','])
                .map(normalise)
                .filter(|part| !part.is_empty())
                .collect::<Vec<_>>()
        })
        .collect()
}

/// Lower case, inner whitespace collapsed to one space, trimmed.
fn normalise(text: &str) -> String {
    text.split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
        .to_lowercase()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_cover_needs_the_minimum_on_its_shorter_side_and_nearly_square() {
        assert!(cover_ok(Some(1000), Some(1000), 1000));
        assert!(cover_ok(Some(3000), Some(3000), 1000));
        assert!(!cover_ok(Some(999), Some(999), 1000));
        assert!(!cover_ok(Some(999), Some(1000), 1000));
        assert!(cover_ok(Some(600), Some(600), 600));
        assert!(!cover_ok(Some(599), Some(599), 600));
        // 2 % of the longer side: 1020 - 1000 = 20 <= 20.4.
        assert!(cover_ok(Some(1000), Some(1020), 1000));
        assert!(!cover_ok(Some(1000), Some(1021), 1000));
        assert!(!cover_ok(Some(1021), Some(1000), 1000));
        assert!(!cover_ok(None, Some(1000), 1000));
        assert!(!cover_ok(Some(1000), None, 1000));
    }

    #[test]
    fn a_top_category_alone_is_no_subgenre() {
        for genre in [
            "Electronic",
            " electronic ",
            "Pop; Rock",
            "Folk, World, & Country",
            "Funk / Soul",
            "Hip  Hop",
            "R&B",
            "Electronic\0Dance",
            "",
            " ; / ",
        ] {
            assert!(!has_subgenre(genre), "{genre:?}");
        }
    }

    #[test]
    fn any_more_precise_value_is_a_subgenre() {
        for genre in [
            "Hardstyle",
            "Electronic; Hardstyle",
            "Electronic/Hardstyle",
            "Rock, Grunge",
            "Funk / Soul / Disco",
            "Folk, World, & Country, Bluegrass",
            "Electronic\0Hardstyle",
        ] {
            assert!(has_subgenre(genre), "{genre:?}");
        }
    }

    #[test]
    fn the_seven_new_english_names_alone_are_no_subgenre() {
        for name in [
            "EDM",
            "Hip-Hop",
            "Rap/Hip Hop",
            "Folk",
            "Country",
            "Soul",
            "Funk",
        ] {
            for genre in [name.to_string(), name.to_lowercase(), name.to_uppercase()] {
                assert!(!has_subgenre(&genre), "{genre:?}");
            }
        }
    }

    #[test]
    fn german_and_russian_category_names_are_no_subgenre_in_any_case() {
        for genre in [
            "Электронная музыка",
            "ЭЛЕКТРОННАЯ МУЗЫКА",
            "Электронная Музыка",
            "Рок",
            "Рок; Поп",
            "Хип-хоп",
            "Klassik",
            "KLASSIK",
            "Klassische Musik",
            "Elektronisch",
            "Volksmusik und Country",
            "Поп-музыка; Рэп",
        ] {
            assert!(!has_subgenre(genre), "{genre:?}");
        }
    }

    #[test]
    fn a_precise_genre_beside_a_new_name_is_a_subgenre() {
        for genre in [
            "Soul; Motown",
            "Рок; Hard Rock",
            "Funk; Boogie",
            "Hip-Hop/Trap",
            "хардстайл",
            "Рок; хардстайл",
            "Klassik; Barock",
        ] {
            assert!(has_subgenre(genre), "{genre:?}");
        }
    }

    #[test]
    fn rap_hip_hop_is_one_name_inside_a_longer_field() {
        assert!(has_subgenre("Rap/Hip Hop; Trap"));
        assert!(has_subgenre("Rap/Hip Hop/Trap"));
        assert!(!has_subgenre("Rap/Hip Hop; Dance"));
        assert!(!has_subgenre("Rap/Hip Hop"));
        assert!(!has_subgenre("rap/hip hop, Rap/Hip Hop"));
    }

    #[test]
    fn the_owners_fields_that_are_only_categories_read_as_missing() {
        for genre in [
            "Folk",
            "Soul",
            "Funk; Pop; Soul",
            "Hip Hop; R&B; Soul",
            "Dance; Edm; Electronic",
            "Рок",
            "Dance; R&B; Soul",
            "Dance; Edm; Hip Hop",
            "Funk; Hip Hop; Pop",
        ] {
            assert!(!has_subgenre(genre), "{genre:?}");
        }
    }

    #[test]
    fn the_list_of_top_categories_has_54_lower_case_names_none_twice() {
        assert_eq!(TOP_CATEGORIES.len(), 54);
        for name in TOP_CATEGORIES {
            assert_eq!(name, name.to_lowercase(), "{name:?}");
        }
        let mut sorted = TOP_CATEGORIES.to_vec();
        sorted.sort_unstable();
        sorted.dedup();
        assert_eq!(sorted.len(), 54);
    }

    #[test]
    fn release_5_fills_the_basic_tags_the_cover_the_tempo_genre_mood_and_lyrics() {
        let items = fillable_items();
        assert!(items.contains(&BarItem::Cover) && items.contains(&BarItem::Title));
        assert!(items.contains(&BarItem::Bpm));
        assert!(items.contains(&BarItem::Subgenre) && items.contains(&BarItem::Mood));
        assert!(!items.contains(&BarItem::Quality));
    }
}
