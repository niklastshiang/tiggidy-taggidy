//! Which files are the same song (SPEC-duplicates rules 1 to 8), over songs made up here. The
//! fingerprints are numbers: what real sound gives is `duplicates_sound.rs`.

use tiggidy_core::duplicates::sound::pack;
use tiggidy_core::duplicates::{DuplicateGroup, DuplicateSong, KeptPair, Sound, find_duplicates};
use tiggidy_core::quality::Light;
use tiggidy_core::tags::Codec;

/// A fingerprint no other `seed` is like.
fn print(seed: u32) -> Vec<u32> {
    let mut state = seed.wrapping_mul(0x9E37_79B9) | 1;
    (0..200)
        .map(|_| {
            state ^= state << 13;
            state ^= state >> 17;
            state ^= state << 5;
            state
        })
        .collect()
}

fn heard(seed: u32) -> Sound {
    Sound::Print {
        bytes: pack(&print(seed)),
    }
}

/// "Papierboote" by Lina Falter as an MP3, sounding like every other of these.
fn song(id: &str) -> DuplicateSong {
    DuplicateSong {
        id: id.to_owned(),
        title: Some("Papierboote".to_owned()),
        artist: Some("Lina Falter".to_owned()),
        album: Some("Randnotizen".to_owned()),
        file_name: format!("{id}.mp3"),
        duration_ms: 222_000,
        explicit: false,
        codec: Codec::Mp3,
        bitrate_kbps: Some(320),
        light: Light::Green,
        items: 8,
        sound: heard(1),
    }
}

fn titled(id: &str, title: &str) -> DuplicateSong {
    DuplicateSong {
        title: Some(title.to_owned()),
        ..song(id)
    }
}

fn find(songs: &[DuplicateSong]) -> Vec<DuplicateGroup> {
    find_duplicates(songs, &[])
}

fn are_duplicates(a: DuplicateSong, b: DuplicateSong) -> bool {
    let there = find(&[a.clone(), b.clone()]).len();
    assert_eq!(there, find(&[b, a]).len(), "the order changes nothing");
    there == 1
}

fn recommended(a: DuplicateSong, b: DuplicateSong) -> Option<String> {
    let groups = find(&[a, b]);
    assert_eq!(groups.len(), 1);
    groups[0].recommended.clone()
}

#[test]
fn two_files_of_one_song_are_a_group_whatever_their_names_say() {
    let nameless = DuplicateSong {
        title: None,
        artist: None,
        album: None,
        file_name: "track07_final.mp3".to_owned(),
        ..song("b")
    };
    let groups = find(&[song("a"), nameless.clone(), titled("c", "Another name")]);
    assert_eq!(groups.len(), 1);
    assert_eq!(groups[0].ids, ["a", "b", "c"]);
    assert!(groups[0].sound_compared);
    assert!(!groups[0].other_albums);
    assert_eq!(find(&[song("a")]).len(), 0);
    assert_eq!(find(&[]).len(), 0);
}

#[test]
fn another_sound_is_another_song_under_the_same_name() {
    let other = DuplicateSong {
        sound: heard(2),
        ..song("b")
    };
    assert!(!are_duplicates(song("a"), other));
}

#[test]
fn lengths_may_differ_by_two_seconds() {
    let of = |duration_ms| DuplicateSong {
        duration_ms,
        ..song("b")
    };
    assert!(are_duplicates(song("a"), of(224_000)));
    assert!(!are_duplicates(song("a"), of(224_001)));
    // The first and the last of three are too far apart to be in one group.
    let groups = find(&[of(222_000), song("a"), of(225_000)]);
    assert_eq!(groups.len(), 1);
    let chain = [
        DuplicateSong {
            duration_ms: 220_500,
            ..song("x")
        },
        song("y"),
        DuplicateSong {
            duration_ms: 223_500,
            ..song("z")
        },
    ];
    assert_eq!(find(&chain)[0].ids, ["x", "y"]);
}

#[test]
fn another_version_is_never_a_duplicate() {
    for title in [
        "Papierboote (Live)",
        "Papierboote - Live in Hamburg",
        "Papierboote (Akustik)",
        "Papierboote [Demo]",
        "Papierboote (Instrumental)",
        "Papierboote (Karaoke Version)",
        "Papierboote (Remix)",
        "Papierboote (Radio Edit)",
        "Papierboote (Extended Mix)",
        "Papierboote (Sped Up)",
        "Papierboote (slowed + reverb)",
        "Papierboote (2024 Remaster)",
        "Papierboote (Berlin)",
        "Papierboote live",
    ] {
        assert!(!are_duplicates(song("a"), titled("b", title)), "{title}");
        assert!(
            are_duplicates(titled("a", title), titled("b", title)),
            "{title}"
        );
    }
}

#[test]
fn the_album_and_the_file_name_name_a_version_too() {
    let on = |album: &str| DuplicateSong {
        album: Some(album.to_owned()),
        ..song("b")
    };
    assert!(!are_duplicates(song("a"), on("Randnotizen (Remastered)")));
    assert!(!are_duplicates(
        on("Randnotizen (2009 Remaster)"),
        DuplicateSong {
            id: "c".to_owned(),
            ..on("Randnotizen (2023 Remaster)")
        }
    ));
    assert!(!are_duplicates(song("a"), on("Live im Hafen")));
    assert!(are_duplicates(
        song("a"),
        on("Randnotizen (Deluxe Edition)")
    ));
    let named = |file_name: &str| DuplicateSong {
        file_name: file_name.to_owned(),
        ..song("b")
    };
    assert!(!are_duplicates(song("a"), named("papierboote_live.mp3")));
    assert!(!are_duplicates(song("a"), named("Papierboote (Remix).mp3")));
    assert!(are_duplicates(song("a"), named("03 Papierboote.mp3")));
}

#[test]
fn what_a_download_adds_to_the_title_and_a_guest_are_no_version() {
    assert!(are_duplicates(
        song("a"),
        titled("b", "Papierboote (Official Video)")
    ));
    assert!(are_duplicates(
        song("a"),
        titled("b", "Papierboote (feat. Mira Sund)")
    ));
}

#[test]
fn an_explicit_song_is_not_its_clean_version() {
    let explicit = DuplicateSong {
        explicit: true,
        ..song("b")
    };
    assert!(!are_duplicates(song("a"), explicit));
}

#[test]
fn a_file_that_cannot_be_heard_is_compared_by_its_names_and_nothing_is_recommended() {
    let opus = DuplicateSong {
        codec: Codec::Opus,
        sound: Sound::None,
        items: 2,
        ..song("b")
    };
    let groups = find(&[song("a"), opus.clone()]);
    assert_eq!(groups.len(), 1);
    assert!(!groups[0].sound_compared);
    assert_eq!(groups[0].recommended, None);
    for other in [
        DuplicateSong {
            title: Some("Kanten".to_owned()),
            ..opus.clone()
        },
        DuplicateSong {
            artist: Some("Oskar Wehn".to_owned()),
            ..opus.clone()
        },
        DuplicateSong {
            artist: None,
            ..opus.clone()
        },
        DuplicateSong {
            title: None,
            ..opus.clone()
        },
    ] {
        assert!(!are_duplicates(song("a"), other));
    }
    let nameless = |id: &str| DuplicateSong {
        id: id.to_owned(),
        title: None,
        artist: None,
        ..opus.clone()
    };
    assert!(!are_duplicates(nameless("a"), nameless("b")));
}

#[test]
fn a_file_nobody_listened_to_yet_waits() {
    let new = DuplicateSong {
        sound: Sound::NotYet,
        ..song("b")
    };
    assert!(!are_duplicates(song("a"), new));
}

#[test]
fn a_kept_fingerprint_that_is_broken_is_none() {
    for bytes in [vec![], vec![1, 2, 3]] {
        let broken = DuplicateSong {
            title: Some("Kanten".to_owned()),
            sound: Sound::Print { bytes },
            ..song("b")
        };
        assert!(!are_duplicates(song("a"), broken));
    }
}

#[test]
fn a_pair_the_owner_keeps_is_not_shown_again() {
    let kept = |a: &str, b: &str| KeptPair {
        a: a.to_owned(),
        b: b.to_owned(),
    };
    let two = [song("a"), song("b")];
    assert_eq!(find_duplicates(&two, &[kept("a", "b")]).len(), 0);
    assert_eq!(find_duplicates(&two, &[kept("b", "a")]).len(), 0);
    // A third file of the song is asked about again, beside one of the two.
    let three = [song("a"), song("b"), song("c")];
    let groups = find_duplicates(&three, &[kept("a", "b")]);
    assert_eq!(groups.len(), 1);
    assert_eq!(groups[0].ids, ["a", "c"]);
}

#[test]
fn on_two_albums_nothing_is_recommended() {
    let single = DuplicateSong {
        album: Some("Papierboote - Single".to_owned()),
        items: 3,
        ..song("b")
    };
    let groups = find(&[song("a"), single]);
    assert!(groups[0].other_albums);
    assert_eq!(groups[0].recommended, None);
}

#[test]
fn the_better_file_is_recommended() {
    let flac = |light| DuplicateSong {
        codec: Codec::Flac,
        bitrate_kbps: Some(900),
        items: 2,
        light,
        ..song("flac")
    };
    // Lossless before lossy, unless the light says that it is only a dressed-up MP3.
    assert_eq!(
        recommended(song("a"), flac(Light::Green)).as_deref(),
        Some("flac")
    );
    assert_eq!(
        recommended(song("a"), flac(Light::Red)).as_deref(),
        Some("a")
    );
    let mp3 = |kbps, items| DuplicateSong {
        bitrate_kbps: Some(kbps),
        items,
        ..song("b")
    };
    assert_eq!(recommended(song("a"), mp3(192, 11)).as_deref(), Some("a"));
    // About the same bitrate: the one that has more of the bar.
    assert_eq!(recommended(song("a"), mp3(300, 11)).as_deref(), Some("b"));
    assert_eq!(recommended(song("a"), mp3(320, 8)), None);
    // Bitrates of two codecs say nothing beside each other.
    let aac = DuplicateSong {
        codec: Codec::Aac,
        ..mp3(256, 9)
    };
    assert_eq!(recommended(song("a"), aac).as_deref(), Some("b"));
}

#[test]
fn groups_come_in_the_order_the_songs_were_given() {
    let other = |id: &str| DuplicateSong {
        title: Some("Kanten".to_owned()),
        duration_ms: 100_000,
        sound: heard(3),
        ..song(id)
    };
    let groups = find(&[song("a"), other("k"), song("b"), other("l")]);
    let ids: Vec<Vec<String>> = groups.into_iter().map(|group| group.ids).collect();
    assert_eq!(ids, [["a", "b"], ["k", "l"]]);
}
