//! Credits and adverts go, sung lines stay (SPEC-lyrics-cleanup 1 to 7). Every text here is made up.

use proptest::prelude::*;
use tiggidy_core::lyrics::clean::{CleanUp, LineChange, clean_up, clean_up_text};
use tiggidy_core::lyrics::ffi;
use tiggidy_core::tags::TimedLine;

fn lines(texts: &[&str]) -> Vec<TimedLine> {
    (0_u32..)
        .zip(texts)
        .map(|(i, text)| TimedLine {
            start_ms: Some(i * 1000),
            text: (*text).to_owned(),
        })
        .collect()
}

fn cleaned(texts: &[&str]) -> Vec<String> {
    texts_of(&clean_up(
        &lines(texts),
        Some("Paper Moon"),
        Some("The Lanterns"),
    ))
}

fn texts_of(result: &CleanUp) -> Vec<String> {
    result.lines.iter().map(|line| line.text.clone()).collect()
}

const SUNG: [&str; 4] = [
    "I walk the line of lamps",
    "until the water sings",
    "and every boat",
    "comes home",
];

/// `line` before the sung lines, after them, and in their middle.
fn at_start(line: &str) -> Vec<String> {
    cleaned(&[&[line], &SUNG[..]].concat())
}
fn at_end(line: &str) -> Vec<String> {
    cleaned(&[&SUNG[..], &[line]].concat())
}
fn in_the_middle(line: &str) -> Vec<String> {
    cleaned(&[&SUNG[..2], &[line], &SUNG[2..]].concat())
}

fn with(line: &str, at: usize) -> Vec<String> {
    let mut all: Vec<String> = SUNG.iter().map(|&l| l.to_owned()).collect();
    all.insert(at, line.to_owned());
    all
}

const CREDITS: [&str; 44] = [
    "Written by Jane Doe",
    "written by jane doe",
    "WRITTEN BY JANE DOE",
    "  Written   by Jane Doe ",
    "Written by: Jane Doe",
    "Composed by Jane Doe",
    "Produced by DJ 7",
    "Co-produced by Jane Doe",
    "Mixed by Jane Doe",
    "Mastered by Jane Doe",
    "Arranged by Jane Doe",
    "Lyrics by Jane Doe",
    "Music by Jane Doe",
    "Words by Jane Doe",
    "Written & produced by Jane Doe",
    "Written, produced and mixed by Jane Doe",
    "Written, produced, and mixed by Jane Doe",
    "Words/Music by Jane Doe",
    "Geschrieben von Erika Muster",
    "Komponiert und produziert von Erika Muster",
    "Gemischt von Erika Muster",
    "Gemastert von Erika Muster",
    "Text von Erika Muster",
    "Musik von Erika Muster",
    "Musik: Erika Muster",
    "Text & Musik: Erika Muster",
    "Writer: Jane Doe",
    "Writers: Jane Doe, John Doe",
    "Songwriter(s): Jane Doe",
    "Songwriters: Jane Doe",
    "Composer: Jane Doe",
    "Composers: Jane Doe",
    "Lyricist: Jane Doe",
    "Producer: Jane Doe",
    "Arranger: Jane Doe",
    "Mixing: Jane Doe",
    "Mastering: Jane Doe",
    "Engineer: Jane Doe",
    "Komponist: Erika Muster",
    "Texter: Erika Muster",
    "Produktion: Erika Muster",
    "作词 : 某人",
    "作曲：某人",
    "作詞/編曲：某人",
];

#[test]
fn credits_go_at_the_start_and_at_the_end_and_stay_in_the_middle() {
    for credit in CREDITS {
        assert_eq!(at_start(credit), SUNG, "start: {credit}");
        assert_eq!(at_end(credit), SUNG, "end: {credit}");
        assert_eq!(in_the_middle(credit), with(credit, 2), "middle: {credit}");
    }
}

#[test]
fn every_role_of_the_spec_is_known_with_a_colon() {
    for role in [
        "Written",
        "Composed",
        "Produced",
        "Co-produced",
        "Mixed",
        "Mastered",
        "Arranged",
        "Lyrics",
        "Music",
        "Words",
        "Geschrieben",
        "Komponiert",
        "Produziert",
        "Gemischt",
        "Gemastert",
        "Text",
        "Musik",
        "Writer",
        "Writers",
        "Songwriter",
        "Composers",
        "Lyricists",
        "Producers",
        "Produzent",
        "编曲",
        "制作人",
        "製作人",
        "編曲",
        "作詞",
        "作曲",
    ] {
        assert_eq!(at_end(&format!("{role}: Somebody")), SUNG, "{role}");
    }
}

#[test]
fn the_credits_at_the_end_of_chinese_lrc_files_go_as_a_block() {
    let block = [
        "混音 : Jane Doe",
        "录音师 : Jane Doe",
        "录音 : Jane Doe",
        "人声录音 : Jane Doe",
        "混音师 : Jane Doe",
        "母带工程师 : Jane Doe",
        "音频工程师 : Jane Doe",
        "编程 : Jane Doe",
        "艺人制作统筹 : Jane Doe",
        "制作 : Jane Doe",
        "器乐 : Jane Doe",
        "主人声 : Jane Doe",
        "人声 : Jane Doe",
    ];
    let sung: Vec<String> = (0..20).map(|n| format!("a sung line, {n}")).collect();
    let mut text: Vec<&str> = sung.iter().map(String::as_str).collect();
    text.extend(block);
    assert_eq!(cleaned(&text), sung);
    for line in block {
        assert_eq!(at_end(line), SUNG, "{line}");
    }
}

#[test]
fn what_only_looks_like_a_credit_stays() {
    for sung in [
        "Written by",
        "Written by …",
        "Music:",
        "Writer by Jane Doe",
        "Geschrieben by Erika",
        "Written von Erika",
        "Oh written by Jane Doe",
        "Standing by Jane Doe",
        "and by Jane Doe",
        ": Jane Doe",
        "Words written in sand",
        "Remember: the music",
        "[Music: Jane Doe]",
    ] {
        assert_eq!(at_start(sung), with(sung, 0), "{sung}");
        assert_eq!(at_end(sung), with(sung, 4), "{sung}");
    }
}

#[test]
fn sung_lines_with_the_words_of_a_credit_stay_in_the_middle() {
    for sung in ["written by the stars", "produced by love"] {
        assert_eq!(in_the_middle(sung), with(sung, 2));
    }
}

#[test]
fn web_addresses_and_the_genius_line_go_anywhere() {
    for advert in [
        "More at https://example.com/x",
        "HTTP://EXAMPLE.COM",
        "visit www.example.com today",
        "You might also like",
        " You might also like ",
    ] {
        assert_eq!(at_start(advert), SUNG, "{advert}");
        assert_eq!(in_the_middle(advert), SUNG, "{advert}");
        assert_eq!(at_end(advert), SUNG, "{advert}");
    }
    for sung in ["You might also like me", "you might also like"] {
        assert_eq!(in_the_middle(sung), with(sung, 2));
    }
}

#[test]
fn sources_go_at_the_edge_only() {
    for source in [
        "example.com",
        "Example.co.uk",
        "lyrics.example.de/paper-moon",
        "Lyrics provided by Somebody",
        "Lyrics powered by Somebody",
        "lyrics licensed by Somebody",
        "Lyrics from Somebody",
        "Songtext von The Lanterns – Paper Moon",
    ] {
        assert_eq!(at_start(source), SUNG, "{source}");
        assert_eq!(at_end(source), SUNG, "{source}");
        assert_eq!(in_the_middle(source), with(source, 2), "{source}");
    }
    for sung in [
        "Wait.what",
        "yeah...",
        ".com",
        "com",
        "oh.com oh",
        "a..com",
        "Lyrics fromage",
        "Mr.X",
        "he said:go.com!",
        "go.com/oh no",
    ] {
        assert_eq!(at_start(sung), with(sung, 0), "{sung}");
        assert_eq!(at_end(sung), with(sung, 4), "{sung}");
    }
}

#[test]
fn the_contributors_line_goes_at_the_start_only() {
    for line in [
        "12 ContributorsPaper Moon Lyrics",
        "1 Contributor Paper Moon Lyrics",
        "3 ContributorsTranslationsDeutschPaper Moon Lyrics",
        "12 ContributorsThe Lanterns Paper Moon Lyrics",
    ] {
        assert_eq!(at_start(line), SUNG, "{line}");
        assert_eq!(at_end(line), with(line, 4), "{line}");
        assert_eq!(in_the_middle(line), with(line, 2), "{line}");
    }
    for sung in [
        "Contributors Lyrics",
        "x2 Contributors Lyrics",
        "12 Contributors sing",
        "12 friends Lyrics",
    ] {
        assert_eq!(at_start(sung), with(sung, 0), "{sung}");
    }
}

#[test]
fn embed_goes_as_the_last_line_with_text_only() {
    assert_eq!(at_end("Embed"), SUNG);
    assert_eq!(at_end("12Embed"), SUNG);
    assert_eq!(at_end("12 Embed"), SUNG);
    assert_eq!(cleaned(&[&SUNG[..], &["Embed", "", " "]].concat()), SUNG);
    assert_eq!(in_the_middle("Embed"), with("Embed", 2));
    assert_eq!(at_start("Embed"), with("Embed", 0));
    assert_eq!(at_end("embed"), with("embed", 4));
    // The edge goes on behind it.
    assert_eq!(
        cleaned(&[&SUNG[..], &["Written by Jane Doe", "5Embed"]].concat()),
        SUNG,
    );
}

#[test]
fn embed_stuck_to_the_last_line_is_cut_off() {
    let last = |line: &str| cleaned(&["one", "two", line, ""])[2].clone();
    assert_eq!(last("see the shore again12Embed"), "see the shore again");
    assert_eq!(last("see the shore againEmbed"), "see the shore again");
    assert_eq!(last("see the shore again!3Embed"), "see the shore again!");
    // A number that is a word of its own may be sung.
    assert_eq!(last("back in 1999Embed"), "back in 1999");
    assert_eq!(last("what we Embed"), "what we Embed");
    assert_eq!(last("what we embed"), "what we embed");
    assert_eq!(last("shoreEmbed again"), "shoreEmbed again");
    // Not in another line.
    assert_eq!(cleaned(&["one5Embed", "two"]), ["one5Embed", "two"]);
    let result = clean_up(&lines(&["one", "two3Embed"]), None, None);
    assert_eq!(
        result.changes,
        [LineChange {
            before: "two3Embed".to_owned(),
            after: Some("two".to_owned()),
        }],
    );
    assert_eq!(result.lines[1].start_ms, Some(1000));
}

#[test]
fn a_credit_with_embed_stuck_to_it_goes() {
    let texts = [&SUNG[..], &["Written by Jane Doe7Embed"]].concat();
    let result = clean_up(&lines(&texts), None, None);
    assert_eq!(texts_of(&result), SUNG);
    assert_eq!(
        result.changes,
        [LineChange {
            before: "Written by Jane Doe7Embed".to_owned(),
            after: None,
        }],
    );
}

#[test]
fn title_lines_stay_and_credits_behind_them_are_found() {
    for title in [
        "Paper Moon",
        "PAPER MOON!",
        "Paper Moon – The Lanterns",
        "The Lanterns: Paper Moon (Lyrics)",
    ] {
        let found = cleaned(&[&[title, "", "Written by Jane Doe", ""], &SUNG[..]].concat());
        assert_eq!(found, [&[title, ""], &SUNG[..]].concat(), "{title}");
    }
    // Another line ends the edge, and at the end a title line does.
    let other = [&["Paper boat", "Written by Jane Doe"], &SUNG[..]].concat();
    assert_eq!(cleaned(&other), other);
    let end = [&SUNG[..], &["Written by Jane Doe", "Paper Moon"]].concat();
    assert_eq!(cleaned(&end), end);
}

#[test]
fn a_song_that_sings_only_its_title_keeps_its_empty_lines() {
    let verses = ["Paper Moon", "", "Paper Moon", "", "Paper Moon"];
    let credits = ["", "Written by Jane Doe", "", "Mixed by Jane Doe", ""];
    let texts = [&verses[..], &credits].concat();
    // The empty line before the credits stays: with a time it ends the last sung line.
    assert_eq!(cleaned(&texts), [&verses[..], &[""]].concat());
    let texts = [&["", "Written by Jane Doe", ""], &verses[..]].concat();
    assert_eq!(cleaned(&texts), [&[""], &verses[..]].concat());
}

#[test]
fn a_title_that_reads_like_a_credit_or_an_advert_stays() {
    for (title, artist, line) in [
        ("Music by Night", "The Lanterns", "Music by Night"),
        ("www.love", "The Lanterns", "www.love"),
        ("Music", "The Lanterns", "Music by The Lanterns"),
        ("Embed", "The Lanterns", "Embed"),
    ] {
        for texts in [[&[line], &SUNG[..]].concat(), [&SUNG[..], &[line]].concat()] {
            let result = clean_up(&lines(&texts), Some(title), Some(artist));
            assert_eq!(texts_of(&result), texts, "{line}");
            assert_eq!(result.changes, []);
        }
    }
    // A song named after its artist: the name once is not title and artist.
    let texts = [&["Written by Jane Doe"], &SUNG[..]].concat();
    let result = clean_up(&lines(&texts), Some("Jane Doe"), Some("Jane Doe"));
    assert_eq!(texts_of(&result), SUNG);
}

#[test]
fn without_a_usable_title_no_line_is_a_title_line() {
    for title in [None, Some(""), Some("?!")] {
        let texts = [&["?", "Written by Jane Doe"], &SUNG[..]].concat();
        let result = clean_up(&lines(&texts), title, Some("The Lanterns"));
        assert_eq!(texts_of(&result), texts);
    }
}

#[test]
fn section_names_stay_and_end_the_edge() {
    let texts = [&["[Intro]", "Written by Jane Doe"], &SUNG[..]].concat();
    assert_eq!(cleaned(&texts), texts);
    let texts = [&["Written by Jane Doe", "[Verse 1]"], &SUNG[..]].concat();
    assert_eq!(cleaned(&texts), texts[1..]);
}

#[test]
fn empty_lines_beyond_the_lines_that_go_go_too() {
    let texts = [
        "",
        "Written by Jane Doe",
        "",
        "Mixed by Jane Doe",
        "",
        "one",
        "",
        "two",
        "three",
        "four",
        "five",
        "",
        "www.example.com",
        "",
        "Embed",
        "",
    ];
    // The one next to a sung line stays: with a time it ends that line.
    assert_eq!(
        cleaned(&texts),
        ["", "one", "", "two", "three", "four", "five", ""],
    );
    // Where nothing goes, every empty line stays; also around an advert in the middle.
    assert_eq!(cleaned(&["", "one", "two", ""]), ["", "one", "two", ""]);
    assert_eq!(
        cleaned(&["", "one", "", "You might also like", "", "two", ""]),
        ["", "one", "", "", "two", ""],
    );
}

#[test]
fn in_doubt_nothing_goes() {
    let half = [
        "Written by Jane Doe",
        "Mixed by Jane Doe",
        "",
        "one",
        "two",
        "",
    ];
    assert_eq!(cleaned(&half), ["", "one", "two", ""]);
    let more = ["Written by Jane Doe", "Mixed by Jane Doe", "", "one", ""];
    let result = clean_up(&lines(&more), None, None);
    assert_eq!(result.lines, lines(&more));
    assert_eq!(result.changes, []);
    // Nor is a line cut then.
    let cut = ["Written by Jane Doe", "Mixed by Jane Doe", "one2Embed"];
    assert_eq!(cleaned(&cut), cut);
    assert_eq!(cleaned(&["Music: none"]), ["Music: none"]);
    assert_eq!(cleaned(&[]), Vec::<String>::new());
    assert_eq!(cleaned(&["", ""]), ["", ""]);
}

#[test]
fn the_changes_name_every_line_with_text_that_goes_in_order() {
    let texts = [
        &["Written by Jane Doe", ""],
        &SUNG[..],
        &["", "www.example.com"],
    ]
    .concat();
    let result = clean_up(&lines(&texts), None, None);
    let went = |text: &str| LineChange {
        before: text.to_owned(),
        after: None,
    };
    assert_eq!(
        result.changes,
        [went("Written by Jane Doe"), went("www.example.com")],
    );
    // The times stay with their lines.
    assert_eq!(result.lines[1].start_ms, Some(2000));
}

fn untimed(texts: &[&str]) -> Vec<TimedLine> {
    texts
        .iter()
        .map(|text| TimedLine {
            start_ms: None,
            text: (*text).to_owned(),
        })
        .collect()
}

fn cleaned_untimed(texts: &[&str]) -> Vec<String> {
    texts_of(&clean_up(
        &untimed(texts),
        Some("Paper Moon"),
        Some("The Lanterns"),
    ))
}

#[test]
fn an_lrc_header_goes_at_the_start_of_a_text_without_times() {
    for header in [
        "[ti:Paper Moon]",
        "[ar:The Lanterns]",
        "[ti:The Lanterns - Paper Moon]",
        "[al:Somewhere]",
        "[au:Jane Doe]",
        "[lr:Jane Doe]",
        "[by:some program (source: somewhere)]",
        "[la:en]",
        "[re:some editor]",
        "[tool:some editor]",
        "[ve:1.0]",
        "[length:03:12]",
        "[offset:+120]",
        "[TI: Paper Moon]",
        "  [by:]  ",
    ] {
        let before = [&[header], &SUNG[..]].concat();
        assert_eq!(cleaned_untimed(&before), SUNG, "{header}");
        // In the middle or at the end it is no header, and with times the parser took it out.
        let middle = [&SUNG[..2], &[header], &SUNG[2..]].concat();
        assert_eq!(cleaned_untimed(&middle), middle, "{header}");
        let after = [&SUNG[..], &[header]].concat();
        assert_eq!(cleaned_untimed(&after), after, "{header}");
    }
    let timed = [&["[by:some program]"], &SUNG[..]].concat();
    assert_eq!(cleaned(&timed), timed);
}

#[test]
fn a_header_with_credits_and_empty_lines_behind_it_goes_as_one() {
    let texts = [
        &["[ti:Paper Moon]", "[by:x]", "", "Written by Jane Doe", ""],
        &SUNG[..],
    ]
    .concat();
    assert_eq!(cleaned_untimed(&texts), [&[""], &SUNG[..]].concat());
}

#[test]
fn section_names_with_a_colon_are_no_header() {
    for section in [
        "[Chorus: Jane Doe]",
        "[Verse: 1]",
        "[Intro:]",
        "[Byron: spoken]",
        "[Chorus]",
        "[ti]",
        "ti: Paper",
        "[ti:Paper] Moon",
    ] {
        let texts = [&[section], &SUNG[..]].concat();
        assert_eq!(cleaned_untimed(&texts), texts, "{section}");
    }
}

#[test]
fn a_text_is_cleaned_line_by_line_and_keeps_its_line_endings() {
    let clean = |text: &str| clean_up_text(text, Some("Paper Moon"), Some("The Lanterns"));
    for end in ["\n", "\r\n", "\r"] {
        let text = [&["[by:x]"], &SUNG[..], &["Written by Jane Doe", ""]]
            .concat()
            .join(end);
        let result = clean(&text);
        // The line before the credit keeps its end only when it is part of the line ("\r\n").
        assert_eq!(
            result.text.trim_end_matches('\r'),
            SUNG.join(end),
            "{end:?}"
        );
        let befores: Vec<&str> = result.changes.iter().map(|c| c.before.as_str()).collect();
        assert_eq!(befores, ["[by:x]", "Written by Jane Doe"], "{end:?}");
    }
    let cut = clean("one\r\ntwo\r\nsee you12Embed\r\n");
    assert_eq!(
        cut.changes,
        [LineChange {
            before: "see you12Embed".to_owned(),
            after: Some("see you".to_owned()),
        }],
    );
}

#[test]
fn a_text_in_which_nothing_goes_comes_back_as_it_was() {
    for text in ["", "\n", "one\r\n\r\ntwo\n\n", "one\rtwo\r", " one \n two"] {
        let result = clean_up_text(text, None, None);
        assert_eq!((result.text.as_str(), result.changes), (text, vec![]));
    }
}

#[test]
fn kotlins_functions_take_a_blank_title_and_artist_for_none() {
    let texts = [&["Paper Moon by Jane", "Written by Jane Doe"], &SUNG[..]].concat();
    assert_eq!(
        ffi::clean_up(&lines(&texts), "", ""),
        clean_up(&lines(&texts), None, None)
    );
    let named = [&["Paper Moon", "Written by Jane Doe"], &SUNG[..]].concat();
    let left = [&["Paper Moon"], &SUNG[..]].concat();
    assert_eq!(
        texts_of(&ffi::clean_up(&lines(&named), "Paper Moon", "")),
        left
    );
    let text = ffi::clean_up_text(&named.join("\n"), "Paper Moon", "");
    assert_eq!(text.text, left.join("\n"));
}

#[test]
fn a_song_with_times_is_not_left_without_any() {
    let mut song = untimed(&SUNG);
    song.insert(
        0,
        TimedLine {
            start_ms: Some(0),
            text: "Written by Jane Doe".to_owned(),
        },
    );
    let result = clean_up(&song, None, None);
    assert_eq!((result.lines, result.changes), (song, vec![]));
}

fn any_line() -> impl Strategy<Value = String> {
    prop_oneof![
        3 => "[a-z]{1,6}( [a-z]{1,6}){0,3}",
        1 => Just(String::new()),
        1 => prop::sample::select(CREDITS.to_vec()).prop_map(str::to_owned),
        1 => prop::sample::select(vec![
            "You might also like", "www.example.com", "example.com", "Embed", "3Embed",
            "Lyrics from Somebody", "12 Contributors Paper Moon Lyrics", "Paper Moon",
            "The Lanterns – Paper Moon", "[Chorus]", "EmbedEmbed", "Written by Embed",
            "[ti:Paper Moon]", "[by:x]", "[Chorus: x]",
        ]).prop_map(str::to_owned),
        1 => "[a-z ]{0,8}[0-9]{0,2}(Embed){1,2}",
        1 => any::<String>(),
    ]
}

fn any_lyrics() -> impl Strategy<Value = Vec<TimedLine>> {
    let timed = prop::collection::vec(
        (prop::option::of(0_u32..300_000), any_line())
            .prop_map(|(start_ms, text)| TimedLine { start_ms, text }),
        0..16,
    );
    let plain = prop::collection::vec(
        any_line().prop_map(|text| TimedLine {
            start_ms: None,
            text,
        }),
        0..16,
    );
    prop_oneof![timed, plain]
}

proptest! {
    #[test]
    fn cleaning_twice_is_cleaning_once(song in any_lyrics()) {
        let once = clean_up(&song, Some("Paper Moon"), Some("The Lanterns"));
        let twice = clean_up(&once.lines, Some("Paper Moon"), Some("The Lanterns"));
        prop_assert_eq!(&twice.lines, &once.lines);
        prop_assert_eq!(twice.changes, vec![]);
    }

    #[test]
    fn no_line_appears_and_order_and_times_stay(song in any_lyrics()) {
        let result = clean_up(&song, Some("Paper Moon"), Some("The Lanterns"));
        // Each line left is the next one of the song with its time, whole or cut at its end.
        let mut rest = song.iter();
        for line in &result.lines {
            prop_assert!(
                rest.any(|old| old.start_ms == line.start_ms && old.text.starts_with(&line.text)),
                "{line:?} of {song:?}",
            );
        }
        // Synced lyrics stay synced.
        let timed = |all: &[TimedLine]| all.iter().any(|l| l.start_ms.is_some());
        prop_assert_eq!(timed(&result.lines), timed(&song));
        // At least half of the lines with text are left, and no change means no change.
        let with_text = |all: &[TimedLine]| all.iter().filter(|l| !l.text.trim().is_empty()).count();
        prop_assert!(with_text(&result.lines) * 2 >= with_text(&song));
        prop_assert_eq!(result.changes.is_empty(), result.lines == song);
    }
}
