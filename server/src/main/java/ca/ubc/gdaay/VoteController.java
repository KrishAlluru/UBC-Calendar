package ca.ubc.gdaay;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Handles votes from DayView: endorsing a deadline or exam (#26), RSVPing to a study
 * session (#27), marking a deadline or exam for deletion (#28), and taking a vote back.
 * It lives only on the server and is reached by DayView over
 * {@code POST /api/events/{id}/vote} (see docs/API.md).
 *
 * <p>The vote itself is recorded by {@link SharedCalendarModel#addVote}, which applies
 * the rules for replacing an earlier vote (#30), deleting (#40) and confirming (#41) an
 * event. This controller adds a per-user rate limit of {@value #MAX_PROPOSALS} votes per
 * rolling {@value #RATE_WINDOW_MINUTES}-minute window.
 *
 * <p>Marking an event as personally completed (#29) is not a vote and is not handled
 * here; the client keeps track of it.
 *
 * <p>Thread safety: one instance is shared by all requests, so {@link #voteForEvent} may
 * be called from many threads at once. The rate limit is counted correctly under
 * concurrent calls, and the model applies concurrent votes one at a time.
 */
public class VoteController {
    /*
     * Rep invariant:
     *   model, clock, rateLimiter != null
     *
     * Abstraction function:
     *   AF(r) = a vote handler for the calendar r.model, where each user's recent votes
     *           are counted by r.rateLimiter.
     *
     * Safety from rep exposure:
     *   All fields are private and final and never returned. voteForEvent returns the
     *   model's VoteRecord, which is immutable.
     *
     * Thread safety argument:
     *   All fields are final. model and rateLimiter are thread safe, and voteForEvent
     *   uses only local variables besides them. The model call happens outside the rate
     *   limiter's lock, so one slow vote doesn't block other users.
     */

    /** The most votes one user may make within one rate window. */
    static final int MAX_PROPOSALS = 20;
    /** The length of the rolling rate-limit window, in minutes. */
    static final int RATE_WINDOW_MINUTES = 10;

    /** The shared calendar that votes are recorded in. */
    private final SharedCalendarModel model;
    /** For each user, the times of their recent votes that count toward the limit. */
    /** Limits how many votes each user may make. */
    private final RateLimiter rateLimiter;
    /** The source of the current time for the rate limit. */
    private final Clock clock;

    /**
     * Creates a controller that works on the given shared model, using the system clock
     * for the rate limit.
     *
     * @param model the shared calendar model
     * @throws NullPointerException if model is null
     */
    VoteController(SharedCalendarModel model) {
        this(model, Clock.systemUTC());
    }

    /**
     * Creates a controller that works on the given shared model and reads the current
     * time from {@code clock}. Lets tests control time for the rate limit.
     *
     * @param model the shared calendar model
     * @param clock the source of the current time
     * @throws NullPointerException if model or clock is null
     */
    VoteController(SharedCalendarModel model, Clock clock) {
        this.model = java.util.Objects.requireNonNull(model, "model");
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        this.rateLimiter = new RateLimiter(MAX_PROPOSALS, RATE_WINDOW_MINUTES, this.clock);
    }

    /**
     * Records {@code uid}'s vote on the event {@code eid}, replacing any vote they cast
     * before, and returns the event's state afterwards. The vote is recorded exactly as
     * {@link SharedCalendarModel#addVote} describes: {@link Vote#UPVOTE} endorses or
     * RSVPs, {@link Vote#DOWNVOTE} marks for deletion, and {@link Vote#REMOVE} takes the
     * vote back. Any {@code UserID} is accepted; there is no list of users.
     *
     * <p>Voting the same way twice, or removing a vote the user does not have, is not an
     * error: nothing changes and the returned record has {@code changed == false}. The
     * vote that makes an event deleted (#40) is returned normally, with
     * {@code deleted == true}.
     *
     * <p>Rate limit: each user may make at most {@value #MAX_PROPOSALS} votes in any
     * rolling {@value #RATE_WINDOW_MINUTES}-minute window. Every vote that is recorded
     * counts, including one with {@code changed == false}. A vote that is rejected (any
     * exception below, including the rate limit itself) does not count.
     *
     * <p>Every exception leaves the database unchanged. The route answers them as follows:
     * success with {@code 200 OK}, {@link IllegalArgumentException} with
     * {@code 400 Bad Request}, {@link OwnEventVoteException} with {@code 403 Forbidden},
     * {@link NoSuchElementException} with {@code 404 Not Found},
     * {@link EventDeletedException} with {@code 410 Gone}, {@link IllegalStateException}
     * with {@code 429 Too Many Requests}, and {@link SQLException} with {@code 500}.
     *
     * <p>Other users see the vote the next time they fetch events; nothing is pushed to
     * them.
     *
     * <p>Thread safety: safe to call from many threads at once.
     *
     * @param uid  the voting user
     * @param eid  the event to vote on
     * @param vote the user's new vote
     * @return the event's score, confirmation and deletion state just after the vote, with
     *         {@code myVote} equal to {@code vote} and {@code changed} true iff
     *         {@code uid}'s vote is now different from before; exactly as returned by
     *         {@link SharedCalendarModel#addVote}
     * @throws NullPointerException     if any argument is null
     * @throws IllegalStateException    if {@code uid} has already made
     *                                  {@value #MAX_PROPOSALS} votes in the last
     *                                  {@value #RATE_WINDOW_MINUTES} minutes
     * @throws OwnEventVoteException    if the event is a study session that {@code uid}
     *                                  created; its creator may not vote on it in any way,
     *                                  including {@link Vote#REMOVE}. The creator of a
     *                                  deadline or exam may vote on it like anyone else
     * @throws NoSuchElementException   if no event has ever had id {@code eid}
     * @throws EventDeletedException    if the event was already deleted before this vote
     * @throws IllegalArgumentException if {@code vote} is {@link Vote#DOWNVOTE} and the
     *                                  event is a study session, which can only be
     *                                  RSVP'd to (#27, #28)
     * @throws SQLException             if the database cannot be read or written
     */
    public VoteRecord voteForEvent(UserID uid, EventID eid, Vote vote)
            throws SQLException, EventDeletedException, OwnEventVoteException {
        Objects.requireNonNull(uid, "uid");
        Instant reserved = rateLimiter.reserve(uid);   // the time recorded for this vote
        try {
            return model.addVote(uid, eid, vote);
        } catch (SQLException | EventDeletedException | OwnEventVoteException | RuntimeException e) {
            rateLimiter.release(uid, reserved);   // a failed vote doesn't count
            throw e;
        }
    }

}
