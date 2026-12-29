//! The tiny ONNX model, written out as protobuf by hand so that no tool and no model file is
//! needed: `y = MatMul(x, x)` on a square float matrix, large enough that ONNX Runtime splits it
//! among its threads.

/// The side of the matrix.
pub const SIDE: usize = 384;

/// A protobuf varint.
fn varint(mut value: u64, out: &mut Vec<u8>) {
    while value >= 0x80 {
        out.push((value & 0x7f) as u8 | 0x80);
        value >>= 7;
    }
    out.push(value as u8);
}

/// A field of wire type 0.
fn number(field: u64, value: u64) -> Vec<u8> {
    let mut out = Vec::new();
    varint(field << 3, &mut out);
    varint(value, &mut out);
    out
}

/// A field of wire type 2: a string or a message.
fn bytes(field: u64, value: &[u8]) -> Vec<u8> {
    let mut out = Vec::new();
    varint(field << 3 | 2, &mut out);
    varint(value.len() as u64, &mut out);
    out.extend_from_slice(value);
    out
}

/// A `ValueInfoProto`: a float matrix of `SIDE` x `SIDE`.
fn matrix(name: &str) -> Vec<u8> {
    let dimension = bytes(1, &number(1, SIDE as u64));
    let shape = [dimension.clone(), dimension].concat();
    let tensor = [number(1, 1), bytes(2, &shape)].concat();
    [bytes(1, name.as_bytes()), bytes(2, &bytes(1, &tensor))].concat()
}

/// The model's bytes (ONNX IR 8, opset 13).
pub fn tiny_model() -> Vec<u8> {
    let node = [
        bytes(1, b"x"),
        bytes(1, b"x"),
        bytes(2, b"y"),
        bytes(4, b"MatMul"),
    ]
    .concat();
    let graph = [
        bytes(1, &node),
        bytes(2, b"tiny"),
        bytes(11, &matrix("x")),
        bytes(12, &matrix("y")),
    ]
    .concat();
    [number(1, 8), bytes(7, &graph), bytes(8, &number(2, 13))].concat()
}
