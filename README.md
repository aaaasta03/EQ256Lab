# EQ256 Lab — 1024-point profile editor

Version 0.2.0-alpha. Target: Android 16 / Realme RMX5003.

## 1024-point editor

The editor stores 1024 editable gain samples distributed logarithmically from 20 Hz to 20 kHz. These are response-curve control points, NOT 1024 independent biquad filters, NOT 1024 Android DynamicsProcessing bands, and NOT 1024 physical frequency channels.

Export resamples the curve by piecewise-linear interpolation in logarithmic-frequency space onto Wavelet's documented fixed 127-frequency GraphicEQ grid. The exported text therefore contains 127 frequency/gain pairs. Wavelet's own playback engine determines the actual filtering.

This is a high-resolution curve editor and profile converter, not a way to upgrade Wavelet's DSP resolution.

## Wavelet source and licensing

This project does not copy Wavelet application source code. The public Pittvandewitt/Wavelet repository inspected for this work contains documentation-site materials rather than the Android app source tree/build configuration, and no repository licence was exposed. It is therefore not treated as an open-source Android-app fork. The editor implementation here is original project code. Format compatibility does not imply endorsement or affiliation with Wavelet. Check the repository's own licence before redistribution.

## Existing audio prototype

The app retains its earlier 256-band DynamicsProcessing capability test and session-broadcast attachment prototype. A passing temporary-session test proves only that the device accepted that test configuration; it does not prove external-app session discovery or universal system-wide processing.

Rootless system-wide coverage remains best-effort and depends on apps exposing usable audio-effect sessions and OEM audio-framework behavior.

## Build and validation

Use JDK 17 and Android SDK Platform 36. Build with Android Studio or GitHub Actions. The editor needs a clean CI build and device validation before it should be considered release-ready.
