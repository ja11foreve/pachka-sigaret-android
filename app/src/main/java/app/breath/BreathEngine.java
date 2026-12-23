package app.breath;

public interface BreathEngine {
    interface TimelineListener {
        void onTimelineStarted(long elapsedRealtimeStart);
    }

    int getOutSec();

    void setOutSec(int sec);

    void setVolume(float v);

    void start();

    void stop();
}
