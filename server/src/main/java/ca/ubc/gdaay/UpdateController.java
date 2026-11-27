package ca.ubc.gdaay;

import java.sql.SQLException;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Handles changes to events, from AddView's "modify" dialog, and deletion of study
 * sessions, from DayView's delete action. It lives only on the server and is reached over
 * {@code PATCH /api/events/{id}} and {@code DELETE /api/events/{id}}.
 *
 * <p>What a change does depends on the kind of event:
 * <ul>
 *   <li>A study session belongs to the user who created it (#20). Only they may change or
 *       delete it, and a change is made in place, so the session keeps its id and its
 *       RSVPs.</li>
 *   <li>Deadlines and exams are shared facts, so any user may correct one, but never in
 *       place (#19): the corrected event is proposed like a new submission, through
 *       ContributeController, and the user's vote on the original becomes a mark for
 *       deletion. They can't be deleted directly; they are deleted by votes (#40).</li>
 * </ul>
 *
 * <p>Either way, the new details are validated like a new submission: the name, location
 * and link must fit their length caps, an end time must be after its start time, and
 * every time must fall within the current academic session. If any check fails, nothing
 * is changed.
 *
 * <p>Thread safety: one instance is shared by all requests, and its methods may be called
 * from many threads at once. It keeps no state of its own; the model makes each change in
 * one transaction, and ContributeController counts the rate limit correctly under
 * concurrent calls.
 */
class UpdateController {
    private final SharedCalendarModel model;
    private final ContributeController contribute;

    /**
     * Creates a controller that works on the given shared model.
     * @param model      the shared calendar model
     * @param contribute the controller that validates and rate-limits new submissions;
     *                   corrections to deadlines and exams go through it, so they count
     *                   toward the same rate limit as new events
     * @throws NullPointerException if model or contribute is null
     */
    UpdateController(SharedCalendarModel model, ContributeController contribute) {
        this.model = Objects.requireNonNull(model, "model");
        this.contribute = Objects.requireNonNull(contribute, "contribute");
    }

    /**
     * Changes an event on behalf of {@code uid}. What happens depends on the kind of the
     * stored event:
     * <ul>
     *   <li>A study session is changed in place, into another study session (online or in
     *       person). Only its creator may change it. It keeps its id, creator and votes,
     *       including RSVPs.</li>
     *   <li>A deadline or exam is replaced, as {@link ContributeController#replaceEvent}
     *       describes: the corrected event (a deadline or exam) is proposed as a new
     *       submission, counting toward {@code uid}'s rate limit, and {@code uid}'s vote
     *       on the original becomes a mark for deletion. Any user may do this.</li>
     * </ul>
     *
     * @param uid        the user asking for the change
     * @param eid        the event to change
     * @param course     the new course
     * @param name       the new name, 1 to {@value Event#MAX_NAME_LENGTH} characters
     * @param typeFields the new details: a study session for a study session, or a
     *                   deadline or exam for a deadline or exam. Any location must be at
     *                   most {@value Event#MAX_LOCATION_LENGTH} characters, any link at
     *                   most {@value Event#MAX_LINK_LENGTH} characters, and every time at
     *                   or after {@link ContributeController#SESSION_START} and before
     *                   {@link ContributeController#SESSION_END}
     * @return the event as it is after the change. For a study session this is the same
     *         event, with {@code created} false (the route answers 200 OK). For a deadline
     *         or exam it is the corrected event, which has a different id unless nothing
     *         was changed: {@code created} is true if it is new (201 Created), or false if
     *         it matched an existing event, which {@code uid} now endorses (200 OK). Either
     *         way the client should use the returned event's id from then on.
     * @throws NoSuchElementException   if no event has ever had id {@code eid}
     *                                  (the route answers 404 Not Found)
     * @throws EventDeletedException    if the event has been deleted (410 Gone)
     * @throws NotCreatorException      if the event is a study session that {@code uid}
     *                                  did not create (403 Forbidden)
     * @throws IllegalArgumentException if typeFields is a different kind from the event (a
     *                                  study session for a deadline or exam, or the other
     *                                  way round), or if name, a location, a link or a time
     *                                  fails its check; the message says which check failed
     *                                  (400 Bad Request)
     * @throws IllegalStateException    if the event is a deadline or exam and {@code uid}
     *                                  has reached the rate limit (429 Too Many Requests)
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be read or written
     *                                  (500 Internal Server Error)
     *
     * <p>If anything is thrown, nothing is changed.
     */
    public Contribution updateEvent(UserID uid, EventID eid, Course course, String name, TypeField typeFields)
            throws SQLException, EventDeletedException, NotCreatorException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(typeFields, "typeFields");

        // Reading the event's kind outside the model's transaction is safe because an
        // event's kind never changes: a study session can only be changed into another
        // study session, and deadlines and exams are never changed in place. If the event
        // is deleted in the meantime, the model's own checks throw EventDeletedException.
        Event stored = model.getEvent(eid);
        if (stored.typeField() instanceof TypeField.StudySession) {
            // The model doesn't know about the academic session, so check it here, the same
            // way ContributeController does for new events.
            ContributeController.validateWithinSession(typeFields);
            return new Contribution(model.updateEvent(uid, eid, course, name, typeFields), false);
        }
        return contribute.replaceEvent(uid, eid, course, name, typeFields);
    }

    /**
     * Deletes a study session on behalf of {@code uid}. Deletion is permanent: the
     * session no longer appears in the calendar and takes no more votes or RSVPs.
     *
     * @param uid the user asking for the deletion; must be the session's creator
     * @param eid the study session to delete
     * @return the session as it was just before deletion, marked as deleted
     * @throws NoSuchElementException   if no event has ever had id {@code eid}
     *                                  (the route answers 404 Not Found)
     * @throws EventDeletedException    if the event was already deleted (410 Gone)
     * @throws NotCreatorException      if {@code uid} did not create the event (403 Forbidden)
     * @throws IllegalArgumentException if the event is not a study session (400 Bad Request)
     * @throws NullPointerException     if uid or eid is null
     * @throws SQLException             if the database cannot be read or written
     *                                  (500 Internal Server Error)
     *
     * <p>If anything is thrown, nothing is changed.
     */
    public Event deleteEvent(UserID uid, EventID eid)
            throws SQLException, EventDeletedException, NotCreatorException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");
        return model.deleteEvent(uid, eid);
    }
}
