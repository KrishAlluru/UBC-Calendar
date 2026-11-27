package ca.ubc.gdaay;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A per-user limit on how many actions each user may make in a rolling time window: at
 * most {@code maxProposals} actions in any {@code rateWindowMinutes} minutes.
 *
 * <p>An action is counted in two steps. {@link #reserve} checks the limit and, if the user
 * is under it, records the action at the current time. If the action then fails, the
 * caller passes the time {@code reserve} returned to {@link #release}, so that only
 * actions that succeed count. Reserving before the action, not after, is what stops two
 * concurrent actions by the same user from both getting past the limit.
 *
 * <p>An action made exactly {@code rateWindowMinutes} minutes ago no longer counts.
 *
 * <p>The counts are kept in memory: they reset when the server restarts and are not
 * shared between server instances. A user who has made no action in the last
 * {@code rateWindowMinutes} minutes is forgotten entirely, so memory does not grow with
 * every user ever seen: while handling other users' calls to {@link #reserve}, the rate
 * limiter sweeps out such users at most once per window.
 *
 * <p>Thread safety: safe to use from many threads at once.
 */
class RateLimiter {
    /*
     * Rep invariant:
     *   maxProposals > 0, window is positive, clock != null, recent != null,
     *   lastSweep != null
     *   for every (u, times) in recent: u != null; times != null, non-empty, holds no
     *     nulls, is in non-decreasing order (oldest first), and has at most maxProposals
     *     elements
     *
     * Abstraction function:
     *   AF(r) = a rate limit of r.maxProposals actions per r.window, where user u has
     *           made a counted (or in-progress) action at each instant in
     *           r.recent.get(u); instants at or before (now - r.window) are ignored.
     *           A user with no entry has made no counted actions. lastSweep is only
     *           bookkeeping for when to next forget inactive users; it doesn't change
     *           what AF(r) is.
     *
     * Safety from rep exposure:
     *   All fields are private and final; recent and its deques are never returned.
     *   Instant, Duration and UserID are immutable.
     *
     * Thread safety argument:
     *   recent, its deques and lastSweep are only read or written while holding the
     *   lock on recent, and the clock is read inside that lock, so each user's times are
     *   added in order. maxProposals and window are final and immutable.
     */

    private final int maxProposals;
    private final Duration window;
    private final Clock clock;
    /** For each user with counted actions, their times, oldest first. */
    private final Map<UserID, Deque<Instant>> recent = new HashMap<>();
    /** When inactive users were last swept out of {@code recent}. */
    private Instant lastSweep;

    /**
     * Creates a rate limiter.
     *
     * @param maxProposals      the most actions one user may make within one window
     * @param rateWindowMinutes the length of the rolling window, in minutes
     * @param clock             the source of the current time
     * @throws IllegalArgumentException if maxProposals or rateWindowMinutes is not positive
     * @throws NullPointerException     if clock is null
     */
    RateLimiter(int maxProposals, int rateWindowMinutes, Clock clock) {
        if (maxProposals <= 0) {
            throw new IllegalArgumentException("maxProposals must be positive");
        }
        if (rateWindowMinutes <= 0) {
            throw new IllegalArgumentException("rateWindowMinutes must be positive");
        }
        this.maxProposals = maxProposals;
        this.window = Duration.ofMinutes(rateWindowMinutes);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.lastSweep = clock.instant();
    }

    /**
     * Checks {@code uid}'s limit and, if they are under it, records an action by
     * {@code uid} at the current time. First forgets every action by {@code uid} made
     * {@code rateWindowMinutes} minutes or more ago. Then, if {@code uid} still has
     * {@code maxProposals} or more, throws without recording anything.
     *
     * <p>If at least {@code rateWindowMinutes} minutes have passed since the last sweep,
     * this call also forgets every other user who has made no action in the last
     * {@code rateWindowMinutes} minutes. That doesn't change any user's limit, because
     * their old actions no longer count anyway.
     *
     * <p>Modifies: this rate limiter
     *
     * @param uid the user making an action
     * @return the time recorded for this action; pass it to {@link #release} if the
     *         action then fails
     * @throws NullPointerException  if uid is null
     * @throws IllegalStateException if {@code uid} has made {@code maxProposals} or more
     *                               actions in the last {@code rateWindowMinutes}
     *                               minutes; nothing is recorded in that case
     */
    Instant reserve(UserID uid) {
        Objects.requireNonNull(uid, "uid");
        synchronized (recent) {
            Instant now = clock.instant();
            Instant windowStart = now.minus(window);
            if (!now.isBefore(lastSweep.plus(window))) {
                sweep(windowStart);
                lastSweep = now;
            }

            Deque<Instant> times = recent.computeIfAbsent(uid, u -> new ArrayDeque<>());
            while (!times.isEmpty() && !times.peekFirst().isAfter(windowStart)) {
                times.removeFirst();
            }
            if (times.size() >= maxProposals) {
                throw new IllegalStateException("Rate limit exceeded, at most " + maxProposals
                        + " per " + window.toMinutes() + " minutes");
            }
            times.addLast(now);
            return now;
        }
    }

    /**
     * Forgets every user whose most recent action was at or before {@code windowStart},
     * since none of their actions count any more. Must be called holding the lock on
     * {@code recent}.
     *
     * @param windowStart the start of the current window; actions at or before it no
     *                    longer count
     */
    private void sweep(Instant windowStart) {
        recent.values().removeIf(times -> !times.peekLast().isAfter(windowStart));
    }

    /**
     * @return how many users the rate limiter is currently keeping track of; for tests
     *         that check inactive users are forgotten
     */
    int trackedUsers() {
        synchronized (recent) {
            return recent.size();
        }
    }

    /**
     * Gives back an action reserved by {@link #reserve} that then failed, so it no longer
     * counts toward {@code uid}'s limit. Removes exactly that one reservation, even if the
     * same user has other actions in progress. Does nothing if that reservation is no
     * longer recorded (for example, if it has already expired).
     *
     * <p>Modifies: this rate limiter
     *
     * @param uid      the user whose action failed
     * @param reserved the time {@link #reserve} returned for that action
     * @throws NullPointerException if uid or reserved is null
     */
    void release(UserID uid, Instant reserved) {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(reserved, "reserved");
        synchronized (recent) {
            Deque<Instant> times = recent.get(uid);
            if (times != null) {
                times.removeLastOccurrence(reserved);
                if (times.isEmpty()) {
                    recent.remove(uid);   // don't keep entries for users with nothing counted
                }
            }
        }
    }
}
