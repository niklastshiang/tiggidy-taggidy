//! Credits and adverts in lyrics (SPEC-lyrics-cleanup 1 to 7): which lines go. Pure; in doubt a line
//! stays.

use crate::identify::text::normalise;
use crate::tags::TimedLine;
use crate::tags::lrc::is_header_name;

/// Lyrics without credits and adverts, and what was changed for that.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CleanUp {
    /// The lines left, in their order and with their times.
    pub lines: Vec<TimedLine>,
    /// Every line with text that goes or is cut, in the song's order; empty when nothing changes.
    pub changes: Vec<LineChange>,
}

/// A line of the lyrics that changes.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct LineChange {
    pub before: String,
    /// `None`: the line goes.
    pub after: Option<String>,
}

/// A text without times, without credits and adverts, and what was changed for that.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CleanText {
    /// The text left, with the line endings it had.
    pub text: String,
    /// As `CleanUp::changes`.
    pub changes: Vec<LineChange>,
}

/// What can stand before "by".
const DONE_BY: [&str; 10] = [
    "written",
    "composed",
    "produced",
    "co-produced",
    "mixed",
    "mastered",
    "arranged",
    "lyrics",
    "music",
    "words",
];

/// What can stand before "von".
const DONE_VON: [&str; 7] = [
    "geschrieben",
    "komponiert",
    "produziert",
    "gemischt",
    "gemastert",
    "text",
    "musik",
];

/// What can stand before a colon, next to the two lists above.
const ROLES: [&str; 45] = [
    "writer",
    "writers",
    "writer(s)",
    "songwriter",
    "songwriters",
    "songwriter(s)",
    "composer",
    "composers",
    "composer(s)",
    "lyricist",
    "lyricists",
    "lyricist(s)",
    "producer",
    "producers",
    "producer(s)",
    "arranger",
    "mixing",
    "mastering",
    "engineer",
    "komponist",
    "texter",
    "produzent",
    "produktion",
    "作词",
    "作詞",
    "作曲",
    "编曲",
    "編曲",
    "制作人",
    "製作人",
    "制作",
    "プロデュース",
    "プロデューサー",
    "混音",
    "混音师",
    "录音",
    "录音师",
    "人声录音",
    "母带工程师",
    "音频工程师",
    "编程",
    "艺人制作统筹",
    "器乐",
    "人声",
    "主人声",
];

/// How a line that names where the lyrics are from starts.
const SOURCES: [&str; 5] = [
    "lyrics provided by",
    "lyrics powered by",
    "lyrics licensed by",
    "lyrics from",
    "songtext von",
];

/// The endings of a bare web address. None is a word one sings ("call.me", "do.it").
const ENDINGS: [&str; 18] = [
    "com", "net", "org", "info", "biz", "de", "eu", "uk", "fr", "nl", "ru", "jp", "kr", "cn", "br",
    "io", "fm", "tv",
];

const EMBED: &str = "Embed";

/// What a line is, whatever stands around it.
#[derive(Clone, Copy, PartialEq, Eq)]
enum Kind {
    Empty,
    /// The song's title, or title and artist: stays, and at the start credits may follow it.
    Title,
    /// Goes wherever it stands.
    Advert,
    /// Goes at the start and at the end.
    Edge,
    /// Goes at the start.
    Start,
    Other,
}

/// The title and the artist as they are compared.
struct Names {
    title: Vec<String>,
    artist: Vec<String>,
}

/// A line on its way: its place in the song and its text as far as it was cut.
struct Left<'a> {
    at: usize,
    timed: bool,
    text: &'a str,
}

/// `lines` without credits at the start and the end and without adverts. `title` and `artist` are
/// the song's: a line that is the title, or has both, stays.
///
/// When more than half of the lines with text would go, or every line with a time, nothing changes.
#[must_use]
pub fn clean_up(lines: &[TimedLine], title: Option<&str>, artist: Option<&str>) -> CleanUp {
    let names = Names {
        title: words(title),
        artist: words(artist),
    };
    let mut left: Vec<Left> = lines
        .iter()
        .enumerate()
        .map(|(at, line)| Left {
            at,
            timed: line.start_ms.is_some(),
            text: &line.text,
        })
        .collect();
    // Again until nothing changes: behind an "Embed" can be a credit or another "Embed".
    while pass(&mut left, &names) {}

    let with_text = lines.iter().filter(|l| !l.text.trim().is_empty()).count();
    let still = left.iter().filter(|l| !l.text.trim().is_empty()).count();
    let was_timed = lines.iter().any(|l| l.start_ms.is_some());
    if still * 2 < with_text || (was_timed && !left.iter().any(|l| l.timed)) {
        return CleanUp {
            lines: lines.to_vec(),
            changes: Vec::new(),
        };
    }
    let mut changes = Vec::new();
    let mut kept = left.iter().peekable();
    for (at, line) in lines.iter().enumerate() {
        let after = kept.next_if(|l| l.at == at).map(|l| l.text.to_owned());
        if !line.text.trim().is_empty() && after.as_ref() != Some(&line.text) {
            changes.push(LineChange {
                before: line.text.clone(),
                after,
            });
        }
    }
    CleanUp {
        lines: left
            .iter()
            .map(|l| TimedLine {
                start_ms: lines[l.at].start_ms,
                text: l.text.to_owned(),
            })
            .collect(),
        changes,
    }
}

/// `clean_up` for a text without times. Line endings stay as they are; a text in which nothing goes
/// comes back as it was.
#[must_use]
pub fn clean_up_text(text: &str, title: Option<&str>, artist: Option<&str>) -> CleanText {
    // A carriage return before a line feed stays with its line; alone it ends one, as old programs
    // wrote it.
    let end = if text.contains('\r') && !text.contains('\n') {
        "\r"
    } else {
        "\n"
    };
    let lines: Vec<TimedLine> = text
        .split(end)
        .map(|line| TimedLine {
            start_ms: None,
            text: line.to_owned(),
        })
        .collect();
    let CleanUp { lines, mut changes } = clean_up(&lines, title, artist);
    for change in &mut changes {
        let shown = change.before.trim_end_matches('\r').len();
        change.before.truncate(shown);
    }
    let left: Vec<String> = lines.into_iter().map(|line| line.text).collect();
    CleanText {
        text: left.join(end),
        changes,
    }
}

/// Takes out of `left` what can be seen to go; whether anything changed.
fn pass(left: &mut Vec<Left>, names: &Names) -> bool {
    let cut = cut_embed(left, names);
    let untimed = !left.iter().any(|l| l.timed);
    let kinds: Vec<Kind> = left
        .iter()
        .map(|l| {
            if untimed && is_header(l.text) {
                Kind::Start
            } else {
                names.kind(l.text)
            }
        })
        .collect();
    let at_start = kinds.iter().take_while(|&&kind| kind != Kind::Other);
    let at_end = kinds
        .iter()
        .rev()
        .take_while(|kind| matches!(kind, Kind::Empty | Kind::Advert | Kind::Edge));
    let goes_at_start = |kind: &Kind| matches!(kind, Kind::Advert | Kind::Edge | Kind::Start);
    let goes_at_end = |kind: &Kind| matches!(kind, Kind::Advert | Kind::Edge);
    // Up to the innermost line that goes, the empty lines go too.
    let start = at_start
        .enumerate()
        .filter(|(_, kind)| goes_at_start(kind))
        .last()
        .map_or(0, |(i, _)| i + 1);
    let end = at_end
        .enumerate()
        .filter(|(_, kind)| goes_at_end(kind))
        .last()
        .map_or(kinds.len(), |(i, _)| kinds.len() - 1 - i);

    // Without any other line the title is what is sung, and the empty lines from the first on are
    // those between verses.
    let sung = if kinds.contains(&Kind::Other) {
        kinds.len()
    } else {
        let first = kinds.iter().position(|&kind| kind == Kind::Title);
        first.unwrap_or(kinds.len())
    };

    let before = left.len();
    let mut i = 0;
    left.retain(|_| {
        let kind = kinds[i];
        let stays = if i < start {
            kind == Kind::Title || (kind == Kind::Empty && (sung..end).contains(&i))
        } else {
            i < end && kind != Kind::Advert
        };
        i += 1;
        stays
    });
    cut || left.len() != before
}

/// Takes "Embed" with its number off the last line that has text; the line goes when nothing else
/// was in it. Whether there was one.
fn cut_embed(left: &mut Vec<Left>, names: &Names) -> bool {
    let Some(last) = left.iter().rposition(|l| !l.text.trim().is_empty()) else {
        return false;
    };
    let Some(rest) = left[last].text.trim_end().strip_suffix(EMBED) else {
        return false;
    };
    if names.kind(left[last].text) == Kind::Title {
        return false;
    }
    let bare = rest.trim_end_matches(|c: char| c.is_ascii_digit());
    if rest
        .trim()
        .trim_end_matches(|c: char| c.is_ascii_digit())
        .is_empty()
    {
        left.truncate(last);
        return true;
    }
    if rest.ends_with(char::is_whitespace) {
        return false;
    }
    // A number that is a word of its own may be sung: "back in 1999Embed".
    left[last].text = if bare.ends_with(char::is_whitespace) {
        rest
    } else {
        bare
    };
    true
}

impl Names {
    fn kind(&self, line: &str) -> Kind {
        let low = line
            .to_lowercase()
            .split_whitespace()
            .collect::<Vec<_>>()
            .join(" ");
        if low.is_empty() {
            return Kind::Empty;
        }
        let found = words(Some(line));
        if !self.title.is_empty() && found == self.title {
            return Kind::Title;
        }
        if ["http://", "https://", "www."]
            .iter()
            .any(|a| low.contains(a))
            || line.trim() == "You might also like"
        {
            return Kind::Advert;
        }
        if is_contributors(&low) {
            return Kind::Start;
        }
        if is_source(&low) || is_address(&low) {
            return Kind::Edge;
        }
        if self.both_in(&found) {
            return Kind::Title;
        }
        if is_credit(&low) {
            return Kind::Edge;
        }
        Kind::Other
    }

    /// Whether `line` has the title and, beside it, the artist.
    fn both_in(&self, line: &[String]) -> bool {
        let (title, artist) = (&self.title, &self.artist);
        if title.is_empty() || artist.is_empty() {
            return false;
        }
        let has_artist = |part: &[String]| part.windows(artist.len()).any(|w| w == artist);
        line.windows(title.len()).enumerate().any(|(i, w)| {
            w == title && (has_artist(&line[..i]) || has_artist(&line[i + title.len()..]))
        })
    }
}

fn words(text: Option<&str>) -> Vec<String> {
    normalise(text.unwrap_or_default())
        .split_whitespace()
        .map(str::to_owned)
        .collect()
}

/// "[ti:…]" and its like: a line of an LRC header.
fn is_header(line: &str) -> bool {
    line.trim()
        .strip_prefix('[')
        .and_then(|rest| rest.strip_suffix(']'))
        .and_then(|inner| inner.split_once(':'))
        .is_some_and(|(name, _)| is_header_name(name))
}

/// "12 contributors … lyrics", the first line of a copied page.
fn is_contributors(low: &str) -> bool {
    let rest = low.trim_start_matches(|c: char| c.is_ascii_digit());
    rest.len() < low.len()
        && rest.trim_start().starts_with("contributor")
        && rest.ends_with("lyrics")
}

fn is_source(low: &str) -> bool {
    SOURCES.iter().any(|source| {
        low.strip_prefix(source)
            .is_some_and(|rest| !rest.starts_with(char::is_alphanumeric))
    })
}

/// One word that is a web address: names joined by dots, a known ending, perhaps a path.
fn is_address(low: &str) -> bool {
    let host = low.split_once('/').map_or(low, |(host, _)| host);
    let Some((names, ending)) = host.rsplit_once('.') else {
        return false;
    };
    !low.contains(' ')
        && ENDINGS.contains(&ending)
        && names
            .split('.')
            .all(|name| !name.is_empty() && name.chars().all(|c| c.is_alphanumeric() || c == '-'))
}

/// "<roles> by <name>", "<roles> von <name>" or "<roles>: <name>".
fn is_credit(low: &str) -> bool {
    let credit = |roles: &str, name: &str, known: &dyn Fn(&str) -> bool| {
        name.contains(char::is_alphanumeric) && are_roles(roles, known)
    };
    let by = |role: &str| DONE_BY.contains(&role);
    let von = |role: &str| DONE_VON.contains(&role);
    let any = |role: &str| by(role) || von(role) || ROLES.contains(&role);
    low.split_once([':', '：']).is_some_and(|(roles, name)| {
        credit(roles, name, &any)
            || roles
                .strip_suffix(" by")
                .is_some_and(|r| credit(r, name, &by))
            || roles
                .strip_suffix(" von")
                .is_some_and(|r| credit(r, name, &von))
    }) || low
        .split_once(" by ")
        .is_some_and(|(roles, name)| credit(roles, name, &by))
        || low
            .split_once(" von ")
            .is_some_and(|(roles, name)| credit(roles, name, &von))
}

/// Whether `text` is one role or several joined by `,`, `&`, `/`, "and" or "und".
fn are_roles(text: &str, known: &dyn Fn(&str) -> bool) -> bool {
    let spaced = text.replace([',', '&', '/'], " and ");
    let mut roles = spaced
        .split_whitespace()
        .filter(|word| !matches!(*word, "and" | "und"))
        .peekable();
    roles.peek().is_some() && roles.all(known)
}
