package ca.ubc.gdaay;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

import javax.sql.DataSource;

/**
 * The shared calendar, backed by a SQL database. Create one instance at startup and
 * pass it to every controller so they all share the same data.
 * Thread safety: each method gets its own connection from the DataSource, so the
 * DataSource should be a connection pool (or otherwise safe to use from many threads).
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
     * @param db the database to read from and write to
     * @throws NullPointerException if db is null
     */
    SharedCalendarModel(DataSource db) {
        this.db = Objects.requireNonNull(db, "db");
    }

    public Event addEvent(UserID uid, Course course, String name, TypeField typeFields) {
        // TODO: add event to SQL database
        return null;
    }
    public Event updateEvent(UserID uid, EventID eid, Course course, String name, TypeField typeFields) {
        // TODO: update event in SQL database
        return null;
    }
    public List<Event> returnFilteredEvents(Course[] courses, Instant beforeDate, Instant afterDate) {
        // TODO: return list of filtered events
        return null;
    }
    public Event deleteEvent(UserID uid, EventID eid) {
        // TODO: delete event from SQL database
        return null;
    }
    public VoteRecord addVote(UserID uid, EventID eid, Vote vote) {
        // TODO: add vote to event in a single transaction so concurrent votes aren't lost
        return null;
    }
}
