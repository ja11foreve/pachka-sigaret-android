package app.breath;

import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Breath synth based on real recordings (48 kHz stereo 16-bit PCM in assets).
 * Sample sets share the same envelopes and the same hold (recorded gong + singing bowl chord):
 *  - surf: ocean wave on inhale/exhale;
 *  - forest: real recording of strong wind in trees on inhale/exhale (CC0, BigSoundBank s1451);
 *  - rain, storm, morning, waterfall, wind: real CC0 recordings (Freesound) on inhale/exhale.
 * Inhale rises from ~22% to full, exhale starts strong and fades to zero, pause is silence.
 * The timeline listener reports the real start (now + output latency) for circle/notification sync.
 */
public final class BreathSynth implements BreathEngine {
    public static final class Samples {
        public final short[] in;
        public final short[] out6;
        public final short[] out8;
        public final short[] gong;
        public final short[] chord;

        private Samples(short[] in, short[] out6, short[] out8,
                        short[] gong, short[] chord) {
            this.in = in;
            this.out6 = out6;
            this.out8 = out8;
            this.gong = gong;
            this.chord = chord;
        }

        private static short[] gongCache;
        private static short[] chordCache;

        private static synchronized short[] gong(AssetManager am) {
            if (gongCache == null) gongCache = readPcm(am, "gong.pcm");
            return gongCache;
        }

        private static synchronized short[] chord(AssetManager am) {
            if (chordCache == null) chordCache = readPcm(am, "chord.pcm");
            return chordCache;
        }

        public static Samples surf(AssetManager am) {
            return new Samples(
                    readPcm(am, "wave_in.pcm"),
                    readPcm(am, "wave_out6.pcm"),
                    readPcm(am, "wave_out8.pcm"),
                    gong(am),
                    chord(am));
        }

        public static Samples forest(AssetManager am) {
            return new Samples(
                    readPcm(am, "forest_in.pcm"),
                    readPcm(am, "forest_out6.pcm"),
                    readPcm(am, "forest_out8.pcm"),
                    gong(am),
                    chord(am));
        }

        /** Singing bowl on inhale/exhale; the hold is the common gong + bowl (no new assets). */
        public static Samples chimes(AssetManager am) {
            short[] bowl = chord(am);
            return new Samples(bowl, bowl, bowl, gong(am), bowl);
        }

        /**
         * Nature style stored as two PCM files: {@code <prefix>_in.pcm} (4 s inhale) and
         * {@code <prefix>_out.pcm} (8 s exhale, also used for shorter exhales — the engine maps
         * the whole sample onto the exhale phase). Hold = the common recorded gong + bowl.
         */
        public static Samples nature(AssetManager am, String prefix) {
            short[] out = readPcm(am, prefix + "_out.pcm");
            return new Samples(
                    readPcm(am, prefix + "_in.pcm"),
                    out,
                    out,
                    gong(am),
                    chord(am));
        }

        private static short[] readPcm(AssetManager am, String name) {
            try (InputStream in = am.open(name)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int r;
                while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
                byte[] bytes = bo.toByteArray();
                short[] out = new short[bytes.length / 2];
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
                Log.i("BreathSynth", "sample " + name + " frames=" + (out.length / 2));
                return out;
            } catch (Exception e) {
                Log.w("BreathSynth", "sample load failed: " + name + " " + e);
                return new short[2];
            }
        }
    }

    private static final String TAG = "BreathSynth";
    private static final int SR = 48000;
    private static final double MASTER = 0.32;

    private final TimelineListener timelineListener;
    private final int outputLatencyMs;
    private final int inSec;
    private final int holdSec;
    private final int gapSec;
    private final Samples samples;
    private volatile boolean running;
    private volatile int outSec;
    private volatile float targetVol;
    private volatile boolean restartReq;
    private Thread thread;

    public BreathSynth(int inSec, int holdSec, int outSec, int pauseSec, float vol,
                       int outputLatencyMs, Samples samples, TimelineListener listener) {
        this.inSec = Math.max(1, inSec);
        this.holdSec = Math.max(0, holdSec);
        this.outSec = Math.max(1, outSec);
        this.gapSec = Math.max(0, pauseSec);
        this.targetVol = clampVol(vol);
        this.outputLatencyMs = outputLatencyMs > 0 ? outputLatencyMs : 50;
        this.samples = samples;
        this.timelineListener = listener;
    }

    public int getOutSec() {
        return outSec;
    }

    public void setOutSec(int sec) {
        if (sec != outSec) {
            outSec = sec;
            restartReq = true;
        }
    }

    public void setVolume(float v) {
        targetVol = clampVol(v);
    }

    public void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::loop, "breath-synth");
        thread.start();
    }

    public void stop() {
        running = false;
    }

    private static float clampVol(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }

    private static double smooth(double u) {
        if (u < 0) u = 0;
        if (u > 1) u = 1;
        return u * u * (3.0 - 2.0 * u);
    }

    private static double clamp(double v) {
        if (v > 1.0) return 1.0;
        if (v < -1.0) return -1.0;
        return v;
    }

    private void reportTimeline(AudioTrack t, int extraMs) {
        if (timelineListener == null) return;
        long start = SystemClock.elapsedRealtime() + outputLatencyMs + extraMs;
        timelineListener.onTimelineStarted(start);
    }

    private void loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        AudioTrack track = null;
        try {
            int minBuf = AudioTrack.getMinBufferSize(SR,
                    AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            int bufBytes = Math.max(minBuf, SR / 20 * 4);

            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build())
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();

            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                Log.w(TAG, "AudioTrack not initialized");
                return;
            }
            track.play();

            final int FRAMES = 256;
            short[] pcm = new short[FRAMES * 2];

            final short[] sIn = samples.in;
            final short[] s6 = samples.out6;
            final short[] s8 = samples.out8;
            final short[] gong = samples.gong;
            final short[] chord = samples.chord;
            final int inF = sIn.length / 2;
            final int f6 = s6.length / 2;
            final int f8 = s8.length / 2;
            final int gF = gong.length / 2;
            final int cF = chord.length / 2;

            double tSec = 0.0;
            float curVol = 0f;
            float fade = 0f;
            boolean stopping = false;
            boolean timelineReported = false;

            while (true) {
                if (!running) stopping = true;
                boolean doRestart = restartReq;
                int out = outSec;
                int cycle = inSec + holdSec + out + gapSec;
                if (cycle < 1) cycle = 1;

                for (int i = 0; i < FRAMES; i++) {
                    curVol += (targetVol - curVol) * 0.0012f;

                    if (stopping) {
                        fade -= 1f / (SR * 0.08f);
                    } else if (doRestart) {
                        fade -= 1f / (SR * 0.03f);
                    } else {
                        fade += 1f / (SR * 0.02f);
                    }
                    if (fade < 0f) fade = 0f;
                    if (fade > 1f) fade = 1f;

                    double pos = tSec;
                    double l = 0.0;
                    double r = 0.0;

                    if (pos < inSec) {
                        // inhale: wave / wind rises from ~22% to full, fades before hold
                        double u = pos / inSec;
                        double env = (0.22 + 0.78 * u)
                                * smooth(Math.min(1.0, u / 0.06))
                                * (1.0 - smooth((u - 0.84) / 0.16));
                        int idx = (int) (u * (inF - 1));
                        if (idx >= 0 && idx < inF) {
                            l = env * sIn[idx * 2] / 32768.0;
                            r = env * sIn[idx * 2 + 1] / 32768.0;
                        }
                    } else if (pos < inSec + holdSec) {
                        // hold: recorded gong strike + sustained singing bowl (grounds the cycle)
                        double td = pos - inSec;
                        double holdLen = Math.max(0, holdSec);
                        int gi = (int) (td * SR);
                        if (gi >= 0 && gi < gF) {
                            final double gongGain = 1.6;
                            double gongFadeAt = Math.max(0.0, holdLen - 1.1);
                            double gEnv = (1.0 - smooth((td - gongFadeAt) / 0.4))
                                    * smooth(Math.min(1.0, td / 0.004));
                            l += gEnv * gongGain * gong[gi * 2] / 32768.0;
                            r += gEnv * gongGain * gong[gi * 2 + 1] / 32768.0;
                        }
                        int ci = (int) (td * SR);
                        if (ci >= 0 && ci < cF) {
                            double chordFadeAt = Math.max(0.0, holdLen - 0.6);
                            double cEnv = smooth(Math.min(1.0, td / 0.6))
                                    * (1.0 - smooth((td - chordFadeAt) / 0.6));
                            l += cEnv * chord[ci * 2] / 32768.0;
                            r += cEnv * chord[ci * 2 + 1] / 32768.0;
                        }
                    } else if (pos < inSec + holdSec + out) {
                        // exhale: strong right away, fades steadily across the whole exhale to zero
                        double u = (pos - inSec - holdSec) / out;
                        double env = smooth(Math.min(1.0, u / 0.06))
                                * (1.0 - 0.75 * smooth(u))
                                * (1.0 - smooth((u - 0.80) / 0.20));
                        short[] w = (out <= 6) ? s6 : s8;
                        int frames = (out <= 6) ? f6 : f8;
                        int idx = (int) (u * (frames - 1));
                        if (idx >= 0 && idx < frames) {
                            l = env * w[idx * 2] / 32768.0;
                            r = env * w[idx * 2 + 1] / 32768.0;
                        }
                    }
                    // else: pause between cycles — silence

                    double amp = MASTER * curVol * fade;
                    double vl = clamp(l * amp);
                    double vr = clamp(r * amp);

                    pcm[i * 2] = (short) (vl * 32767.0);
                    pcm[i * 2 + 1] = (short) (vr * 32767.0);

                    tSec += 1.0 / SR;
                    if (tSec >= cycle) tSec -= cycle;

                    if (doRestart && fade <= 0f) {
                        doRestart = false;
                        restartReq = false;
                        tSec = 0.0;
                        reportTimeline(track, 25);
                    }
                }

                int written = track.write(pcm, 0, FRAMES * 2, AudioTrack.WRITE_BLOCKING);
                if (written < 0) {
                    Log.w(TAG, "AudioTrack write error " + written);
                    break;
                }
                if (!timelineReported) {
                    timelineReported = true;
                    reportTimeline(track, 5);
                }
                if (stopping && fade <= 0f) break;
            }
        } catch (Exception e) {
            Log.w(TAG, "Synth stopped: " + e);
        } finally {
            if (track != null) {
                try {
                    track.stop();
                } catch (Exception ignored) {
                }
                try {
                    track.release();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
