# TinyASR Keyboard

## Workflow

- Work in this clone. The Kotlin IME lives in `hex/android`. Start with `LocalSetup`, `HexKeyboard` and `typing/SwipeDecoder.kt`.
- `MicCapture` and `DictationStream` feed 16 kHz mono audio to TinyASR via JNI. Show previews, insert once on finish, discard safely. Layouts and speech languages are separate. Keep detection experimental and off by default.
- Preserve the native import audit. Keep speech, typed text, clipboard and learning local. Only GitHub release checks and user-initiated APK downloads may use the network. No telemetry, cloud inference or Whisper.
- Use only DeepSeek V4.1 Flash Fast through the user's existing OpenCode Go subscription for every subagent. On a new PC the user connects [OpenCode Go](https://opencode.ai/docs/go/) through `/connect` in OpenCode. Verify `opencode models opencode-go` lists `opencode-go/deepseek-v4.1-flash-fast` before delegating with that exact model. If unavailable, explain and wait. Never substitute or send private data.
- Prefer available `reverse-engineer-anything` skills for authorized static research, especially Gboard behavior. Never install or run reference APKs. Implement independently. No parity claims without evidence.
- Never read or expose credentials or change security or account settings. No downloads, installs or pushes without explicit approval.
- Track portable AGENTS.md, the minimal README, source, build files and required notices. Exclude other docs, research, samples, models, binaries, caches, private data and nested histories.

## Build inputs

- Install nothing automatically. Use a trusted, matching [Gradle cache](https://docs.gradle.org/current/userguide/dependency_caching.html#sec:cache_copy) under `GRADLE_USER_HOME/caches/modules-2`. Exclude locks, gc.properties, credentials and user configuration. Another OS may need different dependencies.
- Use the pinned Hex checkout linked in README with original file bytes (no Git line-ending conversion). `tools/inputs.sha256` pins 70 Hex inputs and seven kit files. Running `tools/inputs.py` without `--prepare` checks only. Never bypass a mismatch.
- Transfer only the listed files under `hex/android/local-tinyasr/` into a separate kit directory, retaining paths below that prefix. Manual speech needs `include/tinyasr.h`, `lib/arm64-v8a/libtinyasr.a`, `assets/en.tzf` and `assets/silero_vad.onnx`. The optional detector needs all three remaining files. Gradle does not generate the custom library or converted graph. Never substitute the stock runtime.
- Alternative to a transferred kit: in the linked TinyASR checkout use Rust 1.89.0 with the Android ARM64 target. Generate a missing lockfile with `cargo generate-lockfile --offline`, then run `cargo build --frozen --release --no-default-features --features c-api --target aarch64-linux-android`. In the README command replace `--kit ../kit` with `--runtime ../tinyasr --models ../models`. Supply the original `en-es-it-pt.tzf.gz` and `silero_vad.onnx.gz` from the linked revision. Another toolchain may produce a different archive hash.
- `check-local.sh` checks source privacy and inputs only. Without Bash use Python to run `tools/privacy.py` and `tools/inputs.py`, then `gradle --offline -Pandroid.builder.sdkDownload=false -p hex/android :app:assembleDebug` when authorized. The original private test suite is absent.
