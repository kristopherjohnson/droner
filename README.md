# Droner

An ambient bowed-cello drone synthesizer for iPhone, iPad, Apple Silicon Macs ("Designed for iPad"), and Android, built with native SwiftUI/`AVAudioEngine` (Apple) and Jetpack Compose/`AudioTrack` (Android) using custom real-time DSP.

## Controls & Features

- **Start / Stop**: Smooth 2.5-second S-curve fade-in and fade-out with natural cathedral reverb tail decay.
- **Volume**: Master output level with a perceptual taper.
- **Note**: Full 12-note chromatic selector (`C` through `B`) with smooth portamento when changing pitch while droning.
- **MIDI Octave**: Octaves `0`–`5` (`C4 = MIDI 60`, `A4 = 440 Hz`), defaulting to `C2` (`65.41 Hz`, the cello's open low C string).
- **Low-Pass Filter**: 24 dB/octave cascaded low-pass filter (`80 Hz` – `12 kHz`, logarithmic) to tame higher harmonics.
- **Reverb Level**: Stereo cathedral reverb wet/dry mix (`0%` – `100%`).
- **Chorus Level & Speed**: Quadrature stereo modulated delay-line chorus (`0%` – `100%` mix, `0.05` – `3.00 Hz` modulation rate).
- **Background Audio**: Continues playing when switching apps or locking the screen (`AVAudioSession` `.playback` + `UIBackgroundModes: audio` on iOS; `mediaPlayback` foreground service on Android).
- **State Persistence**: Automatically saves all control settings and restores them on relaunch.
- **Adaptive Layout**: Single-column layout on iPhone and two-column studio console layout on iPad and landscape displays.

## Sound Engine

The synthesizer runs lock-free and allocation-free on CoreAudio's real-time IO thread via `AVAudioSourceNode`:

1. Three subtly detuned band-limited PolyBLEP sawtooth oscillators with gentle vibrato and slow pitch drift, blended with fundamental sine warmth and bandpass-filtered bow rosin texture.
2. Acoustic cello body formant filter bank (A0 air cavity ~98 Hz, B1 wood body ~195 Hz, singing throat ~480 Hz, bridge presence ~1.18 kHz, natural wooden high-frequency roll-off, and DC blocker).
3. User-controlled 4-pole (24 dB/oct) low-pass filter.
4. Dual-voice quadrature stereo chorus.
5. Smooth 2.5-second fade envelope and soft `tanh` limiter into `AVAudioUnitReverb` (`.cathedral`).

## Requirements

### iOS / iPadOS / macOS (`droner-ios/`)
- iOS / iPadOS 18.0 or later (or Apple Silicon macOS)
- Xcode 16+ / Swift 6
- Zero third-party dependencies

### Android (`droner-android/`)
- Android 8.0 (API 26) or later (targets API 35)
- Android Studio 2024.1+ / JDK 17 / Kotlin 2.0 / Jetpack Compose (Material 3)

## Building & Testing

### iOS / iPadOS

Open `droner-ios/Droner.xcodeproj` in Xcode and run the `Droner` scheme, or run the Swift Testing suite from the command line:

```bash
xcodebuild test \
  -project droner-ios/Droner.xcodeproj \
  -scheme Droner \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro,OS=latest'
```

### Android

Open `droner-android/` in Android Studio and run the `app` configuration, or from `droner-android/` run:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## License

Dedicated to the public domain under [CC0 1.0 Universal](LICENSE).
