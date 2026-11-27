package ca.ubc.gdaay;

import java.util.Objects;

/**
 * Thrown when an operation needs an event that is not deleted, but the event has been
 * deleted. Deletion is permanent, so trying again will not help. The HTTP layer
 * answers it with 410 Gone.
 */
class EventDeletedException extends Exception {
    private static final long serialVersionUID = 1L;

    private final EventID eid;

    /**
     * @param eid the id of the deleted event
     * @throws NullPointerException if eid is null
     */
    EventDeletedException(EventID eid) {
        super("event " + Objects.requireNonNull(eid, "eid").eid() + " has been deleted");
        this.eid = eid;
    }

    /**
     * @return the id of the deleted event
     */
    EventID eid() {
        return eid;
    }
}
