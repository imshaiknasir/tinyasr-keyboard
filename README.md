# Hex+ | Offline voice typing for Android

[![Edited demo of Hex+ on Android. The speaker dictates “Let’s meet at six”, changes “six” to “seven” and reviews “Let’s meet at seven.” before inserting it.](media/dictation.gif)](https://imshaiknasir.github.io/tinyasr-keyboard/)

**[Download the APK](https://github.com/imshaiknasir/tinyasr-keyboard/releases)** · **[Play the interactive demo](https://imshaiknasir.github.io/tinyasr-keyboard/)** · **[Try it offline](#try-it-in-airplane-mode)** · **[Privacy](#what-leaves-your-device)**

*Illustrative animation made from Android emulator screenshots. The text, waveform and timing are scripted. We redrew the draft text for contrast, preserving the original wording.*

Hex+ is an open-source Android keyboard with on-device speech-to-text. Dictate in airplane mode, fix a word while you speak and review the draft before it reaches your messaging app.

**Android 12+ · ARM64 · Debug-signed prerelease**

Dictate in English, Spanish, Italian or Portuguese. Keep your preferred keyboard layout when you switch languages.

## Try it in airplane mode

1. Open [GitHub Releases](https://github.com/imshaiknasir/tinyasr-keyboard/releases), expand **Assets** on the newest Hex+ prerelease and install `app-debug.apk`.
2. Open Hex+, enable it in Android’s keyboard settings and select it as your active keyboard. In Hex+, choose **Dictation → Allow microphone**.
3. Turn on airplane mode and open a blank note. For this example, tap the grid, then the sliders beside **All tools**, and choose **Language → English**.
4. On the full keyboard, tap the microphone and say “Let’s meet at six.” Tap the pencil while speaking, select “six” and type “seven”. Tap the checkmark to finish, review **Let’s meet at seven.** and tap **Insert**.

Enable **Dictation → Keyboard dictation → Review before inserting** to check every draft. You can also stop dictation automatically after 2, 5 or 10 seconds of silence. Both options start off.

### How do I replace a word?

| Keyboard | One way to correct “six” |
| --- | --- |
| Hex+ | Open the pencil in the live draft and type “seven” before inserting the message. |
| [Gboard on Android](https://support.google.com/gboard/answer/2781851?co=GENIE.Platform%3DAndroid&hl=en) | Google’s guide says to hold the word in the document, tap the microphone and say the replacement. |

## When you switch back to typing

<p>
  <img src="media/typing.png" width="49%" alt="Hex+ suggesting meet, meeting and message above the Italian layout">
  <img src="media/tools.png" width="49%" alt="All tools with emoji, clipboard, paste, undo, settings and text editing">
</p>

*Android emulator screenshots of word suggestions and the expanded tools menu.*

- **Tap the grid** for emoji, clipboard history, paste, undo, settings and text editing. The **Undo** shortcut reverses the last autocorrection.
- **Swipe or tap** to type. Turn off next-word predictions and keep suggestions for the word you're writing.
- **Slide on the spacebar** to move the cursor. On tablets and in landscape, split the keyboard for thumb typing. Both spacebars control the cursor.
- **Move settings between devices** with a local JSON file under **Backup & restore**. Import just the settings you want, such as `{"theme": "dark", "swipe": true}` (32 KiB maximum).

## What leaves your device?

- **Dictation and typing.** Hex+ runs [TinyASR](hex/android/app/src/main/java/ly/anoma/hex/speech/TinyAsr.kt) on your device using bundled model assets. Hex+ handles suggestions and clipboard history locally and sends no telemetry.
- **Inserted text.** The app you type into receives the text you insert. Its own privacy and sync settings apply.
- **Updates.** The [updater](hex/android/app/src/main/java/ly/anoma/hex/updates/GitHubUpdates.kt) contacts GitHub for automatic or manual release checks and downloads an APK when you request it. GitHub sees your IP address. See the [source privacy checks](tools/privacy.py).

**Your activity** is optional and off by default. It stores local counts and durations without recording your words. It skips passwords and fields that disable learning. You can pause or reset the counters. JSON backups exclude them.

<details>
<summary>How speed and time saved are estimated</summary>

Typing speed uses five characters per word after 25 timed taps. Time saved compares estimated typing time at your measured speed (35 WPM until available) with time spent dictating and processing speech.

</details>

## Updates

Tap **Update** beside the keyboard tools or go to **Settings → App updates** to check manually. Tap the progress ring for details or to cancel. After verification, tap **Install** and confirm in Android. Android may ask you to allow installs from Hex+.

Automatic checks run when you open Settings or use the keyboard outside password fields, hourly after success or after 15 minutes on failure. Downloads require the app process to stay alive. Users on 0.2.4 need to install an updater build manually.

## Help improve Hex+

[Website and demo](https://imshaiknasir.github.io/tinyasr-keyboard/) · [Releases](https://github.com/imshaiknasir/tinyasr-keyboard/releases) · [Build status](https://github.com/imshaiknasir/tinyasr-keyboard/actions/workflows/release.yml) · [Credits and licenses](#credits-and-licenses)

**What should we work on next?** [Browse open issues](https://github.com/imshaiknasir/tinyasr-keyboard/issues) or share a correction that was hard to make in your dictation language.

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
