package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests RateLimiter.
 *
 * Testing strategy (each line partitions the inputs or state; every part is covered):
 *   constructor:  maxProposals / rateWindowMinutes positive vs zero vs negative; null clock
 *   reserve:      under the limit vs at it; other users unaffected; actions exactly
 *                 rateWindowMinutes old (forgotten) vs just under (still counted); a
 *                 rolling window; rejected reserves don't count; null uid
 *   release:      the user's newest vs an older reservation; a reservation that is no
 *                 longer recorded; a user never seen; null arguments
 *   sweeping:     inactive users forgotten once a window has passed vs not before;
 *                 active users kept; a forgotten user can act again normally
 *   concurrency:  one user reserving from many threads
 */
class RateLimiterTest {

    private static final UserID ALICE = new UserID(new UUID(0, 1));
    private static final UserID BOB = new UserID(new UUID(0, 2));
    private static final Instant NOW = Instant.parse("2026-11-16T12:00:00Z");
    private static final int MAX = 3;
    private static final int WINDOW = 10;

    /** A clock tests can move forward. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            now = start;
        }

        synchronized void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public synchronized Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }
    }

    private MutableClock clock;
    private RateLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(NOW);
        limiter = new RateLimiter(MAX, WINDOW, clock);
    }

    private void reserveMany(UserID who, int n) {
        for (int i = 0; i < n; i++) {
            limiter.reserve(who);
        }
    }

    // ---------- constructor ----------

    @Test
    void constructorRejectsNonPositiveLimits() {
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(0, WINDOW, clock));
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(-1, WINDOW, clock));
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(MAX, 0, clock));
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(MAX, -5, clock));
        assertThrows(NullPointerException.class, () -> new RateLimiter(MAX, WINDOW, null));
    }

    @Test
    void limitsComeFromTheArguments() {
        RateLimiter one = new RateLimiter(1, 1, clock);
        one.reserve(ALICE);
        assertThrows(IllegalStateException.class, () -> one.reserve(ALICE));
        clock.advance(Duration.ofMinutes(1));
        assertDoesNotThrow(() -> one.reserve(ALICE));
    }

    // ---------- reserve ----------

    @Test
    void reserveReturnsTheCurrentTime() {
        assertEquals(NOW, limiter.reserve(ALICE));
    }

    @Test
    void maxActionsAreAllowedAndOneMoreIsRejected() {
        reserveMany(ALICE, MAX);
        assertThrows(IllegalStateException.class, () -> limiter.reserve(ALICE));
    }

    @Test
    void limitIsPerUser() {
        reserveMany(ALICE, MAX);
        assertDoesNotThrow(() -> limiter.reserve(BOB));
    }

    @Test
    void actionsExactlyAWindowOldNoLongerCount() {
        reserveMany(ALICE, MAX);
        clock.advance(Duration.ofMinutes(WINDOW));
        assertDoesNotThrow(() -> limiter.reserve(ALICE));
    }

    @Test
    void actionsJustUnderAWindowOldStillCount() {
        reserveMany(ALICE, MAX);
        clock.advance(Duration.ofMinutes(WINDOW).minusSeconds(1));
        assertThrows(IllegalStateException.class, () -> limiter.reserve(ALICE));
    }

    @Test
    void windowIsRolling() {
        limiter.reserve(ALICE);                     // t = 0
        clock.advance(Duration.ofMinutes(5));
        reserveMany(ALICE, MAX - 1);                // t = 5, now at the limit
        clock.advance(Duration.ofMinutes(5));       // t = 10: only the first has expired
        assertDoesNotThrow(() -> limiter.reserve(ALICE));
        assertThrows(IllegalStateException.class, () -> limiter.reserve(ALICE));
    }

    @Test
    void rejectedReservesDoNotCount() {
        reserveMany(ALICE, MAX);
        for (int i = 0; i < 5; i++) {
            assertThrows(IllegalStateException.class, () -> limiter.reserve(ALICE));
        }
        clock.advance(Duration.ofMinutes(WINDOW));
        assertDoesNotThrow(() -> reserveMany(ALICE, MAX));
    }

    @Test
    void reserveRejectsNull() {
        assertThrows(NullPointerException.class, () -> limiter.reserve(null));
    }

    // ---------- release ----------

    @Test
    void releaseGivesTheSlotBack() {
        reserveMany(ALICE, MAX - 1);
        Instant last = limiter.reserve(ALICE);
        limiter.release(ALICE, last);
        assertDoesNotThrow(() -> limiter.reserve(ALICE));
    }

    @Test
    void releaseRemovesExactlyThatReservation() {
        Instant early = limiter.reserve(ALICE);     // t = 0
        clock.advance(Duration.ofMinutes(5));
        reserveMany(ALICE, MAX - 1);                // t = 5
        limiter.release(ALICE, early);              // the t = 0 one failed
        // Two t = 5 reservations are left. If release had removed a t = 5 one instead,
        // the t = 0 one would expire at t = 10 and Alice would have room for two more.
        clock.advance(Duration.ofMinutes(WINDOW - 5));   // t = 10
        limiter.reserve(ALICE);                     // 3 now: two at t = 5, one at t = 10
        assertThrows(IllegalStateException.class, () -> limiter.reserve(ALICE));
    }

    @Test
    void releasingSomethingNotRecordedDoesNothing() {
        assertDoesNotThrow(() -> limiter.release(ALICE, NOW));                  // user never seen
        Instant t = limiter.reserve(ALICE);
        limiter.release(ALICE, t);
        assertDoesNotThrow(() -> limiter.release(ALICE, t));                    // already released
        assertDoesNotThrow(() -> limiter.release(ALICE, NOW.minusSeconds(60))); // never reserved
    }

    @Test
    void releaseRejectsNulls() {
        assertThrows(NullPointerException.class, () -> limiter.release(null, NOW));
        assertThrows(NullPointerException.class, () -> limiter.release(ALICE, null));
    }

    @Test
    void releasingAUsersOnlyReservationForgetsThem() {
        Instant t = limiter.reserve(ALICE);
        limiter.release(ALICE, t);
        assertEquals(0, limiter.trackedUsers());
    }

    // ---------- sweeping inactive users ----------

    @Test
    void inactiveUsersAreForgottenOnLaterReserves() {
        for (int i = 0; i < 50; i++) {
            limiter.reserve(new UserID(new UUID(0, 100 + i)));
        }
        assertEquals(50, limiter.trackedUsers());

        clock.advance(Duration.ofMinutes(WINDOW));
        limiter.reserve(ALICE);   // someone else posts: the inactive users are swept out
        assertEquals(1, limiter.trackedUsers());
    }

    @Test
    void usersAreNotForgottenBeforeAWindowPasses() {
        for (int i = 0; i < 50; i++) {
            limiter.reserve(new UserID(new UUID(0, 100 + i)));
        }
        clock.advance(Duration.ofMinutes(WINDOW).minusSeconds(1));
        limiter.reserve(ALICE);
        assertEquals(51, limiter.trackedUsers());
    }

    @Test
    void activeUsersAreKeptBySweeping() {
        limiter.reserve(BOB);                        // t = 0, inactive later
        clock.advance(Duration.ofMinutes(5));
        reserveMany(ALICE, MAX);                     // t = 5, Alice at her limit
        clock.advance(Duration.ofMinutes(5));        // t = 10: a sweep is due
        limiter.reserve(BOB);                        // triggers the sweep
        assertEquals(2, limiter.trackedUsers());     // Alice kept, Bob re-added
        assertThrows(IllegalStateException.class, () -> limiter.reserve(ALICE));   // still limited
    }

    @Test
    void forgottenUserCanActAgainNormally() {
        reserveMany(BOB, MAX);
        clock.advance(Duration.ofMinutes(WINDOW));
        limiter.reserve(ALICE);                      // sweeps Bob out
        assertDoesNotThrow(() -> reserveMany(BOB, MAX));
        assertThrows(IllegalStateException.class, () -> limiter.reserve(BOB));
    }

    // ---------- concurrency ----------

    @Test
    void concurrentReservesRespectTheLimit() throws Exception {
        RateLimiter big = new RateLimiter(20, WINDOW, clock);
        int attempts = 40;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Instant>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                results.add(pool.submit(() -> big.reserve(ALICE)));
            }
            int accepted = 0;
            for (Future<Instant> result : results) {
                try {
                    result.get();
                    accepted++;
                } catch (ExecutionException e) {
                    assertEquals(IllegalStateException.class, e.getCause().getClass());
                }
            }
            assertEquals(20, accepted);
        } finally {
            pool.shutdownNow();
        }
    }
}
