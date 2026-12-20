#!/usr/bin/env bash
set -euo pipefail
root="$1/musicflow-ai"
license="$2"
mkdir -p "$root"
base="https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/826711e54e001c83835913827a843d8dd0a1def9"
expected="4278337fd0ff3c68bfb6291042cad8ab363e1d9fbc43dcb499fe91c871902474"
download() {
  curl --proto '=https' --proto-redir '=https' --fail --location --retry 2 --connect-timeout 15 --max-time 150 --silent --show-error "$1" -o "$2.tmp"
  mv "$2.tmp" "$2"
}
if ! (cd "$root" && printf '%s  model.onnx\n' "$expected" | sha256sum -c - >/dev/null 2>&1); then
  download "$base/onnx/model_qint8_arm64.onnx?download=true" "$root/model.onnx"
fi
(cd "$root" && printf '%s  model.onnx\n' "$expected" | sha256sum -c -)
if [ ! -s "$root/vocab.txt" ]; then
  download "$base/vocab.txt" "$root/vocab.txt"
fi
python3 - "$root/vocab.txt" <<'PY'
import pathlib,sys
words=pathlib.Path(sys.argv[1]).read_text(encoding='utf-8').splitlines()
assert len(words)==30522 and len(set(words))==len(words)
assert words[0]=='[PAD]' and words[100:103]==['[UNK]','[CLS]','[SEP]']
PY
cp "$license" "$root/LICENSE-APACHE-2.0.txt"
cat > "$root/NOTICE.txt" <<'NOTICE'
Model: sentence-transformers/all-MiniLM-L6-v2, pinned revision 826711e54e001c83835913827a843d8dd0a1def9.
Model and vocabulary licensed Apache-2.0 as stated on the Hugging Face model card.
https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2
Model is unmodified quantized ONNX artifact from model repository.
NOTICE
