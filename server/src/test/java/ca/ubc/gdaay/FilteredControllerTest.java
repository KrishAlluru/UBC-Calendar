package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.net.URI;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests FilteredController.getEvents against a real SQLite file.
 *
 * Testing strategy (each line partitions the inputs or state; every part is covered):
 *   query:          null; all(); selected courses; selected event types (concrete class,
 *                   StudySession interface); empty courses; empty event types
 *   date bounds:    event exactly at afterDate (included) vs exactly at beforeDate
 *                   (excluded); bounds with fractions of a second (rounded down)
 *   stored events:  none; one; several at different times; several at the same time;
 *                   deleted event
 *   returned list:  never null; sorted by time then id; each event at most once;
 *                   unmodifiable; a new list each call; a snapshot of the database
 *   concurrency:    many threads calling at once
 *
 * Not tested yet (TODO in the spec): events that are neither deleted nor confirmed, and
 * events marked as completed (requirement #15).
 */
class FilteredControllerTest {

    private static final UserID ALICE = new UserID(new UUID(0, 1));
    private static final UserID BOB = new UserID(new UUID(0, 2));

    private static final Instant T10 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant T11 = Instant.parse("2026-12-01T11:00:00Z");
    private static final Instant T12 = Instant.parse("2026-12-01T12:00:00Z");
    private static final Instant T13 = Instant.parse("2026-12-01T13:00:00Z");

    @TempDir
    Path tempDir;

    private SharedCalendarModel model;
    private FilteredController controller;

    @BeforeEach
    void setUp() throws SQLException {
        // A brand-new database for every test, so no test can see another test's data.
        model = new SharedCalendarModel(Database.open(tempDir.resolve("test.db").toString()));
        controller = new FilteredController(model);
    }

    // ---------- helpers ----------

    private Event addDeadline(String name, Course course, Instant due) throws SQLException {
        return model.addEvent(ALICE, course, name, new TypeField.Deadline(due, null));
    }

    private Event addExam(String name, Course course, Instant start) throws SQLException {
        return model.addEvent(ALICE, course, name, new TypeField.Exam(start, null, "DMP 110"));
    }

    private Event addOnlineSession(String name, Course course, Instant start) throws Exception {
        return model.addEvent(ALICE, course, name,
                new TypeField.OnlineStudySession(start, null, URI.create("https://zoom.us/j/1")));
    }

    private Event addInPersonSession(String name, Course course, Instant start) throws SQLException {
        return model.addEvent(ALICE, course, name,
                new TypeField.InPersonStudySession(start, null, "IKB"));
    }

    /** The ids of the given events, in order. */
    private static List<EventID> ids(List<Event> events) {
        List<EventID> ids = new ArrayList<>();
        for (Event e : events) {
            ids.add(e.eid());
        }
        return ids;
    }

    private static List<EventID> ids(Event... events) {
        return ids(List.of(events));
    }

    // ---------- query ----------

    @Test
    void nullQueryIsRejected() {
        assertThrows(NullPointerException.class, () -> controller.getEvents(null));
    }

    @Test
    void noStoredEventsGivesEmptyList() throws Exception {
        List<Event> events = controller.getEvents(EventQuery.all());
        assertNotNull(events);
        assertTrue(events.isEmpty());
    }

    @Test
    void allReturnsEveryLiveEvent() throws Exception {
        Event deadline = addDeadline("MP1", Course.CPEN221, T10);
        Event exam = addExam("Midterm", Course.MATH253, T11);
        Event online = addOnlineSession("Review", Course.CPEN211, T12);
        Event inPerson = addInPersonSession("Study", Course.CPEN281, T13);
        assertEquals(ids(deadline, exam, online, inPerson), ids(controller.getEvents(EventQuery.all())));
    }

    @Test
    void onlySelectedCoursesAreIncluded() throws Exception {
        Event cpen = addDeadline("MP1", Course.CPEN221, T10);
        addDeadline("WebWork 5", Course.MATH253, T11);
        Event cpen211 = addDeadline("Lab 3", Course.CPEN211, T12);
        List<Event> events = controller.getEvents(EventQuery.forCourses(Course.CPEN221, Course.CPEN211));
        assertEquals(ids(cpen, cpen211), ids(events));
    }

    @Test
    void concreteEventTypeIncludesOnlyThatType() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        Event exam = addExam("Midterm", Course.CPEN221, T11);
        addInPersonSession("Study", Course.CPEN221, T12);
        List<Event> events = controller.getEvents(EventQuery.forEventTypes(TypeField.Exam.class));
        assertEquals(ids(exam), ids(events));
    }

    @Test
    void studySessionTypeIncludesBothKindsOfSession() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        Event online = addOnlineSession("Review", Course.CPEN221, T11);
        Event inPerson = addInPersonSession("Study", Course.CPEN221, T12);
        addExam("Midterm", Course.CPEN221, T13);
        List<Event> events = controller.getEvents(EventQuery.forEventTypes(TypeField.StudySession.class));
        assertEquals(ids(online, inPerson), ids(events));
    }

    @Test
    void coursesAndTypesAreBothApplied() throws Exception {
        Event match = addExam("Midterm", Course.CPEN221, T10);
        addExam("Midterm", Course.MATH253, T11);          // wrong course
        addDeadline("MP1", Course.CPEN221, T12);          // wrong type
        EventQuery q = EventQuery.forCourses(Course.CPEN221).withEventTypes(TypeField.Exam.class);
        assertEquals(ids(match), ids(controller.getEvents(q)));
    }

    @Test
    void emptyCoursesGivesEmptyList() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        assertTrue(controller.getEvents(EventQuery.forCourses()).isEmpty());
    }

    @Test
    void emptyEventTypesGivesEmptyList() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        assertTrue(controller.getEvents(EventQuery.forEventTypes()).isEmpty());
    }

    // ---------- date bounds ----------

    @Test
    void afterDateIsInclusiveAndBeforeDateIsExclusive() throws Exception {
        addDeadline("Too early", Course.CPEN221, T10);
        Event atStart = addDeadline("At start", Course.CPEN221, T11);
        addDeadline("At end", Course.CPEN221, T12);
        List<Event> events = controller.getEvents(EventQuery.between(T11, T12));
        assertEquals(ids(atStart), ids(events));
    }

    @Test
    void equalBoundsGiveEmptyList() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        assertTrue(controller.getEvents(EventQuery.between(T10, T10)).isEmpty());
    }

    @Test
    void afterDateIsRoundedDownToWholeSecond() throws Exception {
        // afterDate 10:00:00.5 becomes 10:00:00, so an event at 10:00:00 is included.
        Event e = addDeadline("MP1", Course.CPEN221, T10);
        List<Event> events = controller.getEvents(EventQuery.after(T10.plusMillis(500)));
        assertEquals(ids(e), ids(events));
    }

    @Test
    void beforeDateIsRoundedDownToWholeSecond() throws Exception {
        // beforeDate 10:00:00.5 becomes 10:00:00, so an event at 10:00:00 is excluded.
        addDeadline("MP1", Course.CPEN221, T10);
        assertTrue(controller.getEvents(EventQuery.before(T10.plusMillis(500))).isEmpty());
    }

    // ---------- which events are included ----------

    @Test
    void deletedEventsAreExcluded() throws Exception {
        Event kept = addDeadline("MP1", Course.CPEN221, T10);
        Event gone = addDeadline("MP2", Course.CPEN221, T11);
        // Two marks outnumber the creator's endorsement, so the event is deleted (#40).
        model.addVote(new UserID(new UUID(0, 901)), gone.eid(), Vote.DOWNVOTE);
        model.addVote(new UserID(new UUID(0, 902)), gone.eid(), Vote.DOWNVOTE);
        assertEquals(ids(kept), ids(controller.getEvents(EventQuery.all())));
    }

    @Test
    void returnedEventsAreNotDeleted() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        addExam("Midterm", Course.CPEN221, T11);
        for (Event e : controller.getEvents(EventQuery.all())) {
            assertFalse(e.deleted());
        }
    }

    // ---------- the returned list ----------

    @Test
    void eventsAreSortedByTime() throws Exception {
        // Added out of order on purpose.
        Event late = addDeadline("Late", Course.CPEN221, T13);
        Event early = addDeadline("Early", Course.CPEN221, T10);
        Event middle = addDeadline("Middle", Course.CPEN221, T11);
        assertEquals(ids(early, middle, late), ids(controller.getEvents(EventQuery.all())));
    }

    @Test
    void sameTimeIsSortedById() throws Exception {
        Event first = addDeadline("First", Course.CPEN221, T10);
        Event second = addExam("Second", Course.MATH253, T10);
        Event third = addDeadline("Third", Course.CPEN211, T10);
        List<Event> events = controller.getEvents(EventQuery.all());
        assertEquals(ids(first, second, third), ids(events));
        assertTrue(first.eid().compareTo(second.eid()) < 0
                && second.eid().compareTo(third.eid()) < 0);
    }

    @Test
    void eachEventAppearsAtMostOnce() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        addExam("Midterm", Course.CPEN221, T11);
        addInPersonSession("Study", Course.CPEN221, T12);
        // Overlapping types must not make an event appear twice.
        EventQuery q = EventQuery.forEventTypes(TypeField.class, TypeField.Exam.class,
                TypeField.StudySession.class, TypeField.InPersonStudySession.class);
        List<EventID> ids = ids(controller.getEvents(q));
        assertEquals(ids.size(), new HashSet<>(ids).size());
        assertEquals(3, ids.size());
    }

    @Test
    void returnedListIsUnmodifiable() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        List<Event> events = controller.getEvents(EventQuery.all());
        assertThrows(UnsupportedOperationException.class, () -> events.remove(0));
        assertThrows(UnsupportedOperationException.class, () -> events.add(events.get(0)));
    }

    @Test
    void emptyResultIsAlsoUnmodifiable() throws Exception {
        List<Event> events = controller.getEvents(EventQuery.all());
        Event e = addDeadline("MP1", Course.CPEN221, T10);
        assertThrows(UnsupportedOperationException.class, () -> events.add(e));
    }

    @Test
    void eachCallReturnsANewList() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        List<Event> a = controller.getEvents(EventQuery.all());
        List<Event> b = controller.getEvents(EventQuery.all());
        assertNotSame(a, b);
        assertEquals(ids(a), ids(b));
    }

    @Test
    void resultIsASnapshot() throws Exception {
        Event e = addDeadline("MP1", Course.CPEN221, T10);
        List<Event> before = controller.getEvents(EventQuery.all());

        // Two marks outnumber the creator's endorsement, so the event is deleted (#40).
        model.addVote(new UserID(new UUID(0, 901)), e.eid(), Vote.DOWNVOTE);
        model.addVote(new UserID(new UUID(0, 902)), e.eid(), Vote.DOWNVOTE);
        addDeadline("MP2", Course.CPEN221, T11);

        // The earlier result is unchanged by later changes to the database...
        assertEquals(ids(e), ids(before));
        assertFalse(before.get(0).deleted());
        // ...and a new call sees them.
        List<Event> after = controller.getEvents(EventQuery.all());
        assertEquals(1, after.size());
        assertEquals("MP2", after.get(0).name());
    }

    @Test
    void returnedEventsHaveStoredDetails() throws Exception {
        Event stored = addExam("Midterm", Course.MATH253, T11);
        Event returned = controller.getEvents(EventQuery.all()).get(0);
        assertEquals(stored.eid(), returned.eid());
        assertEquals(ALICE, returned.creator());
        assertEquals(Course.MATH253, returned.course());
        assertEquals("Midterm", returned.name());
        assertEquals(stored.typeField(), returned.typeField());
    }

    // ---------- concurrency ----------

    @Test
    void concurrentCallsAllSucceedWithSameResult() throws Exception {
        addDeadline("MP1", Course.CPEN221, T10);
        addExam("Midterm", Course.MATH253, T11);
        model.addEvent(BOB, Course.CPEN211, "Lab 3", new TypeField.Deadline(T12, null));
        List<EventID> expected = ids(controller.getEvents(EventQuery.all()));

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<List<Event>>> results = new ArrayList<>();
            for (int i = 0; i < 32; i++) {
                results.add(pool.submit(() -> controller.getEvents(EventQuery.all())));
            }
            for (Future<List<Event>> result : results) {
                assertEquals(expected, ids(result.get()));
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
