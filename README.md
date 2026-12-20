# Neural Key AI Keyboard for Android

A native Kotlin rebuild of Neural Key that matches the iOS app: an AI keyboard with Improve (tones), Translate, voice typing, a clipboard, emoji, 9 keyboard languages and on-device word prediction.

## Modules
- `core`: plain Kotlin, tested on the JVM. Word prediction (SymSpell + Damerau-Levenshtein, a port of the iOS engine), AI tones and the Gemini client, Remote Config defaults, clipboard and calculator rules, keyboard languages.
- `app`: the Android app (Jetpack Compose) and the keyboard (`ime/`: a Canvas key view with multi-touch, Compose toolbar and panels).

## Build
```
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
```
Firebase is optional for a local build: put `app/google-services.json` in place to turn it on (it is git-ignored). Release signing reads `keystore.properties` or the `CM_KEYSTORE_*` variables.

## CI
`codemagic.yaml` builds the app, runs the unit tests and runs the UI tests on an emulator. Secrets go in the Codemagic group `neuralkey_android` (see the file).

## Never commit
API keys, `google-services.json`, keystores or their passwords. The AI key comes only from Remote Config.
