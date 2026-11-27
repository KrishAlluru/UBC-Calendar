package ca.ubc.gdaay;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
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

    /*
     * The current academic session is UBC Winter Session 2026: from the first day of Term 1
     * classes (Tuesday 8 September 2026) through the end of the Term 2 exam period (30 April
     * 2027). Both bounds are midnight Vancouver time (PDT, UTC-7). Requirement #22,
     * docs/API.md and docs/ARCHITECTURE.md use this same definition; update the constants
     * and those docs together for each new session.
     */
    /** The first instant of the current academic session (inclusive): 8 Sep 2026, 00:00 Vancouver. */
    static final Instant SESSION_START = Instant.parse("2026-09-08T07:00:00Z");
    /** The end of the current academic session (exclusive): 1 May 2027, 00:00 Vancouver. */
    static final Instant SESSION_END = Instant.parse("2027-05-01T07:00:00Z");


    /** Limits how many proposals each user may make. */
    private final RateLimiter rateLimiter;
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
        this.rateLimiter = new RateLimiter(MAX_PROPOSALS, RATE_WINDOW_MINUTES, this.clock);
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
        Instant reserved = rateLimiter.reserve(uid);   // the time recorded for this proposal
        try {
            return model.addOrEndorseEvent(uid, course, name, typeFields);
        } catch (SQLException | RuntimeException e) {
            rateLimiter.release(uid, reserved);   // a failed proposal doesn't count
            throw e;
        }
    }

    /**
     * Replaces a deadline or exam with a corrected version on behalf of {@code uid} (#19):
     * the corrected event is proposed as {@link #addEvent} would propose it, and
     * {@code uid}'s vote on the original becomes a mark for deletion. See
     * {@link SharedCalendarModel#replaceEvent} for what happens to the original.
     *
     * <p>The corrected event must pass every check of {@link #addEvent}, and the call
     * counts as one proposal toward {@code uid}'s rate limit. A rejected call does not
     * count and changes nothing.
     *
     * @param uid        the user making the correction
     * @param eid        the deadline or exam being corrected
     * @param course     the corrected course
     * @param name       the corrected name
     * @param typeFields the corrected details; must be a deadline or exam
     * @return the corrected event, with {@code created} true if it is new, or false if it
     *         matched an existing event, which {@code uid} now endorses
     * @throws java.util.NoSuchElementException if no event has ever had id {@code eid}
     * @throws EventDeletedException    if the original has been deleted
     * @throws IllegalArgumentException if the original or typeFields is a study session, or
     *                                  if the corrected event fails a check of
     *                                  {@link #addEvent}
     * @throws IllegalStateException    if {@code uid} has reached the rate limit
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be read or written
     */
    public Contribution replaceEvent(UserID uid, EventID eid, Course course, String name, TypeField typeFields)
            throws SQLException, EventDeletedException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");
        validateWithinSession(Objects.requireNonNull(typeFields, "typeFields"));
        Instant reserved = rateLimiter.reserve(uid);   // the time recorded for this proposal
        try {
            return model.replaceEvent(uid, eid, course, name, typeFields);
        } catch (SQLException | EventDeletedException | RuntimeException e) {
            rateLimiter.release(uid, reserved);   // a rejected correction doesn't count
            throw e;
        }
    }

    /**
     * Checks that every time in {@code typeFields} (due time, start time, and end time if
     * present) is within the current academic session.
     *
     * @param typeFields the type-specific details to check
     * <p>Package-private so UpdateController applies the same check when a study session
     * is changed.
     *
     * @throws IllegalArgumentException if any time is before {@link #SESSION_START} or at
     *                                  or after {@link #SESSION_END}
     */
    static void validateWithinSession(TypeField typeFields) {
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

    /** Checks that an optional time is within the current session; null is allowed. */
    private static void validateTime(String what, Instant time) {
        if (time != null && (time.isBefore(SESSION_START) || !time.isBefore(SESSION_END))) {
            throw new IllegalArgumentException(
                    what + " must be within the current academic session");
        }
    }
}
