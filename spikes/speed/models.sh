# Sourced by accuracy.sh and phone.sh: the models in models/ (never in git), each with its hash.
# Demucs and MMS come from the alignment spike's folder when they are there.
hf=https://huggingface.co
potlyrics=$hf/Mes51/potlyrics-align/resolve/c30e0817def29f3689809105a268ead3450a17d9
htd=$hf/KTibow/HTD_16k/resolve/6062ddfd7301c1b2df12084e0d01db7e3bb6cc8d

model() { # NAME URL SHA256
  local file=models/$1 old=../alignment-phone/models/$1
  mkdir -p models
  if [ ! -f "$file" ]; then
    if [ -f "$old" ]; then
      cp "$old" "$file.part"
    else
      curl -fL --retry 3 -o "$file.part" "$2"
    fi
    if ! echo "$3  $file.part" | sha256sum -c --quiet -; then
      rm "$file.part"
      echo "models.sh: $1 is not the file that was expected" >&2
      return 1
    fi
    mv "$file.part" "$file"
  fi
}

get_models() {
  model htdemucs.onnx "$potlyrics/htdemucs.onnx" \
      bcb958a7d78ee82a393cc7de7c97e2a48788c0366905a8094ec335101130216e &&
    model mms.onnx "$potlyrics/mms.onnx" \
      63937a0ba6b7bd1e3145b4b13696491a08855ec8f67b61465a22a8866aaa2421 &&
    model htd_16k.onnx "$htd/model_fp16.onnx" \
      1a91f51a11743ad07ff2bc1ac1326b1d9a55e624e131f796776b224faf335f49
}
