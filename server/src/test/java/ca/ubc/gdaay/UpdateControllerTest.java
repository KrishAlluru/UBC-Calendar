package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests UpdateController against a real SQLite file.
 *
 * Testing strategy (each line partitions the inputs or state; every part is covered):
 *   constructor:     null model; null ContributeController
 *   updateEvent on a study session (changed in place):
 *     who asks:      the creator; another user (even one who RSVPed)
 *     new details:   in-person session; online session; a deadline
 *     new times:     start exactly at SESSION_START (allowed); start before SESSION_START;
 *                    end exactly at SESSION_END (not allowed)
 *     new name:      valid; too long
 *     other votes:   none; an RSVP from another user (kept)
 *   updateEvent on a deadline or exam (replaced):
 *     who asks:      another user; the creator
 *     original:      endorsed only by its creator; deleted
 *     new details:   a deadline; an exam corrected into a deadline; a study session
 *     new times:     inside vs outside the academic session
 *     rate limit:    under vs at the limit
 *   updateEvent on an unknown id
 *   deleteEvent:     by the creator vs another user; study session vs deadline vs exam;
 *                    first deletion vs second; unknown id
 *   arguments:       each argument null
 *   concurrency:     many threads deleting the same session; many threads changing it;
 *                    many users correcting the same deadline
 */
class UpdateControllerTest {

    private static final UserID ALICE = new UserID(new UUID(0, 1));
    private static final UserID BOB = new UserID(new UUID(0, 2));

    private static final Instant T10 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant T12 = Instant.parse("2026-12-01T12:00:00Z");

    @TempDir
    Path tempDir;

    private SharedCalendarModel model;
    private ContributeController contribute;
    private UpdateController controller;

    @BeforeEach
    void setUp() throws SQLException {
        // A brand-new database for every test, so no test can see another test's data.
        model = new SharedCalendarModel(Database.open(tempDir.resolve("test.db").toString()));
        contribute = new ContributeController(model);
        controller = new UpdateController(model, contribute);
    }

    // ---------- helpers ----------

    private static TypeField inPerson(String location) {
        return new TypeField.InPersonStudySession(T10, T12, location);
    }

    private static TypeField deadline(Instant due) {
        return new TypeField.Deadline(due, null);
    }

    /** Adds an in-person study session created by {@code who}. */
    private Event addSession(UserID who, String name) throws SQLException {
        return model.addEvent(who, Course.MATH253, name, inPerson("IKB 3F"));
    }

    /** Adds a deadline created by {@code who}. */
    private Event addDeadline(UserID who, String name) throws SQLException {
        return model.addEvent(who, Course.CPEN221, name, deadline(T10));
    }

    private List<Event> everything() throws SQLException {
        return model.returnFilteredEvents(Course.values(), Instant.MAX, Instant.MIN);
    }

    /**
     * Checks that two events have the same stored state. Event.equals compares ids only,
     * so assertEquals on two Events can't tell whether anything was changed.
     */
    private static void assertSameState(Event expected, Event actual) {
        assertEquals(expected.eid(), actual.eid());
        assertEquals(expected.creator(), actual.creator());
        assertEquals(expected.course(), actual.course());
        assertEquals(expected.name(), actual.name());
        assertEquals(expected.typeField(), actual.typeField());
        assertEquals(expected.votes(), actual.votes());
        assertEquals(expected.deleted(), actual.deleted());
    }

    // ---------- constructor ----------

    @Test
    void nullArgumentsToConstructorAreRejected() {
        assertThrows(NullPointerException.class, () -> new UpdateController(null, contribute));
        assertThrows(NullPointerException.class, () -> new UpdateController(model, null));
    }

    // ---------- updateEvent: study sessions are changed in place ----------

    @Test
    void creatorCanChangeTheirSession() throws Exception {
        Event session = addSession(ALICE, "Study");
        model.addVote(BOB, session.eid(), Vote.UPVOTE); // Bob RSVPs
        TypeField online = new TypeField.OnlineStudySession(T10, null, URI.create("https://ubc.zoom.us/j/1"));

        Contribution result = controller.updateEvent(ALICE, session.eid(), Course.CPEN221, "Study online", online);
        Event updated = result.event();

        assertFalse(result.created());                       // the same event, changed
        assertEquals(session.eid(), updated.eid());
        assertEquals(ALICE, updated.creator());
        assertEquals(Course.CPEN221, updated.course());
        assertEquals("Study online", updated.name());
        assertEquals(online, updated.typeField());
        assertEquals(Vote.UPVOTE, updated.votes().get(BOB)); // the RSVP is kept
        assertSameState(updated, model.getEvent(session.eid())); // and the change is stored
        assertEquals(1, everything().size());
    }

    @Test
    void creatorCanMoveSessionBetweenRooms() throws Exception {
        Event session = addSession(ALICE, "Study");

        Event updated = controller.updateEvent(ALICE, session.eid(), Course.MATH253, "Study", inPerson("IKB 2F")).event();

        assertEquals(inPerson("IKB 2F"), updated.typeField());
    }

    @Test
    void startExactlyAtSessionStartIsAllowed() throws Exception {
        Event session = addSession(ALICE, "Study");
        TypeField details = new TypeField.InPersonStudySession(ContributeController.SESSION_START, null, "IKB 3F");

        Event updated = controller.updateEvent(ALICE, session.eid(), Course.MATH253, "Study", details).event();

        assertEquals(details, updated.typeField());
    }

    @Test
    void startBeforeTheAcademicSessionIsRejected() throws Exception {
        Event session = addSession(ALICE, "Study");
        TypeField early = new TypeField.InPersonStudySession(
                ContributeController.SESSION_START.minusSeconds(1), null, "IKB 3F");

        assertThrows(IllegalArgumentException.class,
                () -> controller.updateEvent(ALICE, session.eid(), Course.MATH253, "Study", early));
        assertSameState(session, model.getEvent(session.eid()));
    }

    @Test
    void endExactlyAtSessionEndIsRejected() throws Exception {
        Event session = addSession(ALICE, "Study");
        TypeField late = new TypeField.InPersonStudySession(T10, ContributeController.SESSION_END, "IKB 3F");

        assertThrows(IllegalArgumentException.class,
                () -> controller.updateEvent(ALICE, session.eid(), Course.MATH253, "Study", late));
        assertSameState(session, model.getEvent(session.eid()));
    }

    @Test
    void tooLongNameIsRejected() throws Exception {
        Event session = addSession(ALICE, "Study");

        assertThrows(IllegalArgumentException.class, () -> controller.updateEvent(ALICE, session.eid(),
                Course.MATH253, "x".repeat(Event.MAX_NAME_LENGTH + 1), inPerson("IKB 3F")));
        assertSameState(session, model.getEvent(session.eid()));
    }

    @Test
    void sessionCannotBecomeADeadline() throws Exception {
        Event session = addSession(ALICE, "Study");

        assertThrows(IllegalArgumentException.class, () -> controller.updateEvent(ALICE, session.eid(),
                Course.MATH253, "Study", deadline(T10)));
        assertSameState(session, model.getEvent(session.eid()));
        assertEquals(1, everything().size());
    }

    @Test
    void otherUserCannotChangeASession() throws Exception {
        Event session = addSession(ALICE, "Study");
        model.addVote(BOB, session.eid(), Vote.UPVOTE); // RSVPing doesn't give Bob any rights
        Event before = model.getEvent(session.eid());

        assertThrows(NotCreatorException.class,
                () -> controller.updateEvent(BOB, session.eid(), Course.MATH253, "Bob's", inPerson("IKB 3F")));
        assertSameState(before, model.getEvent(session.eid()));
    }

    @Test
    void changingADeletedSessionIsRejected() throws Exception {
        Event session = addSession(ALICE, "Study");
        controller.deleteEvent(ALICE, session.eid());

        assertThrows(EventDeletedException.class,
                () -> controller.updateEvent(ALICE, session.eid(), Course.MATH253, "Study 2", inPerson("IKB 3F")));
        assertEquals("Study", model.getEvent(session.eid()).name());
    }

    // ---------- updateEvent: deadlines and exams are replaced ----------

    @Test
    void anyUserCanCorrectADeadline() throws Exception {
        Event original = addDeadline(ALICE, "MP1");

        Contribution result = controller.updateEvent(BOB, original.eid(), Course.CPEN221, "MP1", deadline(T12));

        assertTrue(result.created());
        assertNotEquals(original.eid(), result.event().eid()); // a new event, with a new id
        assertEquals(BOB, result.event().creator());
        assertEquals(deadline(T12), result.event().typeField());

        Event read = model.getEvent(original.eid());
        assertEquals("MP1", read.name());
        assertEquals(deadline(T10), read.typeField());        // the original is unchanged...
        assertEquals(Vote.DOWNVOTE, read.votes().get(BOB));   // ...but Bob has marked it
        assertFalse(read.deleted());                           // Alice's endorsement vs Bob's mark
        assertEquals(2, everything().size());
    }

    @Test
    void creatorsCorrectionDeletesTheirUnendorsedOriginal() throws Exception {
        Event original = addDeadline(ALICE, "MP1");

        Contribution result = controller.updateEvent(ALICE, original.eid(), Course.CPEN221, "MP1", deadline(T12));

        assertTrue(model.getEvent(original.eid()).deleted());
        List<Event> left = everything();
        assertEquals(1, left.size());
        assertEquals(result.event().eid(), left.get(0).eid());
    }

    @Test
    void examCanBeCorrectedIntoADeadline() throws Exception {
        Event exam = model.addEvent(ALICE, Course.CPEN221, "Midterm", new TypeField.Exam(T10, T12, "HEBB 100"));

        Event corrected = controller.updateEvent(BOB, exam.eid(), Course.CPEN221, "Midterm", deadline(T10)).event();

        assertEquals(deadline(T10), corrected.typeField());
        assertNotEquals(exam.eid(), corrected.eid());
    }

    @Test
    void deadlineCannotBecomeASession() throws Exception {
        Event original = addDeadline(ALICE, "MP1");

        assertThrows(IllegalArgumentException.class,
                () -> controller.updateEvent(BOB, original.eid(), Course.CPEN221, "MP1 study", inPerson("IKB 3F")));
        assertSameState(original, model.getEvent(original.eid()));
        assertEquals(1, everything().size());
    }

    @Test
    void correctionOutsideTheAcademicSessionIsRejected() throws Exception {
        Event original = addDeadline(ALICE, "MP1");

        assertThrows(IllegalArgumentException.class, () -> controller.updateEvent(BOB, original.eid(),
                Course.CPEN221, "MP1", deadline(ContributeController.SESSION_END)));
        assertSameState(original, model.getEvent(original.eid()));
        assertEquals(1, everything().size());
    }

    @Test
    void correctingADeletedDeadlineIsRejected() throws Exception {
        Event original = addDeadline(ALICE, "MP1");
        // Deleted by votes: two marks outnumber Alice's endorsement (#40).
        model.addVote(new UserID(new UUID(0, 901)), original.eid(), Vote.DOWNVOTE);
        model.addVote(new UserID(new UUID(0, 902)), original.eid(), Vote.DOWNVOTE);

        assertThrows(EventDeletedException.class,
                () -> controller.updateEvent(BOB, original.eid(), Course.CPEN221, "MP1", deadline(T12)));
        assertEquals(List.of(), everything());
    }

    @Test
    void correctionsCountTowardTheRateLimit() throws Exception {
        Event original = addDeadline(ALICE, "MP1");
        for (int i = 0; i < ContributeController.MAX_PROPOSALS; i++) {
            contribute.addEvent(BOB, Course.CPEN221, "Bob " + i, deadline(T10));
        }

        assertThrows(IllegalStateException.class,
                () -> controller.updateEvent(BOB, original.eid(), Course.CPEN221, "MP1", deadline(T12)));
        assertNull(model.getEvent(original.eid()).votes().get(BOB)); // not marked
        assertEquals(ContributeController.MAX_PROPOSALS + 1, everything().size());
    }

    // ---------- updateEvent: any kind ----------

    @Test
    void changingAnUnknownIdIsRejected() {
        assertThrows(NoSuchElementException.class,
                () -> controller.updateEvent(ALICE, new EventID(999), Course.MATH253, "Study", inPerson("IKB 3F")));
    }

    @Test
    void updateRejectsNullArguments() throws Exception {
        EventID id = addSession(ALICE, "Study").eid();
        TypeField details = inPerson("IKB 3F");

        assertThrows(NullPointerException.class, () -> controller.updateEvent(null, id, Course.MATH253, "S", details));
        assertThrows(NullPointerException.class, () -> controller.updateEvent(ALICE, null, Course.MATH253, "S", details));
        assertThrows(NullPointerException.class, () -> controller.updateEvent(ALICE, id, null, "S", details));
        assertThrows(NullPointerException.class, () -> controller.updateEvent(ALICE, id, Course.MATH253, null, details));
        assertThrows(NullPointerException.class, () -> controller.updateEvent(ALICE, id, Course.MATH253, "S", null));
    }

    // ---------- deleteEvent ----------

    @Test
    void creatorCanDeleteTheirSession() throws Exception {
        Event session = addSession(ALICE, "Study");
        model.addVote(BOB, session.eid(), Vote.UPVOTE);

        Event deleted = controller.deleteEvent(ALICE, session.eid());

        assertEquals(session.eid(), deleted.eid());
        assertEquals("Study", deleted.name());
        assertTrue(deleted.deleted());
        assertTrue(model.getEvent(session.eid()).deleted());
        assertEquals(List.of(), everything());
    }

    @Test
    void deletingTwiceIsRejected() throws Exception {
        Event session = addSession(ALICE, "Study");
        controller.deleteEvent(ALICE, session.eid());

        assertThrows(EventDeletedException.class, () -> controller.deleteEvent(ALICE, session.eid()));
    }

    @Test
    void otherUserCannotDeleteASession() throws Exception {
        Event session = addSession(ALICE, "Study");

        assertThrows(NotCreatorException.class, () -> controller.deleteEvent(BOB, session.eid()));
        assertFalse(model.getEvent(session.eid()).deleted());
    }

    @Test
    void deadlinesAndExamsCannotBeDeleted() throws Exception {
        Event deadline = addDeadline(ALICE, "MP1");
        Event exam = model.addEvent(ALICE, Course.CPEN221, "Final", new TypeField.Exam(T10, T12, "HEBB 100"));

        for (Event event : List.of(deadline, exam)) {
            assertThrows(IllegalArgumentException.class, () -> controller.deleteEvent(ALICE, event.eid()));
            assertFalse(model.getEvent(event.eid()).deleted());
        }
    }

    @Test
    void deletingAnUnknownIdIsRejected() {
        assertThrows(NoSuchElementException.class, () -> controller.deleteEvent(ALICE, new EventID(999)));
    }

    @Test
    void deleteRejectsNullArguments() throws Exception {
        EventID id = addSession(ALICE, "Study").eid();

        assertThrows(NullPointerException.class, () -> controller.deleteEvent(null, id));
        assertThrows(NullPointerException.class, () -> controller.deleteEvent(ALICE, null));
    }

    // ---------- concurrency ----------

    @Test
    void concurrentDeletesDeleteExactlyOnce() throws Exception {
        Event session = addSession(ALICE, "Study");

        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Event>> results = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            results.add(pool.submit(() -> controller.deleteEvent(ALICE, session.eid())));
        }
        int succeeded = 0;
        for (Future<Event> result : results) {
            try {
                result.get();
                succeeded++;
            } catch (ExecutionException e) {
                // Every other call must see the session as already deleted, not fail some other way.
                assertTrue(e.getCause() instanceof EventDeletedException, e.getCause().toString());
            }
        }
        pool.shutdown();

        assertEquals(1, succeeded);
        assertTrue(model.getEvent(session.eid()).deleted());
    }

    @Test
    void concurrentChangesToASessionAllSucceedAndOneIsKept() throws Exception {
        Event session = addSession(ALICE, "Study");

        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Contribution>> results = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            String name = "Study " + i;
            names.add(name);
            results.add(pool.submit(() -> controller.updateEvent(ALICE, session.eid(), Course.MATH253, name,
                    inPerson("IKB 3F"))));
        }
        for (Future<Contribution> result : results) {
            result.get(); // get() rethrows anything a thread threw
        }
        pool.shutdown();

        Event read = model.getEvent(session.eid());
        assertTrue(names.contains(read.name())); // the last change to commit wins
        assertEquals(session.votes(), read.votes());
        assertFalse(read.deleted());
        assertEquals(1, everything().size());
    }

    @Test
    void concurrentCorrectionsOfOneDeadline() throws Exception {
        Event original = addDeadline(ALICE, "MP1");

        // Ten users submit the same correction at once. Whichever runs first creates the
        // corrected event and marks the original (1 endorsement, 1 mark: it stays). The
        // second endorses the corrected event and marks the original again, which deletes
        // it. Everyone after that finds the original deleted.
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Contribution>> results = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            UserID user = new UserID(new UUID(0, 100 + i));
            results.add(pool.submit(() -> controller.updateEvent(user, original.eid(), Course.CPEN221, "MP1",
                    deadline(T12))));
        }
        int succeeded = 0;
        int created = 0;
        for (Future<Contribution> result : results) {
            try {
                if (result.get().created()) {
                    created++;
                }
                succeeded++;
            } catch (ExecutionException e) {
                assertTrue(e.getCause() instanceof EventDeletedException, e.getCause().toString());
            }
        }
        pool.shutdown();

        assertEquals(2, succeeded);
        assertEquals(1, created);
        assertTrue(model.getEvent(original.eid()).deleted());
        List<Event> left = everything();
        assertEquals(1, left.size());
        assertEquals(deadline(T12), left.get(0).typeField());
        assertEquals(2, left.get(0).score()); // its creator and the second user
    }
}
