# Hacker's Keyboard — local dictation (Hex) build

This is [Hacker's Keyboard](https://github.com/klausw/hackerskeyboard) 1.41.1 with one
fix: the microphone key now dictates with an on-device dictation app instead of
Google's speech recognition.

Built and tested on a Sony XQ-FE72 running Android 16, but nothing in the patch is
device specific.

## Why

Upstream's voice key cannot work with any non-Google recognizer:

- With Google Voice Typing installed, the key just switches the IME to Google's voice
  keyboard (`ImeTrigger`).
- Otherwise it sends `ACTION_RECOGNIZE_SPEECH` through
  `com.google.android.voiceime.ServiceHelper`, **a service this app never declares**, so
  the start fails (`Unable to start service Intent { cmp=…/com.google.android.voiceime.ServiceHelper }`).
- Even then it never registers the result listener, so returned text had nowhere to go.

## What changed

| File | Change |
|---|---|
| `app/src/main/java/…/DictationProxy.java` | New. Invisible activity that finds an installed dictation provider (package prefix `ly.anoma.hex`, so both `ly.anoma.hex` and `ly.anoma.hex.preview` work), starts it with `startActivityForResult`, and hands the returned text to the keyboard. |
| `app/src/main/java/…/LatinIME.java` | `KEYCODE_VOICE` calls `startDictation()` (proxy first, old trigger as fallback). Adds `deliverDictation()` / `queueDictation()` / `tryCommitDictation()`, which type the text into the focused field, but only once the input view is ours again, retrying for up to ~6 s. Also `startGoogleDictation()` for the popup's Google key. |
| `app/src/main/java/…/LatinKeyboardView.java` | Adds `KEYCODE_VOICE_GOOGLE` (-107) for the popup key. |
| `app/src/main/res/xml/popup_mic.xml` | The microphone key's long-press popup is now two keys: **G** (Google voice typing) and the **microphone** (Hex). The settings key it used to share the popup with is its own key on both the letters and symbols rows. |
| `app/src/main/res/values/keycodes.xml` | `key_voice_google` = -107. |
| `app/src/main/AndroidManifest.xml` | Registers `DictationProxy` (translucent, not exported, own task, excluded from recents). |
| `build.gradle`, `app/build.gradle` | AGP 4.2.2 + Gradle 6.9, `mavenCentral()` instead of `jcenter()`, compileSdk 28, NDK 21.4, version `v1.41.1-hex` (versionCode 1041002). |
| `.github/workflows/android.yml` | Builds and (with secrets) signs the APK, publishes a Release on `v*` tags. |

Nothing else is modified; the keyboard, layouts, dictionary and settings are upstream's.

## What it pairs with

[Hex](https://anoma.ly/hex/) is a free, open-source, on-device dictation app (Whisper
small `ggml-small-q5_1` by default, optional Parakeet for English). Its Android preview
ships an activity that answers `RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, which must be
enabled once:

> Hex → Labs → Keyboard → **Answer apps' speech requests**

Then press this keyboard's mic key (on the `?123` page), speak, and tap ✓. The text is
typed into whatever field is focused.

**Two providers:** a tap on the mic key dictates with Hex. **Long-press** the mic (or
the `123` key that shows it) and the little popup offers two keys: **G** for Google
voice typing and the **microphone** for Hex. Slide to either one and lift.

## Build

### GitHub Actions (recommended)

Push, or run the **Android APK** workflow. For a signed, installable APK add repository
secrets:

- `HEX_KEYSTORE_BASE64` — base64 of a PKCS12 keystore (`base64 -w0 hk-hex.jks`)
- `HEX_KEYSTORE_PASSWORD` — store password (use the same for the key password; PKCS12
  ignores a separate key password)
- `HEX_KEY_ALIAS`

Push a tag like `v1.41.1-hex` and the workflow attaches the APK to a GitHub Release.

Without the secrets the workflow still builds, but uploads an unsigned APK.

### On an Android phone (Termux, arm64)

No PC needed. From the parent folder that contains `libs/android.jar` (API 28 platform
jar) and `tools/r8.jar` (from `com.android.tools:r8`):

```sh
pkg install aapt apksigner openjdk-17
./build-local.sh      # produces hk-hex.apk, arm64-v8a only
```

## Install

The stock app is signed by its upstream author, so this build cannot update it in place:

```sh
su -c 'pm uninstall org.pocketworkstation.pckeyboard'   # back up first if you care about settings
su -c 'pm install hk-hex.apk'
ime enable org.pocketworkstation.pckeyboard/.LatinIME
ime set    org.pocketworkstation.pckeyboard/.LatinIME
```

`pm uninstall -k` (keep data) is not enough: the package record keeps the old signature
and the install fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. To keep settings, move
`/data/data/org.pocketworkstation.pckeyboard` aside, install, copy it back, then
`chown -R` to the new app id and `restorecon -R`.

## License

Upstream Hacker's Keyboard is Apache 2.0; this fork keeps that license and the original
copyright headers. `DictationProxy.java` is new, also Apache 2.0.
