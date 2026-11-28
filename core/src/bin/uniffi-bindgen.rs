//! Generates the Kotlin bindings for the core (`cargo run --features bindgen --bin uniffi-bindgen`).

fn main() {
    uniffi::uniffi_bindgen_main();
}
