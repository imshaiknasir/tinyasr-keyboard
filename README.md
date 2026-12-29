# Hex+ | Offline voice typing for Android

Hex+ is an Android keyboard that turns speech into text on your device. Dictate a message in airplane mode, correct the live transcript, then tap **Insert** when it reads the way you want.

**English · Spanish · Italian · Portuguese**

Android 12 or newer · ARM64 · Debug-signed prerelease

[**Download the APK from Releases**](https://github.com/imshaiknasir/tinyasr-keyboard/releases) · [Report a problem or suggest a feature](https://github.com/imshaiknasir/tinyasr-keyboard/issues/new)

## Try it in airplane mode

1. Open the newest Hex+ prerelease, expand **Assets** and install `app-debug.apk`.
2. Open Hex+, enable it in Android’s keyboard settings and select it as your active keyboard. For voice typing, open **Dictation → Allow microphone** in Hex+.
3. Turn on airplane mode and open a blank note. Tap the grid on the keyboard, then the sliders next to **All tools**. Choose **Language** and select your dictation language. Your key layout can stay the same.
4. Tap the microphone and say “Let’s meet at six.” On the full keyboard, tap the pencil beside the waveform when the words appear. Tap the checkmark to finish speaking, change “six” to “seven” and tap **Insert**.

Prefer to check every message? Enable **Dictation → Keyboard dictation → Review before inserting**. You can also set dictation to stop after 2, 5 or 10 seconds of silence. Both options start off.

## When you switch back to typing

- **Tap the grid** for emoji, clipboard history, paste, undo, settings and text editing. The **Undo** shortcut reverses the last autocorrection.
- **Swipe or tap** to type. Turn off next-word predictions and keep suggestions for the word you're writing.
- **Slide on the spacebar** to move the cursor. On tablets and in landscape, split the keyboard for thumb typing. Both spacebars control the cursor.
- **Move settings between devices** with a local JSON file under **Backup & restore**. Import just the settings you want, such as `{"theme":"dark","swipe":true}` (32 KiB maximum).

## What leaves your device?

Speech recognition, typing, clipboard history and learned suggestions stay on your device. There’s no telemetry. The updater contacts GitHub to check for releases and download APKs you request. GitHub sees your IP address.

**Your activity** is optional and off by default. It stores local counts and durations without recording your words. It skips passwords and fields that disable learning. You can pause or reset the counters. JSON backups exclude them.

<details>
<summary>How speed and time saved are estimated</summary>

Typing speed uses five characters per word after 25 timed taps. Time saved compares estimated typing time at your measured speed (35 WPM until available) with time spent dictating and processing speech.

</details>

## Updates

Tap **Update** beside the keyboard tools or go to **Settings → App updates** to check manually. Tap the progress ring for details or to cancel. After verification, tap **Install** and confirm in Android. Android may ask you to allow installs from Hex+.

Automatic checks run when you open Settings or use the keyboard outside password fields, hourly after success or after 15 minutes on failure. Downloads require the app process to stay alive. Users on 0.2.4 need to install an updater build manually.

## Help improve Hex+

[Open an issue](https://github.com/imshaiknasir/tinyasr-keyboard/issues/new) with your Android version, Hex+ version, keyboard layout or dictation language, and the steps to reproduce the problem. Use a made-up example and remove private text from screenshots. If Hex+ works well for you, share the repository with someone who needs offline dictation.

<details>
<summary>Build from source</summary>

**A clone alone cannot build.** Use Python 3.9+, JDK 17, [Gradle 8.11.1](https://gradle.org/releases/) on PATH, cached dependencies, Android SDK 36, Build Tools 35.0.0, NDK 27.2.12479018 and CMake 3.22.1. Set `ANDROID_HOME`. No wrapper or automatic downloads.

Run the following commands with the [pinned Hex revision](https://github.com/anomalyco/hex/tree/a73c78f559e788c0e940a0acf1eeae098e802ae6) and [local inputs](AGENTS.md#build-inputs).

```sh
python3 tools/inputs.py --hex ../hex --kit ../kit --prepare
./check-local.sh
./build.sh
```

For typing only, replace `--kit ../kit` with `--typing-only` and pass that flag to both scripts.

</details>

<details>
<summary>Release automation and signing for maintainers</summary>

[Release automation](.github/workflows/release.yml) tests and builds on pushes to main. The latest successful main commit publishes a debug prerelease with the same signing certificate, `app-debug.apk` and matching detector source. Update the three or four lines in `tools/highlights.txt` for each release. Actions bundles up to ten entries for offline reading. Keep the 0.2.5 release assets available. The updater checks the newest 20 published releases including prereleases. Direct distribution only.

Set Actions secrets `HEX_KEYSTORE_BASE64` (the existing single-key 0.2.5 keystore) and `HEX_STORE_PASSWORD`. Set `HEX_KEY_PASSWORD` only if different. Never commit signing material. Rerun failed jobs after configuring signing. For a matching local version, export `ORG_GRADLE_PROJECT_hexReleaseOffset=$(git rev-list --count --first-parent 3105439de60b543b0888216ed9c187b80a32c0ef..HEAD)` in a full clone. Each first-parent commit adds one to versionCode 8 and the patch number in 0.2.5.

</details>

## Credits and licenses

Hex+ (TinyASR Keyboard) is based on [Hex](https://github.com/anomalyco/hex/tree/a73c78f559e788c0e940a0acf1eeae098e802ae6). Hex and original contributions use MIT. [TinyASR](https://github.com/dkaraush/tinyasr/tree/39021c5372df3d311c9968583c60331e03ab097b) and the [speech pack](https://huggingface.co/TelegramMessenger/TinyASR/tree/7a22af6ecb5b28aab96afb92be6b528b079a4d7d/models) use GPL-3.0-or-later.
