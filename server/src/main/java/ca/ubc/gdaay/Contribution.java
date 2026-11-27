package ca.ubc.gdaay;

import java.util.Objects;

/**
 * The result of submitting an event: the event as stored, and whether the submission
 * created it or endorsed an existing duplicate. Lets the route answer {@code 201 Created}
 * for a new event and {@code 200 OK} for a duplicate, so the client can tell the user
 * the event already existed.
 *
 * <p>Rep invariant: {@code event != null}.
 *
 * @param event   the stored event after the submission: the new event, or the existing
 *                duplicate with the submitter's endorsement; never null
 * @param created true if a new event was stored; false if the submission matched an
 *                existing non-deleted event and was recorded as an endorsement of it
 */
public record Contribution(Event event, boolean created) {
    /**
     * @throws NullPointerException if event is null
     */
    public Contribution {
        Objects.requireNonNull(event, "event");
    }
}
