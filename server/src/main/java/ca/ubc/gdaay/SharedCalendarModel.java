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
import java.util.Objects;

import javax.sql.DataSource;

/**
 * The shared calendar, backed by a SQL database. Create one instance at startup
 * and pass it to every controller so they all share the same data.
 * Thread safety: each method gets its own connection from the DataSource, so
 * the DataSource should be a connection pool (or otherwise safe to use from
 * many threads).
 */
class SharedCalendarModel {
    /**
     * Representation invariant:
     * 
     * Abstraction function:
     * 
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
            insert.setInt(4, uid.uid());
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
            endorse.setInt(2, uid.uid());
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
            upsert.setInt(2, uid.uid());
            upsert.setInt(3, vote.getValue());
            upsert.executeUpdate();
        }
    }

    /**
     * Replaces an event's course, name and type-specific details. Its id, creator
     * and votes stay the same.
     *
     * @param uid        the user asking to change the event
     * @param eid        the event to change
     * @param course     the new course
     * @param name       the new name, 1 to {@value Event#MAX_NAME_LENGTH} characters
     * @param typeFields the new type-specific details; any location must be at most
     *                   {@value Event#MAX_LOCATION_LENGTH} characters and any link at most
     *                   {@value Event#MAX_LINK_LENGTH} characters
     * @return the event as it is after the change, or null if no event has that id
     *         or it is deleted; nothing is changed in that case
     * @throws IllegalArgumentException if name is empty or longer than
     *                                  {@value Event#MAX_NAME_LENGTH} characters, if a
     *                                  location in typeFields is longer than
     *                                  {@value Event#MAX_LOCATION_LENGTH} characters, or if
     *                                  a link in typeFields is longer than
     *                                  {@value Event#MAX_LINK_LENGTH} characters; nothing
     *                                  is changed in that case
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be written
     */
    public Event updateEvent(UserID uid, EventID eid, Course course, String name, TypeField typeFields)
            throws SQLException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(name, "name");
        Row row = Row.toRow(Objects.requireNonNull(typeFields, "typeFields"));
        // TODO for later: allow only the creator and only on study sessions

        try (Connection connection = db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Event updated;
                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE events
                        SET type = ?, course = ?, name = ?, start_at = ?, end_at = ?,
                            location = ?, link = ?
                        WHERE id = ? AND deleted = 0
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
                        // Building the Event checks the new name; if it's invalid this
                        // throws and the rollback below undoes the update.
                        updated = rows.next() ? readEvent(connection, rows) : null;
                    }
                }
                connection.commit();
                return updated;
            } catch (SQLException | RuntimeException e) {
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
     * Marks an event as deleted. Deletion is permanent: the event no longer appears
     * in getEvent or returnFilteredEvents.
     *
     * @param uid the user asking to delete the event
     * @param eid the event to delete
     * @return the event that was deleted, as it was just before deletion (but now
     *         with a deletion flag), or null if no event has that id or it was
     *         already deleted
     * @throws NullPointerException if uid or eid is null
     * @throws SQLException         if the database cannot be written
     */
    public Event deleteEvent(UserID uid, EventID eid) throws SQLException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(eid, "eid");
        // TODO future milestone: only let the creator delete and only study sessions

        try (Connection connection = db.getConnection();
                PreparedStatement update = connection.prepareStatement(
                        "UPDATE events SET deleted = 1 WHERE id = ? AND deleted = 0 RETURNING *")) {
            update.setInt(1, eid.eid());
            try (ResultSet rows = update.executeQuery()) {
                return rows.next() ? readEvent(connection, rows) : null;
            }
        }
    }

    public VoteRecord addVote(UserID uid, EventID eid, Vote vote) {
        // TODO: add vote to event in a single transaction so concurrent votes aren't
        // lost
        return null;
    }

    /**
     * Looks up one event. Currently the Event returned does not count votes.
     *
     * @param eid the id of the event
     * @return the event with id {@code eid}, or null if no event has that id or it
     *         is deleted
     * @throws NullPointerException if eid is null
     * @throws SQLException         if the database cannot be read
     */
    public Event getEvent(EventID eid) throws SQLException {
        Objects.requireNonNull(eid, "eid");
        try (Connection connection = db.getConnection()) {
            return getEvent(connection, eid);
        }
    }

    /**
     * Looks up one event using the caller's connection, so it can be part of the
     * caller's transaction. Does not commit, roll back or close the connection.
     *
     * @return the event with id {@code eid}, or null if no event has that id or it
     *         is deleted
     */
    private static Event getEvent(Connection connection, EventID eid) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT * FROM events WHERE id = ? AND deleted = 0")) {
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
        UserID creator = new UserID(row.getInt("creator"));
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
                    votes.put(new UserID(voteRows.getInt("user_id")), vote);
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
