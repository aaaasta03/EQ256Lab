package com.eq256.lab.eq;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java profile model and GraphicEQ converter.
 *
 * The 1024 samples are editable response-curve control points, not DSP filters.
 * Resampling is performed in log-frequency space to preserve the editor's
 * perceptual frequency spacing.
 */
public final class GraphicEqCodec {
    public static final int EDITOR_POINT_COUNT = 1024;
    public static final int WAVELET_EXPORT_POINT_COUNT = 127;
    public static final double MIN_FREQUENCY_HZ = 20.0;
    public static final double MAX_FREQUENCY_HZ = 20_000.0;
    public static final double MIN_GAIN_DB = -24.0;
    public static final double MAX_GAIN_DB = 24.0;

    private GraphicEqCodec() {}

    public static final class Profile {
        private final double[] frequenciesHz;
        private final double[] gainsDb;

        private Profile(double[] frequenciesHz, double[] gainsDb) {
            if (frequenciesHz == null || gainsDb == null
                    || frequenciesHz.length != EDITOR_POINT_COUNT
                    || gainsDb.length != EDITOR_POINT_COUNT) {
                throw new IllegalArgumentException("A profile must contain exactly 1024 points.");
            }
            this.frequenciesHz = frequenciesHz.clone();
            this.gainsDb = gainsDb.clone();
            validateCurve(this.frequenciesHz, this.gainsDb);
        }

        public double[] frequenciesHz() { return frequenciesHz.clone(); }
        public double[] gainsDb() { return gainsDb.clone(); }
        public double gainAt(int index) { return gainsDb[index]; }

        public Profile withGain(int index, double gainDb) {
            if (index < 0 || index >= EDITOR_POINT_COUNT) {
                throw new IndexOutOfBoundsException("Editor point index: " + index);
            }
            requireGain(gainDb);
            double[] updated = gainsDb.clone();
            updated[index] = gainDb;
            return new Profile(frequenciesHz, updated);
        }

        public Profile withGains(double[] newGainsDb) {
            return new Profile(frequenciesHz, newGainsDb);
        }
    }

    /** Creates 1024 logarithmically spaced editor points. */
    public static Profile flatProfile() {
        double[] frequencies = logarithmicGrid(
                MIN_FREQUENCY_HZ, MAX_FREQUENCY_HZ, EDITOR_POINT_COUNT);
        return new Profile(frequencies, new double[EDITOR_POINT_COUNT]);
    }

    public static double[] logarithmicGrid(double minHz, double maxHz, int count) {
        if (!Double.isFinite(minHz) || !Double.isFinite(maxHz)
                || minHz <= 0 || maxHz <= minHz || count < 2) {
            throw new IllegalArgumentException("Invalid logarithmic grid parameters.");
        }
        double[] result = new double[count];
        double ratio = maxHz / minHz;
        for (int i = 0; i < count; i++) {
            result[i] = minHz * Math.pow(ratio, i / (double) (count - 1));
        }
        result[0] = minHz;
        result[count - 1] = maxHz;
        return result;
    }

    /** Imports a semicolon-separated GraphicEQ string into the 1024-point curve. */
    public static Profile parseGraphicEq(String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("GraphicEQ text is empty.");
        }
        int colon = text.indexOf(':');
        String body = colon >= 0 ? text.substring(colon + 1) : text;
        String[] tokens = body.trim().split("[;\\s,]+");
        if (tokens.length < 4 || tokens.length % 2 != 0) {
            throw new IllegalArgumentException("Expected frequency/gain pairs.");
        }

        List<double[]> points = new ArrayList<>();
        for (int i = 0; i < tokens.length; i += 2) {
            double hz = parseFinite(tokens[i], "frequency");
            double gain = parseFinite(tokens[i + 1], "gain");
            if (hz < MIN_FREQUENCY_HZ || hz > MAX_FREQUENCY_HZ) {
                throw new IllegalArgumentException("Frequency outside 20 Hz–20 kHz: " + hz);
            }
            requireGain(gain);
            points.add(new double[]{hz, gain});
        }
        points.sort(Comparator.comparingDouble(p -> p[0]));
        for (int i = 1; i < points.size(); i++) {
            if (points.get(i)[0] <= points.get(i - 1)[0]) {
                throw new IllegalArgumentException("Frequencies must be unique.");
            }
        }

        double[] sourceHz = new double[points.size()];
        double[] sourceDb = new double[points.size()];
        for (int i = 0; i < points.size(); i++) {
            sourceHz[i] = points.get(i)[0];
            sourceDb[i] = points.get(i)[1];
        }

        double[] editorHz = logarithmicGrid(
                MIN_FREQUENCY_HZ, MAX_FREQUENCY_HZ, EDITOR_POINT_COUNT);
        double[] editorDb = new double[EDITOR_POINT_COUNT];
        for (int i = 0; i < editorHz.length; i++) {
            editorDb[i] = interpolateLog(sourceHz, sourceDb, editorHz[i]);
        }
        return new Profile(editorHz, editorDb);
    }

    /**
     * Exports to a caller-supplied frequency grid. Pass the exact 127-frequency
     * grid used by the target GraphicEQ implementation; this method does not
     * invent or approximate that compatibility grid.
     */
    public static String exportGraphicEq(Profile profile, double[] targetFrequenciesHz) {
        if (profile == null) throw new IllegalArgumentException("Profile is required.");
        if (targetFrequenciesHz == null
                || targetFrequenciesHz.length != WAVELET_EXPORT_POINT_COUNT) {
            throw new IllegalArgumentException("Export grid must contain exactly 127 frequencies.");
        }
        double[] editorHz = profile.frequenciesHz;
        double[] editorDb = profile.gainsDb;
        StringBuilder out = new StringBuilder("GraphicEQ: ");
        double previous = 0;
        for (int i = 0; i < targetFrequenciesHz.length; i++) {
            double hz = targetFrequenciesHz[i];
            if (!Double.isFinite(hz) || hz < MIN_FREQUENCY_HZ
                    || hz > MAX_FREQUENCY_HZ || hz <= previous) {
                throw new IllegalArgumentException("Export frequencies must be finite, ascending, and within 20 Hz–20 kHz.");
            }
            previous = hz;
            if (i > 0) out.append("; ");
            out.append(format(hz)).append(' ')
                    .append(format(clamp(interpolateLog(editorHz, editorDb, hz),
                            MIN_GAIN_DB, MAX_GAIN_DB)));
        }
        return out.toString();
    }

    private static double interpolateLog(double[] frequencies, double[] gains, double targetHz) {
        double logTarget = Math.log(targetHz);
        if (targetHz <= frequencies[0]) return gains[0];
        int last = frequencies.length - 1;
        if (targetHz >= frequencies[last]) return gains[last];

        int low = 0, high = last;
        while (high - low > 1) {
            int mid = (low + high) >>> 1;
            if (frequencies[mid] <= targetHz) low = mid;
            else high = mid;
        }
        double x0 = Math.log(frequencies[low]);
        double x1 = Math.log(frequencies[high]);
        double t = (logTarget - x0) / (x1 - x0);
        return gains[low] + t * (gains[high] - gains[low]);
    }

    private static void validateCurve(double[] frequencies, double[] gains) {
        double previous = 0;
        for (int i = 0; i < EDITOR_POINT_COUNT; i++) {
            if (!Double.isFinite(frequencies[i]) || frequencies[i] <= previous
                    || !Double.isFinite(gains[i])) {
                throw new IllegalArgumentException("Invalid editor curve at point " + i);
            }
            requireGain(gains[i]);
            previous = frequencies[i];
        }
        if (Math.abs(frequencies[0] - MIN_FREQUENCY_HZ) > 1e-8
                || Math.abs(frequencies[EDITOR_POINT_COUNT - 1] - MAX_FREQUENCY_HZ) > 1e-6) {
            throw new IllegalArgumentException("Editor curve must span 20 Hz to 20 kHz.");
        }
    }

    private static double parseFinite(String token, String label) {
        try {
            double value = Double.parseDouble(token);
            if (!Double.isFinite(value)) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid " + label + ": " + token, ex);
        }
    }

    private static void requireGain(double gain) {
        if (!Double.isFinite(gain) || gain < MIN_GAIN_DB || gain > MAX_GAIN_DB) {
            throw new IllegalArgumentException("Gain must be between -24 and +24 dB.");
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String format(double value) {
        return String.format(Locale.US, "%.2f", value);
    }
}
