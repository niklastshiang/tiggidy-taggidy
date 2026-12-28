//! What makes a cover good, better, too large or the same picture (SPEC-cover rules 1, 2, 5 and
//! 6, task cover-1).

use tiggidy_core::cover::{Picture, is_better, is_good, is_too_large, picture_hash, same_picture};

fn picture(width: u32, height: u32) -> Picture {
    Picture {
        width,
        height,
        bytes: 200_000,
    }
}

#[test]
fn a_good_cover_is_square_and_reaches_the_step() {
    assert!(is_good(&picture(600, 600), 600));
    assert!(!is_good(&picture(599, 599), 600));
    assert!(is_good(&picture(800, 800), 500));
}

#[test]
fn square_allows_the_sides_two_percent_apart() {
    assert!(is_good(&picture(1000, 1020), 600));
    assert!(is_good(&picture(1020, 1000), 600));
    assert!(!is_good(&picture(1000, 1021), 600));
}

#[test]
fn a_square_picture_beats_one_that_is_not() {
    assert!(is_better(&picture(500, 500), &picture(1000, 700)));
    assert!(!is_better(&picture(1000, 700), &picture(500, 500)));
}

#[test]
fn between_two_squares_the_longer_shorter_side_wins() {
    assert!(is_better(&picture(1200, 1200), &picture(600, 600)));
    assert!(!is_better(&picture(600, 600), &picture(1200, 1200)));
}

#[test]
fn between_two_that_are_not_square_the_longer_shorter_side_wins() {
    assert!(is_better(&picture(900, 700), &picture(1000, 600)));
    assert!(!is_better(&picture(1000, 600), &picture(900, 700)));
}

#[test]
fn equal_is_not_better() {
    assert!(!is_better(&picture(1200, 1200), &picture(1200, 1200)));
    assert!(!is_better(&picture(1200, 1210), &picture(1210, 1200)));
}

#[test]
fn too_large_is_a_longer_side_over_the_owners_limit() {
    for max in [1200, 1500, 2000] {
        assert!(!is_too_large(&picture(max, max), Some(max)));
        assert!(is_too_large(&picture(max + 1, max), Some(max)));
        assert!(is_too_large(&picture(max, max + 1), Some(max)));
    }
}

#[test]
fn without_a_limit_no_cover_is_too_large() {
    assert!(!is_too_large(&picture(10_000, 10_000), None));
}

#[test]
fn many_bytes_alone_are_not_too_large() {
    let heavy = Picture {
        width: 1000,
        height: 1000,
        bytes: 9_000_000,
    };
    assert!(!is_too_large(&heavy, Some(1200)));
}

/// A 9 × 8 grey picture from a function of column and row.
fn grey(f: impl Fn(usize, usize) -> u8) -> Vec<u8> {
    (0..8)
        .flat_map(|row| (0..9).map(move |column| (row, column)))
        .map(|(row, column)| f(column, row))
        .collect()
}

#[test]
fn the_hash_sets_a_bit_where_a_pixel_is_brighter_than_its_left_neighbour() {
    let rising = grey(|column, _| u8::try_from(column * 20).expect("fits"));
    let falling = grey(|column, _| u8::try_from(200 - column * 20).expect("fits"));
    let flat = grey(|_, _| 128);
    assert_eq!(picture_hash(rising), Some(u64::MAX));
    assert_eq!(picture_hash(falling), Some(0));
    assert_eq!(picture_hash(flat), Some(0));
}

#[test]
fn the_hash_reads_each_row_in_order() {
    // Only the first row rises: its eight bits are the highest of the hash.
    let first_row = grey(|column, row| {
        if row == 0 {
            u8::try_from(column * 20).expect("fits")
        } else {
            0
        }
    });
    assert_eq!(picture_hash(first_row), Some(0xFF00_0000_0000_0000));
}

#[test]
fn a_grey_picture_of_another_size_has_no_hash() {
    assert_eq!(picture_hash(vec![0; 71]), None);
    assert_eq!(picture_hash(vec![0; 73]), None);
}

#[test]
fn the_same_picture_is_up_to_ten_bits_apart() {
    assert!(same_picture(0, 0));
    assert!(same_picture(0, 0b11_1111_1111));
    assert!(!same_picture(0, 0b111_1111_1111));
    assert!(same_picture(u64::MAX, u64::MAX ^ 0b11_1111_1111));
}

/// Hashes of real fronts of the Cover Art Archive, made by the app's `Pictures.hash` on
/// 2026-12-07 (the pictures are others' and are not in the repository): the 250 px thumbnail,
/// the 1200 px one, the original, and the 1200 px one at 600 px as a JPEG at quality 50.
const FRONTS: [(&str, [u64; 4]); 6] = [
    (
        "A Night at the Opera",
        [
            0x000E_0E16_160E_1700,
            0x000E_0E16_160E_1300,
            0x000E_0E16_160E_1300,
            0x000E_0E17_160E_1300,
        ],
    ),
    (
        "Greatest Hits I, II & III: The Platinum Collection",
        [
            0x1616_160B_1617_2DC0,
            0x0616_162B_1617_2DC4,
            0x0616_162B_1617_2D40,
            0x0616_162B_161E_2DC0,
        ],
    ),
    (
        "MTV Unplugged in New York",
        [
            0x0F3D_2553_6313_3705,
            0x0F3D_2553_6313_3705,
            0x0F3D_2573_6313_2705,
            0x0F3D_2573_6313_3705,
        ],
    ),
    (
        "Guitar Hero: World Tour",
        [
            0x3617_9705_450E_6080,
            0x3617_9705_450E_6080,
            0x3617_9705_450E_6080,
            0x3617_9305_450E_6080,
        ],
    ),
    (
        "Random Access Memories",
        [
            0x80B0_64E4_CCE4_7030,
            0x80B0_64E4_CCE4_7030,
            0x80B0_64E4_CCE4_7030,
            0x80B0_64E4_CCE4_7030,
        ],
    ),
    (
        "New Year's Eve",
        [
            0x24B2_F6CC_DCD6_5ED8,
            0x24BE_F6CC_DCD6_5EDC,
            0x24BA_F6CC_DCD6_5EDC,
            0x24BE_F6CC_DCD6_5EDC,
        ],
    ),
];

#[test]
fn a_real_cover_is_the_same_in_every_size_and_another_release_is_not() {
    for (title, hashes) in FRONTS {
        for (other, others) in FRONTS {
            for (a, b) in hashes
                .iter()
                .flat_map(|a| others.iter().map(move |b| (a, b)))
            {
                let apart = (a ^ b).count_ones();
                assert_eq!(
                    same_picture(*a, *b),
                    title == other,
                    "{title} and {other}: {apart} bits apart"
                );
            }
        }
    }
}
