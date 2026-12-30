# Reproducing the Hex+ 0.2.9 detector transformation

This recipe documents the historical binary transformation only. The original `libhexlid.so` contains private build roots and must stay private. Do not distribute that original file, the old APK, temporary directories, or host test trees. This source-only tree does not include the original binary.

The standalone sanitizer `audit/redact.py` uses no concrete private path. It derives the original diagnostic prefix in memory and never prints it. Use a trusted original locally. A recipient lacking those exact original bytes cannot reproduce this transformation from public source alone.

This historical transformation does not prove a clean public detector rebuild.

## Pinned inputs

The 0.2.8 code 11 debug APK has SHA-256 `25321f9581480a3306284864da998cca80bf5031409f72df6a9ab5c77107c021`. Use only its `lib/arm64-v8a/libhexlid.so` member or a byte-identical file. The existing Android link intermediate SHA-256 `3304558a27e71189c4cf3a1144e1ecda2de7391904d20c8ab6465af1100eb4f0` reproduced this precise input using NDK 27.2.12479018 `llvm-strip --strip-unneeded`. That check did not perform a fresh detector compile.

| Item | SHA-256 |
|---|---|
| Input, 5,204,192 bytes | `1f43a5a49c557939dece50e280644b88fc1a577c5045685db94b7f8933a4c896` |
| Python 3 standard-library script `audit/redact.py` | `4f660de7e8f8d1a1af7f7517a564a07f07f621db15c64ceb537b6753733cf3d2` |
| Output, 5,204,192 bytes | `44ad066b2c59a64efd7265b948d30bb55c40a5922bf7dae8cc99f5e0e7e5815d` |

## Procedure

Run in an isolated directory with the script and locally supplied input. Require all checks to pass. Never replace an existing output or accept another input by changing the pin.

```sh
set -eu
echo '4f660de7e8f8d1a1af7f7517a564a07f07f621db15c64ceb537b6753733cf3d2  audit/redact.py' | shasum -a 256 -c -
echo '1f43a5a49c557939dece50e280644b88fc1a577c5045685db94b7f8933a4c896  original.so' | shasum -a 256 -c -
python3 -B audit/redact.py original.so sanitized.so
echo '44ad066b2c59a64efd7265b948d30bb55c40a5922bf7dae8cc99f5e0e7e5815d  sanitized.so' | shasum -a 256 -c -
```

The script requires the exact ELF64 little-endian AArch64 shared object, a single `.rodata` with `PROGBITS` and flags `AMS`, entry size zero, and a read-only load mapping. It checks 236 NUL-delimited source names and a common 59-byte prefix, validates suffix trees and extensions, then replaces each prefix with a relative `./` followed by `hex_source` padded on the right with underscores to 56 bytes and a slash. All lengths, suffixes, NULs and offsets stay fixed. Reversing the mapping in memory must recover the original.

An independent comparison required all changed bytes to be within the prefixes inside file range `[0x5c030,0x9edac)`. The 13,452 byte differences exclude code, relocations, headers, symbols, licenses and the existing GNU build ID. Since the latter is unchanged, distinguish the binaries by SHA-256. Diagnostic paths are intentionally different. Do not assume behavior that compares paths or their substrings is identical.

## Source relationship

The original detector recipe uses ONNX Runtime 1.22.0 revision `f217402897f40ebba457e2421bc0a4702771968e`, Eigen `1d8b82b0740839c0de7f1242a3585e3390ff5f33`, the ten archives pinned by `detector/dependencies.txt` (SHA-256 `1327c133f625795550e333332b4699db4a19b7101795ed5dd6b27627c784da32`), patched ORT and Abseil, static CPU minimal ORT for Android API 31 arm64-v8a, and the existing Silero LC95 conversion. The loader override, classifier and CMake target remain the pinned files under `native/lid/`. Conversion uses `detector/convert.cc` and `detector/convert.cmake`. Import validation uses `hex/android/app/src/main/cpp/check-imports.cmake`. Staging and remaining prerequisites are in `detector/README.md`.

The 0.2.9 kit stores the sanitized library as `hex/android/local-tinyasr/jniLibs/arm64-v8a/libhexlid.so`. Only that file and its lock entry in `tools/inputs.sha256` differ in the application input inventory from the earlier 0.2.8 inventory.

A clean public rebuild is a separate, unproven path. Independent review requires a complete clean recipe covering the pinned classifier, loader override, patches, CMake, conversion, compiler file/macro/debug prefix mapping for every source and generated tree, and independent validation. The current detector scripts do not apply those prefix maps. Fresh builds in different locations may produce different binaries. Revalidate any clean rebuild independently. Do not treat a reconstructed detector as byte-identical to the sanitized kit pin unless the checksums match.

This tree does not claim complete corresponding source, Android equivalence, a reproducible clean build, or release approval.
