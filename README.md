# TinyASR Keyboard

Offline Android keyboard based on [Hex](https://github.com/anomalyco/hex/tree/a73c78f559e788c0e940a0acf1eeae098e802ae6). ARM64, Android 12+, debug only. Dictate in English, Spanish, Italian or Portuguese. Manual selection is recommended.

**A clone alone cannot build.** Use Python 3.9+, JDK 17, [Gradle 8.11.1](https://gradle.org/releases/) on PATH, cached dependencies, Android SDK 36, Build Tools 35.0.0, NDK 27.2.12479018 and CMake 3.22.1. Set `ANDROID_HOME`. No wrapper or automatic downloads.

With the linked Hex revision and [local inputs](AGENTS.md#build-inputs):

```sh
python3 tools/inputs.py --hex ../hex --kit ../kit --prepare
./check-local.sh
./build.sh
```

For typing only, replace `--kit ../kit` with `--typing-only` and pass that flag to both scripts.

Hex and original contributions use MIT. [TinyASR](https://github.com/dkaraush/tinyasr/tree/39021c5372df3d311c9968583c60331e03ab097b) and the [speech pack](https://huggingface.co/TelegramMessenger/TinyASR/tree/7a22af6ecb5b28aab96afb92be6b528b079a4d7d/models) use GPL-3.0-or-later.
