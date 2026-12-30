# AGENTS.md — Droner

Droner is a universal iPhone/iPad (and macOS "Designed for iPad") SwiftUI app that synthesizes a warm, ambient bowed-cello drone in real time using `AVAudioEngine` and custom Swift DSP.

## Project Overview

- **Bundle ID**: `net.kristopherjohnson.droner` (tests: `net.kristopherjohnson.droner.tests`)
- **Deployment Target**: iOS 18.0 (`TARGETED_DEVICE_FAMILY = "1,2"`)
- **Language**: Swift 6.0 (strict concurrency enabled)
- **Frameworks**: SwiftUI, AVFoundation (`AVAudioEngine`, `AVAudioSourceNode`, `AVAudioUnitReverb`, `AVAudioSession`), `Observation`, `Synchronization`, Swift Testing (`Testing`)
- **Dependencies**: None (zero third-party packages)

## Directory Structure

```
droner-ios/
  Droner.xcodeproj/               # Hand-maintained Xcode project + shared Droner scheme
  Droner/
    DronerApp.swift               # @main entry point, scenePhase save hook, removes File > New Window
    Info.plist                    # UIBackgroundModes (audio), UIApplicationSupportsMultipleScenes = false, UILaunchScreen
    Assets.xcassets/              # AppIcon, AccentColor, LaunchBackground
    Models/
      MusicalPitch.swift          # NoteName (C..B), MusicalPitch (MIDI octaves 0...5, C4 = MIDI 60, A4 = 440 Hz)
      DroneState.swift            # Codable DroneState snapshot + DroneStateStore (UserDefaults)
    Audio/
      AtomicParameters.swift      # Lock-free Synchronization.Atomic bridge (UI -> CoreAudio IO thread) + log mappings
      BiquadFilter.swift          # Zero-allocation DF2T BiquadFilter + 24 dB/oct CascadedLowPassFilter
      StereoChorus.swift          # Pre-allocated quadrature dual-voice stereo modulated delay-line chorus
      CelloDroneDSP.swift         # Pure DSP synth: 3-osc PolyBLEP saw + sub sine + rosin noise + cello body formants + LPF + chorus + 2.5s fade envelope
      DroneAudioEngine.swift      # @MainActor @Observable controller managing AVAudioEngine, AVAudioSession, persistence, notifications
    Views/
      ContentView.swift           # Adaptive layout (compact 1-col iPhone / regular 2-col iPad & landscape)
      TransportControlsView.swift # Start / Stop buttons + live fade envelope progress bar
      PitchControlView.swift      # 12-note chromatic grid + MIDI octave (0–5) selector + MIDI/Hz readout
      ParameterSliderRow.swift    # Shared dark studio theme (DronerTheme) + slider row
  DronerTests/
    MusicalPitchTests.swift       # MIDI note numbers, equal-temperament frequencies, log mapping round-trips
    CelloDroneDSPTests.swift      # Silence, 2.5s fade-in/out, LPF attenuation, stereo chorus width, stability across octaves, off-main-thread AVAudioSourceNode render
    DroneStatePersistenceTests.swift # UserDefaults round-trip, bounds clamping, DroneAudioEngine relaunch restore, Info.plist background audio check
droner-android/                   # Standalone Android Jetpack Compose / AudioTrack port (see section below)
```

## Build & Test Commands

Validate `project.pbxproj` and `Info.plist` after any manual edits:

```bash
plutil -lint droner-ios/Droner.xcodeproj/project.pbxproj droner-ios/Droner/Info.plist
```

Build and run the full Swift Testing suite on the iOS Simulator:

```bash
xcodebuild test \
  -project droner-ios/Droner.xcodeproj \
  -scheme Droner \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro,OS=latest'
```

If `iPhone 18 Pro` is unavailable, list available simulators with `xcrun simctl list devices available` and pick any available iOS 18+ device with `,OS=latest`.

Build for a generic iOS Simulator without running tests:

```bash
xcodebuild build \
  -project droner-ios/Droner.xcodeproj \
  -scheme Droner \
  -destination 'generic/platform=iOS Simulator'
```

> **Note for sandboxed environments**: `xcodebuild` requires access to `~/Library/Developer/Xcode/DerivedData`, CoreSimulator XPC services, and nested `sandbox-exec` for Swift macros (`@Observable`, `@Test`, `#expect`). Run `xcodebuild` and `xcrun simctl` outside restricted command sandboxes.

## Architecture & Critical Invariants

### 1. Real-Time Audio Safety (CoreAudio IO Thread)
- `CelloDroneDSP.render(...)`, `StereoChorus.process(...)`, and `BiquadFilter.process(...)` execute on `com.apple.audio.IOThread.client`.
- **Never** allocate memory, acquire locks (`NSLock`, `DispatchQueue.sync`), call Objective-C/SwiftUI APIs, or hop to `@MainActor` inside the render path.
- All UI-to-DSP parameter updates pass through `AtomicDroneParameters` (`Synchronization.Atomic<UInt32>` / `Atomic<Bool>`).
- `StereoChorus` pre-allocates its delay ring buffer once in `init(sampleRate:)` and frees it in `deinit`.
- All parameters (pitch, volume, cutoff, chorus level/speed) are smoothed per-sample to prevent zipper noise and clicks.

### 2. Swift 6 Concurrency Trap with `AVAudioSourceNode`
- `DroneAudioEngine` is `@MainActor`, while `AVAudioSourceNode.init(format:renderBlock:)` takes an unannotated Objective-C block.
- **Do not** construct `AVAudioSourceNode` with a trailing closure directly inside a `@MainActor` method — Swift 6 infers `@MainActor` isolation on the closure and inserts `_swift_task_checkIsolatedSwift` / `dispatch_assert_queue_fail`, crashing immediately on CoreAudio's IO thread when playback starts.
- Keep `AVAudioSourceNode` construction inside `nonisolated static func makeSourceNode(...)` in `DroneAudioEngine.swift`.
- `CelloDroneDSPTests.sourceNodeRendersSafelyOffMainThread()` guards against regressions by rendering `makeSourceNode` offline from a detached background thread.

### 3. Audio Session & Background Playback
- `Info.plist` declares `UIBackgroundModes = ["audio"]` and `UIApplicationSupportsMultipleScenes = false` (`INFOPLIST_KEY_UIApplicationSceneManifest_Generation = NO` in `project.pbxproj` so Xcode does not overwrite the scene manifest).
- `AVAudioSession` is configured with `.playback` + `.mixWithOthers` and activated/deactivated off the main thread (`Task.detached`) to avoid main-thread hang-risk diagnostics.
- On `stop()`, the engine stays running through the 2.5s fade-out plus ~3.5s so the `.cathedral` reverb tail decays naturally before pausing the engine and deactivating the session.
- `DroneAudioEngine` observes `interruptionNotification`, `mediaServicesWereResetNotification`, and `.AVAudioEngineConfigurationChange` to recover gracefully during background sessions or audio route changes.

### 4. Signal Chain & Cello Timbre
1. 3 detuned PolyBLEP sawtooth oscillators with subtle organic vibrato (~4.9 Hz) and slow drift + fundamental sine warmth + bandpass-filtered bow rosin noise (`CelloDroneDSP`).
2. Cello wooden body acoustic formant bank: A0 (~98 Hz), B1 (~195 Hz), throat (~480 Hz), bridge (~1.18 kHz), natural wood low-pass (~3.6 kHz), DC blocker (14 Hz).
3. User 24 dB/oct `CascadedLowPassFilter` (80 Hz – 12 kHz logarithmic).
4. Quadrature `StereoChorus` (level 0–100%, speed 0.05–3.00 Hz logarithmic).
5. Squared-cosine 2.5s fade envelope, perceptual volume curve (`v^2`), `tanh` soft limiter.
6. `AVAudioUnitReverb` (`.cathedral` preset, `wetDryMix` 0–100%) -> `mainMixerNode`.

### 5. State Persistence
- `DroneState` persists all 7 controls (`note`, `octave`, `volume`, `lowPassNormalized`, `reverbLevel`, `chorusLevel`, `chorusSpeedNormalized`) via `DroneStateStore` (`UserDefaults`, key `net.kristopherjohnson.droner.savedState.v1`).
- Changes are debounced (~150 ms) during slider drags and flushed immediately via `saveState()` on `scenePhase` `.inactive`/`.background` (`DronerApp.swift`) and `UIApplication.willTerminateNotification`.
- On launch, controls are restored and clamped to valid bounds while playback starts stopped. Note that Swift property observers (`didSet`) do not run in `init`, so `syncAllParameters()` must be called explicitly after restoring properties.
- Always inject an isolated `UserDefaults(suiteName:)` into `DroneStateStore` in unit tests so tests never touch `.standard`.

### 6. Editing `droner-ios/Droner.xcodeproj/project.pbxproj`
This project does not use XcodeGen or SwiftPM manifests; `project.pbxproj` is maintained directly. When adding a new `.swift` file:
1. Add a `PBXFileReference` entry (unique 24-hex ID, continuing `F1...` for app files or `F2...` for test files).
2. Add a `PBXBuildFile` entry (`B1...` / `B2...`) referencing that file ref.
3. Add the file ref to the appropriate `PBXGroup` `children` list.
4. Add the build file to the target's `PBXSourcesBuildPhase` `files` list.
5. Run `plutil -lint droner-ios/Droner.xcodeproj/project.pbxproj` and `xcodebuild test` to verify.

## Android App (`droner-android/`)

`droner-android/` is a standalone Gradle / Jetpack Compose (Material 3) port with identical feature parity, application ID (`net.kristopherjohnson.droner`), dark obsidian/amber UI, background playback, and state persistence:

- **Targets**: `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, AGP `8.6.1`, Kotlin `2.0.21`, Java 17.
- **DSP & Audio**: `app/src/main/java/net/kristopherjohnson/droner/audio/`
  - `AtomicDroneParameters.kt`: lock-free `AtomicBoolean`/`AtomicInteger` bridge + `ParameterMapping`.
  - `BiquadFilter.kt`, `StereoChorus.kt`, `StereoReverb.kt`, `CelloDroneDSP.kt`: zero-allocation bowed-cello DSP + stereo cathedral Freeverb/Schroeder-Moorer algorithmic reverb (avoiding inconsistent OEM `PresetReverb` effects).
  - `DroneAudioEngine.kt` & `DroneForegroundService.kt`: dedicated `THREAD_PRIORITY_URGENT_AUDIO` thread driving low-latency stereo `ENCODING_PCM_FLOAT` `AudioTrack`, `AudioFocusRequest` handling, and a `mediaPlayback` foreground service (`R.drawable.ic_drone_notification`) with Stop action and `onTaskRemoved` state flush.
- **Persistence**: `DroneState.kt` (`SharedPreferencesDroneStateStore` under `net.kristopherjohnson.droner.savedState.v1`, debounced 150 ms during drags and flushed synchronously on `onPause`/`onStop`/`onTaskRemoved`).
- **UI**: `ui/DronerScreen.kt`, `ui/components/` (`TransportControlsCard`, `PitchControlCard`, `ParameterSliderRow`), `ui/theme/DronerTheme.kt` — single-column on phones, two-column console at `maxWidth >= 700.dp`.
- **Tests**: `app/src/test/java/net/kristopherjohnson/droner/` (`MusicalPitchTest`, `CelloDroneDSPTest`, `DroneStatePersistenceTest`) using JUnit 4 with camelCase test method names.

