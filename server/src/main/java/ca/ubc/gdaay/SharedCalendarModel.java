package ca.ubc.gdaay;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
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
     * endorsing it.
     *
     * @param uid        the user creating the event
     * @param course     the event's course
     * @param name       the event's name, 1 to 35 characters
     * @param typeFields the event's type-specific details
     * @return the stored event, with its new unique id and the creator's
     *         endorsement
     * @throws IllegalArgumentException if name is empty or longer than 35
     *                                  characters;
     *                                  nothing is stored in that case
     * @throws NullPointerException     if any argument is null
     * @throws SQLException             if the database cannot be written
     */
    public Event addEvent(UserID uid, Course course, String name, TypeField typeFields) throws SQLException {
        Objects.requireNonNull(uid, "uid");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(name, "name");

        try (Connection connection = db.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Event event = addEvent(connection, uid, course, name, typeFields);
                connection.commit();
                return event;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    /**
     * Inserts an event and its creator's endorsement using the caller's connection.
     * Does not commit or roll back: the caller owns the transaction and must roll
     * back if this throws.
     */
    private static Event addEvent(Connection connection, UserID uid, Course course, String name, TypeField typeFields)
            throws SQLException {
        Row row = Row.toRow(Objects.requireNonNull(typeFields, "typeFields"));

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
        // Building the Event checks the name.
        Event event = newEvent(new EventID(id), uid, course, name, typeFields);

        // Auto-endorse
        event.applyVote(uid, Vote.UPVOTE);
        try (PreparedStatement endorse = connection.prepareStatement("""
                INSERT INTO votes (event_id, user_id, value) VALUES (?, ?, ?)""")) {
            endorse.setInt(1, id);
            endorse.setInt(2, uid.uid());
            endorse.setInt(3, Vote.UPVOTE.getValue());
            endorse.executeUpdate();
        }

        return event;
    }

    /**
     * Replaces an event's course, name and type-specific details. Its id, creator
     * and votes stay the same.
     *
     * @param uid        the user asking to change the event
     * @param eid        the event to change
     * @param course     the new course
     * @param name       the new name, 1 to 35 characters
     * @param typeFields the new type-specific details
     * @return the event as it is after the change, or null if no event has that id
     *         or it is deleted; nothing is changed in that case
     * @throws IllegalArgumentException if name is empty or longer than 35
     *                                  characters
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
                        updated = rows.next() ? readEvent(rows) : null;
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
                    events.add(readEvent(rows));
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
     * @return the event that was deleted, as it was just before deletion, or null
     *         if no event has that id or it was already deleted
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
                return rows.next() ? readEvent(rows) : null;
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
                return rows.next() ? readEvent(rows) : null;
            }
        }
    }

    /** Builds an Event from the current row of {@code row}. */
    private static Event readEvent(ResultSet row) throws SQLException {
        EventID eid = new EventID(row.getInt("id"));
        UserID creator = new UserID(row.getInt("creator"));
        Course course = Course.valueOf(row.getString("course"));
        String name = row.getString("name");
        Instant start = Instant.ofEpochSecond(row.getLong("start_at"));
        long endSeconds = row.getLong("end_at");
        Instant end = row.wasNull() ? null : Instant.ofEpochSecond(endSeconds);
        Row rowFields = new Row(row.getString("type"), start, end,
                row.getString("location"), row.getString("link"));

        // TODO for later: load this event's votes here as well.
        return newEvent(eid, creator, course, name, rowFields.toTypeField());
    }

    /** Creates the Event subclass that matches the kind of type details given. */
    private static Event newEvent(EventID eid, UserID creator, Course course, String name,
            TypeField typeFields) {
        return switch (typeFields) {
            case TypeField.Deadline d -> new DeadlineEvent(eid, creator, course, name, d);
            case TypeField.Exam e -> new ExamEvent(eid, creator, course, name, e);
            case TypeField.StudySession s -> new StudySessionEvent(eid, creator, course, name, s);
        };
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
                case "deadline" -> new TypeField.Deadline(start, toUrl(link));
                case "exam" -> new TypeField.Exam(start, end, location);
                case "online_session" -> new TypeField.OnlineStudySession(start, end, toUrl(link));
                case "in_person_session" -> new TypeField.InPersonStudySession(start, end, location);
                default -> throw new SQLException("unknown event type in database: " + type);
            };
        }

        private static String linkText(URL link) {
            return link == null ? null : link.toString();
        }

        private static URL toUrl(String text) throws SQLException {
            if (text == null) {
                return null;
            }
            try {
                return URI.create(text).toURL();
            } catch (MalformedURLException | IllegalArgumentException e) {
                throw new SQLException("invalid link in database: " + text, e);
            }
        }
    }
}
