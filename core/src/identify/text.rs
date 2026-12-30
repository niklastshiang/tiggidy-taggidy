//! Comparing titles and artists, and reading a file name (SPEC-identify rules 1 and 2).

/// Words that start a featuring part.
const FEATURING: [&str; 5] = ["feat", "feat.", "ft", "ft.", "featuring"];

/// Characters that are left out without a space: apostrophes, so that "It's" and "Its" compare
/// equal and "It’s" too.
const APOSTROPHES: [char; 5] = ['\'', '’', '‘', '`', '´'];

/// A title, artist or album as it is compared: lower case, a featuring part dropped (bracketed or
/// not), apostrophes left out, `&` read as "and", every other character that is not a letter or
/// a digit read as a space, runs of spaces as one. A bracketed version such as "(Radio Edit)"
/// stays, without its brackets.
#[must_use]
pub fn normalise(text: &str) -> String {
    let lower = without_bracketed_featuring(&text.to_lowercase());
    let mut spaced = String::with_capacity(lower.len());
    for c in lower.chars() {
        if APOSTROPHES.contains(&c) {
            continue;
        }
        if c == '&' {
            spaced.push_str(" and ");
        } else if c.is_alphanumeric() {
            spaced.push(c);
        } else if c == '.' {
            // Kept for now, so that "feat." is still one word below; dropped after.
            spaced.push(c);
        } else {
            spaced.push(' ');
        }
    }
    let words: Vec<&str> = spaced.split_whitespace().collect();
    let end = featuring_start(&words).unwrap_or(words.len());
    words[..end]
        .iter()
        .map(|word| word.replace('.', " "))
        .collect::<Vec<_>>()
        .join(" ")
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}

/// Removes every `(feat. …)` and `[feat. …]` group.
fn without_bracketed_featuring(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    let mut rest = text;
    while let Some(open) = rest.find(['(', '[']) {
        let close_char = if rest[open..].starts_with('(') {
            ')'
        } else {
            ']'
        };
        let inside = &rest[open + 1..];
        let first_word = inside.split_whitespace().next().unwrap_or("");
        if FEATURING.contains(&first_word) {
            out.push_str(&rest[..open]);
            rest = inside
                .find(close_char)
                .map_or("", |close| &inside[close + 1..]);
        } else {
            out.push_str(&rest[..=open]);
            rest = inside;
        }
    }
    out.push_str(rest);
    out
}

/// Where an unbracketed featuring part starts: a featuring word that is not the first word and
/// has a word after it ("The Feat" stays).
fn featuring_start(words: &[&str]) -> Option<usize> {
    (1..words.len().saturating_sub(1)).find(|&i| FEATURING.contains(&words[i]))
}

/// The names an artist tag can match a credited artist by: the whole tag, and its first artist
/// when the tag names several (before `,`, `&`, ` x ` or a featuring part), both normalised.
#[must_use]
pub fn artist_names(artist: &str) -> Vec<String> {
    let whole = normalise(artist);
    let lower = artist.to_lowercase();
    let cut = [",", "&", " x "]
        .iter()
        .filter_map(|separator| lower.find(separator))
        .min();
    let mut names = vec![whole];
    if let Some(cut) = cut {
        let first = normalise(&lower[..cut]);
        if !first.is_empty() && !names.contains(&first) {
            names.push(first);
        }
    }
    names
}

/// The names a credit can be matched by: the whole credit and every part between the usual joiners
/// (`,`, `&`, `;`, `/`, " x ", " and ", "feat.", "ft.", "featuring"), each normalised.
#[must_use]
pub fn credit_names(credit: &str) -> Vec<String> {
    let mut parts = vec![credit.to_lowercase()];
    for joiner in [
        ",",
        "&",
        ";",
        "/",
        " x ",
        " and ",
        " feat. ",
        " feat ",
        " ft. ",
        " ft ",
        " featuring ",
    ] {
        parts = parts
            .iter()
            .flat_map(|part| part.split(joiner).map(str::to_owned).collect::<Vec<_>>())
            .collect();
    }
    let mut names = vec![normalise(credit)];
    for part in parts {
        let part = normalise(&part);
        if !part.is_empty() && !names.contains(&part) {
            names.push(part);
        }
    }
    names
}

/// Words that make an album's last part an addition: the same album, sold another way.
const ADDITIONS: [&str; 9] = [
    "deluxe",
    "edition",
    "remaster",
    "remastered",
    "expanded",
    "anniversary",
    "reissue",
    "bonus",
    "explicit",
];

/// An album's title without its additions (SPEC-identify rule 3): last parts in brackets or after
/// a dash such as "(Deluxe)", "[2011 Remaster]" or "- Single". Any other last part ("(Live)")
/// names another album and stays, and so does a title that is nothing but an addition.
#[must_use]
pub fn without_addition(album: &str) -> &str {
    let mut name = album.trim();
    while let Some((before, last)) = last_part(name) {
        let last = normalise(last);
        let addition = last == "single"
            || last == "ep"
            || last.split(' ').any(|word| ADDITIONS.contains(&word));
        if before.is_empty() || !addition {
            break;
        }
        name = before;
    }
    name
}

/// A title split before its last part: a bracketed one at its end, else what follows its last
/// dash. `None` without such a part.
pub(crate) fn last_part(title: &str) -> Option<(&str, &str)> {
    if title.ends_with([')', ']']) {
        let mut depth = 0_u32;
        for (at, c) in title.char_indices().rev() {
            match c {
                ')' | ']' => depth += 1,
                '(' | '[' => depth -= 1,
                _ => {}
            }
            if depth == 0 {
                return Some((title[..at].trim_end(), &title[at..]));
            }
        }
        return None;
    }
    [" - ", " – ", " — "]
        .iter()
        .filter_map(|dash| title.rfind(dash).map(|at| (at, dash.len())))
        .max()
        .map(|(at, dash)| (title[..at].trim_end(), &title[at + dash..]))
}

/// Artist and title from a file name of the form `Artist - Title.ext`, a leading track number
/// left out (`03 `, `03. `, `3. `, `12 - `); split at the first ` - ` (or an en or em dash).
/// `None` when there is no such separator or a side is empty.
#[must_use]
pub fn split_file_name(file_name: &str) -> Option<(String, String)> {
    let stem = without_extension(file_name);
    let stem = without_track_number(stem);
    let (at, separator) = [" - ", " – ", " — "]
        .iter()
        .filter_map(|separator| stem.find(separator).map(|at| (at, *separator)))
        .min()?;
    let artist = stem[..at].trim();
    let title = stem[at + separator.len()..].trim();
    (!artist.is_empty() && !title.is_empty()).then(|| (artist.to_owned(), title.to_owned()))
}

/// A file's name without its extension.
pub(crate) fn without_extension(file_name: &str) -> &str {
    match file_name.rsplit_once('.') {
        Some((stem, extension))
            if (1..=5).contains(&extension.len())
                && extension.chars().all(|c| c.is_ascii_alphanumeric()) =>
        {
            stem
        }
        _ => file_name,
    }
}

/// A leading track number: digits followed by `.`, `)`, `_` or `-`, or two or three digits
/// starting with `0` followed by a space. A bare number before a space ("50 Cent") is part of the
/// name.
fn without_track_number(stem: &str) -> &str {
    let trimmed = stem.trim_start();
    let digits = trimmed.chars().take_while(char::is_ascii_digit).count();
    if digits == 0 || digits > 3 {
        return stem;
    }
    let after = trimmed[digits..].trim_start();
    if let Some(rest) = after.strip_prefix(['.', ')', '_', '-']) {
        return rest.trim_start();
    }
    let padded = digits >= 2 && trimmed.starts_with('0');
    if padded && trimmed[digits..].starts_with(' ') {
        return after;
    }
    stem
}
