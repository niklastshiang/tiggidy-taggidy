//! Tiny ONNX models written as protobuf bytes (CONSTRAINTS.md keeps model files out of git). Only
//! the few messages these graphs need are encoded: `ModelProto`, `GraphProto`, `NodeProto`,
//! `AttributeProto`, `ValueInfoProto`, `TypeProto` and the tensor shape. Shared by integration
//! tests with `mod onnx;`.

use std::cell::RefCell;
use std::path::PathBuf;
use std::sync::atomic::{AtomicUsize, Ordering};

/// A directory removed when dropped.
struct Scratch(PathBuf);

impl Drop for Scratch {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

thread_local! {
    /// The directory of the test running on this thread; the test's thread ends with the test (also
    /// when it panics), which drops the directory.
    static SCRATCH: RefCell<Option<Scratch>> = const { RefCell::new(None) };
}

/// A directory for the files of the test running on this thread, created on the first call and
/// removed when the test ends. One per test, so tests that write the same names cannot truncate
/// each other's files, and nothing is left in the temp folder.
pub fn test_dir(prefix: &str) -> PathBuf {
    static COUNT: AtomicUsize = AtomicUsize::new(0);
    SCRATCH.with(|scratch| {
        let mut scratch = scratch.borrow_mut();
        let dir = scratch.get_or_insert_with(|| {
            let n = COUNT.fetch_add(1, Ordering::Relaxed);
            let dir =
                std::env::temp_dir().join(format!("tiggidy-{prefix}-{}-{n}", std::process::id()));
            std::fs::create_dir_all(&dir).expect("temp dir");
            Scratch(dir)
        });
        dir.0.clone()
    })
}

/// One dimension of a declared tensor shape.
#[derive(Debug, Clone, Copy)]
pub enum Dim {
    /// A fixed size; a run with another size is an error.
    Fixed(i64),
    /// A named, dynamic size.
    Dynamic(&'static str),
}

/// ONNX element type `FLOAT`.
const FLOAT: u64 = 1;
/// ONNX element type `INT32`.
const INT32: u64 = 6;

/// The wire type of a length-delimited field.
const LEN: u64 = 2;
/// The wire type of a varint field.
const VARINT: u64 = 0;

/// A protobuf varint.
fn varint(mut value: u64) -> Vec<u8> {
    let mut out = Vec::new();
    loop {
        let byte = u8::try_from(value & 0x7f).expect("seven bits fit a byte");
        value >>= 7;
        if value == 0 {
            out.push(byte);
            return out;
        }
        out.push(byte | 0x80);
    }
}

/// A field header: field number and wire type.
fn key(field: u64, wire: u64) -> Vec<u8> {
    varint(field << 3 | wire)
}

/// A length-delimited field (string, bytes or embedded message).
fn bytes_field(field: u64, payload: &[u8]) -> Vec<u8> {
    let mut out = key(field, LEN);
    out.extend(varint(payload.len() as u64));
    out.extend_from_slice(payload);
    out
}

/// A varint field.
fn int_field(field: u64, value: u64) -> Vec<u8> {
    let mut out = key(field, VARINT);
    out.extend(varint(value));
    out
}

/// `ValueInfoProto` of a tensor with the given element type and dimensions.
fn value_info(name: &str, elem_type: u64, dims: &[Dim]) -> Vec<u8> {
    let mut shape = Vec::new();
    for dim in dims {
        let dimension = match dim {
            // dim_value is an int64; a negative size is never written here.
            Dim::Fixed(n) => int_field(1, u64::try_from(*n).expect("sizes are not negative")),
            Dim::Dynamic(param) => bytes_field(2, param.as_bytes()),
        };
        shape.extend(bytes_field(1, &dimension));
    }
    let mut tensor = int_field(1, elem_type);
    tensor.extend(bytes_field(2, &shape));
    let type_proto = bytes_field(1, &tensor);
    let mut out = bytes_field(1, name.as_bytes());
    out.extend(bytes_field(2, &type_proto));
    out
}

/// `NodeProto`, with an optional integer attribute.
fn node(op: &str, inputs: &[&str], output: &str, attribute: Option<(&str, u64)>) -> Vec<u8> {
    let mut out = Vec::new();
    for input in inputs {
        out.extend(bytes_field(1, input.as_bytes()));
    }
    out.extend(bytes_field(2, output.as_bytes()));
    out.extend(bytes_field(4, op.as_bytes()));
    if let Some((name, value)) = attribute {
        // AttributeProto: name = 1, i = 3, type = 20 (INT = 2).
        let mut attr = bytes_field(1, name.as_bytes());
        attr.extend(int_field(3, value));
        attr.extend(int_field(20, 2));
        out.extend(bytes_field(5, &attr));
    }
    out
}

/// A `ModelProto` around one node.
fn model(node: &[u8], inputs: &[Vec<u8>], output: &[u8]) -> Vec<u8> {
    model_with(&[node.to_vec()], inputs, &[output.to_vec()], 17)
}

/// A `ModelProto` with any number of nodes and outputs, in operator set `opset_version`.
fn model_with(
    nodes: &[Vec<u8>],
    inputs: &[Vec<u8>],
    outputs: &[Vec<u8>],
    opset_version: u64,
) -> Vec<u8> {
    let mut graph = Vec::new();
    for node in nodes {
        graph.extend(bytes_field(1, node));
    }
    graph.extend(bytes_field(2, b"test"));
    for input in inputs {
        graph.extend(bytes_field(11, input));
    }
    for output in outputs {
        graph.extend(bytes_field(12, output));
    }
    // OperatorSetIdProto: domain = 1 (empty is the default domain), version = 2.
    let opset = int_field(2, opset_version);
    let mut out = int_field(1, 8); // ir_version
    out.extend(bytes_field(8, &opset));
    out.extend(bytes_field(7, &graph));
    out
}

/// `y = Identity(x)` over `dims`, all `FLOAT`.
#[must_use]
pub fn identity(dims: &[Dim]) -> Vec<u8> {
    identity_named("x", "y", dims)
}

/// `c = op(a, b)` for a binary operator such as `Add`, `Sub` or `Mul`, over `dims`, all `FLOAT`.
#[must_use]
pub fn binary(op: &str, dims: &[Dim]) -> Vec<u8> {
    binary_named(op, "a", "b", "c", dims)
}

/// `y = Cast(x, to = INT32)`: a network whose output is not a float tensor.
#[must_use]
pub fn cast_to_int(dims: &[Dim]) -> Vec<u8> {
    model(
        &node("Cast", &["x"], "y", Some(("to", INT32))),
        &[value_info("x", FLOAT, dims)],
        &value_info("y", INT32, dims),
    )
}

/// `out = Identity(input)` over `dims`, all `FLOAT`, with the names a real network uses.
#[must_use]
pub fn identity_named(input: &str, out: &str, dims: &[Dim]) -> Vec<u8> {
    model(
        &node("Identity", &[input], out, None),
        &[value_info(input, FLOAT, dims)],
        &value_info(out, FLOAT, dims),
    )
}

/// `out = op(a, b)` over `dims`, all `FLOAT`, with the names a real network uses.
#[must_use]
pub fn binary_named(op: &str, a: &str, b: &str, out: &str, dims: &[Dim]) -> Vec<u8> {
    model(
        &node(op, &[a, b], out, None),
        &[value_info(a, FLOAT, dims), value_info(b, FLOAT, dims)],
        &value_info(out, FLOAT, dims),
    )
}

/// `out = Unsqueeze(input, axes = [2])`: `[a, n]` in, `[a, n, 1]` out (operator set 11, where the
/// axes are an attribute). The shape of a network's logits, with one label.
#[must_use]
pub fn unsqueeze_last(input: &str, out: &str) -> Vec<u8> {
    let mut node = bytes_field(1, input.as_bytes());
    node.extend(bytes_field(2, out.as_bytes()));
    node.extend(bytes_field(4, b"Unsqueeze"));
    // AttributeProto: name = 1, ints = 8 (one varint), type = 20 (INTS = 7).
    let mut attr = bytes_field(1, b"axes");
    attr.extend(int_field(8, 2));
    attr.extend(int_field(20, 7));
    node.extend(bytes_field(5, &attr));
    let dims_in = [Dim::Dynamic("a"), Dim::Dynamic("n")];
    let dims_out = [Dim::Dynamic("a"), Dim::Dynamic("n"), Dim::Fixed(1)];
    model_with(
        &[node],
        &[value_info(input, FLOAT, &dims_in)],
        &[value_info(out, FLOAT, &dims_out)],
        11,
    )
}

/// Two identities side by side: `first = Identity(a)` over `dims_a`, `second = Identity(b)` over
/// `dims_b`.
#[must_use]
pub fn two_identities(
    a: &str,
    b: &str,
    first: &str,
    second: &str,
    dims_a: &[Dim],
    dims_b: &[Dim],
) -> Vec<u8> {
    model_with(
        &[
            node("Identity", &[a], first, None),
            node("Identity", &[b], second, None),
        ],
        &[value_info(a, FLOAT, dims_a), value_info(b, FLOAT, dims_b)],
        &[
            value_info(first, FLOAT, dims_a),
            value_info(second, FLOAT, dims_b),
        ],
        17,
    )
}

/// An `AttributeProto` holding one integer: name = 1, i = 3, type = 20 (INT = 2).
fn int_attribute(name: &str, value: u64) -> Vec<u8> {
    let mut attr = bytes_field(1, name.as_bytes());
    attr.extend(int_field(3, value));
    attr.extend(int_field(20, 2));
    attr
}

/// An `AttributeProto` holding a list of one integer: name = 1, ints = 8, type = 20 (INTS = 7).
fn ints_attribute(name: &str, value: u64) -> Vec<u8> {
    let mut attr = bytes_field(1, name.as_bytes());
    attr.extend(int_field(8, value));
    attr.extend(int_field(20, 7));
    attr
}

/// `NodeProto` with any attributes.
fn node_with(op: &str, input: &str, output: &str, attributes: &[Vec<u8>]) -> Vec<u8> {
    let mut out = bytes_field(1, input.as_bytes());
    out.extend(bytes_field(2, output.as_bytes()));
    out.extend(bytes_field(4, op.as_bytes()));
    for attribute in attributes {
        out.extend(bytes_field(5, attribute));
    }
    out
}

/// `out = ReduceMean(input, axes = [axis], keepdims = 0)`.
fn mean_node(input: &str, out: &str, axis: u64) -> Vec<u8> {
    let attributes = [ints_attribute("axes", axis), int_attribute("keepdims", 0)];
    node_with("ReduceMean", input, out, &attributes)
}

/// A stand-in for MAEST: `logits = mean over the rows of input_values`, `[1, rows, bands]` in,
/// `[1, bands]` out. What comes out shows which rows went in.
#[must_use]
pub fn mean_of_rows(rows: i64, bands: i64) -> Vec<u8> {
    let dims_in = [Dim::Fixed(1), Dim::Fixed(rows), Dim::Fixed(bands)];
    let dims_out = [Dim::Fixed(1), Dim::Fixed(bands)];
    model_with(
        &[mean_node("input_values", "logits", 1)],
        &[value_info("input_values", FLOAT, &dims_in)],
        &[value_info("logits", FLOAT, &dims_out)],
        17,
    )
}

/// A stand-in for MAEST with its 400 styles: `[1, rows, bands]` in, `[1, 400]` out, the mean over
/// the rows of each band, the bands repeated up to 400 (operator set 9: `Concat` and `Slice` with
/// attributes). Style `k` gets the mean of band `k % bands`.
///
/// # Panics
///
/// When `bands` is not positive.
#[must_use]
pub fn four_hundred_of_rows(rows: i64, bands: i64) -> Vec<u8> {
    let dims_in = [Dim::Fixed(1), Dim::Fixed(rows), Dim::Fixed(bands)];
    let copies = usize::try_from((400 + bands - 1) / bands).expect("bands are positive");
    let side_by_side = node(
        "Concat",
        &vec!["means"; copies],
        "repeated",
        Some(("axis", 1)),
    );
    let reduce = [ints_attribute("axes", 1), int_attribute("keepdims", 0)];
    let cut = [
        ints_attribute("axes", 1),
        ints_attribute("starts", 0),
        ints_attribute("ends", 400),
    ];
    model_with(
        &[
            node_with("ReduceMean", "input_values", "means", &reduce),
            side_by_side,
            node_with("Slice", "repeated", "logits", &cut),
        ],
        &[value_info("input_values", FLOAT, &dims_in)],
        &[value_info(
            "logits",
            FLOAT,
            &[Dim::Fixed(1), Dim::Fixed(400)],
        )],
        9,
    )
}

/// A stand-in for `EffNet`: `[n, rows, bands]` in; the first output is the mean over each patch's
/// rows (`[n, bands]`), the second, `embeddings`, the mean over the bands of each of its rows
/// (`[n, rows]`).
#[must_use]
pub fn means_of_patches(rows: i64, bands: i64) -> Vec<u8> {
    let dims_in = [Dim::Dynamic("n"), Dim::Fixed(rows), Dim::Fixed(bands)];
    model_with(
        &[
            mean_node("melspectrogram", "activations", 1),
            mean_node("melspectrogram", "embeddings", 2),
        ],
        &[value_info("melspectrogram", FLOAT, &dims_in)],
        &[
            value_info(
                "activations",
                FLOAT,
                &[Dim::Dynamic("n"), Dim::Fixed(bands)],
            ),
            value_info("embeddings", FLOAT, &[Dim::Dynamic("n"), Dim::Fixed(rows)]),
        ],
        17,
    )
}

/// A stand-in for the Jamendo head: of `embeddings` (`[n, size]`, `size` as given) the `count`
/// columns from `from` on, as `[n, count]` (operator set 9, where `Slice` takes its bounds as
/// attributes). Answer `k` is the embedding's number `from + k`, so a test can tell which of the
/// embedding's numbers each answer holds.
#[must_use]
pub fn columns_of_embeddings(from: u64, count: u64, size: Dim) -> Vec<u8> {
    let attributes = [
        ints_attribute("axes", 1),
        ints_attribute("starts", from),
        ints_attribute("ends", from + count),
    ];
    model_with(
        &[node_with("Slice", "embeddings", "activations", &attributes)],
        &[value_info("embeddings", FLOAT, &[Dim::Dynamic("n"), size])],
        &[value_info(
            "activations",
            FLOAT,
            &[
                Dim::Dynamic("n"),
                Dim::Fixed(i64::try_from(count).expect("a small count")),
            ],
        )],
        9,
    )
}

/// Every test file that takes this module uses some of its graphs; this uses all of them.
#[test]
fn every_graph_is_built() {
    let dims = [Dim::Dynamic("n"), Dim::Fixed(2)];
    let graphs = [
        identity(&dims),
        binary("Add", &dims),
        cast_to_int(&dims),
        identity_named("in", "out", &dims),
        binary_named("Mul", "a", "b", "c", &dims),
        unsqueeze_last("in", "out"),
        two_identities("a", "b", "c", "d", &dims, &dims),
        mean_of_rows(4, 2),
        four_hundred_of_rows(4, 96),
        means_of_patches(4, 2),
        columns_of_embeddings(1, 2, Dim::Dynamic("size")),
    ];
    assert!(graphs.iter().all(|graph| !graph.is_empty()));
}
