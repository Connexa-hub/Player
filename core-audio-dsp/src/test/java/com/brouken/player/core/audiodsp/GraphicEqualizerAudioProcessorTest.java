package com.brouken.player.core.audiodsp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Regression tests for the v0.201 "equalizer does nothing" bug: isActive()
 * gated on an output format that only configure() sets, while Media3 only
 * configures active processors — the EQ never entered the chain. Float PCM
 * was also rejected. These tests drive real samples through the processor.
 */
public class GraphicEqualizerAudioProcessorTest {

    private static ByteBuffer sine16(int frames, double freqHz, int sampleRate, double amp) {
        ByteBuffer buf = ByteBuffer.allocateDirect(frames * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < frames; i++) {
            double s = Math.sin(2 * Math.PI * freqHz * i / sampleRate) * amp;
            buf.putShort((short) Math.round(s * 32767));
        }
        buf.flip();
        return buf;
    }

    private static ByteBuffer sineFloat(int frames, double freqHz, int sampleRate, double amp) {
        ByteBuffer buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < frames; i++) {
            buf.putFloat((float) (Math.sin(2 * Math.PI * freqHz * i / sampleRate) * amp));
        }
        buf.flip();
        return buf;
    }

    private static double rms16(ByteBuffer buf) {
        ByteBuffer in = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        double sum = 0; int n = 0;
        while (in.remaining() >= 2) { double v = in.getShort() / 32768.0; sum += v * v; n++; }
        return Math.sqrt(sum / Math.max(1, n));
    }

    private static double rmsFloat(ByteBuffer buf) {
        ByteBuffer in = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        double sum = 0; int n = 0;
        while (in.remaining() >= 4) { double v = in.getFloat(); sum += v * v; n++; }
        return Math.sqrt(sum / Math.max(1, n));
    }

    @Test
    public void isActiveBeforeConfigure_soChainConfiguresIt() {
        GraphicEqualizerAudioProcessor p = new GraphicEqualizerAudioProcessor();
        // The deadlock regression: must be true before configure() is ever called,
        // whether the user has enabled the EQ yet or not.
        assertTrue(p.isActive());
        p.setEnabled(true);
        assertTrue(p.isActive());
    }

    @Test
    public void bassBoostAudiblyRaisesBass_pcm16() throws Exception {
        int sr = 48000;
        GraphicEqualizerAudioProcessor p = new GraphicEqualizerAudioProcessor();
        p.configure(new AudioProcessor.AudioFormat(sr, 1, C.ENCODING_PCM_16BIT));
        p.setEnabled(true);
        float[] gains = new float[GraphicEqualizerBands.BAND_COUNT];
        gains[1] = 12f; // 62 Hz band, full boost
        p.setBandGainsDb(gains);
        ByteBuffer input = sine16(sr, 62, sr, 0.25);
        double inRms = rms16(input);
        p.queueInput(input);
        double outRms = rms16(p.getOutput());
        assertTrue("bass boost should raise 62Hz RMS: in=" + inRms + " out=" + outRms,
                outRms > inRms * 1.5);
    }

    @Test
    public void bassCutLowersBass_andLiveToggleWorks() throws Exception {
        int sr = 48000;
        GraphicEqualizerAudioProcessor p = new GraphicEqualizerAudioProcessor();
        p.configure(new AudioProcessor.AudioFormat(sr, 1, C.ENCODING_PCM_16BIT));
        float[] gains = new float[GraphicEqualizerBands.BAND_COUNT];
        gains[1] = -12f;
        p.setBandGainsDb(gains);
        // Disabled: verbatim bypass even with gains set.
        ByteBuffer in1 = sine16(sr, 62, sr, 0.25);
        double inRms = rms16(in1);
        p.queueInput(in1);
        assertEquals(inRms, rms16(p.getOutput()), 0.001);
        // Enable live, mid-stream (no re-configure): now it must cut.
        p.setEnabled(true);
        ByteBuffer in2 = sine16(sr, 62, sr, 0.25);
        p.queueInput(in2);
        assertTrue(rms16(p.getOutput()) < inRms * 0.6);
    }

    @Test
    public void floatPcmIsProcessedNotRejected() throws Exception {
        int sr = 48000;
        GraphicEqualizerAudioProcessor p = new GraphicEqualizerAudioProcessor();
        AudioProcessor.AudioFormat out =
                p.configure(new AudioProcessor.AudioFormat(sr, 1, C.ENCODING_PCM_FLOAT));
        assertEquals(C.ENCODING_PCM_FLOAT, out.encoding);
        p.setEnabled(true);
        float[] gains = new float[GraphicEqualizerBands.BAND_COUNT];
        gains[8] = 12f; // 8 kHz
        p.setBandGainsDb(gains);
        ByteBuffer input = sineFloat(sr, 8000, sr, 0.25);
        double inRms = rmsFloat(input);
        p.queueInput(input);
        assertTrue(rmsFloat(p.getOutput()) > inRms * 1.5);
    }

    @Test
    public void flatAndEnabledIsIdentity() throws Exception {
        int sr = 44100;
        GraphicEqualizerAudioProcessor p = new GraphicEqualizerAudioProcessor();
        p.configure(new AudioProcessor.AudioFormat(sr, 2, C.ENCODING_PCM_16BIT));
        p.setEnabled(true);
        assertTrue(p.isFlat());
        ByteBuffer input = sine16(sr, 440, sr, 0.5);
        double inRms = rms16(input);
        p.queueInput(input);
        assertEquals(inRms, rms16(p.getOutput()), 0.001);
    }
}
