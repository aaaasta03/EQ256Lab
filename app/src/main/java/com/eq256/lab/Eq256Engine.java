package com.eq256.lab;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.audiofx.DynamicsProcessing;

/** Builds the Android DynamicsProcessing post-EQ stage used by the session-scoped prototype. */
final class Eq256Engine {
    static final int BAND_COUNT = 256;
    static final float MIN_HZ = 20f;
    static final float MAX_HZ = 20_000f;
    static final float MIN_GAIN_DB = -12f;
    static final float MAX_GAIN_DB = 12f;

    private Eq256Engine() { }

    /** Upper cutoff of each crossover band, logarithmically distributed from 20 Hz to 20 kHz. */
    static float upperEdgeHz(int index) {
        if (index < 0 || index >= BAND_COUNT) throw new IllegalArgumentException("Invalid EQ band index");
        double fraction = index / (double) (BAND_COUNT - 1);
        return (float) (MIN_HZ * Math.pow(MAX_HZ / MIN_HZ, fraction));
    }

    static float displayFrequencyHz(int index) {
        float upper = upperEdgeHz(index);
        if (index == 0) return upper / 2f;
        return (float) Math.sqrt(upperEdgeHz(index - 1) * upper);
    }

    static DynamicsProcessing.Config createConfig(float[] gains, float preampDb) {
        if (gains == null || gains.length != BAND_COUNT) {
            throw new IllegalArgumentException("Exactly 256 gain values are required");
        }
        DynamicsProcessing.Channel channel = new DynamicsProcessing.Channel(
                EqPrefs.clamp(preampDb, -24f, 6f),
                false, 0,
                false, 0,
                true, BAND_COUNT,
                false);
        DynamicsProcessing.Eq postEq = new DynamicsProcessing.Eq(true, true, BAND_COUNT);
        for (int i = 0; i < BAND_COUNT; i++) {
            float gain = EqPrefs.clamp(gains[i], MIN_GAIN_DB, MAX_GAIN_DB);
            postEq.setBand(i, new DynamicsProcessing.EqBand(true, upperEdgeHz(i), gain));
        }
        channel.setPostEq(postEq);

        DynamicsProcessing.Config.Builder builder = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                false, 0,
                false, 0,
                true, BAND_COUNT,
                false);
        builder.setAllChannelsTo(channel);
        return builder.build();
    }

    static void updateBand(DynamicsProcessing effect, int index, float gainDb) {
        DynamicsProcessing.EqBand band = new DynamicsProcessing.EqBand(
                true,
                upperEdgeHz(index),
                EqPrefs.clamp(gainDb, MIN_GAIN_DB, MAX_GAIN_DB));
        effect.setPostEqBandAllChannelsTo(index, band);
    }

    static String runNative256Test() {
        AudioTrack track = null;
        DynamicsProcessing effect = null;
        try {
            int sampleRate = 48_000;
            int channelMask = AudioFormat.CHANNEL_OUT_STEREO;
            int encoding = AudioFormat.ENCODING_PCM_16BIT;
            int minBuffer = AudioTrack.getMinBufferSize(sampleRate, channelMask, encoding);
            if (minBuffer <= 0) return "FAIL: AudioTrack test session unavailable (minBuffer=" + minBuffer + ")";

            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(encoding)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelMask)
                    .build();
            AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();
            track = new AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(Math.max(minBuffer, 4096))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                return "FAIL: Android could not initialize the test AudioTrack.";
            }

            float[] flat = new float[BAND_COUNT];
            DynamicsProcessing.Config config = createConfig(flat, 0f);
            effect = new DynamicsProcessing(0, track.getAudioSessionId(), config);
            DynamicsProcessing.EqBand lastBand = effect.getPostEqBandByChannelIndex(0, BAND_COUNT - 1);
            if (lastBand == null) return "FAIL: Native effect did not expose band 256.";
            int enableStatus = effect.setEnabled(true);
            effect.setEnabled(false);
            if (enableStatus != 0) {
                return "PARTIAL: Config created with 256 bands, but enabling returned status " + enableStatus + ".";
            }
            return "PASS: Android created and enabled a 256-band DynamicsProcessing effect on a test audio session. This does not yet prove other apps' sessions are detected.";
        } catch (Throwable t) {
            String message = t.getMessage();
            return "FAIL: " + t.getClass().getSimpleName() + (message == null ? "" : ": " + message);
        } finally {
            if (effect != null) {
                try { effect.release(); } catch (Throwable ignored) { }
            }
            if (track != null) {
                try { track.release(); } catch (Throwable ignored) { }
            }
        }
    }
}
