//! duplicates-1: the raw fingerprint of the first 120 s of every file named on the command line, as
//! the app makes it. One line per file: `path<TAB>raw,raw,...`, or `path<TAB>error: reason`.

use std::fs::File;
use std::path::Path;

use tiggidy_core::identify::fingerprint::raw_fingerprint;

fn main() {
    for path in std::env::args().skip(1) {
        let hint = Path::new(&path).extension().and_then(|e| e.to_str()).map(str::to_lowercase);
        let print = File::open(&path)
            .map_err(|e| e.to_string())
            .and_then(|file| raw_fingerprint(file, hint.as_deref()).map_err(|e| e.to_string()));
        match print {
            Ok(raw) => {
                let raw: Vec<String> = raw.iter().map(u32::to_string).collect();
                println!("{path}\t{}", raw.join(","));
            }
            Err(why) => println!("{path}\terror: {why}"),
        }
    }
}
