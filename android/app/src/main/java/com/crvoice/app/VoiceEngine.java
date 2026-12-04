package com.crvoice.app;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.SystemClock;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

/**
 * Offline, always-on speech: phone mic (voice-recognition source + the phone's noise suppressor)
 * -> Vosk recogniser limited to the game words (grammar) -> partial / final text.
 * A stalled partial that is already a full command fires early (no waiting for the recogniser's end-of-speech).
 */
public final class VoiceEngine extends Thread {
    public interface Listener {
        void onPartial(String text);

        void onFinal(String text, long tSpeechEnd);

        void onLevel(float level, boolean voice);

        boolean isComplete(String text);

        void onVoiceError(String msg);
    }

    static final int RATE = 16000, CHUNK = 640;      // 40 ms
    static final long STALL_MS = 450, QUIET_MS = 250;
    private final Model model;
    private final String grammar;
    private final Listener l;
    private volatile boolean running = true;
    private volatile String pendingGrammar;
    private AudioRecord ar;

    public VoiceEngine(Model model, String grammarJson, Listener l) {
        super("voice");
        this.model = model; this.grammar = grammarJson; this.l = l;
    }

    public void setGrammar(String g) { pendingGrammar = g; }

    public void shutdown() { running = false; interrupt(); }

    @SuppressLint("MissingPermission")
    @Override public void run() {
        Recognizer rec = null;
        try {
            rec = new Recognizer(model, RATE, grammar);
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            ar = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("microphone not available");
            if (NoiseSuppressor.isAvailable()) try { NoiseSuppressor.create(ar.getAudioSessionId()).setEnabled(true); } catch (Exception ignored) { }
            if (AutomaticGainControl.isAvailable()) try { AutomaticGainControl.create(ar.getAudioSessionId()).setEnabled(true); } catch (Exception ignored) { }
            ar.startRecording();
            short[] buf = new short[CHUNK];
            double noise = 120;
            boolean voice = false;
            long lastVoice = 0, speechEnd = 0, partialT = 0;
            String lastPartial = "", earlySent = null;
            while (running) {
                String g = pendingGrammar;
                if (g != null) { pendingGrammar = null; rec.setGrammar(g); }
                int n = ar.read(buf, 0, CHUNK);
                if (n <= 0) continue;
                long now = SystemClock.uptimeMillis();
                double s = 0;
                for (int i = 0; i < n; i++) s += (double) buf[i] * buf[i];
                double rms = Math.sqrt(s / n);
                boolean loud = rms > Math.max(noise * 2.8, 260);
                if (!loud) noise += (rms - noise) * 0.04;
                if (loud) lastVoice = now;
                boolean v = now - lastVoice < 220;
                if (voice && !v) speechEnd = now;
                voice = v;
                float lvl = (float) Math.max(0, Math.min(1, (20 * Math.log10(Math.max(rms, 1) / Math.max(noise, 1))) / 26));
                l.onLevel(lvl, voice);

                if (rec.acceptWaveForm(buf, n)) {
                    String t = new JSONObject(rec.getResult()).optString("text", "").trim();
                    if (!t.isEmpty() && !t.equals(earlySent)) l.onFinal(t, speechEnd > 0 ? speechEnd : now);
                    earlySent = null;
                    lastPartial = "";
                } else {
                    String p = new JSONObject(rec.getPartialResult()).optString("partial", "").trim();
                    if (!p.equals(lastPartial)) {
                        lastPartial = p;
                        partialT = now;
                        if (!p.isEmpty()) l.onPartial(p);
                    } else if (!p.isEmpty() && !voice && now - partialT > STALL_MS && now - lastVoice > QUIET_MS && l.isComplete(p)) {
                        l.onFinal(p, speechEnd > 0 ? speechEnd : now);      // speaker stopped: act now
                        earlySent = p;
                        rec.reset();
                        lastPartial = "";
                    }
                }
            }
        } catch (Throwable e) {
            if (running) l.onVoiceError(e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            try { if (ar != null) { ar.stop(); ar.release(); } } catch (Exception ignored) { }
            if (rec != null) rec.close();
        }
    }
}
