package app.breath;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

/**
 * Synthesized sound configurations (no recordings for the noise itself):
 *  - KIND_LEGACY: pink-noise surf wave + quiet tone F3 -> C4 on inhale, chime + chord on hold,
 *    falling wave C4 -> F3 on exhale;
 *  - KIND_WHITE / KIND_PINK: flat white noise or soft pink noise on inhale/exhale, synthesized
 *    C4+G4+C5 chime + chord on hold;
 *  - KIND_WHITE is low-passed twice at 6 kHz ("soft white") so the top octave does not hiss.
 * Pause is silence in all kinds.
 */
public final class BreathSynthSynth implements BreathEngine {
    public static final int KIND_LEGACY = 0;
    public static final int KIND_WHITE = 1;
    public static final int KIND_PINK = 2;
    private static final String TAG = "BreathSynthSynth";
    private static final double WHITE_GAIN = 1.6;
    private static final double PINK_GAIN = 1.25;
    private static final double WHITE_LP_HZ = 6000.0;
    private static final int SR = 48000;
    private static final double TWO_PI = Math.PI * 2.0;
    private static final double F_LOW = 174.61;   // F3
    private static final double F_HIGH = 261.63;  // C4
    private static final double C4 = 261.63;
    private static final double G4 = 392.00;
    private static final double C5 = 523.25;
    private static final double DETUNE = 1.0035;
    private static final double MASTER = 0.22;

    private static final double SURF_ENV = 1.8;
    private static final double SURF_FC_LOW = 250.0;
    private static final double SURF_FC_IN_HIGH = 1000.0;
    private static final double SURF_FC_OUT_HIGH = 1100.0;
    private static final double SURF_FC_OUT_LOW = 280.0;
    private static final double SURF_Q = 1.0;
    private static final double SURF_LOW_MIX = 0.8;
    private static final double SURF_BAND_MIX = 0.35;
    private static final double TONE_GAIN = 0.05;
    private static final double GONG_ENV = 0.60;
    private static final double SUSTAIN_ENV = 0.36;

    private final TimelineListener timelineListener;
    private final int outputLatencyMs;
    private final int inSec;
    private final int holdSec;
    private final int gapSec;
    private final int kind;
    private volatile boolean running;
    private volatile int outSec;
    private volatile float targetVol;
    private volatile boolean restartReq;
    private Thread thread;

    private int noiseState = 0x1234567;
    private final double[] pinkL = new double[7];
    private final double[] pinkR = new double[7];

    public BreathSynthSynth(int inSec, int holdSec, int outSec, int pauseSec, float vol,
                            int outputLatencyMs, int kind, TimelineListener listener) {
        this.inSec = Math.max(1, inSec);
        this.holdSec = Math.max(0, holdSec);
        this.outSec = Math.max(1, outSec);
        this.gapSec = Math.max(0, pauseSec);
        this.targetVol = clampVol(vol);
        this.outputLatencyMs = outputLatencyMs > 0 ? outputLatencyMs : 50;
        this.kind = kind;
        this.timelineListener = listener;
    }

    @Override
    public int getOutSec() {
        return outSec;
    }

    @Override
    public void setOutSec(int sec) {
        if (sec != outSec) {
            outSec = sec;
            restartReq = true;
        }
    }

    @Override
    public void setVolume(float v) {
        targetVol = clampVol(v);
    }

    @Override
    public void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::loop, "breath-synth-old");
        thread.start();
    }

    @Override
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

    private double whiteNoise() {
        int r = noiseState;
        r ^= r << 13;
        r ^= r >>> 17;
        r ^= r << 5;
        noiseState = r;
        return r / 2147483648.0;
    }

    private static double pink(double white, double[] b) {
        b[0] = 0.99886 * b[0] + white * 0.0555179;
        b[1] = 0.99332 * b[1] + white * 0.0750759;
        b[2] = 0.96900 * b[2] + white * 0.1538520;
        b[3] = 0.86650 * b[3] + white * 0.3104856;
        b[4] = 0.55000 * b[4] + white * 0.5329522;
        b[5] = -0.7616 * b[5] - white * 0.0168980;
        double p = b[0] + b[1] + b[2] + b[3] + b[4] + b[5] + b[6] + white * 0.5362;
        b[6] = white * 0.115926;
        return p * 0.2;
    }

    private void reportTimeline(int extraMs) {
        if (timelineListener == null) return;
        timelineListener.onTimelineStarted(SystemClock.elapsedRealtime() + outputLatencyMs + extraMs);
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

            double tSec = 0.0;
            double phase = 0.0, phaseLow = 0.0, phaseDet = 0.0, phaseDetLow = 0.0;
            double phC4 = 0.0, phG4 = 0.0, phC5 = 0.0;
            double phC4d = 0.0, phG4d = 0.0, phC5d = 0.0;
            double lowL = 0.0, bandL = 0.0, lowR = 0.0, bandR = 0.0;
            double lp1L = 0.0, lp2L = 0.0, lp1R = 0.0, lp2R = 0.0;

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

                    phC4 += TWO_PI * C4 / SR;
                    phG4 += TWO_PI * G4 / SR;
                    phC5 += TWO_PI * C5 / SR;
                    phC4d += TWO_PI * (C4 * DETUNE) / SR;
                    phG4d += TWO_PI * (G4 * DETUNE) / SR;
                    phC5d += TWO_PI * (C5 * DETUNE) / SR;

                    double f;
                    double mainEnv = 0.0;
                    double surfEnv = 0.0;
                    double noiseEnv = 0.0;
                    double fc = 600.0;
                    boolean inHold = false;

                    if (pos < inSec) {
                        double u = pos / inSec;
                        double s = smooth(u);
                        f = F_LOW * Math.pow(F_HIGH / F_LOW, s);
                        double rise = smooth(Math.min(1.0, u / 0.14));
                        double fall = 1.0 - smooth((u - 0.84) / 0.16);
                        surfEnv = SURF_ENV * rise * (0.55 + 0.45 * s) * fall;
                        mainEnv = TONE_GAIN * 0.85 * rise * (0.55 + 0.45 * s)
                                * (1.0 - smooth((u - 0.93) / 0.07));
                        fc = SURF_FC_LOW * Math.pow(SURF_FC_IN_HIGH / SURF_FC_LOW, s);
                        noiseEnv = (0.22 + 0.78 * u) * smooth(Math.min(1.0, u / 0.06))
                                * (1.0 - smooth((u - 0.84) / 0.16));
                    } else if (pos < inSec + holdSec) {
                        f = F_HIGH;
                        inHold = true;
                    } else if (pos < inSec + holdSec + out) {
                        double u = (pos - inSec - holdSec) / out;
                        double s = smooth(u);
                        f = F_HIGH * Math.pow(F_LOW / F_HIGH, s);
                        double rise = smooth(Math.min(1.0, u / 0.12));
                        double fall = 1.0 - smooth((u - 0.80) / 0.20);
                        mainEnv = TONE_GAIN * 0.55 * rise * (1.0 - 0.25 * u) * fall;
                        surfEnv = SURF_ENV * rise * (1.0 - 0.15 * u) * fall;
                        fc = SURF_FC_OUT_HIGH * Math.pow(SURF_FC_OUT_LOW / SURF_FC_OUT_HIGH, s);
                        noiseEnv = smooth(Math.min(1.0, u / 0.06)) * (1.0 - 0.75 * smooth(u))
                                * (1.0 - smooth((u - 0.80) / 0.20));
                    } else {
                        f = F_LOW;
                    }

                    phase += TWO_PI * f / SR;
                    phaseLow += TWO_PI * (f * 0.5) / SR;
                    phaseDet += TWO_PI * (f * DETUNE) / SR;
                    phaseDetLow += TWO_PI * (f * 0.5 * DETUNE) / SR;

                    double l = 0.0;
                    double r = 0.0;
                        double wl = whiteNoise();
                        double wr = whiteNoise();
                        double pl = pink(wl, pinkL);
                        double pr = pink(wr, pinkR);
                        if (kind == KIND_LEGACY) {
                            double fcCoef = 2.0 * Math.sin(Math.PI * fc / SR);
                            lowL += fcCoef * bandL;
                            double highL = pl - lowL - SURF_Q * bandL;
                            bandL += fcCoef * highL;
                            lowR += fcCoef * bandR;
                            double highR = pr - lowR - SURF_Q * bandR;
                            bandR += fcCoef * highR;
                            l = surfEnv * (SURF_BAND_MIX * bandL + SURF_LOW_MIX * lowL);
                            r = surfEnv * (SURF_BAND_MIX * bandR + SURF_LOW_MIX * lowR);
                            if (mainEnv > 0.0001) {
                                double core = Math.sin(phase)
                                        + 0.28 * Math.sin(2.0 * phase + 0.4)
                                        + 0.08 * Math.sin(3.0 * phase + 1.1);
                                double low = 0.32 * Math.sin(phaseLow);
                                double det = 0.35 * (Math.sin(phaseDet) + 0.20 * Math.sin(2.0 * phaseDet));
                                double detLow = 0.12 * Math.sin(phaseDetLow);
                                l += mainEnv * (core + low + 0.55 * det + detLow);
                                r += mainEnv * (core + low + 0.85 * det + 0.75 * detLow);
                            }
                        } else if (kind == KIND_WHITE) {
                            // two one-pole low-pass stages at 6 kHz: soft white without the harsh hiss
                            double a = 1.0 - Math.exp(-2.0 * Math.PI * WHITE_LP_HZ / SR);
                            lp1L += a * (wl - lp1L);
                            lp2L += a * (lp1L - lp2L);
                            lp1R += a * (wr - lp1R);
                            lp2R += a * (lp1R - lp2R);
                            l = noiseEnv * lp2L * WHITE_GAIN;
                            r = noiseEnv * lp2R * WHITE_GAIN;
                        } else { // KIND_PINK
                            l = noiseEnv * pl * PINK_GAIN;
                            r = noiseEnv * pr * PINK_GAIN;
                        }

                    if (inHold) {
                        double td = pos - inSec;
                        double holdLen = Math.max(0, holdSec);
                        double gFadeAt = Math.max(0.0, holdLen - 0.45);
                        double gEnv = GONG_ENV * Math.min(1.0, td / 0.008)
                                * Math.exp(-td / 0.40)
                                * (1.0 - smooth((td - gFadeAt) / Math.max(0.05, holdLen - gFadeAt)));
                        if (gEnv > 0.0001) {
                            double gCore = Math.sin(phC4) + 0.60 * Math.sin(phG4)
                                    + 0.45 * Math.sin(phC5)
                                    + 0.30 * Math.sin(2.0 * phC4 + 0.4)
                                    + 0.22 * Math.sin(2.0 * phG4 + 0.7)
                                    + 0.15 * Math.sin(3.0 * phC4 + 1.2)
                                    + 0.10 * Math.sin(2.0 * phC5 + 0.3);
                            double gDet = Math.sin(phC4d) + 0.60 * Math.sin(phG4d);
                            l += gEnv * (gCore + 0.45 * gDet);
                            r += gEnv * (gCore + 0.75 * gDet);
                        }
                        double sFadeAt = Math.max(0.0, holdLen - 0.6);
                        double sEnv = SUSTAIN_ENV * smooth(Math.min(1.0, td / 0.6))
                                * (1.0 - smooth((td - sFadeAt) / Math.max(0.05, holdLen - sFadeAt)));
                        if (sEnv > 0.0001) {
                            double sCore = Math.sin(phC4) + 0.55 * Math.sin(phG4)
                                    + 0.35 * Math.sin(phC5)
                                    + 0.12 * Math.sin(2.0 * phC4 + 0.3)
                                    + 0.08 * Math.sin(2.0 * phG4 + 0.5);
                            double sDet = 0.80 * Math.sin(phC4d) + 0.45 * Math.sin(phG4d)
                                    + 0.35 * Math.sin(phC5d);
                            l += sEnv * (sCore + 0.65 * sDet);
                            r += sEnv * (sCore + 0.90 * sDet);
                        }
                    }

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
                        reportTimeline(25);
                    }
                }

                int written = track.write(pcm, 0, FRAMES * 2, AudioTrack.WRITE_BLOCKING);
                if (written < 0) {
                    Log.w(TAG, "AudioTrack write error " + written);
                    break;
                }
                if (!timelineReported) {
                    timelineReported = true;
                    reportTimeline(5);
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
