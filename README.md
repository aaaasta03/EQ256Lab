# EQ256 Lab — Android system audio-effect prototype

**Version:** 0.1.0-alpha1  
**Target:** Android 9+ (tested target is Android 16 / Realme RMX5003)  
**Root:** Not required  
**Build:** Android Studio / Gradle / GitHub Actions

## What this first prototype does

- Creates a 256-band `DynamicsProcessing` post-EQ configuration with logarithmic cutoff edges from 20 Hz to 20 kHz.
- Runs a native capability test using a temporary stereo `AudioTrack` session. It creates the effect, checks band 256, briefly enables it, then releases everything. It does not alter other apps' audio.
- Provides an interactive 256-column EQ graph and per-band gain editing from -12 dB to +12 dB.
- Runs a foreground service that listens for the standard Android `OPEN_AUDIO_EFFECT_CONTROL_SESSION` and `CLOSE_AUDIO_EFFECT_CONTROL_SESSION` broadcasts and attaches/releases a `DynamicsProcessing` effect for sessions that send them.
- Includes optional Notification Listener setup to inspect visible media-controller sessions. This does **not** provide audio-session IDs.
- Includes a manual session-ID attach path for controlled testing.
- Includes a GitHub Actions workflow to build a debug APK.

## Important limitations

1. **This is not yet an all-apps guarantee.** A third-party app must expose its audio session through the standard effect-control broadcasts for this prototype to attach automatically. Android does not publicly expose arbitrary other apps' audio-session IDs to ordinary applications.
2. Wavelet's enhanced session detection uses DUMP permission plus Notification Listener access. The DUMP permission is declared here for future work, but this prototype does not yet consume it to enumerate sessions. Granting it will not magically enable enhanced detection in this version.
3. Android `DynamicsProcessing` supports configurable EQ band counts, but OEM effect implementations may reject a 256-band configuration, have internal limitations, or differ in frequency response. Run the native test on the target phone.
4. Android's multiband EQ bands are crossover regions defined by upper cutoff frequencies, not 256 conventional peaking/bell filters. The graph is a 256-region graphic-EQ control. It is not equivalent to a 256-section RBJ peaking-filter cascade.
5. The test and app do not capture, reroute, record, or replay other apps' audio.

## Build in Android Studio

1. Open the `EQ256Lab` folder.
2. Use JDK 17 and install Android SDK Platform 36.
3. Sync Gradle and run the `app` debug configuration.

The project uses Android Gradle Plugin 8.13.2 and Java 17. No third-party libraries are required.

## GitHub Actions cloud build

Push this folder to a GitHub repository. The workflow `.github/workflows/android.yml` runs `assembleDebug` and uploads the APK as an Actions artifact. It does not publish or upload the APK to a public release.

## Install the debug APK

The Actions artifact is `EQ256Lab-debug-apk`. Download it from the successful workflow run, extract `app-debug.apk`, and install it on the phone. Because the debug application ID is `com.eq256.lab.debug`, the optional DUMP grant command for this build is:

```sh
adb shell pm grant com.eq256.lab.debug android.permission.DUMP
```

Do not run that command for this prototype expecting extra session detection; that feature is not implemented yet. The same package name must be used for any future package-specific ADB grant.

## Test on the phone

1. Open EQ256 Lab.
2. Tap **Run native 256-band test**. Record the full PASS / PARTIAL / FAIL message.
3. Tap **Start system EQ**. Keep the ongoing notification visible.
4. Open a player that is known to send Android audio-effect session broadcasts, start audio, then return to EQ256 Lab and inspect **Last session status**.
5. Test a supported player, YouTube, Spotify, and a game separately. A missing event means this prototype did not discover that app's session; it does not prove the audio effect backend is broken.
6. Stop the service after testing.

## Next engineering milestones

- Device-test the native 256-band configuration and characterize gain/frequency response.
- Implement a legitimate enhanced session-discovery backend compatible with the target Android build and vendor policy.
- Verify effect attach/detach and concurrent sessions on Realme UI 7.
- Add GraphicEQ text import/export and presets.
- Profile CPU, latency, clipping, and Bluetooth routing before claiming production readiness.
