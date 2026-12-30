# Hex+ | Offline voice typing for Android

This provisional preview tree includes only the pinned public-safe inputs listed in the handoff section below. It does not include the `media/` screenshots or animation. Those files are publication-excluded inputs and are not tracked here.

**[Try it offline](#try-it-in-airplane-mode)** · **[Privacy](#what-leaves-your-device)** · **[Build from source](#credits-and-licenses)**

This tree is not distributed by the ordinary Hex+ GitHub Releases or updater.

Hex+ is an open-source Android keyboard with on-device speech-to-text. Dictate in airplane mode, fix a word while you speak and review the draft before it reaches your messaging app.

**Android 12+ · ARM64 · Debug-signed prerelease**

Dictate in English, Spanish, Italian or Portuguese. Keep your preferred keyboard layout when you switch languages.

## Try it in airplane mode

1. Use a locally built APK from this provisional tree. Do not install an ordinary Hex+ GitHub Release as this offline variant.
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

- **Tap the grid** for emoji, clipboard history, paste, undo, settings and text editing. The **Undo** shortcut reverses the last autocorrection.
- **Swipe or tap** to type. Turn off next-word predictions and keep suggestions for the word you're writing.
- **Slide on the spacebar** to move the cursor. On tablets and in landscape, split the keyboard for thumb typing. Both spacebars control the cursor.
- **Move settings between devices** with a local JSON file under **Backup & restore**. Import just the settings you want, such as `{"theme": "dark", "swipe": true}` (32 KiB maximum).

## What leaves your device?

- **Dictation and typing.** Hex+ runs [TinyASR](hex/android/app/src/main/java/ly/anoma/hex/speech/TinyAsr.kt) on your device using bundled model assets. Hex+ handles suggestions and clipboard history locally and sends no telemetry.
- **Inserted text.** The app you type into receives the text you insert. Its own privacy and sync settings apply.
- **Updates.** Inherited updater sources remain in this tree, but this provisional offline variant is not distributed by GitHub Releases. Do not use the ordinary Hex+ updater instructions for this tree. See the [source privacy checks](tools/privacy.py).

**Your activity** is optional and off by default. It stores local counts and durations without recording your words. It skips passwords and fields that disable learning. You can pause or reset the counters. JSON backups exclude them.

<details>
<summary>How speed and time saved are estimated</summary>

Typing speed uses five characters per word after 25 timed taps. Time saved compares estimated typing time at your measured speed (35 WPM until available) with time spent dictating and processing speech.

</details>

## Updates

This provisional source-only tree is not a GitHub Release and is not offered through the ordinary Hex+ updater. Inherited updater and release-automation files remain in the tree because they came from the public parent. They are incompatible with this provisional 0.2.9 identity and must remain dormant. Do not run the inherited workflow, and do not treat ordinary Hex+ update prompts as instructions for this variant.

## Help improve Hex+

[Credits and licenses](#credits-and-licenses)

This provisional tree is for local review only. It is not a publication and not a release.

<details>
<summary>Build from source</summary>

**Local Hex+ Hinglish candidate (io.github.imshaiknasir.hexplus).** The ordinary Hex+ links and update instructions elsewhere in this document do not distribute this offline variant. Use the eight-file kit pinned in tools/inputs.sha256, including assets/hi-mr-ur.tzf. To supplement the older seven-file kit, add --hindi-gzip /path/to/hi-mr-ur.tzf.gz to the inputs.py preparation command. The --runtime / --models alternative expects all three pinned archives listed in tools/inputs.py. The release preparation helper also expects the Hindi gzip beside its baseline inputs. It is not supplied by the old regular Hex+ workflow. Use bash for scripts without execute bits.

This tree is a provisional preview snapshot for local Hex+ 0.2.9 (`applicationId` `io.github.imshaiknasir.hexplus`, versionName 0.2.9, versionCode 12). It is not a release. It is not complete corresponding source. The 0.2.9 detector kit pin is the sanitized `libhexlid.so`. The historical transformation that produced that pin requires private original bytes and does not prove a clean public rebuild.

Before a full build, restore every omitted pin in `tools/inputs.sha256`. Some pinned Hex and kit files are staged in this tree; the omitted pins, raw audio, speech packs, runtime binaries and sanitized detector library are not. The separately excluded publication screenshots and animation are outside the checksum list. A clone alone cannot build.

### Handoff to another computer

Clone `feature/hexplus-hinglish-preview-0.2.9` from `https://github.com/imshaiknasir/tinyasr-keyboard`. Keep `ORG_GRADLE_PROJECT_hexReleaseOffset=4`. This preview is not a release. Device validation and Android equivalence of 0.2.9 remain unverified. Clean detector reconstruction and complete corresponding source remain unverified.

Staged pinned inputs, each matching `tools/inputs.sha256`:

- Hex `a73c78f559e788c0e940a0acf1eeae098e802ae6` text, typing, font, emoji and notice files under `hex/android/app/src/main/assets/`, `hex/android/app/src/main/res/drawable/hex_mark.xml` and `hex/android/app/src/main/res/font/inter_variable.ttf`. Hex MIT and the third-party notices in `credits.txt` apply.
- `hex/android/local-tinyasr/assets/silero_vad.onnx` SHA-256 `f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31`, Silero MIT.
- `hex/android/local-tinyasr/assets/lid.ort` SHA-256 `4af068571f312c6b011d925872b9d83d7dc7d92cf1a8014a90becac21f6eaab4` and `hex/android/local-tinyasr/assets/licenses/lid-notices.txt` SHA-256 `e48e29a745a12f44bf59f7aea7bef91f51a353de9446bd579ea0368b98ad1633`.

Omitted on purpose:

- 32 Hex keyboard sound files under `hex/resources/audio/sounds/`. Restore only from the pinned Hex revision after the `tools/inputs.sha256` hashes match. Raw audio is not in this tree.
- `hex/android/local-tinyasr/include/tinyasr.h` `56637eb7785bbe79e38f97dc445ff47773f4f24ae1aa18bf379d1aec177962d5` and `lib/arm64-v8a/libtinyasr.a` `a9bca511a08120e8ec04278f1c1cf2610422765f56d25a783b8dace7084e5b9d`. Obtain the runtime from [dkaraush/tinyasr `39021c5`](https://github.com/dkaraush/tinyasr/tree/39021c5372df3d311c9968583c60331e03ab097b) or a checksum-matching local kit. GPL notices are in `credits.txt`; this tree does not claim separate runtime license clearance.
- `assets/en.tzf` `93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3` and `assets/hi-mr-ur.tzf` `8b936c34c4aa1857425c016e5e304db87419129d3509835fd539ade5ddd4a133`. Obtain the pinned [TelegramMessenger/TinyASR `7a22af6` packs](https://huggingface.co/TelegramMessenger/TinyASR/tree/7a22af6ecb5b28aab96afb92be6b528b079a4d7d/models) and verify the unpacked hashes. License readings stay those recorded in Credits; they are not legal clearance.
- Sanitized `jniLibs/arm64-v8a/libhexlid.so` `44ad066b2c59a64efd7265b948d30bb55c40a5922bf7dae8cc99f5e0e7e5815d`. Do not substitute another library. The private original detector binary must stay private. A clean rebuild of the sanitized pin remains unverified.
- Publication screenshots and animation, Gradle caches, signing inputs, and machine-local SDK or NDK installs.

On the new computer, place omitted files at the paths above, then run `python3 tools/inputs.py` before any authorized offline build. Use Python 3.9+, JDK 17, Gradle 8.11.1, Android SDK 36, Build Tools 35.0.0, NDK 27.2.12479018 and CMake 3.22.1. Do not download from this handoff, and do not treat a matching checksum as release clearance.

**A clone alone cannot build.** Use Python 3.9+, JDK 17, [Gradle 8.11.1](https://gradle.org/releases/) on PATH, cached dependencies, Android SDK 36, Build Tools 35.0.0, NDK 27.2.12479018 and CMake 3.22.1. Set `ANDROID_HOME`. No wrapper or automatic downloads.

### Reproducing the 0.2.9 candidate

The recorded candidate build started with `bash device-test.sh :app:testDebugUnitTest :app:assembleDebug`. This local wrapper ran Gradle 8.11.1 offline with `-PhexReleaseOffset=4` and a local `debug.gradle` init script. It relied on pre-provisioned caches and an existing debug signing input. The command alone is insufficient for a clean rebuild on another system. Offset 4 produced versionName `0.2.9` and versionCode `12`. Do not derive this offset from Git history.

In a checkout containing the historical base, the inherited `./build.sh` wrapper runs `tools/history.py` and packages `assets/history.txt`. The finished 0.2.9 APK does not contain that asset. Setting `ORG_GRADLE_PROJECT_hexReleaseOffset=4` preserves the version identity but does not suppress history generation.

The complete direct Gradle invocation and its isolated initialization prerequisites are not reproduced here. The pinned external inputs remain required.

The historical detector transformation requires private original binary bytes. An independent clean rebuild of the sanitized detector and byte-for-byte reproduction of the APK remain unverified. See `TRANSFORM.md` and `detector/README.md`.

Device validation and Android equivalence of 0.2.9 remain unverified.

### Alternative local build

These commands use the inherited wrapper and do not exactly reproduce the candidate. Use the [pinned Hex revision](https://github.com/anomalyco/hex/tree/a73c78f559e788c0e940a0acf1eeae098e802ae6) and [local inputs](AGENTS.md#build-inputs).

```sh
python3 tools/inputs.py --hex ../hex --kit ../kit --prepare
./check-local.sh
ORG_GRADLE_PROJECT_hexReleaseOffset=4 ./build.sh
```

For typing only, replace `--kit ../kit` with `--typing-only` and pass that flag to both scripts. Keep `ORG_GRADLE_PROJECT_hexReleaseOffset=4`.

Offset 4 sets versionCode `8 + 4 = 12` and versionName `0.2.9`. Do not omit the property and do not let `build.sh` derive the offset from `git rev-list`. On this provisional branch a history-derived default would not reproduce versionCode 12.

Detector rebuild prerequisites and staging are in `detector/README.md`. The historical sanitizer recipe is in `TRANSFORM.md`. Stage this repository as `app/` beside the detector scripts. Do not treat the detector kit members as files tracked in this source-only tree. Do not distribute the private original detector binary.

</details>

<details>
<summary>Release automation and signing for maintainers</summary>

Inherited [release automation](.github/workflows/release.yml) is incompatible with this provisional source-only tree. That workflow derives versionName and versionCode from first-parent history on `main` and would not produce 0.2.9 / code 12 here. It must remain dormant. Do not push this branch to trigger it, do not sign, and do not publish from this tree.

`tools/highlights.txt` describes only this provisional local review snapshot. It is not a GitHub Release note.

To preserve the provisional 0.2.9 identity, pass `-PhexReleaseOffset=4` directly to Gradle. When using the inherited `./build.sh` wrapper, set the environment variable `ORG_GRADLE_PROJECT_hexReleaseOffset=4`.

</details>

## Credits and licenses

Hex+ (TinyASR Keyboard) is based on [Hex](https://github.com/anomalyco/hex/tree/a73c78f559e788c0e940a0acf1eeae098e802ae6). Hex and original contributions use MIT. [TinyASR](https://github.com/dkaraush/tinyasr/tree/39021c5372df3d311c9968583c60331e03ab097b) and the [en-es-it-pt and hi-mr-ur speech packs](https://huggingface.co/TelegramMessenger/TinyASR/tree/7a22af6ecb5b28aab96afb92be6b528b079a4d7d/models) use GPL-3.0-or-later.

Frozen `credits.txt` attaches that GPL-3.0-or-later language to both the TinyASR runtime (`dkaraush/tinyasr`, `39021c5`) and the speech models (`7a22af6`). Runtime sources in this tree contain no license name of their own. Two Hugging Face readings stay separate: the pinned `7a22af6` README reading says GPL v3.0 or later applies to tinyasr, including quantized models and float checkpoints; a 2026-12-30 current-HEAD reading said the models are Apache-2.0. The current-HEAD reading does not override the pinned `7a22af6` reading and is not applied to the runtime. These readings are notices only, not legal clearance, and they do not establish separate Hindi or Hinglish corpus provenance.
