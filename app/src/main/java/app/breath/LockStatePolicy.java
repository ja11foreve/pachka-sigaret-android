package app.breath;

/** Pure decision logic for keeping the app lock UI in sync with system screen pinning. */
final class LockStatePolicy {
    enum Action { NONE, CLEAR_LOCK, RESTORE_LOCK }

    private LockStatePolicy() {
    }

    static Action decide(boolean locked, boolean pinActive, boolean requestPending,
                         long nowElapsed, long stopGuardUntil) {
        if (requestPending) {
            return pinActive && !locked ? Action.RESTORE_LOCK : Action.NONE;
        }
        if (locked && !pinActive) {
            return Action.CLEAR_LOCK;
        }
        if (!locked && pinActive && nowElapsed >= stopGuardUntil) {
            return Action.RESTORE_LOCK;
        }
        return Action.NONE;
    }
}
