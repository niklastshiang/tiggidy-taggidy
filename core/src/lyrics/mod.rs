//! Lyrics: text cleaning for the alignment model, CTC forced alignment, vocal separation and the
//! `align_lyrics` pipeline that joins them (SPEC-lyrics).

pub mod align;
pub mod clean;
pub mod cores;
pub mod ctc;
pub mod ffi;
pub mod lrclib;
pub mod separate;
pub mod text;
