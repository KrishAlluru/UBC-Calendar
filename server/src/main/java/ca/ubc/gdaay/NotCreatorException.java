package ca.ubc.gdaay;

import java.util.Objects;

/**
 * Thrown when a user tries to change or delete an event that someone else created. Only
 * the creator of a study session may change or delete it (#20). The HTTP layer answers
 * it with 403 Forbidden.
 */
class NotCreatorException extends Exception {
    private static final long serialVersionUID = 1L;

    private final EventID eid;

    /**
     * @param eid the id of the event the user tried to change or delete
     * @throws NullPointerException if eid is null
     */
    NotCreatorException(EventID eid) {
        // The message names only the event, never a user id, because routes may send it
        // to the client and user ids must stay on the server.
        super("only the creator of event " + Objects.requireNonNull(eid, "eid").eid()
                + " can change or delete it");
        this.eid = eid;
    }

    /**
     * @return the id of the event the user tried to change or delete
     */
    EventID eid() {
        return eid;
    }
}
