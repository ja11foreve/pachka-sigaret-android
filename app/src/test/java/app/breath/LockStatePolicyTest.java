package app.breath;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LockStatePolicyTest {
    private static final long GUARD_END = 2500L;

    @Test
    public void clearsLockWhenSystemUnpinned() {
        assertEquals(LockStatePolicy.Action.CLEAR_LOCK,
                LockStatePolicy.decide(true, false, false, 3000L, GUARD_END));
    }

    @Test
    public void keepsLockWhenSystemPinned() {
        assertEquals(LockStatePolicy.Action.NONE,
                LockStatePolicy.decide(true, true, false, 3000L, GUARD_END));
    }

    @Test
    public void ignoresUnpinnedWhenAlreadyUnlocked() {
        assertEquals(LockStatePolicy.Action.NONE,
                LockStatePolicy.decide(false, false, false, 3000L, GUARD_END));
    }

    @Test
    public void waitsWhilePinRequestIsPending() {
        assertEquals(LockStatePolicy.Action.NONE,
                LockStatePolicy.decide(true, false, true, 3000L, GUARD_END));
        assertEquals(LockStatePolicy.Action.NONE,
                LockStatePolicy.decide(true, true, true, 3000L, GUARD_END));
        assertEquals(LockStatePolicy.Action.NONE,
                LockStatePolicy.decide(false, false, true, 3000L, GUARD_END));
    }

    @Test
    public void restoresLockIfLatePinConfirmationArrives() {
        assertEquals(LockStatePolicy.Action.RESTORE_LOCK,
                LockStatePolicy.decide(false, true, true, 0L, GUARD_END));
        assertEquals(LockStatePolicy.Action.RESTORE_LOCK,
                LockStatePolicy.decide(false, true, false, GUARD_END, GUARD_END));
    }

    @Test
    public void honorsStopGuardBeforeRestoring() {
        assertEquals(LockStatePolicy.Action.NONE,
                LockStatePolicy.decide(false, true, false, GUARD_END - 1L, GUARD_END));
        assertEquals(LockStatePolicy.Action.RESTORE_LOCK,
                LockStatePolicy.decide(false, true, false, GUARD_END + 1L, GUARD_END));
    }
}
