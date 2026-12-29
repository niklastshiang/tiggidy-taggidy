//! What happens to a song's cover (SPEC-cover rules 3 to 6 and 13, task cover-2), and reading the
//! Cover Art Archive's listing.

use tiggidy_core::cover::{
    AlbumCover, Comparison, CoverFacts, CoverStep, Fetched, OtherCover, Picture, ReleaseRef,
    StandIn, parse_listing, plan,
};

const STEP: u32 = 600;

fn square(side: u32) -> Picture {
    Picture {
        width: side,
        height: side,
        bytes: u64::from(side) * 150,
    }
}

fn release() -> ReleaseRef {
    ReleaseRef {
        group_id: "group".to_owned(),
        release_id: "release".to_owned(),
    }
}

/// A song with `current` as its cover, not recognised, nothing fetched.
fn facts(current: Option<Picture>) -> CoverFacts {
    CoverFacts {
        current,
        current_hash: current.map(|_| 0xAAAA_0000_0000_0000),
        min_side: STEP,
        max_side: Some(1200),
        kept_by_owner: false,
        release: None,
        stand_ins: Vec::new(),
        album: Vec::new(),
        comparison: None,
        fetched: None,
    }
}

fn recognised(current: Option<Picture>) -> CoverFacts {
    CoverFacts {
        release: Some(release()),
        ..facts(current)
    }
}

fn compared(mut facts: CoverFacts, right: Option<u64>, others: &[(&str, u64)]) -> CoverFacts {
    facts.comparison = Some(Comparison {
        right,
        others: others
            .iter()
            .map(|(title, hash)| OtherCover {
                group_id: format!("g-{title}"),
                title: (*title).to_owned(),
                year: Some(1999),
                hash: *hash,
            })
            .collect(),
    });
    facts
}

fn album(covers: &[(&str, &str, u32)]) -> Vec<AlbumCover> {
    covers
        .iter()
        .map(|(song, sha, side)| AlbumCover {
            song: (*song).to_owned(),
            sha256: (*sha).to_owned(),
            picture: square(*side),
            stand_in: false,
        })
        .collect()
}

/// A song recognised without a release; its cover releases and which is the same album.
fn without_release(current: Option<Picture>, releases: &[(&str, bool)]) -> CoverFacts {
    CoverFacts {
        stand_ins: releases
            .iter()
            .map(|(group, same_album)| StandIn {
                release: ReleaseRef {
                    group_id: (*group).to_owned(),
                    release_id: format!("r-{group}"),
                },
                same_album: *same_album,
            })
            .collect(),
        ..facts(current)
    }
}

fn fetch(group: &str) -> CoverStep {
    CoverStep::Fetch {
        group_id: group.to_owned(),
        release_id: format!("r-{group}"),
    }
}

const MINE: u64 = 0xAAAA_0000_0000_0000;
const OTHER: u64 = 0x5555_FFFF_0000_FFFF;

#[test]
fn a_cover_the_owner_kept_is_never_touched() {
    let mut song = recognised(Some(square(3000)));
    song.kept_by_owner = true;
    assert_eq!(plan(&song), CoverStep::Keep);
}

#[test]
fn a_recognised_song_with_a_cover_is_compared_first() {
    assert_eq!(
        plan(&recognised(Some(square(1200)))),
        CoverStep::Compare {
            group_id: "group".to_owned()
        }
    );
}

#[test]
fn a_cover_like_the_archives_is_right_and_kept() {
    let song = compared(recognised(Some(square(1200))), Some(MINE ^ 0b111), &[]);
    assert_eq!(plan(&song), CoverStep::Keep);
}

#[test]
fn a_cover_like_another_releases_is_wrong_and_replaced() {
    let song = compared(
        recognised(Some(square(1200))),
        Some(OTHER),
        &[("Hits 1999", MINE)],
    );
    assert_eq!(
        plan(&song),
        CoverStep::ReplaceWrong {
            group_id: "group".to_owned(),
            release_id: "release".to_owned(),
            was: "Hits 1999 (1999)".to_owned(),
        }
    );
}

#[test]
fn a_wrong_cover_stays_when_the_archive_has_none_for_the_right_release() {
    let song = compared(recognised(Some(square(1200))), None, &[("Hits 1999", MINE)]);
    assert_eq!(
        plan(&song),
        CoverStep::WrongStays {
            was: "Hits 1999 (1999)".to_owned()
        }
    );
}

#[test]
fn an_unknown_good_cover_is_kept() {
    let song = compared(
        recognised(Some(square(1000))),
        Some(OTHER),
        &[("Hits", OTHER)],
    );
    assert_eq!(plan(&song), CoverStep::Keep);
}

#[test]
fn a_good_cover_that_is_too_large_is_shrunk() {
    assert_eq!(plan(&facts(Some(square(3000)))), CoverStep::Shrink);
    let song = compared(recognised(Some(square(1500))), Some(MINE), &[]);
    assert_eq!(plan(&song), CoverStep::Shrink);
}

#[test]
fn a_good_cover_of_a_song_not_recognised_is_kept() {
    assert_eq!(plan(&facts(Some(square(1000)))), CoverStep::Keep);
}

#[test]
fn a_song_without_a_cover_takes_the_albums_agreed_cover() {
    let mut song = facts(None);
    song.album = album(&[("a", "sha1", 1000), ("b", "sha1", 1000), ("c", "sha2", 300)]);
    assert_eq!(
        plan(&song),
        CoverStep::TakeFromAlbum {
            from: "a".to_owned()
        }
    );
}

#[test]
fn album_covers_that_differ_do_not_decide() {
    let mut song = recognised(None);
    song.album = album(&[("a", "sha1", 1000), ("b", "sha2", 1000)]);
    assert_eq!(
        plan(&song),
        CoverStep::Fetch {
            group_id: "group".to_owned(),
            release_id: "release".to_owned()
        }
    );
}

#[test]
fn an_album_cover_must_be_better_than_the_songs() {
    let mut song = facts(Some(square(500)));
    song.album = album(&[("a", "sha1", 1000)]);
    assert_eq!(
        plan(&song),
        CoverStep::TakeFromAlbum {
            from: "a".to_owned()
        }
    );
    let mut wide = facts(Some(Picture {
        width: 1000,
        height: 700,
        bytes: 100_000,
    }));
    wide.album = album(&[("a", "sha1", 650)]);
    assert_eq!(
        plan(&wide),
        CoverStep::TakeFromAlbum {
            from: "a".to_owned()
        }
    );
}

#[test]
fn a_recognised_song_without_a_cover_fetches_from_the_archive() {
    assert_eq!(
        plan(&recognised(None)),
        CoverStep::Fetch {
            group_id: "group".to_owned(),
            release_id: "release".to_owned()
        }
    );
}

#[test]
fn a_song_without_a_release_and_without_a_cover_fetches_its_first_stand_in() {
    let mut song = without_release(None, &[("own", false), ("hits", false)]);
    assert_eq!(plan(&song), fetch("own"));
    song.fetched = Some(Fetched::Picture {
        picture: square(1200),
    });
    assert_eq!(plan(&song), CoverStep::UseFetched);
}

#[test]
fn a_small_cover_gives_way_to_the_same_albums_only() {
    let small = Some(square(300));
    assert!(matches!(
        plan(&without_release(small, &[("own", false)])),
        CoverStep::NothingToDo { .. }
    ));
    let same = without_release(small, &[("lp", true), ("own", false)]);
    assert_eq!(plan(&same), fetch("lp"));
}

#[test]
fn a_release_without_a_front_gives_way_to_the_stand_ins() {
    let others = [("own", false), ("hits", false)];
    let mut song = CoverFacts {
        release: Some(release()),
        ..without_release(None, &others)
    };
    assert_eq!(
        plan(&song),
        CoverStep::Fetch {
            group_id: "group".to_owned(),
            release_id: "release".to_owned()
        }
    );
    song.fetched = Some(Fetched::NoneThere);
    assert_eq!(plan(&song), fetch("own"));
    song.stand_ins.clear();
    assert!(matches!(plan(&song), CoverStep::NothingToDo { .. }));
    // A small cover gives way to the same album's only.
    let mut small = compared(recognised(Some(square(300))), None, &[]);
    small.fetched = Some(Fetched::NoneThere);
    small.stand_ins = without_release(None, &others).stand_ins;
    assert!(matches!(plan(&small), CoverStep::NothingToDo { .. }));
    small.stand_ins = without_release(None, &[("lp", true)]).stand_ins;
    assert_eq!(plan(&small), fetch("lp"));
}

#[test]
fn a_good_cover_stays_whatever_the_stand_ins_are() {
    let song = without_release(Some(square(1000)), &[("lp", true), ("own", false)]);
    assert_eq!(plan(&song), CoverStep::Keep);
}

#[test]
fn the_albums_stand_in_is_taken_only_by_a_song_without_a_cover() {
    let mut song = facts(None);
    song.album = album(&[("a", "sha1", 1000)]);
    song.album[0].stand_in = true;
    assert_eq!(
        plan(&song),
        CoverStep::TakeFromAlbum {
            from: "a".to_owned()
        }
    );
    let small = CoverFacts {
        album: song.album,
        ..facts(Some(square(300)))
    };
    assert!(matches!(plan(&small), CoverStep::NothingToDo { .. }));
}

#[test]
fn an_albums_own_cover_comes_before_a_stand_in() {
    let mut song = facts(None);
    song.album = album(&[("a", "sha1", 1000), ("b", "sha2", 1000)]);
    song.album[0].stand_in = true;
    assert_eq!(
        plan(&song),
        CoverStep::TakeFromAlbum {
            from: "b".to_owned()
        }
    );
    // Own covers that differ: the archive decides, not the stand-in.
    song.album.extend(album(&[("c", "sha3", 1000)]));
    song.stand_ins = without_release(None, &[("own", false)]).stand_ins;
    assert_eq!(plan(&song), fetch("own"));
}

#[test]
fn a_fetched_cover_is_used_when_the_song_has_none() {
    let mut song = recognised(None);
    song.fetched = Some(Fetched::Picture {
        picture: square(1200),
    });
    assert_eq!(plan(&song), CoverStep::UseFetched);
}

#[test]
fn a_fetched_cover_replaces_a_small_one_only_when_it_is_better() {
    let mut small = compared(recognised(Some(square(300))), Some(MINE), &[]);
    small.fetched = Some(Fetched::Picture {
        picture: square(1200),
    });
    assert_eq!(plan(&small), CoverStep::UseFetched);
    let mut worse = compared(recognised(Some(square(300))), Some(MINE), &[]);
    worse.fetched = Some(Fetched::Picture {
        picture: square(250),
    });
    assert!(matches!(plan(&worse), CoverStep::NothingToDo { .. }));
}

#[test]
fn nothing_at_the_archive_leaves_the_song_as_it_is() {
    let mut song = recognised(None);
    song.fetched = Some(Fetched::NoneThere);
    assert!(matches!(plan(&song), CoverStep::NothingToDo { .. }));
}

#[test]
fn a_song_not_recognised_and_without_an_album_cover_gets_nothing() {
    assert!(matches!(plan(&facts(None)), CoverStep::NothingToDo { .. }));
    assert!(matches!(
        plan(&facts(Some(square(300)))),
        CoverStep::NothingToDo { .. }
    ));
}

#[test]
fn without_a_limit_a_large_cover_is_kept() {
    let mut song = compared(recognised(Some(square(3000))), Some(MINE), &[]);
    song.max_side = None;
    assert_eq!(plan(&song), CoverStep::Keep);
}

#[test]
fn a_poor_cover_that_is_too_large_is_shrunk_when_nothing_better_is_found() {
    let wide = Picture {
        width: 2000,
        height: 500,
        bytes: 200_000,
    };
    let mut song = facts(Some(wide));
    song.current_hash = Some(MINE);
    assert_eq!(plan(&song), CoverStep::Shrink);
}

#[test]
fn a_cover_without_a_year_names_only_its_title() {
    let mut song = compared(
        recognised(Some(square(1200))),
        Some(OTHER),
        &[("Hits", MINE)],
    );
    if let Some(comparison) = song.comparison.as_mut() {
        comparison.others[0].year = None;
    }
    assert!(matches!(plan(&song), CoverStep::ReplaceWrong { was, .. } if was == "Hits"));
}

// The archive's listing.

fn listing(name: &str) -> String {
    let path = format!(
        "{}/tests/data/identify/caa_release_{name}.json",
        env!("CARGO_MANIFEST_DIR")
    );
    std::fs::read_to_string(path).expect("saved listing")
}

#[test]
fn a_listing_names_each_image_with_its_thumbnails() {
    let images = parse_listing(&listing("02b23593")).expect("parses");
    assert_eq!(images.len(), 6);
    let front = &images[0];
    assert!(front.front);
    assert!(front.approved);
    assert_eq!(front.types, vec!["Front".to_owned()]);
    assert!(
        std::path::Path::new(&front.image)
            .extension()
            .is_some_and(|extension| extension.eq_ignore_ascii_case("jpg"))
    );
    assert!(
        front
            .thumb_1200
            .as_deref()
            .is_some_and(|url| url.ends_with("-1200.jpg"))
    );
    assert!(
        front
            .thumb_500
            .as_deref()
            .is_some_and(|url| url.ends_with("-500.jpg"))
    );
    assert!(
        front
            .thumb_250
            .as_deref()
            .is_some_and(|url| url.ends_with("-250.jpg"))
    );
    assert!(!images[1].front);
}

#[test]
fn old_thumbnail_names_stand_for_250_and_500_and_there_is_no_1200() {
    let images = parse_listing(&listing("26083a7d")).expect("parses");
    let front = &images[0];
    assert_eq!(front.thumb_1200, None);
    assert!(front.thumb_500.is_some());
    assert!(front.thumb_250.is_some());
}

#[test]
fn a_listing_without_a_front_image_has_none_marked_front() {
    let images = parse_listing(&listing("79da56c9")).expect("parses");
    assert_ne!(images.len(), 0);
    assert!(images.iter().all(|image| !image.front));
}

#[test]
fn a_body_that_is_not_a_listing_is_an_error() {
    assert!(parse_listing("404\n").is_err());
    assert!(parse_listing(r#"{"release":"x"}"#).is_err());
    let error = parse_listing("404\n").expect_err("no listing");
    assert!(
        error.to_string().starts_with("unusable answer: "),
        "{error}"
    );
}

// The album a song belongs to (rule 4).

use tiggidy_core::cover::album_key;

fn key(album: Option<&str>, album_artist: Option<&str>, artist: Option<&str>) -> Option<String> {
    album_key(
        album.map(str::to_owned),
        album_artist.map(str::to_owned),
        artist.map(str::to_owned),
    )
}

#[test]
fn songs_of_one_album_share_a_key_compared_normalised() {
    assert!(key(Some("A Night at the Opera"), Some("Queen"), None).is_some());
    assert_eq!(
        key(Some("A Night at the Opera"), Some("Queen"), Some("Queen")),
        key(Some("a night at the opera"), None, Some("QUEEN"))
    );
    assert_eq!(
        key(Some("Rock & Roll"), Some("Band"), None),
        key(
            Some("Rock and Roll"),
            Some("Band"),
            Some("Someone feat. Band")
        )
    );
}

#[test]
fn the_album_artist_comes_before_the_artist() {
    assert!(key(Some("Hits"), Some("Various Artists"), Some("A")).is_some());
    assert_eq!(
        key(Some("Hits"), Some("Various Artists"), Some("A")),
        key(Some("Hits"), Some("Various Artists"), Some("B"))
    );
    assert_ne!(
        key(Some("Hits"), None, Some("A")),
        key(Some("Hits"), None, Some("B"))
    );
}

#[test]
fn a_song_without_an_album_has_no_key() {
    assert_eq!(key(None, Some("Queen"), Some("Queen")), None);
    assert_eq!(key(Some("  "), Some("Queen"), None), None);
    assert_eq!(key(Some("Hits"), None, None), None);
}

// When the archive is asked again (rule 4, "Nothing found").

use tiggidy_core::cover::fetch_again;

#[test]
fn a_song_without_a_cover_found_is_asked_again_after_thirty_days_then_never() {
    assert!(fetch_again(0, 0, 0));
    assert!(!fetch_again(1, 100, 129));
    assert!(fetch_again(1, 100, 130));
    assert!(!fetch_again(2, 100, 100_000));
}
