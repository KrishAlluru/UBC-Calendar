package ca.ubc.gdaay;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
/**
 * Handles events that users submit from AddView. It lives only on the server and is
 * reached by AddView over {@code POST /api/events}.
 *
 * <p>Before anything is stored, a submission is validated: the course must be supported,
 * the name, location and link must fit their length caps, every time must fall within
 * the current academic session, an end time must be after its start time, and the user
 * must not have exceeded the rate limit of {@value #MAX_PROPOSALS} proposals per rolling
 * {@value #RATE_WINDOW_MINUTES}-minute window. If any check fails, nothing is stored and
 * the caller gets an error describing the problem.
 *
 * <p>A submission identical to an existing non-deleted event does not create a
 * duplicate; the submitting user is recorded as endorsing the existing event instead.
 * A user who creates a new event is recorded as endorsing it.
 *
 * <p>All events are stored in SharedCalendarModel, so an event is visible to every
 * active view as soon as {@link #addEvent} returns.
 *
 * <p>Thread safety: one instance is shared by all requests, so addEvent may be called
 * from many threads at once. The per-user rate limit is counted correctly under
 * concurrent calls.
 */
class ContributeController {
    /** The most proposals one user may make within one rate window. */
    static final int MAX_PROPOSALS = 20;
    /** The length of the rolling rate-limit window, in minutes. */
    static final int RATE_WINDOW_MINUTES = 10;

    // TODO: the dates of the current academic session are not decided yet. These are
    // placeholders for UBC Winter 2026 (Term 1 start to end of Term 2 exams) and should
    // come from configuration so they don't need a code change every session.
    /** The first instant of the current academic session (inclusive). */
    static final Instant SESSION_START = Instant.parse("2026-09-08T07:00:00Z");
    /** The end of the current academic session (exclusive). */
    static final Instant SESSION_END = Instant.parse("2027-05-01T07:00:00Z");
    private final Map<UserID, Deque<Instant>> proposals;
    private final SharedCalendarModel model;
    private final Clock clock;

    /**
     * Creates a controller that works on the given shared model, using the system
     * clock for the rate limit.
     * @param model the shared calendar model
     * @throws NullPointerException if model is null
     */
    ContributeController(SharedCalendarModel model) {
        this(model, Clock.systemUTC());
    }

    /**
     * Creates a controller that works on the given shared model and reads the current
     * time from {@code clock}. Lets tests control time for the rate limit.
     * @param model the shared calendar model
     * @param clock the source of the current time
     * @throws NullPointerException if model or clock is null
     */
    ContributeController(SharedCalendarModel model, Clock clock) {
        this.model = java.util.Objects.requireNonNull(model, "model");
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        this.proposals = new HashMap<>();
    }

    /**
     * Proposes a new event on behalf of {@code uid}.
     *
     * <p>The submission is valid if all of these hold:
     * <ul>
     *   <li>{@code course} is one of the supported courses (a constant of {@link Course});</li>
     *   <li>{@code name} is 1 to {@value Event#MAX_NAME_LENGTH} characters;</li>
     *   <li>any location in {@code typeFields} is within the {@value Event#MAX_LOCATION_LENGTH} and any
     *       link is within {@value Event#MAX_LINK_LENGTH};</li>
     *   <li>every time in {@code typeFields} (due time, start time, and end time if
     *       present) is at or after {@link #SESSION_START} and before
     *       {@link #SESSION_END};</li>
     *   <li>if {@code typeFields} has an end time, it is strictly after the start time;</li>
     *   <li>{@code uid} has made fewer than {@value #MAX_PROPOSALS} accepted proposals in
     *       the {@value #RATE_WINDOW_MINUTES} minutes before this call.</li>
     * </ul>
     *
     * <p>If the submission is valid:
     * <ul>
     *   <li>If a non-deleted event already exists with the same course, name and
     *       {@code typeFields} (compared with {@link Event#isDuplicateOf}), no new event is created.
     *       {@code uid}'s vote on that event becomes {@link Vote#UPVOTE}, replacing any
     *       earlier vote, and that event is returned.</li>
     *   <li>Otherwise a new event is stored with a new unique id, {@code uid} as its
     *       creator, and an {@link Vote#UPVOTE} from {@code uid}, and the new event is
     *       returned.</li>
     * </ul>
     * In both cases the call counts as one proposal toward {@code uid}'s rate limit.
     * A rejected submission does not count and changes nothing.
     *
     * @param uid        the user making the submission
     * @param course     the event's course
     * @param name       the event's name
     * @param typeFields the event's type-specific details
     * @return the stored event as it is after {@code uid}'s endorsement, with
     *         {@code created} true if it is a new event, or false if the submission was a
     *         duplicate of an existing event. The route answers {@code 201 Created} when
     *         {@code created} is true and {@code 200 OK} when it is false.
     * @throws NullPointerException     if any argument is null
     * @throws IllegalArgumentException if the submission fails any validation check other
     *                                  than the rate limit; the message says which check
     *                                  failed
     * @throws IllegalStateException    if {@code uid} has reached the rate limit
     * @throws SQLException             if the database cannot be read or written; nothing
     *                                  is stored in that case
     */
    public Contribution addEvent(UserID uid, Course course, String name, TypeField typeFields)
            throws SQLException {
        Objects.requireNonNull(uid, "uid");
        //Validation of everything else is handled by the Event class and typefield
        validateWithinSession(java.util.Objects.requireNonNull(typeFields, "typeFields"));
        //Duplicated events are  checked in addEvent
        //Check rate limits
        Instant reserved = checkRateLimit(uid);  // the exact time recorded for this proposal
        try {
            return model.addOrEndorseEvent(uid, course, name, typeFields);
        } catch (SQLException | RuntimeException e) {
            synchronized (proposals) { 
                // Remove this proposal's own entry, not whichever entry happens to be newest.
                proposals.get(uid).removeLastOccurrence(reserved);
            }
            throw e;
        }
    }

    /**
     * Checks that every time in {@code typeFields} (due time, start time, and end time if
     * present) is within the current academic session.
     *
     * @param typeFields the type-specific details to check
     * @throws IllegalArgumentException if any time is before {@link #SESSION_START} or at
     *                                  or after {@link #SESSION_END}
     */
    private static void validateWithinSession(TypeField typeFields) {
        switch (typeFields) {
            case TypeField.Deadline d -> validateTime("due time", d.dueAt());
            case TypeField.Exam e -> {
                validateTime("start time", e.startAt());
                validateTime("end time", e.endAt());
            }
            case TypeField.StudySession s -> {
                validateTime("start time", s.startAt());
                validateTime("end time", s.endAt());
            }
        }
    }

    /**
     * Checks {@code uid}'s rate limit and, if they are under it, records a proposal by
     * {@code uid} at the current time. First forgets every proposal by {@code uid} made
     * {@value #RATE_WINDOW_MINUTES} minutes or more ago. Then, if {@code uid} still has
     * {@value #MAX_PROPOSALS} or more recorded proposals, throws without recording;
     * otherwise records one at the current time (read from {@code clock}).
     *
     * <p>The check and the record happen as one step while holding the lock on
     * {@code proposals}, so concurrent calls for the same user can't both get past the
     * limit. The caller must remove the recorded time if the proposal then fails, so that
     * only accepted proposals count.
     *
     * <p>Modifies: {@code proposals}
     *
     * @param uid the user making a proposal
     * @return the time recorded for this proposal, which the caller must pass to
     *         removeLastOccurrence if the proposal then fails
     * @throws IllegalStateException if {@code uid} has made {@value #MAX_PROPOSALS} or more
     *                               proposals in the last {@value #RATE_WINDOW_MINUTES}
     *                               minutes; nothing is recorded in that case
     */
    private Instant checkRateLimit(UserID uid) {
        synchronized (proposals) {
            Instant now = clock.instant();
            Instant windowStart = now.minus(Duration.ofMinutes(RATE_WINDOW_MINUTES));

            Deque<Instant> times = proposals.computeIfAbsent(uid, u -> new ArrayDeque<>()); // get uid's deque, creating an empty one if missing
            // 1. while the oldest time is at or before windowStart, remove it
            while (!times.isEmpty() && !times.peek().isAfter(windowStart)) {
                times.pop();
            }
            // 2. if times.size() >= MAX_PROPOSALS, throw new IllegalStateException(...)
            if(times.size() >= MAX_PROPOSALS) {
                throw new IllegalStateException("Rate limit exceeded, at most " + MAX_PROPOSALS +
                " proposals per " + RATE_WINDOW_MINUTES + " minutes");
            }
            // 3. record this proposal: add now to the end
            times.add(now);
            return now;
        }
    }
    /** Checks that an optional time is within the current session; null is allowed. */
    private static void validateTime(String what, Instant time) {
        if (time != null && (time.isBefore(SESSION_START) || !time.isBefore(SESSION_END))) {
            throw new IllegalArgumentException(
                    what + " must be within the current academic session");
        }
    }
}
