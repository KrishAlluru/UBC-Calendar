package ca.ubc.gdaay;

import java.util.Objects;

/**
 * Thrown when a user tries to vote on an event they created. The creator already endorses
 * their event automatically when it is created (#24), so they may not endorse it again,
 * mark it for deletion, or take back that endorsement. Trying again will not help. The
 * HTTP layer answers it with 403 Forbidden.
 */
class OwnEventVoteException extends Exception {
    private static final long serialVersionUID = 1L;

    private final UserID uid;
    private final EventID eid;

    /**
     * @param uid the user who tried to vote, the event's creator
     * @param eid the id of the event
     * @throws NullPointerException if uid or eid is null
     */ 
    OwnEventVoteException(UserID uid, EventID eid) {
        super("user " + Objects.requireNonNull(uid, "uid").uid() + " created event "
                + Objects.requireNonNull(eid, "eid").eid() + " and can't vote on it");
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
