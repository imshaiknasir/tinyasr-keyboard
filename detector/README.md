# Detector source supplement for provisional Hex+ 0.2.9 source-only tree

These scripts are the offline conversion and build recipe for the optional detector kit members. This source-only tree does not track those provisioned members. Their public checksums remain in `tools/inputs.sha256`:

| Kit path | SHA-256 |
|---|---|
| `hex/android/local-tinyasr/assets/lid.ort` | `4af068571f312c6b011d925872b9d83d7dc7d92cf1a8014a90becac21f6eaab4` |
| `hex/android/local-tinyasr/jniLibs/arm64-v8a/libhexlid.so` | `44ad066b2c59a64efd7265b948d30bb55c40a5922bf7dae8cc99f5e0e7e5815d` |
| `hex/android/local-tinyasr/assets/licenses/lid-notices.txt` | `e48e29a745a12f44bf59f7aea7bef91f51a353de9446bd579ea0368b98ad1633` |

This tree is provisional and source-only. It is not a release and not complete corresponding source.

Two reconstructions must stay distinct:

1. **Historical transformation of the pinned original binary.** `TRANSFORM.md` and `audit/redact.py` rewrite diagnostic prefixes in the private original `libhexlid.so` SHA-256 `1f43a5a49c557939dece50e280644b88fc1a577c5045685db94b7f8933a4c896` to produce the sanitized kit pin above. That original file contains private build roots and is not in this tree. A recipient lacking those exact original bytes cannot reproduce the transformation from public source alone. This path does not prove a clean public rebuild.
2. **Unproven clean detector rebuild from source.** The scripts below, plus the pinned classifier, loader override, patches, CMake, conversion and import validation, are the current public recipe. They have not been shown to emit the sanitized kit pin. Independent review requires compiler file, macro and debug prefix mapping and independent validation before any clean rebuild can be treated as corresponding to that pin.

`prepare.py` pins the detector sources by SHA-256:

- `classifier.cc` `164e3700d7b1db9bb94be19ab84a62df987c842fa1a112e6680822355ff2c17b`
- `ort-deny-loader.inc` `7504e210e84e22249a979bb587c5c63d110b003a9276de207019bb3627fa513a`
- `target.cmake` `065f16da3ef68cc2bbef82aad0c691cf641d83ba31fa5623e0e0e2d2c4a2f03f`
- `check-imports.cmake` `afa79ee87aab525cf40363b1a7b99dbfb520e157e2a6626cb61e3fe3bca8c020`

## Stage this repository for the detector scripts

`prepare.py` and `build.sh` expect a work directory with this layout:

```
work/
  app/                  # this repository, without .git
  prepare.py
  build.sh
  configure.sh
  convert.cc
  convert.cmake
  dependencies.txt
  ort-paths.txt
  ort-source/
  eigen-verified/
  archives/
  lang_classifier_95.onnx
  kitware/CMake.app
```

From a fresh writable directory with no spaces in its path, export only tracked files from the index. Do not copy the working tree, untracked files, ignored files, or `.git`:

```sh
# REPO is this source-only checkout. WORK is an empty directory outside any Git repository.
mkdir -p "$WORK/app"
git -C "$REPO" checkout-index -a -f --prefix="$WORK/app/"
cp "$WORK/app"/detector/prepare.py "$WORK/app"/detector/build.sh "$WORK/app"/detector/configure.sh \
   "$WORK/app"/detector/convert.cc "$WORK/app"/detector/convert.cmake \
   "$WORK/app"/detector/dependencies.txt "$WORK/app"/detector/ort-paths.txt "$WORK/"
cd "$WORK"
```

`git checkout-index -a` writes the tracked index only. That is the clean source export for this provisional staged tree.

Confirm these staged files exist before building:

- `app/native/lid/classifier.cc`
- `app/native/lid/ort-deny-loader.inc`
- `app/native/lid/target.cmake`
- `app/hex/android/app/src/main/cpp/check-imports.cmake`

## Provision source inputs

Use macOS arm64, AppleClang 21.0.0.21000101, Python 3.9+, Git, Bash, and `ANDROID_HOME` containing NDK 27.2.12479018 and SDK CMake 3.22.1 with Ninja. Preserve line endings. Obtain these inputs before the offline build. This tree does not download them.

| Directory | Public repository | Commit or pin |
|---|---|---|
| `app` | This staged repository with `native/lid/` and `hex/android/app/src/main/cpp/check-imports.cmake` | SHA-256 pins in `prepare.py` |
| `ort-source` | https://github.com/microsoft/onnxruntime | `f217402897f40ebba457e2421bc0a4702771968e` |
| `eigen-verified` | https://gitlab.com/libeigen/eigen | `1d8b82b0740839c0de7f1242a3585e3390ff5f33` |

`build.sh` also runs `app/hex/android/app/src/main/cpp/check-imports.cmake`. That file must match SHA-256 `afa79ee87aab525cf40363b1a7b99dbfb520e157e2a6626cb61e3fe3bca8c020`.

For the original ONNX Runtime 1.22.0 source selection use a no-checkout clone, then run

    git -C ort-source sparse-checkout set --no-cone --stdin < ort-paths.txt
    git -C ort-source checkout --detach f217402897f40ebba457e2421bc0a4702771968e

Use the Eigen Git revision directly. Its tree is `3de9ea2629ae2b4833ef3fb3844cd7a2e32f7020`. Put the ten ZIPs in `dependencies.txt` in `archives/` using their URL basenames. They come from [ORT's manifest](https://github.com/microsoft/onnxruntime/blob/f217402897f40ebba457e2421bc0a4702771968e/cmake/deps.txt). The script verifies their SHA-256 hashes.

Extract [CMake 3.31.8](https://github.com/Kitware/CMake/releases/download/v3.31.8/cmake-3.31.8-macos-universal.tar.gz) so `kitware/CMake.app` exists. Archive SHA-256 is `d1449f969c54d5c00886d5b643340d493dfb3c81cb39ee29b35453395c11ebf7`.

Place [Silero LC95 ONNX](https://github.com/snakers4/silero-vad/blob/0480df078b4429db314feec47853b9bfd2bbba49/files/lang_classifier_95.onnx) here as `lang_classifier_95.onnx`. The raw file has 16,972,591 bytes and SHA-256 `12a91f706ad6ca5a5eba4e84a96739d077e56f121ec71db86a752f62e218a227`. [Class labels](https://github.com/snakers4/silero-vad/blob/0480df078b4429db314feec47853b9bfd2bbba49/files/lang_dict_95.json) are for reference only. [Silero MIT license](https://github.com/snakers4/silero-vad/blob/0480df078b4429db314feec47853b9bfd2bbba49/LICENSE).

## Recreate the three optional kit inputs

    bash build.sh

`prepare.py` applies ORT's bundled protobuf, FlatBuffers and ONNX patches and removes two Abseil anonymous mapping name blocks. It applies the app's dynamic-loader overrides and checks the locally modified source files. It also assembles the notices from the upstream licenses. `build.sh` builds host protoc 3.21.12 from unpatched protobuf and configures static CPU ORT for host and Android separately. `configure.sh` records the flags. The host command is

    host/hexlid lang_classifier_95.onnx kit/assets/lid.ort

`convert.cc` uses the original serialization settings, one thread per pool, graph optimizations off, memory patterns disabled, and an `.ort` output filename. Opening the session serializes the model. No audio or test data is required. The Android build uses the published target, minimal ORT, static C++ runtime, ARM64 API 31, NDK strip and the app's native import audit.

This is a reconstructed recipe. The standalone scripts have not been rerun for this source-only tree. They do not currently apply compiler file, macro or debug prefix maps. Reconstruction remains uncertain: ORT metadata ordering, native toolchains and build paths can affect byte identity. Keep independently built outputs separate if hashes differ. Do not treat a reconstructed detector rebuild as proven byte-identical to the sanitized kit members.

Copy matching outputs into the app kit only after the checksums in `tools/inputs.sha256` match:

```
kit/assets/lid.ort
kit/jniLibs/arm64-v8a/libhexlid.so
kit/assets/licenses/lid-notices.txt
```

Then place that kit at `hex/android/local-tinyasr/` or pass it through `tools/inputs.py --kit`.

## Remaining gaps

- This tree is source-only. Provisioned detector members, including the sanitized library, are excluded from Git.
- The private original detector binary required by the historical transformation is excluded and must stay private.
- Detector conversion checkouts, archives, CMake 3.31.8 and the raw Silero model are not in this tree.
- These scripts were not rerun while this tree was prepared.
- The current recipe does not include prefix mapping or a proven clean rebuild of the sanitized pin.
- Complete corresponding source is not claimed.
