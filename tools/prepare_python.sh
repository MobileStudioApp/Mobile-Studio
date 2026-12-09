#!/usr/bin/env bash
set -euo pipefail

VERSION="${1:-3.14.10}"
MINOR="${VERSION%.*}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

ASSETS="$ROOT/app/src/main/assets/python"
JNI="$ROOT/app/src/main/jniLibs"
mkdir -p "$ASSETS"

declare -A TARGETS=( ["arm64-v8a"]="aarch64" ["x86_64"]="x86_64" )

for ABI in "${!TARGETS[@]}"; do
  ARCH="${TARGETS[$ABI]}"
  NAME="python-${VERSION}-${ARCH}-linux-android.tar.gz"
  echo "==> $ABI: downloading $NAME"
  curl -fL --retry 3 -o "$WORK/$NAME" "https://www.python.org/ftp/python/${VERSION}/${NAME}"
  mkdir -p "$WORK/$ABI"
  tar -xzf "$WORK/$NAME" -C "$WORK/$ABI"

  LIBDIR="$(find "$WORK/$ABI" -type f -name "libpython${MINOR}.so" -printf '%h\n' | head -n1)"
  if [ -z "$LIBDIR" ]; then
    echo "libpython${MINOR}.so not found in the archive for $ABI" >&2
    find "$WORK/$ABI" -maxdepth 3 | head -50 >&2
    exit 1
  fi
  STDLIB="$LIBDIR/python${MINOR}"
  if [ ! -d "$STDLIB" ]; then
    echo "Standard library directory $STDLIB not found" >&2
    exit 1
  fi

  mkdir -p "$JNI/$ABI"
  for so in "$LIBDIR"/lib*.so; do
    cp "$so" "$JNI/$ABI/$(basename "$so")"
  done

  STAGE="$WORK/stage-$ABI"
  mkdir -p "$STAGE/lib"
  cp -a "$STDLIB" "$STAGE/lib/python${MINOR}"
  rm -rf "$STAGE/lib/python${MINOR}"/{test,tests,idlelib,tkinter,turtledemo,config-*}
  find "$STAGE" -name '__pycache__' -type d -prune -exec rm -rf {} +

  (cd "$STAGE" && zip -qr "$ASSETS/stdlib-${ABI}.zip" lib)
  echo "==> $ABI: wrote stdlib-${ABI}.zip and $(ls "$JNI/$ABI" | wc -l) native libraries"
done

echo "$VERSION" > "$ASSETS/VERSION"
echo "Done. Python ${VERSION} is staged for arm64-v8a and x86_64."
echo "armeabi-v7a and x86 have no official Python build; the app runs there without Python."
