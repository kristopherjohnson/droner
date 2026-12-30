# AGENTS.md — Droner

Droner is an ambient bowed-cello drone synthesizer with two native apps sharing identical features, UI layout, DSP design, and app identifier (`net.kristopherjohnson.droner`):

- `droner-ios/` — SwiftUI + `AVAudioEngine` (iPhone, iPad, macOS "Designed for iPad")
- `droner-android/` — Jetpack Compose + `AudioTrack` (Android phones and tablets)

## Shared Design & Parity Invariants

Keep both platforms in feature and sound parity when making changes:

- **Controls (7 persisted)**: `note` (`C`..`B`), `octave` (`0...5`, MIDI convention `C4 = 60`, `A4 = 440 Hz`, default `C2 = 65.41 Hz`), `volume` (`0..1`, `v^2` curve), `lowPassNormalized` (`80 Hz – 12 kHz` log), `reverbLevel` (`0..1`), `chorusLevel` (`0..1`), `chorusSpeedNormalized` (`0.05 – 3.00 Hz` log).
- **Signal chain**: 3 detuned PolyBLEP sawtooth oscillators (subtle ~4.9 Hz vibrato + slow drift) + fundamental sine warmth + bandpass rosin noise (1450 Hz) → cello wooden body formant bank (98 Hz A0, 195 Hz B1, 480 Hz throat, 1180 Hz bridge, 3600 Hz wood LPF, 14 Hz DC blocker) → user 24 dB/oct `CascadedLowPassFilter` → quadrature dual-voice `StereoChorus` → 2.5s squared-cosine fade envelope + `v^2` volume → stereo cathedral reverb (3.5s tail after Stop) + `tanh` soft limiter.
- **Real-time audio safety**: Never allocate memory, acquire locks, or touch UI/main-thread APIs inside the audio render loop (`CelloDroneDSP`, `StereoChorus`, `StereoReverb`, `BiquadFilter`). Pass parameters from UI to audio exclusively via lock-free atomics (`AtomicDroneParameters`) and smooth per-sample to prevent zipper noise.
- **State persistence**: Debounce saves (~150 ms) during slider drags, flush immediately on backgrounding/termination, clamp restored values to valid bounds, and always launch in the stopped state.
- **UI**: Dark obsidian/cello-amber palette, single-column on phones, two-column console on tablets/wide screens (`horizontalSizeClass == .regular` on iOS; `maxWidth >= 700.dp` on Android).

---

## iOS / iPadOS (`droner-ios/`)

- **Stack**: Swift 6.0 (strict concurrency), iOS 18.0 (`TARGETED_DEVICE_FAMILY = "1,2"`), SwiftUI, AVFoundation, `Observation`, `Synchronization`, Swift Testing (`Testing`). Zero third-party dependencies.
- **Key paths**: `Droner.xcodeproj/`, `Droner/Models/`, `Droner/Audio/`, `Droner/Views/`, `DronerTests/`.

### Build & Test

```bash
plutil -lint droner-ios/Droner.xcodeproj/project.pbxproj droner-ios/Droner/Info.plist

xcodebuild test \
  -project droner-ios/Droner.xcodeproj \
  -scheme Droner \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro,OS=latest'
```

If `iPhone 18 Pro` is unavailable, run `xcrun simctl list devices available` and pick any iOS 18+ device with `,OS=latest`. `xcodebuild` and `xcrun simctl` require access outside restricted sandboxes (`DerivedData`, CoreSimulator XPC, and nested `sandbox-exec` for `@Observable`/`@Test` macros).

### Critical Invariants

- **Swift 6 `AVAudioSourceNode` isolation trap**: `DroneAudioEngine` is `@MainActor`, while `AVAudioSourceNode.init(format:renderBlock:)` takes an unannotated Obj-C block. Always construct it inside `nonisolated static func makeSourceNode(...)` in `DroneAudioEngine.swift` — constructing it directly in a `@MainActor` method causes `_dispatch_assert_queue_fail` on `com.apple.audio.IOThread.client`. `CelloDroneDSPTests.sourceNodeRendersSafelyOffMainThread()` guards against this.
- **`@Observable` + `nonisolated(unsafe)`**: Mark internal non-UI stored properties on `DroneAudioEngine` with `@ObservationIgnored` so `@Observable` does not wrap them into computed properties and emit compiler warnings on `nonisolated(unsafe)` cleanup handles.
- **Audio session & background**: `Info.plist` sets `UIBackgroundModes = ["audio"]` and `UIApplicationSupportsMultipleScenes = false` (`INFOPLIST_KEY_UIApplicationSceneManifest_Generation = NO` in `project.pbxproj` so Xcode doesn't overwrite it). `DronerApp` also removes File > New Window via `CommandGroup(replacing: .newItem) {}`. Activate/deactivate `AVAudioSession` (`.playback` + `.mixWithOthers`) off the main thread (`Task.detached`). Keep engine running 2.5s fade + 3.5s reverb tail after `stop()` before pausing and deactivating. Handle `interruptionNotification`, `mediaServicesWereResetNotification`, and `.AVAudioEngineConfigurationChange`.
- **Persistence**: `DroneStateStore` uses `UserDefaults` (`net.kristopherjohnson.droner.savedState.v1`); flush via `saveState()` on `scenePhase` `.inactive`/`.background` and `willTerminateNotification`. Because `didSet` does not fire in `init`, call `syncAllParameters()` explicitly after restoring. Inject `UserDefaults(suiteName:)` in tests.
- **Editing `project.pbxproj`**: Hand-maintained (no XcodeGen/SPM). When adding a `.swift` file, add matching `PBXFileReference` (`F1...`/`F2...`), `PBXBuildFile` (`B1...`/`B2...`), `PBXGroup` child, and `PBXSourcesBuildPhase` entry, then run `plutil -lint`.

---

## Android (`droner-android/`)

- **Stack**: Kotlin 2.0.21, Java 17, AGP 8.6.1, Gradle 8.9, `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, Jetpack Compose (Material 3), Coroutines, JUnit 4.
- **Key paths**: `app/src/main/java/net/kristopherjohnson/droner/{model,audio,ui}/`, `app/src/test/java/net/kristopherjohnson/droner/`.

### Build & Test

With Android SDK configured (or from Android Studio 2024.1+):

```bash
cd droner-android
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

If deploying to a specific device, set `ANDROID_SERIAL=<serial>` (never pass `-s` to Gradle). Verify XML resources with:

```bash
xmllint --noout droner-android/app/src/main/AndroidManifest.xml droner-android/app/src/main/res/*/*.xml
```

If an Android SDK is unavailable locally, the pure-Kotlin DSP and pitch unit tests (`MusicalPitchTest`, `CelloDroneDSPTest`) can still be compiled and run directly with `kotlinc` + `junit4.jar` on JDK 17.

### Critical Invariants

- **Custom algorithmic reverb**: Uses `StereoReverb.kt` (8 damped comb filters + 4 all-pass diffusers per channel, sample-rate scaled) inside `CelloDroneDSP` rather than Android's OEM-inconsistent `PresetReverb`/`EnvironmentalReverb`. Keep `StereoReverb` post-envelope so the 3.5s tail decays naturally after `stop()`, and flush subnormals in feedback loops.
- **Audio thread & focus**: `AndroidAudioTrackBackend` runs a dedicated `THREAD_PRIORITY_URGENT_AUDIO` thread writing interleaved stereo `ENCODING_PCM_FLOAT` buffers (`PERFORMANCE_MODE_LOW_LATENCY`) with zero per-sample allocations (avoid returning `Pair` from `StereoChorus`/`StereoReverb`). Request/abandon `AudioFocusRequest` (`AUDIOFOCUS_GAIN`), pausing on transient loss, ducking on transient duck, and stopping on permanent loss.
- **Background foreground service**: `DroneForegroundService` declares `android:foregroundServiceType="mediaPlayback"` with `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK` permissions, and calls `ServiceCompat.startForeground` with a valid non-zero `smallIconResId` (`R.drawable.ic_drone_notification`). Never override `final` `Service.startForeground`/`stopForeground`. Request `POST_NOTIFICATIONS` on API 33+ without blocking playback if denied.
- **Persistence**: `SharedPreferencesDroneStateStore` (`net.kristopherjohnson.droner.savedState.v1`) uses `.apply()` for debounced updates and synchronous `.commit()` via `saveStateSync()` in `MainActivity.onPause()`/`onStop()` and `DroneForegroundService.onTaskRemoved()`/`onDestroy()`. Inject `DroneStateStore` and `DroneAudioBackend` in JVM tests so unit tests run without Android framework dependencies.
- **Code & test style**: Always import types (no inline FQCNs) and use `camelCase` for JUnit test method names (no backtick names with spaces).
