package ca.ubc.gdaay;

import java.sql.SQLException;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Returns the stored details of a single event, so EventView can show one event without
 * fetching a whole month. It lives only on the server and is reached over
 * {@code GET /api/events/{id}}.
 *
 * <p>Deleted events are returned too, marked as deleted, so the route can tell an event
 * that was deleted (410 Gone) from an id that never existed, which throws
 * NoSuchElementException (404 Not Found).
 *
 * <p>Thread safety: one instance is shared by all requests, and getEvent may be called
 * from many threads at once. It only reads, so nothing in the database is changed.
 */
class GetController {
    private final SharedCalendarModel model;

    /**
     * Creates a controller that works on the given shared model.
     * @param model the shared calendar model
     * @throws NullPointerException if model is null
     */
    GetController(SharedCalendarModel model) {
        this.model = Objects.requireNonNull(model, "model");
    }

    /**
     * Looks up one event, including an event that has been deleted.
     *
     * <p>The returned event is a snapshot of the database at the time of the call: it does
     * not change if the event is voted on, changed or deleted afterwards.
     *
     * @param eid the id of the event
     * @return the event with id {@code eid}, with its details and votes; a deleted event is
     *         returned with {@link Event#deleted()} true
     * @throws NoSuchElementException if no event has ever had id {@code eid}
     * @throws NullPointerException   if eid is null
     * @throws SQLException           if the database cannot be read
     */
    public Event getEvent(EventID eid) throws SQLException {
        Objects.requireNonNull(eid, "eid");
        return model.getEvent(eid);
    }
}
