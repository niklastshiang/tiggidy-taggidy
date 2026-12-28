//! `check_bar` over every item of the bar (SPEC-tags-bar, decisions 3a to 5a).

use tiggidy_core::tags::{
    BarItem, Codec, CoverInfo, FileFacts, ItemCheck, ItemState, LyricsState, SongDetails, SongTags,
    TimedLine, check_bar,
};

const ALL: [BarItem; 14] = [
    BarItem::Title,
    BarItem::Artist,
    BarItem::Album,
    BarItem::AlbumArtist,
    BarItem::Year,
    BarItem::TrackNumber,
    BarItem::DiscNumber,
    BarItem::Cover,
    BarItem::Subgenre,
    BarItem::Mood,
    BarItem::Bpm,
    BarItem::Loudness,
    BarItem::SyncedLyrics,
    BarItem::Quality,
];

fn complete() -> SongDetails {
    SongDetails {
        tags: SongTags {
            title: Some("Title".into()),
            artist: Some("Artist".into()),
            album: Some("Album".into()),
            album_artist: None,
            duration_ms: 180_000,
            lyrics: LyricsState {
                synced: Some(vec![TimedLine {
                    start_ms: Some(1000),
                    text: "one".into(),
                }]),
                plain: None,
                instrumental: false,
            },
        },
        album_artist: Some("Artist".into()),
        year: Some(2019),
        track_number: Some(1),
        genre: Some("Electronic; Hardstyle".into()),
        mood: Some("Energetic".into()),
        bpm: Some(150),
        cover: Some(CoverInfo {
            width: Some(1200),
            height: Some(1200),
            mime: Some("image/jpeg".into()),
        }),
        explicit: false,
        file: FileFacts {
            codec: Codec::Mp3,
            audio_bitrate_kbps: Some(320),
            sample_rate_hz: Some(44_100),
            bit_depth: None,
            channels: Some(2),
        },
        disc_number: Some(1),
        track_gain: Some(-652),
    }
}

/// The minimum the tests use unless a test is about the minimum itself.
const COVER_MIN: u32 = 1000;

fn state(details: &SongDetails, quality_met: bool, item: BarItem) -> ItemState {
    check_bar(details, quality_met, &[item], COVER_MIN).items[0].state
}

#[test]
fn a_complete_song_meets_every_item() {
    let result = check_bar(&complete(), true, &ALL, COVER_MIN);
    assert!(result.meets);
    assert_eq!(result.items.len(), ALL.len());
    assert!(result.items.iter().all(|c| c.state == ItemState::Met));
    let order: Vec<BarItem> = result.items.iter().map(|c| c.item).collect();
    assert_eq!(order, ALL.to_vec());
}

#[test]
fn an_empty_song_misses_every_item() {
    let mut empty = complete();
    empty.tags.title = None;
    empty.tags.artist = Some("   ".into());
    empty.tags.album = None;
    empty.tags.lyrics = LyricsState {
        synced: None,
        plain: Some("words".into()),
        instrumental: false,
    };
    empty.year = None;
    empty.track_number = Some(0);
    empty.cover = None;
    empty.genre = None;
    empty.mood = Some(String::new());
    empty.bpm = None;
    empty.album_artist = Some("  ".into());
    empty.disc_number = Some(0);
    empty.track_gain = None;
    let result = check_bar(&empty, false, &ALL, COVER_MIN);
    assert!(!result.meets);
    assert!(result.items.iter().all(|c| c.state == ItemState::Missing));
}

#[test]
fn a_bpm_of_zero_is_no_bpm() {
    let mut song = complete();
    song.bpm = Some(0);
    assert_eq!(state(&song, true, BarItem::Bpm), ItemState::Missing);
    song.bpm = Some(1);
    assert_eq!(state(&song, true, BarItem::Bpm), ItemState::Met);
}

#[test]
fn only_chosen_items_count() {
    let mut song = complete();
    song.mood = None;
    let without_mood = [BarItem::Title, BarItem::SyncedLyrics];
    let result = check_bar(&song, false, &without_mood, COVER_MIN);
    assert!(result.meets);
    assert_eq!(
        result.items,
        vec![
            ItemCheck {
                item: BarItem::Title,
                state: ItemState::Met
            },
            ItemCheck {
                item: BarItem::SyncedLyrics,
                state: ItemState::Met
            },
        ]
    );
    assert!(check_bar(&song, false, &[], COVER_MIN).meets);
}

#[test]
fn the_cover_rule() {
    let mut song = complete();
    let mut cover = |w, h| {
        song.cover = Some(CoverInfo {
            width: w,
            height: h,
            mime: None,
        });
        state(&song, true, BarItem::Cover)
    };
    assert_eq!(cover(Some(1000), Some(1000)), ItemState::Met);
    assert_eq!(cover(Some(999), Some(999)), ItemState::Missing);
    assert_eq!(cover(Some(1000), Some(1021)), ItemState::Missing);
    assert_eq!(cover(None, None), ItemState::Missing);
}

#[test]
fn the_cover_minimum_is_the_callers() {
    let mut song = complete();
    for (min, below, at) in [(600, 599, 600), (800, 799, 800), (1000, 999, 1000)] {
        for (side, expected) in [(below, ItemState::Missing), (at, ItemState::Met)] {
            song.cover = Some(CoverInfo {
                width: Some(side),
                height: Some(side),
                mime: None,
            });
            let result = check_bar(&song, true, &[BarItem::Cover], min);
            assert_eq!(result.items[0].state, expected, "{side} px, minimum {min}");
        }
    }
    // The 2 % rule does not depend on the minimum.
    song.cover = Some(CoverInfo {
        width: Some(600),
        height: Some(613),
        mime: None,
    });
    assert!(!check_bar(&song, true, &[BarItem::Cover], 600).meets);
}

#[test]
fn the_subgenre_rule() {
    let mut song = complete();
    let mut genre = |g: &str| {
        song.genre = Some(g.into());
        state(&song, true, BarItem::Subgenre)
    };
    assert_eq!(genre("Electronic"), ItemState::Missing);
    assert_eq!(genre("Folk, World, & Country"), ItemState::Missing);
    assert_eq!(genre("Hardstyle"), ItemState::Met);
}

#[test]
fn the_instrumental_marker_meets_the_lyrics_item() {
    let mut song = complete();
    song.tags.lyrics = LyricsState {
        synced: None,
        plain: None,
        instrumental: true,
    };
    assert_eq!(state(&song, true, BarItem::SyncedLyrics), ItemState::Met);
}

#[test]
fn quality_is_passed_in() {
    assert_eq!(state(&complete(), true, BarItem::Quality), ItemState::Met);
    assert_eq!(
        state(&complete(), false, BarItem::Quality),
        ItemState::Missing
    );
}

/// SPEC-more-tags 1: a gain of 0 is a gain, a song at the reference loudness.
#[test]
fn a_gain_of_zero_meets_the_loudness() {
    let mut song = complete();
    song.track_gain = Some(0);
    assert_eq!(state(&song, true, BarItem::Loudness), ItemState::Met);
}
