package ca.ubc.gdaay;

import java.util.UUID;
import java.net.URI;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests ContributeController.addEvent and replaceEvent against a real SQLite file.
 *
 * Testing strategy (each line partitions the inputs or state; every part is covered):
 *   arguments:      each argument null; each of the 4 kinds of TypeField
 *   name:           1 and 35 characters (allowed) vs empty and 36 (rejected)
 *   location/link:  empty (rejected) vs 1 character (allowed) vs missing (allowed where
 *                   optional: exam location, deadline link); an empty link is rejected;
 *                   at the cap (allowed) vs one over (rejected), for in-person sessions,
 *                   exams, online sessions and deadlines
 *   session:        exactly at SESSION_START (allowed) vs just before (rejected); just
 *                   before SESSION_END (allowed) vs exactly at it (rejected); an end time
 *                   outside the session while the start time is inside
 *   duplicates:     same submission by another user; names differing only in case,
 *                   spaces or punctuation; near-miss (different time); duplicate of a
 *                   deleted event
 *   rate limit:     20 proposals (allowed) vs 21st (rejected); other users unaffected;
 *                   window expiry at exactly 10 minutes vs just under; rejected
 *                   submissions don't count; duplicates do count; concurrent proposals
 *   rejection:      nothing is stored when a submission is rejected
 *   replaceEvent:   counts toward the rate limit; blocked at the limit (original not
 *                   marked); rejected replacements don't count; a time outside the session
 *                   is rejected. What a replacement does to the events is tested in
 *                   SharedCalendarModelTest and UpdateControllerTest.
 */
class ContributeControllerTest {

    private static final UserID ALICE = new UserID(new UUID(0, 1));
    private static final UserID BOB = new UserID(new UUID(0, 2));

    /** Inside the current academic session. */
    private static final Instant NOV_20 = Instant.parse("2026-11-21T06:59:00Z");
    private static final Instant NOV_21 = Instant.parse("2026-11-22T06:59:00Z");
    /** "Now" for the rate limit. */
    private static final Instant NOW = Instant.parse("2026-11-16T12:00:00Z");

    /** A clock tests can move forward, so the rate limit can be tested without waiting. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            now = start;
        }

        synchronized void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public synchronized Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }
    }

    @TempDir
    Path tempDir;

    private SharedCalendarModel model;
    private MutableClock clock;
    private ContributeController controller;

    @BeforeEach
    void setUp() throws SQLException {
        // A brand-new database for every test, so no test can see another test's data.
        model = new SharedCalendarModel(Database.open(tempDir.resolve("test.db").toString()));
        clock = new MutableClock(NOW);
        controller = new ContributeController(model, clock);
    }

    // ---------- helpers ----------

    private static URI url(String text) {
        return URI.create(text);
    }

    /** A link of exactly {@code length} characters. */
    private static URI linkOfLength(int length) {
        String prefix = "https://example.com/";
        return url(prefix + "a".repeat(length - prefix.length()));
    }

    private static TypeField deadline(Instant due) {
        return new TypeField.Deadline(due, null);
    }

    private Event propose(UserID who, String name) throws SQLException {
        return controller.addEvent(who, Course.CPEN221, name, deadline(NOV_20)).event();
    }

    /** All non-deleted events in the database. */
    private List<Event> storedEvents() throws SQLException {
        return model.returnFilteredEvents(Course.values(), Instant.MAX, Instant.MIN);
    }

    /** Makes {@code n} accepted proposals by {@code who}, each a new event. */
    private void proposeMany(UserID who, int n, String prefix) throws SQLException {
        for (int i = 0; i < n; i++) {
            propose(who, prefix + i);
        }
    }

    // ---------- arguments ----------

    @Test
    void nullArgumentsAreRejected() {
        TypeField tf = deadline(NOV_20);
        assertThrows(NullPointerException.class, () -> controller.addEvent(null, Course.CPEN221, "MP1", tf));
        assertThrows(NullPointerException.class, () -> controller.addEvent(ALICE, null, "MP1", tf));
        assertThrows(NullPointerException.class, () -> controller.addEvent(ALICE, Course.CPEN221, null, tf));
        assertThrows(NullPointerException.class, () -> controller.addEvent(ALICE, Course.CPEN221, "MP1", null));
    }

    @Test
    void rejectedNullArgumentsStoreNothing() throws SQLException {
        assertThrows(NullPointerException.class,
                () -> controller.addEvent(ALICE, Course.CPEN221, null, deadline(NOV_20)));
        assertEquals(0, storedEvents().size());
    }

    @Test
    void eachKindOfEventIsStored() throws Exception {
        List<TypeField> kinds = List.of(
                deadline(NOV_20),
                new TypeField.Exam(NOV_20, NOV_21, "DMP 110"),
                new TypeField.OnlineStudySession(NOV_20, NOV_21, url("https://zoom.us/j/1")),
                new TypeField.InPersonStudySession(NOV_20, null, "IKB"));
        for (TypeField tf : kinds) {
            Event e = controller.addEvent(ALICE, Course.CPEN221, "Event", tf).event();
            assertEquals(tf, e.typeField());
            assertEquals(e.typeField(), model.getEvent(e.eid()).typeField());
        }
        assertEquals(kinds.size(), storedEvents().size());
    }

    @Test
    void newEventIsStoredWithCreatorsUpvote() throws SQLException {
        Event e = propose(ALICE, "MP1");
        assertEquals(ALICE, e.creator());
        assertEquals(Course.CPEN221, e.course());
        assertEquals("MP1", e.name());
        assertEquals(Map.of(ALICE, Vote.UPVOTE), e.votes());
        assertEquals(1, e.score());
        assertEquals(e.eid(), model.getEvent(e.eid()).eid());
    }

    @Test
    void newEventsGetDifferentIds() throws SQLException {
        assertNotEquals(propose(ALICE, "MP1").eid(), propose(ALICE, "MP2").eid());
    }

    // ---------- name, location and link ----------

    @Test
    void nameLengthBoundaries() throws SQLException {
        assertDoesNotThrow(() -> propose(ALICE, "a"));
        assertDoesNotThrow(() -> propose(ALICE, "b".repeat(Event.MAX_NAME_LENGTH)));
        assertThrows(IllegalArgumentException.class, () -> propose(ALICE, ""));
        assertThrows(IllegalArgumentException.class,
                () -> propose(ALICE, "c".repeat(Event.MAX_NAME_LENGTH + 1)));
        assertEquals(2, storedEvents().size());   // only the two valid ones
    }

    @Test
    void inPersonLocationLengthBoundaries() {
        assertDoesNotThrow(() -> controller.addEvent(ALICE, Course.CPEN221, "A",
                new TypeField.InPersonStudySession(NOV_20, null, "x".repeat(Event.MAX_LOCATION_LENGTH))));
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221, "B",
                new TypeField.InPersonStudySession(NOV_20, null, "x".repeat(Event.MAX_LOCATION_LENGTH + 1))));
    }

    @Test
    void examLocationLengthBoundaries() {
        assertDoesNotThrow(() -> controller.addEvent(ALICE, Course.CPEN221, "A",
                new TypeField.Exam(NOV_20, null, "x".repeat(Event.MAX_LOCATION_LENGTH))));
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221, "B",
                new TypeField.Exam(NOV_20, null, "x".repeat(Event.MAX_LOCATION_LENGTH + 1))));
    }

    @Test
    void emptyInPersonLocationIsRejected() throws SQLException {
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221,
                "Study", new TypeField.InPersonStudySession(NOV_20, null, "")));
        assertEquals(0, storedEvents().size());
    }

    @Test
    void oneCharacterInPersonLocationIsAllowed() {
        assertDoesNotThrow(() -> controller.addEvent(ALICE, Course.CPEN221, "Study",
                new TypeField.InPersonStudySession(NOV_20, null, "x")));
    }

    @Test
    void emptyExamLocationIsRejected() throws SQLException {
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221,
                "Midterm", new TypeField.Exam(NOV_20, null, "")));
        assertEquals(0, storedEvents().size());
    }

    @Test
    void oneCharacterExamLocationIsAllowed() {
        assertDoesNotThrow(() -> controller.addEvent(ALICE, Course.CPEN221, "Midterm",
                new TypeField.Exam(NOV_20, null, "x")));
    }

    @Test
    void missingExamLocationIsAllowed() throws SQLException {
        // An exam's location is optional: null means "no location", unlike "".
        Event e = controller.addEvent(ALICE, Course.CPEN221, "Midterm",
                new TypeField.Exam(NOV_20, null, null)).event();
        assertEquals(null, ((TypeField.Exam) model.getEvent(e.eid()).typeField()).location());
    }

    @Test
    void missingDeadlineLinkIsAllowed() throws SQLException {
        // A deadline's link is optional.
        Event e = controller.addEvent(ALICE, Course.CPEN221, "MP1", new TypeField.Deadline(NOV_20, null)).event();
        assertEquals(null, ((TypeField.Deadline) model.getEvent(e.eid()).typeField()).link());
    }

    @Test
    void emptyLinkIsRejected() throws SQLException {
        // URI.create("") succeeds, but it is not an absolute http(s) link.
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE,
                Course.CPEN221, "Review", new TypeField.OnlineStudySession(NOV_20, null, url(""))));
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE,
                Course.CPEN221, "MP1", new TypeField.Deadline(NOV_20, url(""))));
        assertEquals(0, storedEvents().size());
    }

    @Test
    void onlineLinkLengthBoundaries() {
        assertDoesNotThrow(() -> controller.addEvent(ALICE, Course.CPEN221, "A",
                new TypeField.OnlineStudySession(NOV_20, null, linkOfLength(Event.MAX_LINK_LENGTH))));
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221, "B",
                new TypeField.OnlineStudySession(NOV_20, null, linkOfLength(Event.MAX_LINK_LENGTH + 1))));
    }

    @Test
    void deadlineLinkLengthBoundaries() {
        assertDoesNotThrow(() -> controller.addEvent(ALICE, Course.CPEN221, "A",
                new TypeField.Deadline(NOV_20, linkOfLength(Event.MAX_LINK_LENGTH))));
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221, "B",
                new TypeField.Deadline(NOV_20, linkOfLength(Event.MAX_LINK_LENGTH + 1))));
    }

    // ---------- academic session ----------

    @Test
    void sessionStartIsInclusive() {
        assertDoesNotThrow(() -> controller.addEvent(ALICE, Course.CPEN221, "First day",
                deadline(ContributeController.SESSION_START)));
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221,
                "Too early", deadline(ContributeController.SESSION_START.minusSeconds(1))));
    }

    @Test
    void sessionEndIsExclusive() {
        assertDoesNotThrow(() -> controller.addEvent(ALICE, Course.CPEN221, "Last second",
                deadline(ContributeController.SESSION_END.minusSeconds(1))));
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221,
                "Too late", deadline(ContributeController.SESSION_END)));
    }

    @Test
    void endTimeOutsideSessionIsRejected() throws SQLException {
        Instant start = ContributeController.SESSION_END.minusSeconds(3600);
        Instant end = ContributeController.SESSION_END.plusSeconds(3600);
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221,
                "Exam", new TypeField.Exam(start, end, "DMP 110")));
        assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE, Course.CPEN221,
                "Review", new TypeField.InPersonStudySession(start, end, "IKB")));
        assertEquals(0, storedEvents().size());
    }

    // ---------- duplicates ----------

    @Test
    void newEventIsReportedAsCreated() throws SQLException {
        Contribution c = controller.addEvent(ALICE, Course.CPEN221, "MP1", deadline(NOV_20));
        assertTrue(c.created());
        assertEquals("MP1", c.event().name());
    }

    @Test
    void duplicateByAnotherUserIsReportedAsNotCreated() throws SQLException {
        Event original = propose(ALICE, "MP1");
        Contribution c = controller.addEvent(BOB, Course.CPEN221, "MP1", deadline(NOV_20));
        assertFalse(c.created());
        assertEquals(original.eid(), c.event().eid());
        assertEquals(Vote.UPVOTE, c.event().votes().get(BOB));
    }

    @Test
    void resubmittingYourOwnEventIsReportedAsNotCreated() throws SQLException {
        Event original = propose(ALICE, "MP1");
        Contribution c = controller.addEvent(ALICE, Course.CPEN221, "mp-1", deadline(NOV_20));
        assertFalse(c.created());
        assertEquals(original.eid(), c.event().eid());
        assertEquals(Map.of(ALICE, Vote.UPVOTE), c.event().votes());   // not counted twice
    }

    @Test
    void resubmittingADeletedEventIsReportedAsCreated() throws Exception {
        Event old = propose(ALICE, "MP1");
        // Two marks outnumber the creator's endorsement, so the event is deleted (#40).
        model.addVote(new UserID(new UUID(0, 901)), old.eid(), Vote.DOWNVOTE);
        model.addVote(new UserID(new UUID(0, 902)), old.eid(), Vote.DOWNVOTE);
        Contribution c = controller.addEvent(BOB, Course.CPEN221, "MP1", deadline(NOV_20));
        assertTrue(c.created());
        assertNotEquals(old.eid(), c.event().eid());
    }

    @Test
    void concurrentIdenticalSubmissionsReportExactlyOneCreated() throws Exception {
        int users = 10;
        ExecutorService pool = Executors.newFixedThreadPool(users);
        try {
            List<Future<Contribution>> results = new ArrayList<>();
            for (int i = 0; i < users; i++) {
                UserID who = new UserID(new UUID(0, 100 + i));
                results.add(pool.submit(() -> controller.addEvent(who, Course.CPEN221, "MP1", deadline(NOV_20))));
            }
            int created = 0;
            for (Future<Contribution> result : results) {
                if (result.get().created()) {
                    created++;
                }
            }
            assertEquals(1, created);
            assertEquals(1, storedEvents().size());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void duplicateIsEndorsedInsteadOfStored() throws SQLException {
        Event original = propose(ALICE, "MP1");
        Event again = propose(BOB, "MP1");
        assertEquals(original.eid(), again.eid());
        assertEquals(Map.of(ALICE, Vote.UPVOTE, BOB, Vote.UPVOTE), again.votes());
        assertEquals(1, storedEvents().size());
    }

    @Test
    void namesDifferingInCaseSpacesOrPunctuationAreDuplicates() throws SQLException {
        Event original = propose(ALICE, "Midterm Review");
        assertEquals(original.eid(), propose(BOB, "midterm-review!").eid());
        assertEquals(1, storedEvents().size());
    }

    @Test
    void sameSubmissionAtDifferentTimeIsNotADuplicate() throws SQLException {
        Event a = controller.addEvent(ALICE, Course.CPEN221, "MP1", deadline(NOV_20)).event();
        Event b = controller.addEvent(BOB, Course.CPEN221, "MP1", deadline(NOV_21)).event();
        assertNotEquals(a.eid(), b.eid());
        assertEquals(2, storedEvents().size());
    }

    @Test
    void duplicateOfDeletedEventCreatesNewEvent() throws Exception {
        Event old = propose(ALICE, "MP1");
        // Two marks outnumber the creator's endorsement, so the event is deleted (#40).
        model.addVote(new UserID(new UUID(0, 901)), old.eid(), Vote.DOWNVOTE);
        model.addVote(new UserID(new UUID(0, 902)), old.eid(), Vote.DOWNVOTE);
        Event fresh = propose(BOB, "MP1");
        assertNotEquals(old.eid(), fresh.eid());
        assertEquals(BOB, fresh.creator());
    }

    // ---------- replaceEvent ----------

    @Test
    void replacementsCountTowardTheRateLimit() throws Exception {
        Event original = propose(BOB, "MP1");
        for (int i = 0; i < ContributeController.MAX_PROPOSALS; i++) {
            controller.replaceEvent(ALICE, original.eid(), Course.CPEN221, "MP1 v" + i, deadline(NOV_21));
        }
        assertThrows(IllegalStateException.class, () -> propose(ALICE, "One too many"));
    }

    @Test
    void replacementAtTheRateLimitIsRejectedAndMarksNothing() throws Exception {
        Event original = propose(BOB, "MP1");
        proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "E");

        assertThrows(IllegalStateException.class, () -> controller.replaceEvent(ALICE, original.eid(),
                Course.CPEN221, "MP1 fixed", deadline(NOV_21)));

        assertEquals(1, model.getEvent(original.eid()).votes().size()); // only Bob's endorsement
        assertEquals(ContributeController.MAX_PROPOSALS + 1, storedEvents().size());
    }

    @Test
    void rejectedReplacementsDoNotCount() throws Exception {
        Event original = propose(BOB, "MP1");
        for (int i = 0; i < ContributeController.MAX_PROPOSALS; i++) {
            assertThrows(java.util.NoSuchElementException.class, () -> controller.replaceEvent(ALICE,
                    new EventID(999), Course.CPEN221, "MP1", deadline(NOV_21)));
            assertThrows(IllegalArgumentException.class, () -> controller.replaceEvent(ALICE,
                    original.eid(), Course.CPEN221, "", deadline(NOV_21)));
        }
        assertDoesNotThrow(() -> proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "E"));
    }

    @Test
    void replacementOutsideTheSessionIsRejected() throws Exception {
        Event original = propose(BOB, "MP1");

        assertThrows(IllegalArgumentException.class, () -> controller.replaceEvent(ALICE, original.eid(),
                Course.CPEN221, "MP1", deadline(ContributeController.SESSION_END)));

        assertEquals(1, storedEvents().size());
        assertEquals(1, model.getEvent(original.eid()).votes().size());
    }

    // ---------- rate limit ----------

    @Test
    void twentyProposalsAreAllowedAndTheTwentyFirstIsRejected() throws SQLException {
        proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "E");
        assertThrows(IllegalStateException.class, () -> propose(ALICE, "One too many"));
        assertEquals(ContributeController.MAX_PROPOSALS, storedEvents().size());
    }

    @Test
    void rateLimitIsPerUser() throws SQLException {
        proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "A");
        assertDoesNotThrow(() -> propose(BOB, "Bob's event"));
    }

    @Test
    void proposalsExactlyTenMinutesOldNoLongerCount() throws SQLException {
        proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "E");
        clock.advance(Duration.ofMinutes(ContributeController.RATE_WINDOW_MINUTES));
        assertDoesNotThrow(() -> propose(ALICE, "New window"));
    }

    @Test
    void proposalsJustUnderTenMinutesOldStillCount() throws SQLException {
        proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "E");
        clock.advance(Duration.ofMinutes(ContributeController.RATE_WINDOW_MINUTES).minusSeconds(1));
        assertThrows(IllegalStateException.class, () -> propose(ALICE, "Too soon"));
    }

    @Test
    void windowIsRolling() throws SQLException {
        // 10 proposals now, 10 more 5 minutes later.
        proposeMany(ALICE, 10, "First");
        clock.advance(Duration.ofMinutes(5));
        proposeMany(ALICE, 10, "Second");
        assertThrows(IllegalStateException.class, () -> propose(ALICE, "Blocked"));

        // 10 minutes after the first batch, only the first batch has expired.
        clock.advance(Duration.ofMinutes(5));
        proposeMany(ALICE, 10, "Third");
        assertThrows(IllegalStateException.class, () -> propose(ALICE, "Blocked again"));
    }

    @Test
    void rejectedSubmissionsDoNotCount() throws SQLException {
        for (int i = 0; i < ContributeController.MAX_PROPOSALS; i++) {
            assertThrows(IllegalArgumentException.class, () -> propose(ALICE, ""));   // invalid name
            assertThrows(IllegalArgumentException.class, () -> controller.addEvent(ALICE,
                    Course.CPEN221, "Too early", deadline(ContributeController.SESSION_START.minusSeconds(1))));
        }
        assertDoesNotThrow(() -> proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "E"));
    }

    @Test
    void rateLimitRejectionDoesNotCountEither() throws SQLException {
        proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "E");
        for (int i = 0; i < 5; i++) {
            assertThrows(IllegalStateException.class, () -> propose(ALICE, "Blocked"));
        }
        // Once the first 20 expire, a full 20 are allowed again.
        clock.advance(Duration.ofMinutes(ContributeController.RATE_WINDOW_MINUTES));
        assertDoesNotThrow(() -> proposeMany(ALICE, ContributeController.MAX_PROPOSALS, "F"));
    }

    @Test
    void duplicatesCountTowardTheLimit() throws SQLException {
        propose(ALICE, "Shared");
        for (int i = 0; i < ContributeController.MAX_PROPOSALS; i++) {
            propose(BOB, "Shared");   // every one is a duplicate endorsement
        }
        assertThrows(IllegalStateException.class, () -> propose(BOB, "Something new"));
        assertEquals(1, storedEvents().size());
    }

    @Test
    void concurrentProposalsRespectTheLimit() throws Exception {
        int attempts = ContributeController.MAX_PROPOSALS * 2;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Event>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                String name = "E" + i;
                Callable<Event> task = () -> propose(ALICE, name);
                results.add(pool.submit(task));
            }
            int accepted = 0;
            int limited = 0;
            for (Future<Event> result : results) {
                try {
                    result.get();
                    accepted++;
                } catch (ExecutionException e) {
                    assertEquals(IllegalStateException.class, e.getCause().getClass());
                    limited++;
                }
            }
            assertEquals(ContributeController.MAX_PROPOSALS, accepted);
            assertEquals(attempts - ContributeController.MAX_PROPOSALS, limited);
            assertEquals(ContributeController.MAX_PROPOSALS, storedEvents().size());
        } finally {
            pool.shutdownNow();
        }
    }
}
