package ca.ubc.gdaay;

import java.net.URI;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;

import javax.sql.DataSource;

/**
 * The shared calendar, backed by a SQL database. Create one instance at startup
 * and pass it to every controller so they all share the same data.
 *
 * <p>Thread safety: safe to use from many threads at once. Each method gets its own
 * connection from the DataSource, which opens a new connection on every call. Every
 * method that writes does all of its reading and writing in one transaction, and the
 * database is opened with IMMEDIATE transactions (see {@link Database#open}), so
 * writers take turns and concurrent requests never see or leave behind half-finished
 * changes.
 */
class SharedCalendarModel {
    /*
     * Representation invariant:
     *   db != null, and db was returned by Database.open, so the events and votes
     *   tables exist with the schema created there.
     *   (The schema itself enforces that every vote refers to an existing event and
     *   that each user has at most one vote per event.)
     *
     * Abstraction function:
     *   AF(db) = the calendar whose events are the rows of db's events table. Each row
     *            is one event, with the id, creator, course, name and type-specific
     *            details stored in its columns; its votes are the rows of the votes
     *            table with that event's id; it is deleted iff its deleted column is 1.
     *            Only events that are not deleted are shown to users.
     *
     * Safety from rep exposure:
     *   db is private and final and never returned. Every Event returned is a new,
     *   immutable object built from the database, so it does not change when the
     *   database does, and nothing done to it can change the stored calendar.
     */
    private final DataSource db;

    /**
     * Creates a model that stores its data in the given database.
     *
     * @param db the database to read from and write to
     * @throws NullPointerException if db is null
     */
    SharedCalendarModel(DataSource db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    /**
     * Stores a new event created by {@code uid}, with {@code uid} automatically
     * endorsing it. If a non-deleted event with the same course, name and
     * type-specific details already exists (see {@link Event#isDuplicateOf}), no
     * new event is stored; instead {@code uid}'s vote on the existing event becomes
     * {@link Vote#UPVOTE}, replacing any earlier vote. The duplicate check and the
     * insert happen in one transaction, so two identical concurrent calls store
     * only one event.
     *
     * @param uid        the user creating the event
     * @param course     the event's course
     * @param name       the event's name, 1 to {@value Event#MAX_NAME_LENGTH} characters
     * @param typeFields the event's type-specific details; any location must be at most
     *                   {@value Event#MAX_LOCATION_LENGTH} characters and any link at most
     *                   {@value Event#MAX_LINK_LENGTH} characters
     * @return the stored event, with its new unique id and the creator's
     *         endorsement; or, if the submission was a duplicate, the existing
     *         event as it is after {@code uid}'s endorsement
     * @throws IllegalArgumentException if name is empty or longer than
     *                                  {@value Event#MAX_NAME_LENGTH} characters, if a
     *                                  location in typeFields is longer than
     *                                  {@value Event#MAX_LOCATION_LENGTH} characters, or if
     *                                  a link in typeFields is longer than
     *                                  {@value Event#MAX_LINK_LENGTH} characters; nothing
     *                                  is stored in that case
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be written
     */
    public Event addEvent(UserID uid, Course course, String name, TypeField typeFields) throws SQLException {
        return addOrEndorseEvent(uid, course, name, typeFields).event();
    }

    /**
     * Does exactly what {@link #addEvent} does, and also reports whether a new event was
     * stored or an existing duplicate was endorsed. The two cases are told apart inside
     * the same transaction as the insert, so the answer is always right even when
     * identical submissions arrive at the same time.
     *
     * @param uid        the user creating the event
     * @param course     the event's course
     * @param name       the event's name; see {@link #addEvent}
     * @param typeFields the event's type-specific details; see {@link #addEvent}
     * @return the stored event, with {@code created} true if it is new, or false if the
     *         submission was a duplicate and {@code uid}'s endorsement was recorded on the
     *         existing event
     * @throws IllegalArgumentException as for {@link #addEvent}; nothing is stored
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be written
     */
    public Contribution addOrEndorseEvent(UserID uid, Course course, String name, TypeField typeFields)
            throws SQLException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(name, "name");
        try (Connection connection = db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Contribution result = addEvent(connection, uid, course, name, typeFields);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    /**
     * Inserts an event and its creator's endorsement using the caller's connection,
     * or endorses an existing duplicate instead. Does not commit or roll back: the
     * caller owns the transaction and must roll back if this throws.
     */
    private static Contribution addEvent(Connection connection, UserID uid, Course course, String name, TypeField typeFields)
            throws SQLException {
        Row row = Row.toRow(Objects.requireNonNull(typeFields, "typeFields"));

        EventID duplicate = findDuplicate(connection, course, name, row);
        if (duplicate != null) {
            setVote(connection, duplicate, uid, Vote.UPVOTE);
            return new Contribution(getEvent(connection, duplicate), false);
        }

        int id;
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO events (type, course, name, creator, start_at, end_at, location, link)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id""")) {
            insert.setString(1, row.type());
            insert.setString(2, course.name());
            insert.setString(3, name);
            insert.setString(4, uid.uid().toString());
            insert.setLong(5, row.start().getEpochSecond());
            if (row.end() == null) {
                insert.setNull(6, Types.INTEGER);
            } else {
                insert.setLong(6, row.end().getEpochSecond());
            }
            insert.setString(7, row.location());
            insert.setString(8, row.link());
            try (ResultSet result = insert.executeQuery()) {
                result.next();
                id = result.getInt("id");
            }
        }
        // Building the Event checks the name, location, and link.
        HashMap<UserID, Vote> voteMap = new HashMap<>();
        voteMap.put(uid, Vote.UPVOTE);
        Event event = new Event(new EventID(id), uid, course, name, typeFields, voteMap, false);

        // Auto-endorse
        try (PreparedStatement endorse = connection.prepareStatement("""
                INSERT INTO votes (event_id, user_id, value) VALUES (?, ?, ?)""")) {
            endorse.setInt(1, id);
            endorse.setString(2, uid.uid().toString());
            endorse.setInt(3, Vote.UPVOTE.getValue());
            endorse.executeUpdate();
        }

        return new Contribution(event, true);
    }

    /**
     * Looks for a non-deleted event with the given course, name and type-specific
     * columns, using the caller's connection so it is part of the caller's
     * transaction.
     * This matches exactly the events for which {@link Event#isDuplicateOf} is
     * true, because {@code row} holds every field of the TypeField.
     *
     * @return the id of a matching event, or null if there is none
     */
    private static EventID findDuplicate(Connection connection, Course course, String name, Row row)
            throws SQLException {
        // "IS" instead of "=" so that NULL matches NULL (end_at, location, link are
        // optional).
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT id, name FROM events
                WHERE deleted = 0 AND course = ? AND type = ? AND start_at = ?
                  AND end_at IS ? AND location IS ? AND link IS ?""")) {
            query.setString(1, course.name());
            query.setString(2, row.type());
            query.setLong(3, row.start().getEpochSecond());
            if (row.end() == null) {
                query.setNull(4, Types.INTEGER);
            } else {
                query.setLong(4, row.end().getEpochSecond());
            }
            query.setString(5, row.location());
            query.setString(6, row.link());
            // Every matching event's id -> name; the name is compared in Java below.
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    if (Event.nameEquals(result.getString("name"), name)) {
                        return new EventID(result.getInt("id"));
                    }
                }
            }
            return null;
        }
    }

    /**
     * Sets {@code uid}'s vote on {@code eid} to {@code vote}, replacing any earlier
     * vote, using the caller's connection. {@code vote} must not be REMOVE.
     */
    private static void setVote(Connection connection, EventID eid, UserID uid, Vote vote)
            throws SQLException {
        try (PreparedStatement upsert = connection.prepareStatement("""
                INSERT INTO votes (event_id, user_id, value) VALUES (?, ?, ?)
                ON CONFLICT (event_id, user_id) DO UPDATE SET value = excluded.value""")) {
            upsert.setInt(1, eid.eid());
            upsert.setString(2, uid.uid().toString());
            upsert.setInt(3, vote.getValue());
            upsert.executeUpdate();
        }
    }

    /**
     * Replaces a study session's course, name and details. Only the user who created
     * the session may change it, and only study sessions can be changed (#20): deadlines
     * and exams are shared facts, so they are corrected by voting instead. The event's id,
     * creator and votes (including RSVPs) stay the same.
     *
     * <p>The checks and the change happen in one transaction, so the event cannot be
     * deleted or changed by someone else between the checks and the write.
     *
     * @param uid        the user asking to change the event; must be its creator
     * @param eid        the event to change; must be a study session that is not deleted
     * @param course     the new course
     * @param name       the new name, 1 to {@value Event#MAX_NAME_LENGTH} characters
     * @param typeFields the new details; must be a {@link TypeField.StudySession} (online
     *                   or in person, so a session may switch between the two). Any
     *                   location must be at most {@value Event#MAX_LOCATION_LENGTH}
     *                   characters and any link at most {@value Event#MAX_LINK_LENGTH}
     *                   characters
     * @return the event as it is after the change
     * @throws NoSuchElementException   if no event has ever had id {@code eid}
     * @throws EventDeletedException    if the event has been deleted
     * @throws IllegalArgumentException if the event is not a study session, if typeFields
     *                                  is not a study session, if name is empty or longer
     *                                  than {@value Event#MAX_NAME_LENGTH} characters, or if
     *                                  a location or link in typeFields is too long
     * @throws NotCreatorException      if {@code uid} did not create the event
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be written
     *
     * <p>If anything is thrown, nothing is changed.
     */
    public Event updateEvent(UserID uid, EventID eid, Course course, String name, TypeField typeFields)
            throws SQLException, EventDeletedException, NotCreatorException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(typeFields, "typeFields");
        if (!(typeFields instanceof TypeField.StudySession)) {
            throw new IllegalArgumentException("a study session can only be changed into another study session");
        }
        Row row = Row.toRow(typeFields);

        try (Connection connection = db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                requireEditableBy(connection, uid, eid);
                Event updated;
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE events
                        SET type = ?, course = ?, name = ?, start_at = ?, end_at = ?,
                            location = ?, link = ?
                        WHERE id = ?
                        RETURNING *""")) {
                    update.setString(1, row.type());
                    update.setString(2, course.name());
                    update.setString(3, name);
                    update.setLong(4, row.start().getEpochSecond());
                    if (row.end() == null) {
                        update.setNull(5, Types.INTEGER);
                    } else {
                        update.setLong(5, row.end().getEpochSecond());
                    }
                    update.setString(6, row.location());
                    update.setString(7, row.link());
                    update.setInt(8, eid.eid());
                    try (ResultSet rows = update.executeQuery()) {
                        // The row exists: requireEditableBy just found it, and this
                        // transaction holds the write lock. Building the Event checks the
                        // new name; if it's invalid this throws and the rollback below
                        // undoes the update.
                        rows.next();
                        updated = readEvent(connection, rows);
                    }
                }
                connection.commit();
                return updated;
            } catch (SQLException | EventDeletedException | NotCreatorException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    /**
     * Replaces a deadline or exam with a corrected version (#19). Deadlines and exams are
     * shared, so they are never changed in place: the corrected event is added exactly as
     * {@link #addOrEndorseEvent} would add it, and {@code uid}'s vote on the original
     * becomes a mark for deletion. The original is deleted if it then has more marks than
     * endorsements (#40); otherwise it stays until other users agree.
     *
     * <p>Any user may replace a deadline or exam, including its creator, whose automatic
     * endorsement of the original becomes a mark. This is the only way a creator can vote
     * against their own event.
     *
     * <p>If the corrected event is identical to the original (nothing was changed), the
     * original is returned with {@code uid}'s endorsement and is not marked.
     *
     * <p>Everything happens in one transaction: either the corrected event is stored and
     * the original is marked, or nothing is changed.
     *
     * @param uid        the user making the correction
     * @param eid        the deadline or exam being corrected
     * @param course     the corrected course
     * @param name       the corrected name; see {@link #addEvent}
     * @param typeFields the corrected details; must be a deadline or exam (either one, so a
     *                   wrong kind can be fixed), not a study session; see {@link #addEvent}
     * @return the corrected event, with {@code created} true if it is new, or false if it
     *         matched an existing event, which {@code uid} now endorses
     * @throws NoSuchElementException   if no event has ever had id {@code eid}
     * @throws EventDeletedException    if the original has been deleted
     * @throws IllegalArgumentException if the original or typeFields is a study session, or
     *                                  if the corrected event fails a check of
     *                                  {@link #addEvent}
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be read or written
     *
     * <p>If anything is thrown, nothing is changed.
     */
    public Contribution replaceEvent(UserID uid, EventID eid, Course course, String name, TypeField typeFields)
            throws SQLException, EventDeletedException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(typeFields, "typeFields");
        if (typeFields instanceof TypeField.StudySession) {
            throw new IllegalArgumentException("a deadline or exam can't be replaced with a study session");
        }

        try (Connection connection = db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Event original = getEvent(connection, eid);
                if (original == null) {
                    throw new NoSuchElementException("no event with id " + eid.eid());
                }
                if (original.deleted()) {
                    throw new EventDeletedException(eid);
                }
                if (original.typeField() instanceof TypeField.StudySession) {
                    throw new IllegalArgumentException("study sessions are changed in place, not replaced");
                }

                Contribution corrected = addEvent(connection, uid, course, name, typeFields);

                // If the "correction" is the original itself, uid has just endorsed it, so
                // marking it would undo that.
                if (!corrected.event().eid().equals(eid)) {
                    // Written directly, not through addVote, so the creator can mark their
                    // own event here.
                    setVote(connection, eid, uid, Vote.DOWNVOTE);
                    Map<UserID, Vote> votes = new HashMap<>(original.votes());
                    votes.put(uid, Vote.DOWNVOTE);
                    if (Event.meetsDeletionRule(votes)) {
                        markDeleted(connection, eid);
                    }
                }
                connection.commit();
                return corrected;
            } catch (SQLException | EventDeletedException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    /**
     * Returns the events that are not deleted, belong to one of the given courses,
     * and whose time (getTime()) is at or after {@code afterDate} and strictly
     * before {@code beforeDate}, sorted by time.
     *
     * @param courses    the courses to include; an empty array gives an empty list
     * @param beforeDate the exclusive upper bound on event time
     * @param afterDate  the inclusive lower bound on event time
     * @return the matching events
     * @throws NullPointerException if any argument is null
     * @throws SQLException         if the database cannot be read
     */
    public List<Event> returnFilteredEvents(Course[] courses, Instant beforeDate, Instant afterDate)
            throws SQLException {
        Objects.requireNonNull(beforeDate, "beforeDate");
        Objects.requireNonNull(afterDate, "afterDate");
        if (courses.length == 0) {
            return List.of();
        }

        // One "?" per course. Only placeholders are added to the SQL text, never user
        // input.
        String placeholders = String.join(", ", Collections.nCopies(courses.length, "?"));
        String sql = "SELECT * FROM events WHERE deleted = 0 AND start_at >= ? AND start_at < ?"
                + " AND course IN (" + placeholders + ") ORDER BY start_at, id";

        List<Event> events = new ArrayList<>();
        try (Connection connection = db.getConnection();
                PreparedStatement query = connection.prepareStatement(sql)) {
            query.setLong(1, afterDate.getEpochSecond());
            query.setLong(2, beforeDate.getEpochSecond());
            for (int i = 0; i < courses.length; i++) {
                query.setString(3 + i, courses[i].name());
            }
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    events.add(readEvent(connection, rows));
                }
            }
            return events;
        }
    }

    /**
     * Deletes a study session. Only the user who created the session may delete it, and
     * only study sessions can be deleted this way (#20): deadlines and exams are deleted
     * by the community, when marks for deletion outnumber endorsements (#40).
     *
     * <p>Deletion is permanent: the event no longer appears in returnFilteredEvents and
     * takes no more votes. getEvent still returns it, marked as deleted.
     *
     * <p>The checks and the deletion happen in one transaction, so the event cannot be
     * changed or deleted by someone else between the checks and the write.
     *
     * @param uid the user asking to delete the event; must be its creator
     * @param eid the event to delete; must be a study session that is not deleted
     * @return the event as it was just before deletion, with its votes, but with
     *         {@link Event#deleted()} true
     * @throws NoSuchElementException   if no event has ever had id {@code eid}
     * @throws EventDeletedException    if the event was already deleted
     * @throws IllegalArgumentException if the event is not a study session
     * @throws NotCreatorException      if {@code uid} did not create the event
     * @throws NullPointerException     if uid or eid is null
     * @throws SQLException             if the database cannot be written
     *
     * <p>If anything is thrown, nothing is changed.
     */
    public Event deleteEvent(UserID uid, EventID eid)
            throws SQLException, EventDeletedException, NotCreatorException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");

        try (Connection connection = db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Event event = requireEditableBy(connection, uid, eid);
                markDeleted(connection, eid);
                connection.commit();
                return new Event(event.eid(), event.creator(), event.course(), event.name(),
                        event.typeField(), event.votes(), true);
            } catch (SQLException | EventDeletedException | NotCreatorException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    /**
     * Loads an event and checks that uid may change or delete it. Uses the caller's
     * connection; call it inside the caller's transaction, so nothing can change between
     * this check and the caller's write.
     *
     * @return the event, which exists, is not deleted, is a study session, and was created by uid
     */
    private static Event requireEditableBy(Connection connection, UserID uid, EventID eid)
            throws SQLException, EventDeletedException, NotCreatorException {
        Event event = getEvent(connection, eid);
        if (event == null) {
            throw new NoSuchElementException("no event with id " + eid.eid());       // 404
        }
        if (event.deleted()) {
            throw new EventDeletedException(eid);                                    // 410
        }
        if (!(event.typeField() instanceof TypeField.StudySession)) {
            throw new IllegalArgumentException("only study sessions can be changed or deleted"); // 400
        }
        if (!event.creator().equals(uid)) {
            throw new NotCreatorException(eid);                                      // 403
        }
        return event;
    }

    /**
     * Records {@code uid}'s vote on an event, replacing any vote they cast before (#30).
     * {@link Vote#UPVOTE} endorses the event, or RSVPs to a study session (#26, #27);
     * {@link Vote#DOWNVOTE} marks it for deletion (#28); {@link Vote#REMOVE} takes back
     * {@code uid}'s vote, and changes nothing if they had not voted.
     *
     * <p>If, after the vote, the event has more marks for deletion than endorsements
     * (#40), it is deleted. Deletion is permanent: a deleted event takes no more votes.
     *
     * <p>Reading the event, recording the vote and any deletion happen in one
     * transaction, so concurrent votes on the same event are applied one at a time and
     * none is lost.
     *
     * @param uid  the voting user
     * @param eid  the event to vote on
     * @param vote the user's new vote
     * @return the event's score, confirmation and deletion state after the vote, with
     *         {@code myVote} equal to {@code vote}, and {@code changed} true iff
     *         {@code uid}'s vote is now different from before
     * @throws NoSuchElementException   if no event has ever had id {@code eid}; nothing is
     *                                  changed
     * @throws EventDeletedException    if the event has already been deleted; nothing is
     *                                  changed
     * @throws OwnEventVoteException    if the event is a study session that {@code uid}
     *                                  created; its creator is already attending, so they
     *                                  may not vote on it in any way, including
     *                                  {@link Vote#REMOVE}; nothing is changed. The creator
     *                                  of a deadline or exam may vote on it like anyone else
     * @throws IllegalArgumentException if {@code vote} is {@link Vote#DOWNVOTE} and the
     *                                  event is a study session, which can only be
     *                                  RSVP'd to (#27, #28); nothing is changed
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be read or written; nothing
     *                                  is changed
     */
    public VoteRecord addVote(UserID uid, EventID eid, Vote vote)
            throws SQLException, EventDeletedException, OwnEventVoteException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");
        Objects.requireNonNull(vote, "vote");
        try (Connection connection = db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                VoteRecord result = addVote(connection, uid, eid, vote);
                connection.commit();
                return result;
            } catch (SQLException | EventDeletedException | OwnEventVoteException
                    | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    /**
     * Records {@code uid}'s vote as described in {@link #addVote(UserID, EventID, Vote)},
     * using the caller's connection. Does not commit or roll back: the caller owns the
     * transaction and must roll back if this throws.
     */
    private static VoteRecord addVote(Connection connection, UserID uid, EventID eid, Vote vote)
            throws SQLException, EventDeletedException, OwnEventVoteException {
        Event event = getEvent(connection, eid);
        if (event == null) {
            throw new NoSuchElementException("no event with id " + eid.eid());
        }
        if (event.deleted()) {
            throw new EventDeletedException(eid);
        }
        // A study session's creator is already attending it (#27), so they can't RSVP again
        // or take their RSVP back. The creator of a deadline or exam votes like anyone else,
        // for example to mark their own mistake for deletion.
        if (event.typeField() instanceof TypeField.StudySession && event.creator().equals(uid)) {
            throw new OwnEventVoteException(uid, eid);
        }
        if (vote == Vote.DOWNVOTE && event.typeField() instanceof TypeField.StudySession) {
            throw new IllegalArgumentException("study sessions can't be marked for deletion");
        }

        Vote previous = event.votes().getOrDefault(uid, Vote.REMOVE); // REMOVE: no vote yet
        boolean changed = previous != vote;

        Map<UserID, Vote> votes = new HashMap<>(event.votes());
        if (vote == Vote.REMOVE) {
            removeVote(connection, eid, uid);
            votes.remove(uid);
        } else {
            setVote(connection, eid, uid, vote);
            votes.put(uid, vote);
        }

        boolean deleted = Event.meetsDeletionRule(votes);
        if (deleted) {
            markDeleted(connection, eid);
        }

        Event after = new Event(event.eid(), event.creator(), event.course(), event.name(),
                event.typeField(), votes, deleted);
        return new VoteRecord(after.score(), after.confirmed(), after.deleted(), vote, changed);
    }

    /**
     * Removes {@code uid}'s vote on {@code eid}, if there is one, using the caller's
     * connection.
     */
    private static void removeVote(Connection connection, EventID eid, UserID uid)
            throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM votes WHERE event_id = ? AND user_id = ?")) {
            delete.setInt(1, eid.eid());
            delete.setString(2, uid.uid().toString());
            delete.executeUpdate();
        }
    }

    /** Sets {@code eid}'s deleted flag, using the caller's connection. */
    private static void markDeleted(Connection connection, EventID eid) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE events SET deleted = 1 WHERE id = ?")) {
            update.setInt(1, eid.eid());
            update.executeUpdate();
        }
    }

    /**
     * Looks up one event, including an event that has been deleted.
     *
     * @param eid the id of the event
     * @return the event with id {@code eid}, with its votes. A deleted event is returned
     *         with {@link Event#deleted()} true, so callers can tell a deleted event (for
     *         example, to answer 410 Gone) from one that never existed (404 Not Found).
     * @throws NoSuchElementException if no event has ever had id {@code eid}
     * @throws NullPointerException   if eid is null
     * @throws SQLException           if the database cannot be read
     */
    public Event getEvent(EventID eid) throws SQLException {
        Objects.requireNonNull(eid, "eid");
        try (Connection connection = db.getConnection()) {
            Event event = getEvent(connection, eid);
            if (event == null) {
                throw new NoSuchElementException("no event with id " + eid.eid());
            }
            return event;
        }
    }

    /**
     * Looks up one event, including an event that has been deleted, using the
     * caller's connection, so it can be part of the caller's transaction. Does not
     * commit, roll back or close the connection.
     *
     * @return the event with id {@code eid}, with its votes, or null if no event has
     *         ever had that id; a deleted event has {@link Event#deleted()} true
     */
    private static Event getEvent(Connection connection, EventID eid) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT * FROM events WHERE id = ?")) {
            query.setInt(1, eid.eid());
            try (ResultSet rows = query.executeQuery()) {
                return rows.next() ? readEvent(connection, rows) : null;
            }
        }
    }

    /**
     * Builds an Event from the current row of {@code row}, reading its votes from
     * the votes table using {@code connection}.
     */
    private static Event readEvent(Connection connection, ResultSet row) throws SQLException {
        EventID eid = new EventID(row.getInt("id"));
        UserID creator = new UserID(UUID.fromString(row.getString("creator")));
        Course course = Course.valueOf(row.getString("course"));
        String name = row.getString("name");
        Instant start = Instant.ofEpochSecond(row.getLong("start_at"));
        long endSeconds = row.getLong("end_at");
        Instant end = row.wasNull() ? null : Instant.ofEpochSecond(endSeconds);
        Row rowFields = new Row(row.getString("type"), start, end,
                row.getString("location"), row.getString("link"));
        boolean deleted = row.getBoolean("deleted");

        HashMap<UserID, Vote> votes = new HashMap<>();
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT user_id, value FROM votes WHERE event_id = ?")) {
            query.setInt(1, eid.eid());
            try (ResultSet voteRows = query.executeQuery()) {
                while (voteRows.next()) {
                    int value = voteRows.getInt("value");
                    Vote vote = switch (value) {
                        case 1 -> Vote.UPVOTE;
                        case -1 -> Vote.DOWNVOTE;
                        default -> throw new SQLException("invalid vote value in database: " + value);
                    };
                    votes.put(new UserID(UUID.fromString(voteRows.getString("user_id"))), vote);
                }
            }
        }
        return new Event(eid, creator, course, name, rowFields.toTypeField(),
                votes, deleted);
    }

    /**
     * The data of one events row that hold type-specific data. Converts in both
     * directions between row and TypeField.
     */
    private record Row(String type, Instant start, Instant end, String location, String link) {
        static Row toRow(TypeField typeFields) {
            return switch (typeFields) {
                case TypeField.Deadline d ->
                    new Row("deadline", d.dueAt(), null, null, linkText(d.link()));
                case TypeField.Exam e ->
                    new Row("exam", e.startAt(), e.endAt(), e.location(), null);
                case TypeField.OnlineStudySession s ->
                    new Row("online_session", s.startAt(), s.endAt(), null, linkText(s.link()));
                case TypeField.InPersonStudySession s ->
                    new Row("in_person_session", s.startAt(), s.endAt(), s.location(), null);
            };
        }

        TypeField toTypeField() throws SQLException {
            return switch (type) {
                case "deadline" -> new TypeField.Deadline(start, toUri(link));
                case "exam" -> new TypeField.Exam(start, end, location);
                case "online_session" -> new TypeField.OnlineStudySession(start, end, toUri(link));
                case "in_person_session" -> new TypeField.InPersonStudySession(start, end, location);
                default -> throw new SQLException("unknown event type in database: " + type);
            };
        }

        private static String linkText(URI link) {
            return link == null ? null : link.toString();
        }

        private static URI toUri(String text) throws SQLException {
            if (text == null) {
                return null;
            }
            try {
                return URI.create(text);
            } catch (IllegalArgumentException e) {
                throw new SQLException("invalid link in database: " + text, e);
            }
        }
    }
}
