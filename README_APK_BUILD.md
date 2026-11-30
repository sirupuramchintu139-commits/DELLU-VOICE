# DELLU VOICE — Android Native APK Build Guide

This package contains the native Android Kotlin InputMethodService (IME) implementation for **DELLU VOICE**.

## 1. Prerequisites
- Android Studio Ladybug (or newer) with Android SDK 35 (Android 15) and JDK 17.
- An Android phone (Android 8.0+ / API 26+) or Android Emulator.

## 2. Add Free Open-Source Offline Speech Models (Vosk)
Download the compact Apache-2.0 Vosk models from alphacephei.com/vosk/models:
- English (India): `vosk-model-small-en-in-0.4` -> extract to `app/src/main/assets/models/vosk-model-small-en-in`
- Telugu: `vosk-model-small-te-0.42` -> extract to `app/src/main/assets/models/vosk-model-small-te`
- Hindi: `vosk-model-small-hi-0.22` -> extract to `app/src/main/assets/models/vosk-model-small-hi`

Copy the assets folder to `context.filesDir/models/` on first app launch so `SpeechEngineManager.kt` can run 100% offline with zero cloud cost.

## 3. Connect Optional Free Online AI Writing Assistant
In `app/build.gradle.kts`, set `DELLU_API_BASE_URL` to your deployed DELLU VOICE Express server URL so the keyboard toolbar's **Fix Grammar**, **Professional**, **WhatsApp**, and **Translate** keys work inside WhatsApp, Instagram, Telegram, and Gmail.

## 4. Build the Installable APK
```bash
# Debug APK (ready to install via USB or direct transfer)
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# Signed Release APK
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release.apk
```

## 5. Enable on Your Android Phone
1. Install `app-debug.apk` (or `app-release.apk`).
2. Open **DELLU VOICE** and tap **Enable in Keyboard Settings**.
3. Tap **Select Keyboard** and pick **DELLU VOICE AI Keyboard**.
4. Tap **Grant Microphone Permission** (audio is processed strictly in memory and never stored).
5. Open WhatsApp, Telegram, Instagram, or Gmail and tap the golden microphone button!
