//! Reading the Cover Art Archive's listing of a release's images.

use serde_json::Value;

use super::CoverError;

/// One image of a listing.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ArchiveImage {
    /// Marked as the release's front.
    pub front: bool,
    /// Its types (`Front`, `Back`, `Medium`, …).
    pub types: Vec<String>,
    /// Approved by an editor.
    pub approved: bool,
    /// The original upload.
    pub image: String,
    /// The 250 px thumbnail.
    pub thumb_250: Option<String>,
    /// The 500 px thumbnail.
    pub thumb_500: Option<String>,
    /// The 1200 px thumbnail; older images have none.
    pub thumb_1200: Option<String>,
}

/// Reads a release's listing.
///
/// # Errors
///
/// `Answer` when the body is not JSON with an `images` list.
#[uniffi::export]
pub fn parse_listing(body: &str) -> Result<Vec<ArchiveImage>, CoverError> {
    let listing: Value = serde_json::from_str(body)
        .map_err(|error| CoverError::Answer(format!("not JSON: {error}")))?;
    let images = listing
        .get("images")
        .and_then(Value::as_array)
        .ok_or_else(|| CoverError::Answer("no images list".to_owned()))?;
    Ok(images.iter().filter_map(image).collect())
}

/// An image without its own URL is skipped; `small` and `large` are the older names of the 250
/// and 500 px thumbnails.
fn image(value: &Value) -> Option<ArchiveImage> {
    let text = |value: &Value, key: &str| value.get(key).and_then(Value::as_str).map(str::to_owned);
    let thumbnails = value.get("thumbnails").unwrap_or(&Value::Null);
    let thumb = |key: &str, old: &str| text(thumbnails, key).or_else(|| text(thumbnails, old));
    Some(ArchiveImage {
        front: value.get("front").and_then(Value::as_bool) == Some(true),
        types: value
            .get("types")
            .and_then(Value::as_array)
            .map_or_else(Vec::new, |types| {
                types
                    .iter()
                    .filter_map(Value::as_str)
                    .map(str::to_owned)
                    .collect()
            }),
        approved: value.get("approved").and_then(Value::as_bool) == Some(true),
        image: text(value, "image")?,
        thumb_250: thumb("250", "small"),
        thumb_500: thumb("500", "large"),
        thumb_1200: text(thumbnails, "1200"),
    })
}
