package com.vegspro.vixassistant.core.voice.kws;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.NoiseSuppressor;
import android.util.Log;

/**
 * Audio capture with ring buffer and RMS computation.
 *
 * Runs on its own thread. Writes captured PCM into a lock-free ring buffer.
 * Inference thread reads from the ring buffer at its own pace.
 */
public class AudioCapture {

    private static final String TAG = "Voicute.Audio";

    public interface Listener {
        void onMicError(String message);
        default void onMicReady() {}
    }

    // Audio params
    static final int SAMPLE_RATE = 16000;

    // Ring buffer: ~3 seconds of 16-bit mono audio
    private final int ringSize = SAMPLE_RATE * 3;
    private final short[] ringBuffer;
    private volatile int ringPos;
    private volatile long totalSamples;

    private AudioRecord recorder;
    private NoiseSuppressor noiseSuppressor;
    private Thread captureThread;
    private volatile boolean running;
    private volatile boolean alive;
    private Listener listener;

    // Stats
    private volatile float latestRms;
    private volatile long lastAudioActivityMs;

    public AudioCapture() {
        ringBuffer = new short[ringSize];
    }

    public void setListener(Listener l) { this.listener = l; }

    /** Ring buffer write position (for inference thread to snapshot). */
    public int getRingPos() { return ringPos; }
    public long getTotalSamples() { return totalSamples; }

    /**
     * Read the most recent `samplesNeeded` samples from the ring buffer.
     * Reads BACKWARDS from the current write position — always gets the
     * freshest audio without needing locks or atomics.
     */
    public short[] readChunk(int pos, int samplesNeeded) {
        short[] chunk = new short[samplesNeeded];
        for (int i = 0; i < samplesNeeded; i++) {
            int idx = (pos - samplesNeeded + i + ringSize) % ringSize;
            chunk[i] = ringBuffer[idx];
        }
        return chunk;
    }

    /** RMS of the most recently written chunk. */
    public float getLatestRms() { return latestRms; }

    /** Timestamp of last audio activity (RMS > 200). */
    public long getLastAudioActivityMs() { return lastAudioActivityMs; }

    /** Whether capture thread is alive and recording. */
    public boolean isAlive() { return alive; }

    /** Start capture thread. */
    public synchronized void start() {
        if (running || (captureThread != null && captureThread.isAlive())) return;
        running = true;
        ringPos = 0;
        totalSamples = 0;
        captureThread = new Thread(this::captureLoop, "AudioCapture");
        captureThread.start();
    }

    /** Stop capture thread and release resources. */
    public void stop() {
        running = false;
        if (captureThread != null) {
            captureThread.interrupt();
            try { captureThread.join(1500); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            if (!captureThread.isAlive()) captureThread = null;
        }
        releaseRecorder();
    }

    /** Restart: stop old recorder and thread, then start fresh. */
    public void restart() {
        releaseRecorder();
        alive = false;
        if (captureThread != null && captureThread.isAlive()) {
            captureThread.interrupt();
            try { captureThread.join(2000); } catch (InterruptedException ignored) {}
        }
        captureThread = new Thread(this::captureLoop, "AudioCapture");
        captureThread.start();
    }

    private void releaseRecorder() {
        if (noiseSuppressor != null) {
            try { noiseSuppressor.setEnabled(false); } catch (Exception ignored) {}
            try { noiseSuppressor.release(); } catch (Exception ignored) {}
            noiseSuppressor = null;
        }
        if (recorder != null) {
            try { recorder.stop(); } catch (Exception ignored) {}
            try { recorder.release(); } catch (Exception ignored) {}
            recorder = null;
        }
    }

    // --- Capture loop ---

    @SuppressLint("MissingPermission") // Runtime permission failures are caught below; the service requests RECORD_AUDIO before starting KWS.
    private void captureLoop() {
        try {
            alive = false;
            int bufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            bufferSize = Math.max(bufferSize, WakeWordEngine.MEL_HOP_SAMPLES * 16);

            recorder = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize);

            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                if (listener != null) listener.onMicError("Не удалось инициализировать микрофон");
                running = false;
                return;
            }

            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(recorder.getAudioSessionId());
                if (noiseSuppressor != null) noiseSuppressor.setEnabled(true);
            }

            recorder.startRecording();
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                if (listener != null) listener.onMicError("Android не запустил запись с микрофона");
                running = false;
                return;
            }
            alive = true;
            if (listener != null) listener.onMicReady();

            short[] readChunk = new short[WakeWordEngine.MEL_HOP_SAMPLES * 8];
            long lastCaptureLog = 0;
            int zeroReadCount = 0;
            boolean micErrorReported = false;

            while (running && !Thread.interrupted()) {
                // Read raw PCM from microphone
                int read = recorder.read(readChunk, 0, readChunk.length);
                // Zero reads = mic is being held by another app (e.g. voice assistant)
                if (read < 0) {
                    if (!micErrorReported && listener != null) {
                        micErrorReported = true;
                        listener.onMicError("Ошибка чтения микрофона (" + read + "). Проверь разрешение и занятость микрофона.");
                    }
                    running = false;
                    break;
                }
                if (read == 0) {
                    zeroReadCount++;
                    if (zeroReadCount > 100) {
                        if (!micErrorReported && listener != null) {
                            micErrorReported = true;
                            listener.onMicError("Микрофон не передаёт аудиоданные. Проверь разрешение и доступ других приложений.");
                        }
                        running = false;
                        break;
                    }
                    continue;
                }
                zeroReadCount = 0;

                // Write captured PCM into the lock-free ring buffer.
                // The inference thread reads from this buffer at its own pace.
                for (int i = 0; i < read; i++) {
                    ringBuffer[ringPos] = readChunk[i];
                    ringPos = (ringPos + 1) % ringSize;
                    totalSamples++;
                }

                // Track RMS for silence detection and activity monitoring
                float rms = rmsOf(readChunk, read);
                latestRms = rms;
                if (rms > 200) {
                    lastAudioActivityMs = System.currentTimeMillis();
                }

                long now = System.currentTimeMillis();
                if (now - lastCaptureLog > 5000) {
                    lastCaptureLog = now;
                    Log.d(TAG, "Capture alive | ringPos=" + ringPos
                            + " rms=" + String.format(java.util.Locale.US, "%.1f", rms));
                }
            }

            recorder.stop();
            recorder.release();
            recorder = null;
            alive = false;
        } catch (SecurityException e) {
            Log.e(TAG, "Microphone permission was revoked while starting capture", e);
            alive = false;
            running = false;
            if (listener != null) listener.onMicError("Нет разрешения на микрофон. Разреши доступ к микрофону для VIX.");
            if (recorder != null) {
                try { recorder.release(); } catch (Exception ignored) {}
                recorder = null;
            }
        } catch (Exception e) {
            Log.e(TAG, "Capture thread crashed", e);
            alive = false;
            if (recorder != null) {
                try { recorder.stop(); } catch (Exception ignored) {}
                try { recorder.release(); } catch (Exception ignored) {}
                recorder = null;
            }
        }
    }

    private float rmsOf(short[] buf, int len) {
        double sum = 0;
        for (int i = 0; i < len; i++) sum += (double) buf[i] * buf[i];
        return (float) Math.sqrt(sum / len);
    }

    /** Save last N samples from ring buffer as a WAV file (for false-trigger analysis). */
    public void saveWav(int pos, int samples, String filePath) {
        short[] pcm = readChunk(pos, samples);
        try {
            java.io.DataOutputStream dos = new java.io.DataOutputStream(
                    new java.io.FileOutputStream(filePath));
            int dataLen = pcm.length * 2;
            // WAV header
            dos.writeBytes("RIFF");
            dos.writeInt(Integer.reverseBytes(36 + dataLen));
            dos.writeBytes("WAVE");
            dos.writeBytes("fmt ");
            dos.writeInt(Integer.reverseBytes(16));
            dos.writeShort(Short.reverseBytes((short) 1));      // PCM
            dos.writeShort(Short.reverseBytes((short) 1));      // mono
            dos.writeInt(Integer.reverseBytes(SAMPLE_RATE));
            dos.writeInt(Integer.reverseBytes(SAMPLE_RATE * 2)); // byte rate
            dos.writeShort(Short.reverseBytes((short) 2));      // block align
            dos.writeShort(Short.reverseBytes((short) 16));     // bits/sample
            dos.writeBytes("data");
            dos.writeInt(Integer.reverseBytes(dataLen));
            // PCM data
            for (short s : pcm) dos.writeShort(Short.reverseBytes(s));
            dos.close();
        } catch (java.io.IOException e) {
            Log.e(TAG, "saveWav failed: " + e.getMessage());
        }
    }
}
