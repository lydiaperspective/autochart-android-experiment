# Autochart Studio for Android

An experimental, touch-first MP3 chart generator for the Galaxy Tab S10 Lite.
[Built with Autochart](https://github.com/dvar0/autochart). Independent Android project.

## Install with Obtainium

In Obtainium select **Add app**, paste the repository URL below, then use the GitHub source and select **Add**. Stable releases include one signed universal APK.

```text
https://github.com/lydiaperspective/autochart-android-experiment
```

[Latest signed release](https://github.com/lydiaperspective/autochart-android-experiment/releases/latest)

Moving from a debug build? Save your charts first, then uninstall the debug APK once. Its signing key differs from the release key. Uninstalling clears app data and models. Subsequent releases use the same package and lyd-dev signing key.

## Publishing updates

Increment `release-version.txt` on main, for example from v0.1.1 to v0.1.2. Android versionCode is major × 1,000,000 + minor × 1,000 + patch. Each minor and patch must be below 1000. GitHub Actions builds and lints the app, signs and verifies the APK in a separate job, and publishes a stable GitHub Release with SHA256SUMS.txt. Use the manual workflow on main to retry an unpublished version. Never replace an existing release with different bytes.

Configure GitHub Actions secrets ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS and ANDROID_KEY_PASSWORD. The ANDROID_SIGNING_KEYSTORE_BASE64, ANDROID_SIGNING_STORE_PASSWORD, ANDROID_SIGNING_KEY_ALIAS and ANDROID_SIGNING_KEY_PASSWORD names also work. The alias defaults to lyd-dev and the key password defaults to the store password.

## First run

1. Update Android System WebView. Install the debug APK or build it below.
2. Use **Choose MP3** and pick a short, beat-driven song you have permission to process. Tap Play to check the source.
3. Leave **Hard** selected and the three switches off. Tap **Generate chart**. Use Wi-Fi for the first download. The Fretformer 3 guitar pack and shared models take roughly 700 MB. Full band plus Vocals Small needs around 2.4 GB, plus space for temporary data.
4. Keep the app in the foreground. It keeps the screen awake. A song can take several minutes or longer. Stage progress is per part, not an estimate of remaining time.
5. Play and scrub the guitar preview. **Save song ZIP** opens the Android document picker. Extract each ZIP to its own folder in the game's song library and rescan.

The ZIP contains the original song.mp3, song.ini and notes.chart, or notes.mid for pitched vocals. Save before changing songs, generating again or closing the activity. The app holds one active song at a time.

## Controls

- **Full band instruments** adds bass and Pro Drums. **All** runs Hard first, then Expert, Medium and Easy. All passes use the first guitar take's timing. The preview shows the first guitar difficulty, including Hard when All is selected.
- **Vocals Small** adds one take shared across difficulties. This browser engine does not support Vocals Large. Instrumental tracks can produce no pitched singing.
- **Try GPU** requests automatic WebGPU selection. Availability depends on System WebView, the device and driver. The stage readout indicates the selected backend when available. WebAssembly CPU is the default. There is no native NNAPI, Tensor or other NPU integration.
- **Cancel** stops the active job. To retry after interruption select the same MP3 and parts. Completed passes from the most recent unfinished song are reused if WebView local storage was available. The active pass starts over. Verified model files are retained across songs. Failed or interrupted model downloads restart at the file boundary.
- If memory is tight, close other apps and start with Hard guitar on CPU. Try a shorter song. If the renderer exits, reopen the song and retry. Settings → Apps → Autochart Studio → Storage → Clear data removes downloaded models, cached audio and analysis. Save your ZIP first.

## How it works

Kotlin and Jetpack Compose handle the two-column tablet layout, narrow-screen layout, Android file pickers, media playback, note lane preview, model downloads and ZIP creation. The app requests Internet only. Model files come from the pinned Hugging Face revisions in Autochart's catalog. Each file streams to private storage and is checked for size and SHA-256 before installation. Audio and charts stay local.

The app bundles a pinned Autochart submodule and ONNX Runtime Web into an isolated local WebView. No remote page or server is needed. A worker per pass keeps inference off the UI thread and releases the previous runtime. The engine adapter in web/build.mjs replaces upstream's browser model download cache with reads of verified local files. Audio analysis and generation reuse upstream code. The app is a single-song generator and preview, without the desktop editor or library queue.

## Build

Use JDK 17, Node 22 or 24 with npm, Android SDK 35 and Build Tools 35.0.0. Set ANDROID_HOME or configure local.properties in Android Studio. Git submodules must be checked out.

```sh
git clone --recurse-submodules https://github.com/lydiaperspective/autochart-android-experiment.git
cd autochart-android-experiment
./gradlew :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For an existing checkout run `git submodule update --init`. Gradle runs npm ci and bundles assets automatically. For Windows use gradlew.bat. Debug signatures vary between build machines. If Android reports a signature conflict, export your work before removing the previous install. Uninstalling clears the model store.

## Device test checklist

- Confirm import, playback and seeking in portrait and landscape.
- Run Hard guitar twice, once in airplane mode after the first download. Check the preview against audio and import the ZIP contents into YARG or Clone Hero.
- Test Full band instruments, then All. Check 12 instrument tracks on a song with active parts. Cancel after the first part, then retry.
- Compare elapsed time, backend and temperature on the same song with Try GPU enabled. Leave it off if the renderer is unstable.
- Try Vocals Small and check the vocal track in the exported MIDI on a song with singing.

## Licensing

The app and upstream source are under the GNU AGPL v3. See LICENSE and the pinned upstream submodule. Review the [Fretformer 3 model terms](https://github.com/dvar0/autochart/blob/ced7d2aa2e259afe7066792d9693fb4859a5e28e/LICENSE-MODELS.md) before downloading. The models are for noncommercial use only. Model weights are not distributed in the APK. Upstream notices, model licenses and dependency notices are included in the assets.
