package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests GetController.getEvent against a real SQLite file.
 *
 * Testing strategy (each line partitions the inputs or state; every part is covered):
 *   eid:            null; an id no event has had; an existing id; one of several stored ids
 *   kind of event:  deadline; exam; online study session; in-person study session
 *   event state:    live with only the creator's vote; live with other votes; deleted with
 *                   deleteEvent; deleted by votes
 *   returned event: a snapshot (unchanged by later votes)
 *   concurrency:    many threads calling at once
 */
class GetControllerTest {

    private static final UserID ALICE = new UserID(new UUID(0, 1));
    private static final UserID BOB = new UserID(new UUID(0, 2));
    private static final UserID CAROL = new UserID(new UUID(0, 3));

    private static final Instant T10 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant T12 = Instant.parse("2026-12-01T12:00:00Z");

    @TempDir
    Path tempDir;

    private SharedCalendarModel model;
    private GetController controller;

    @BeforeEach
    void setUp() throws SQLException {
        // A brand-new database for every test, so no test can see another test's data.
        model = new SharedCalendarModel(Database.open(tempDir.resolve("test.db").toString()));
        controller = new GetController(model);
    }

    // ---------- helpers ----------

    private Event addDeadline(String name) throws SQLException {
        return model.addEvent(ALICE, Course.CPEN221, name, new TypeField.Deadline(T10, null));
    }

    // ---------- eid ----------

    @Test
    void nullIdIsRejected() {
        assertThrows(NullPointerException.class, () -> controller.getEvent(null));
    }

    @Test
    void unknownIdThrows() {
        assertThrows(NoSuchElementException.class, () -> controller.getEvent(new EventID(999)));
    }

    @Test
    void unknownIdThrowsEvenWhenOtherEventsExist() throws SQLException {
        Event stored = addDeadline("MP1");
        assertThrows(NoSuchElementException.class,
                () -> controller.getEvent(new EventID(stored.eid().eid() + 1)));
    }

    @Test
    void eachIdGivesItsOwnEvent() throws SQLException {
        Event first = addDeadline("MP1");
        Event second = addDeadline("MP2");

        assertEquals("MP1", controller.getEvent(first.eid()).name());
        assertEquals("MP2", controller.getEvent(second.eid()).name());
    }

    // ---------- kind of event ----------

    @Test
    void everyKindOfEventIsReturnedWithItsDetails() throws SQLException {
        List<TypeField> kinds = List.of(
                new TypeField.Deadline(T10, URI.create("https://canvas.ubc.ca/courses/1")),
                new TypeField.Exam(T10, T12, "HEBB 100"),
                new TypeField.OnlineStudySession(T10, null, URI.create("https://ubc.zoom.us/j/1")),
                new TypeField.InPersonStudySession(T10, T12, "IKB 3F"));

        int n = 0;
        for (TypeField details : kinds) {
            String name = "Event " + n++; // different names, so none counts as a duplicate
            Event stored = model.addEvent(ALICE, Course.MATH253, name, details);

            Event read = controller.getEvent(stored.eid());

            assertNotNull(read);
            assertEquals(stored.eid(), read.eid());
            assertEquals(name, read.name());
            assertEquals(Course.MATH253, read.course());
            assertEquals(ALICE, read.creator());
            assertEquals(details, read.typeField());
            assertFalse(read.deleted());
        }
    }

    // ---------- event state ----------

    @Test
    void newEventHasOnlyTheCreatorsEndorsement() throws SQLException {
        Event stored = addDeadline("MP1");

        Event read = controller.getEvent(stored.eid());

        assertEquals(1, read.score());
        assertEquals(1, read.votes().size());
        assertEquals(Vote.UPVOTE, read.votes().get(ALICE));
    }

    @Test
    void returnedEventIncludesOtherUsersVotes() throws Exception {
        Event stored = addDeadline("MP1");
        model.addVote(BOB, stored.eid(), Vote.UPVOTE);
        model.addVote(CAROL, stored.eid(), Vote.DOWNVOTE);

        Event read = controller.getEvent(stored.eid());

        assertEquals(1, read.score()); // 2 endorsements, 1 mark
        assertEquals(Vote.UPVOTE, read.votes().get(BOB));
        assertEquals(Vote.DOWNVOTE, read.votes().get(CAROL));
    }

    @Test
    void eventDeletedWithDeleteEventIsReturnedMarkedDeleted() throws Exception {
        // deleteEvent only deletes study sessions, and only for their creator (#20).
        Event stored = model.addEvent(ALICE, Course.MATH253, "Study",
                new TypeField.InPersonStudySession(T10, T12, "IKB 3F"));
        model.deleteEvent(ALICE, stored.eid());

        Event read = controller.getEvent(stored.eid());

        assertNotNull(read); // not null, so the route can answer 410 rather than 404
        assertEquals("Study", read.name());
        assertTrue(read.deleted());
        assertFalse(read.confirmed());
    }

    @Test
    void eventDeletedByVotesIsReturnedMarkedDeleted() throws Exception {
        Event stored = addDeadline("MP1");
        model.addVote(BOB, stored.eid(), Vote.DOWNVOTE);
        model.addVote(CAROL, stored.eid(), Vote.DOWNVOTE); // 1 endorsement, 2 marks

        Event read = controller.getEvent(stored.eid());

        assertNotNull(read);
        assertTrue(read.deleted());
        assertEquals(3, read.votes().size());
    }

    // ---------- returned event ----------

    @Test
    void returnedEventIsASnapshot() throws Exception {
        Event stored = addDeadline("MP1");
        Event before = controller.getEvent(stored.eid());

        model.addVote(BOB, stored.eid(), Vote.UPVOTE);

        assertEquals(1, before.score());                          // unchanged
        assertEquals(2, controller.getEvent(stored.eid()).score()); // a new call sees the vote
    }

    // ---------- concurrency ----------

    @Test
    void concurrentCallsAllReturnTheEvent() throws Exception {
        Event stored = addDeadline("MP1");

        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Event>> results = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            results.add(pool.submit(() -> controller.getEvent(stored.eid())));
        }
        for (Future<Event> result : results) {
            Event read = result.get(); // get() rethrows anything a thread threw
            assertEquals(stored.eid(), read.eid());
            assertEquals("MP1", read.name());
        }
        pool.shutdown();
    }
}
