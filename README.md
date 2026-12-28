# TinyASR Keyboard

Android keyboard with offline typing and dictation based on [Hex](https://github.com/anomalyco/hex/tree/a73c78f559e788c0e940a0acf1eeae098e802ae6). ARM64, Android 12+, debug only. Dictate in English, Spanish, Italian or Portuguese. Manual selection is recommended.

Hex+ checks public GitHub Releases when opening Settings or using the keyboard outside password fields, hourly after success or every 15 minutes after failure. Settings → App updates can check immediately. Only the updater uses the network. GitHub sees the IP address. Tap **Update** opposite the microphone to download. Tap the progress ring for details or cancellation. After verification, tap **Install** and confirm in Android. Downloads continue while the app process lives. Android may first ask to allow installs from Hex+. Existing 0.2.4 users must install the first updater build manually.

**Your activity** is optional and off by default. It stores aggregate counts and durations locally, excludes passwords and fields that disable learning, and supports pause and reset. WPM uses five characters per word after 25 timed taps. Estimated time saved subtracts dictation and processing time from typing time at your measured speed (35 WPM until available). These counters are excluded from JSON backups.

**Languages & layout → Split keyboard** has independent tablet portrait and landscape switches. Both default on where at least 480 dp is available. Both spacebars support cursor control. Dedicated number pads stay together.

[Release automation](.github/workflows/release.yml) tests and builds on pushes to main. The latest successful main commit publishes a debug prerelease with the same signing certificate, `app-debug.apk` and matching detector source. Update the three or four lines in `tools/highlights.txt` for each release. Actions bundles up to ten entries for offline reading. Keep the 0.2.5 release assets available. The updater checks the newest 20 published releases including prereleases. Direct distribution only.

Settings → Backup & restore accepts a local JSON object up to 32 KiB. Export a template or import a subset like `{"theme":"dark","swipe":true}`. Keep private text and privacy choices on the original device.

Set Actions secrets `HEX_KEYSTORE_BASE64` (the existing single-key 0.2.5 keystore) and `HEX_STORE_PASSWORD`. Set `HEX_KEY_PASSWORD` only if different. Never commit signing material. Rerun failed jobs after configuring signing. For a matching local version, export `ORG_GRADLE_PROJECT_hexReleaseOffset=$(git rev-list --count --first-parent 3105439de60b543b0888216ed9c187b80a32c0ef..HEAD)` in a full clone. Each first-parent commit adds one to versionCode 8 and the patch number in 0.2.5.

**A clone alone cannot build.** Use Python 3.9+, JDK 17, [Gradle 8.11.1](https://gradle.org/releases/) on PATH, cached dependencies, Android SDK 36, Build Tools 35.0.0, NDK 27.2.12479018 and CMake 3.22.1. Set `ANDROID_HOME`. No wrapper or automatic downloads.

With the linked Hex revision and [local inputs](AGENTS.md#build-inputs):

```sh
python3 tools/inputs.py --hex ../hex --kit ../kit --prepare
./check-local.sh
./build.sh
```

For typing only, replace `--kit ../kit` with `--typing-only` and pass that flag to both scripts.

Hex and original contributions use MIT. [TinyASR](https://github.com/dkaraush/tinyasr/tree/39021c5372df3d311c9968583c60331e03ab097b) and the [speech pack](https://huggingface.co/TelegramMessenger/TinyASR/tree/7a22af6ecb5b28aab96afb92be6b528b079a4d7d/models) use GPL-3.0-or-later.
