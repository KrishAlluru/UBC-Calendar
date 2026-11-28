package ca.ubc.gdaay;

import java.util.Objects;

/**
 * Thrown when a user tries to vote on a study session they created. Its creator is
 * automatically attending it from the moment it is created (#24, #27), so they may not
 * RSVP again or take that RSVP back. The creator of a deadline or exam is not affected and
 * may vote on it like anyone else. Trying again will not help. The HTTP layer answers it
 * with 403 Forbidden.
 */
class OwnEventVoteException extends Exception {
    private static final long serialVersionUID = 1L;

    private final UserID uid;
    private final EventID eid;

    /**
     * @param uid the user who tried to vote, the study session's creator
     * @param eid the id of the study session
     * @throws NullPointerException if uid or eid is null
     */
    OwnEventVoteException(UserID uid, EventID eid) {
        // The message names only the event, never a user id, so it is safe to send to a
        // client (#62).
        super("the creator of study session " + Objects.requireNonNull(eid, "eid").eid()
                + " is already attending it and can't vote on it");
        Objects.requireNonNull(uid, "uid");
        this.uid = uid;
        this.eid = eid;
    }

    /**
     * @return the user who tried to vote
     */
    UserID uid() {
        return uid;
    }

    /**
     * @return the id of the event
     */
    EventID eid() {
        return eid;
    }
}
