//! lyrics-12: `clean_up` over real lyrics. Reads `songs.json` and `lrclib.jsonl` from the folder
//! given and writes `changes.jsonl` there: one line per text that changes, with every line that
//! goes or is cut. `edges.jsonl` has the
//! first and last three lines left of every text, to look for what the lists miss. Prints
//! counts only.

use std::collections::BTreeMap;
use std::error::Error;
use std::fs::{read_to_string, write};
use std::path::Path;

use serde_json::{Value, json};
use tiggidy_core::lyrics::clean::clean_up;
use tiggidy_core::tags::{TimedLine, lrc::parse_lrc};

fn lines(text: &str) -> (bool, Vec<TimedLine>) {
    if let Some(lrc) = parse_lrc(text) && lrc.lines.iter().any(|l| l.start_ms.is_some()) {
        return (true, lrc.lines);
    }
    (false, text.lines().map(|l| TimedLine { start_ms: None, text: l.trim().to_owned() }).collect())
}

fn main() -> Result<(), Box<dyn Error>> {
    let dir = std::env::args().nth(1).ok_or("the work folder")?;
    let dir = Path::new(&dir);
    let songs: Vec<Value> = serde_json::from_str(&read_to_string(dir.join("songs.json"))?)?;
    let mut texts: Vec<(usize, &str, String)> = Vec::new();
    for (i, song) in songs.iter().enumerate() {
        for kind in ["tag", "lrc"] {
            if let Some(text) = song[kind].as_str() {
                texts.push((i, kind, text.to_owned()));
            }
        }
    }
    for line in read_to_string(dir.join("lrclib.jsonl")).unwrap_or_default().lines() {
        let got: Value = serde_json::from_str(line)?;
        let i = usize::try_from(got["song"].as_u64().ok_or("song")?)?;
        for kind in ["synced", "plain"] {
            if let Some(text) = got[kind].as_str() {
                texts.push((i, kind, text.to_owned()));
            }
        }
    }
    let mut count: BTreeMap<String, [usize; 4]> = BTreeMap::new();
    let (mut changes, mut edges) = (String::new(), String::new());
    for (i, kind, text) in &texts {
        let (timed, lines) = lines(text);
        let with_text: Vec<&str> =
            lines.iter().map(|l| l.text.as_str()).filter(|t| !t.trim().is_empty()).collect();
        if with_text.is_empty() {
            continue;
        }
        let song = &songs[*i];
        let cleaned = clean_up(&lines, song["title"].as_str(), song["artist"].as_str());
        let again = clean_up(&cleaned.lines, song["title"].as_str(), song["artist"].as_str());
        assert!(again.changes.is_empty(), "song {i} {kind}: cleaning twice changes more");
        let n = count.entry(format!("{kind}, {}", if timed { "timed" } else { "plain" })).or_default();
        n[0] += 1;
        n[1] += with_text.len();
        if !cleaned.changes.is_empty() {
            n[2] += 1;
            n[3] += cleaned.changes.len();
            let rows: Vec<Value> =
                cleaned.changes.iter().map(|c| json!([c.before, c.after])).collect();
            changes += &format!("{}\n", json!({"song": i, "kind": kind, "of": with_text.len(), "changes": rows}));
        }
        let left: Vec<&str> =
            cleaned.lines.iter().map(|l| l.text.as_str()).filter(|t| !t.trim().is_empty()).collect();
        let tail = left.len().saturating_sub(3);
        edges += &format!("{}\n", json!({"song": i, "kind": kind,
            "first": left.iter().take(3).collect::<Vec<_>>(), "last": &left[tail..]}));
    }
    write(dir.join("changes.jsonl"), changes)?;
    write(dir.join("edges.jsonl"), edges)?;
    for (kind, [texts, lines, changed, gone]) in count {
        println!("{kind}: {texts} texts, {lines} lines; {changed} texts change, {gone} lines");
    }
    Ok(())
}
