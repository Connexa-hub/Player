package com.brouken.player.core.audiodsp;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.AudioProcessor.AudioFormat;
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 10-band graphic equalizer as a Media3 {@link AudioProcessor}: a cascade of
 * {@link BiquadFilter} peaking-EQ bands per channel, applied to PCM audio in
 * real time. Supports 16-bit PCM and float PCM (float output is what many
 * decoders/FFmpeg paths hand the audio sink).
 *
 * <p><b>v0.202 root-cause fix.</b> Until v0.201 {@link #isActive()} returned
 * {@code enabled && outputAudioFormat.encoding == PCM_16BIT}. But
 * {@code outputAudioFormat} is only set inside {@link #configure}, and
 * Media3's audio-processor chain only configures processors that already
 * report {@code isActive() == true} — a deadlock: the equalizer never
 * entered the chain, so no band/preset/toggle change was ever audible.
 * It also rejected float PCM, so float-output audio bypassed it entirely,
 * and toggling {@code enabled} mid-playback could never insert it.
 *
 * <p>The processor now always reports active (so it is configured and stays
 * in the chain for local files and streams alike) and bypasses internally
 * with a straight copy when disabled or flat. Enabling, disabling, presets
 * and band moves therefore take effect live, mid-playback.
 */
public final class GraphicEqualizerAudioProcessor implements AudioProcessor {

    private static final ByteBuffer EMPTY_BUFFER = ByteBuffer.allocate(0).order(ByteOrder.nativeOrder());

    private AudioFormat inputAudioFormat = AudioFormat.NOT_SET;
    private AudioFormat outputAudioFormat = AudioFormat.NOT_SET;

    private ByteBuffer outputBuffer = EMPTY_BUFFER;
    private boolean inputEnded;

    private final float[] bandGainsDb = new float[GraphicEqualizerBands.BAND_COUNT];
    private BiquadFilter[][] filtersByChannel = new BiquadFilter[0][];
    private volatile boolean enabled = false;
    private volatile boolean coefficientsDirty = true;

    /** Master on/off. When off, audio is copied through unchanged (still in-chain). */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** @param gainsDb one gain-in-dB value per band, in {@link GraphicEqualizerBands#FREQUENCIES_HZ} order */
    public synchronized void setBandGainsDb(float[] gainsDb) {
        if (gainsDb == null) {
            return;
        }
        int n = Math.min(gainsDb.length, bandGainsDb.length);
        for (int i = 0; i < n; i++) {
            bandGainsDb[i] = (float) GraphicEqualizerBands.clampGainDb(gainsDb[i]);
        }
        coefficientsDirty = true;
    }

    public synchronized void setBandGainDb(int bandIndex, float gainDb) {
        if (bandIndex < 0 || bandIndex >= bandGainsDb.length) {
            return;
        }
        bandGainsDb[bandIndex] = (float) GraphicEqualizerBands.clampGainDb(gainDb);
        coefficientsDirty = true;
    }

    public synchronized float[] getBandGainsDb() {
        return bandGainsDb.clone();
    }

    /** True when every band is at 0 dB, so filtering would be an identity. */
    public synchronized boolean isFlat() {
        for (float gain : bandGainsDb) {
            if (Math.abs(gain) > 0.01f) {
                return false;
            }
        }
        return true;
    }

    static boolean isSupportedEncoding(int encoding) {
        return encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT;
    }

    @Override
    public AudioFormat configure(AudioFormat inputAudioFormat) throws UnhandledAudioFormatException {
        if (!isSupportedEncoding(inputAudioFormat.encoding)) {
            throw new UnhandledAudioFormatException(inputAudioFormat);
        }
        this.inputAudioFormat = inputAudioFormat;
        this.outputAudioFormat = inputAudioFormat; // filtering only: same format out
        allocateFilters(inputAudioFormat.channelCount, inputAudioFormat.sampleRate);
        return outputAudioFormat;
    }

    private synchronized void allocateFilters(int channelCount, int sampleRate) {
        BiquadFilter[][] newFilters = new BiquadFilter[channelCount][GraphicEqualizerBands.BAND_COUNT];
        for (int ch = 0; ch < channelCount; ch++) {
            for (int band = 0; band < GraphicEqualizerBands.BAND_COUNT; band++) {
                newFilters[ch][band] = new BiquadFilter(coefficientsFor(sampleRate, band));
            }
        }
        filtersByChannel = newFilters;
        coefficientsDirty = false;
    }

    private BiquadCoefficients coefficientsFor(int sampleRate, int band) {
        double freq = GraphicEqualizerBands.FREQUENCIES_HZ[band];
        // Bands at/above Nyquist (e.g. 16 kHz on a low sample-rate stream)
        // would make the cookbook formulas unstable; pass those through.
        if (freq >= sampleRate / 2.0) {
            return BiquadCoefficients.identity();
        }
        return BiquadCoefficients.peakingEq(
                sampleRate, freq, bandGainsDb[band], GraphicEqualizerBands.DEFAULT_Q);
    }

    private void refreshCoefficientsIfNeeded() {
        if (!coefficientsDirty || filtersByChannel.length == 0) {
            return;
        }
        synchronized (this) {
            if (!coefficientsDirty) {
                return;
            }
            int sampleRate = inputAudioFormat.sampleRate;
            for (BiquadFilter[] channelFilters : filtersByChannel) {
                for (int band = 0; band < channelFilters.length; band++) {
                    channelFilters[band].setCoefficients(coefficientsFor(sampleRate, band));
                }
            }
            coefficientsDirty = false;
        }
    }

    /**
     * Always active so Media3 configures us and keeps us in the chain;
     * bypass is handled inside {@link #queueInput}. Returning false here
     * (the v0.201 bug) meant configure() was never called at all.
     */
    @Override
    public boolean isActive() {
        return true;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int channelCount = inputAudioFormat.channelCount;
        boolean isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
        int bytesPerSample = isFloat ? 4 : 2;
        int frameSizeBytes = channelCount * bytesPerSample;
        if (frameSizeBytes <= 0) {
            return;
        }
        int frameCount = inputBuffer.remaining() / frameSizeBytes;
        int usableBytes = frameCount * frameSizeBytes;
        if (frameCount == 0) {
            return;
        }

        outputBuffer = ByteBuffer.allocateDirect(usableBytes).order(ByteOrder.LITTLE_ENDIAN);

        if (!enabled || isFlat() || filtersByChannel.length != channelCount) {
            // Bypass: copy verbatim. The caller reclaims inputBuffer on return,
            // so we must not alias it.
            int originalLimit = inputBuffer.limit();
            inputBuffer.limit(inputBuffer.position() + usableBytes);
            outputBuffer.put(inputBuffer);
            inputBuffer.limit(originalLimit);
            outputBuffer.flip();
            return;
        }

        refreshCoefficientsIfNeeded();

        ByteBuffer in = inputBuffer.duplicate();
        in.order(ByteOrder.LITTLE_ENDIAN); // Android PCM is little-endian

        for (int frame = 0; frame < frameCount; frame++) {
            for (int ch = 0; ch < channelCount; ch++) {
                double x = isFloat ? in.getFloat() : in.getShort() / 32768.0;
                double y = x;
                for (BiquadFilter band : filtersByChannel[ch]) {
                    y = band.process(y);
                }
                // Clamp instead of wrapping: boosted bands can pass full scale.
                double clamped = Math.max(-1.0, Math.min(1.0, y));
                if (isFloat) {
                    outputBuffer.putFloat((float) clamped);
                } else {
                    outputBuffer.putShort((short) Math.round(clamped * 32767.0));
                }
            }
        }

        inputBuffer.position(inputBuffer.position() + usableBytes);
        outputBuffer.flip();
    }

    @Override
    public ByteBuffer getOutput() {
        ByteBuffer result = outputBuffer;
        outputBuffer = EMPTY_BUFFER;
        return result;
    }

    @Override
    public void queueEndOfStream() {
        inputEnded = true;
    }

    @Override
    public boolean isEnded() {
        return inputEnded && outputBuffer == EMPTY_BUFFER;
    }

    @Override
    public void flush() {
        outputBuffer = EMPTY_BUFFER;
        inputEnded = false;
        for (BiquadFilter[] channelFilters : filtersByChannel) {
            for (BiquadFilter filter : channelFilters) {
                filter.reset();
            }
        }
    }

    @Override
    public void reset() {
        flush();
        filtersByChannel = new BiquadFilter[0][];
        inputAudioFormat = AudioFormat.NOT_SET;
        outputAudioFormat = AudioFormat.NOT_SET;
        coefficientsDirty = true;
    }
}
