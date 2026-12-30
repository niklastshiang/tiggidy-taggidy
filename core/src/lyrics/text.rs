//! Plain lyrics as lines the alignment model can use (SPEC-lyrics, *Text for MMS*).

use std::fmt;

use crate::tags::lrc::parse_lrc;

/// One line of lyrics: the text as it was written and the string MMS is aligned against.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Line {
    /// The line as written, without surrounding whitespace.
    pub text: String,
    /// Only `a-z` and `'` of it; empty when nothing usable is left (the line gets no timestamp).
    pub normalised: String,
}

/// Why lyrics cannot be aligned.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TextError {
    /// No lines, or more than half of them have nothing left after normalising.
    NoText,
}

impl fmt::Display for TextError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::NoText => write!(f, "the lyrics have no alignable text"),
        }
    }
}

impl std::error::Error for TextError {}

/// Splits plain lyrics into lines and normalises each one.
///
/// Empty lines and lines wholly in square brackets (`[Chorus]`) are dropped. A line with nothing
/// left after normalising stays, with an empty `normalised`.
///
/// # Errors
///
/// `NoText` when no line is left or more than half of the kept lines normalise to nothing.
pub fn clean_lines(plain: &str) -> Result<Vec<Line>, TextError> {
    let lines: Vec<Line> = plain
        .lines()
        .map(str::trim)
        .filter(|line| !line.is_empty() && !is_section_label(line))
        .map(|line| Line {
            text: line.to_owned(),
            normalised: normalise(line),
        })
        .collect();
    let empty = lines.iter().filter(|l| l.normalised.is_empty()).count();
    if lines.is_empty() || empty * 2 > lines.len() {
        return Err(TextError::NoText);
    }
    Ok(lines)
}

/// How many lines of a text the owner pastes will be sung (SPEC-own-lyrics 3): of an LRC text the
/// lines with words, of any other the lines that `clean_lines` keeps.
#[uniffi::export]
#[must_use]
pub fn sung_lines(text: &str) -> u32 {
    let count = match parse_lrc(text) {
        Some(lrc) => lrc
            .lines
            .iter()
            .filter(|line| !line.text.trim().is_empty())
            .count(),
        None => text
            .lines()
            .map(str::trim)
            .filter(|line| !line.is_empty() && !is_section_label(line))
            .count(),
    };
    u32::try_from(count).unwrap_or(u32::MAX)
}

/// A trimmed line that starts with `[` and ends with `]`.
pub(crate) fn is_section_label(line: &str) -> bool {
    line.starts_with('[') && line.ends_with(']')
}

/// Lower-cases `line`, folds umlauts, `ß`, accents and typographic apostrophes, and keeps only
/// `a-z` and `'`.
#[must_use]
pub fn normalise(line: &str) -> String {
    let mut out = String::with_capacity(line.len());
    for upper in line.chars() {
        for c in upper.to_lowercase() {
            match c {
                'a'..='z' | '\'' => out.push(c),
                '’' | '‘' | 'ʼ' | '`' | '´' => out.push('\''),
                other => out.push_str(fold(other)),
            }
        }
    }
    out
}

/// The ASCII letters a lower-case Latin-1 Supplement or Latin Extended-A letter stands for;
/// nothing for any other character.
fn fold(c: char) -> &'static str {
    match c {
        'ö' | 'œ' => "oe",
        'ü' => "ue",
        'ß' => "ss",
        'ä' | 'æ' => "ae",
        'ĳ' => "ij",
        'ŉ' => "'n",
        'à'..='å' | 'ā' | 'ă' | 'ą' => "a",
        'ç' | 'ć' | 'ĉ' | 'ċ' | 'č' => "c",
        'ď' | 'đ' | 'ð' => "d",
        'è'..='ë' | 'ē' | 'ĕ' | 'ė' | 'ę' | 'ě' => "e",
        'ĝ' | 'ğ' | 'ġ' | 'ģ' => "g",
        'ĥ' | 'ħ' => "h",
        'ì'..='ï' | 'ĩ' | 'ī' | 'ĭ' | 'į' | 'ı' => "i",
        'ĵ' => "j",
        'ķ' => "k",
        'ĺ' | 'ļ' | 'ľ' | 'ŀ' | 'ł' => "l",
        'ñ' | 'ń' | 'ņ' | 'ň' => "n",
        'ò'..='õ' | 'ø' | 'ō' | 'ŏ' | 'ő' => "o",
        'ŕ' | 'ŗ' | 'ř' => "r",
        'ś' | 'ŝ' | 'ş' | 'š' | 'ſ' => "s",
        'ţ' | 'ť' | 'ŧ' => "t",
        'ù'..='û' | 'ũ' | 'ū' | 'ŭ' | 'ů' | 'ű' | 'ų' => "u",
        'ŵ' => "w",
        'ý' | 'ÿ' | 'ŷ' => "y",
        'ź' | 'ż' | 'ž' => "z",
        _ => "",
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn german_umlauts_and_sharp_s() {
        assert_eq!(
            normalise("Über die Brücke, schön groß"),
            "ueberdiebrueckeschoengross"
        );
        assert_eq!(normalise("ÄÖÜ ẞ"), "aeoeuess");
    }

    #[test]
    fn english_with_apostrophes() {
        assert_eq!(normalise("Don't stop me now!"), "don'tstopmenow");
        assert_eq!(normalise("I’m ‘fine’ ʼcause `it´s"), "i'm'fine''cause'it's");
    }

    #[test]
    fn accents_are_removed() {
        assert_eq!(
            normalise("café señor garçon Ångström"),
            "cafesenorgarconangstroem"
        );
        assert_eq!(normalise("Øl œuvre æon"), "oloeuvreaeon");
        assert_eq!(normalise("naïve crème brûlée"), "naivecremebrulee");
        assert_eq!(normalise("Łódź Gdańsk Škoda Žižek"), "lodzgdanskskodazizek");
    }

    #[test]
    fn extended_a_letters() {
        let all = "āăąćĉċčďđēĕėęěĝğġģĥħĩīĭįıĳĵķĺļľŀłńņňŉōŏőŕŗřśŝşšţťŧũūŭůűųŵŷźżžſð";
        let got = normalise(all);
        assert!(got.chars().all(|c| c.is_ascii_lowercase() || c == '\''));
        assert_eq!(got.len(), 65);
        assert_eq!(normalise("ý ÿ ù û ñ"), "yyuun");
    }

    #[test]
    fn digits_punctuation_and_other_scripts_vanish() {
        assert_eq!(normalise("1, 2, 3 ... 你好 þ"), "");
    }

    #[test]
    fn section_labels_and_empty_lines_are_dropped() {
        let lines =
            clean_lines("[Chorus]\n\nHello there\n   \n  [Verse 2: X]  \nWorld\r\n").unwrap();
        let texts: Vec<&str> = lines.iter().map(|l| l.text.as_str()).collect();
        assert_eq!(texts, ["Hello there", "World"]);
        assert_eq!(lines[0].normalised, "hellothere");
    }

    #[test]
    fn a_half_bracketed_line_is_kept() {
        let lines = clean_lines("[la la] la\nla [la]").unwrap();
        assert_eq!(lines.len(), 2);
    }

    #[test]
    fn a_line_with_nothing_left_stays() {
        let lines = clean_lines("one\ntwo\n1 2 3\n").unwrap();
        assert_eq!(lines.len(), 3);
        assert_eq!(lines[2].text, "1 2 3");
        assert_eq!(lines[2].normalised, "");
    }

    #[test]
    fn more_than_half_empty_is_no_text() {
        assert_eq!(clean_lines("one\n1\n2\n"), Err(TextError::NoText));
        assert!(clean_lines("one\ntwo\n1\n2\n").is_ok());
    }

    #[test]
    fn nothing_at_all_is_no_text() {
        assert_eq!(clean_lines(""), Err(TextError::NoText));
        assert_eq!(clean_lines("[Intro]\n\n"), Err(TextError::NoText));
        assert_eq!(
            TextError::NoText.to_string(),
            "the lyrics have no alignable text"
        );
    }

    #[test]
    fn the_sung_lines_are_those_that_get_a_time() {
        assert_eq!(sung_lines(""), 0);
        assert_eq!(sung_lines("[Chorus]\n \n"), 0);
        assert_eq!(sung_lines("[Verse 1]\none\n\n two \r\n[Chorus]\nthree"), 3);
        assert_eq!(
            sung_lines("[ar:Duo]\n[00:01.00] one\n[00:02.00]\n[00:03.00] two"),
            2
        );
    }
}
