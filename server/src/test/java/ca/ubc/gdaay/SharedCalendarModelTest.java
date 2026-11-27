package ca.ubc.gdaay;

import java.net.URI;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests SharedCalendarModel against a real SQLite file.
 *
 * Testing strategy (each line partitions a method's inputs; every part is covered):
 *   addEvent:             each of the 4 kinds of TypeField; name of 35 characters (the
 *                         maximum) vs 36 (too long); a null argument; a new event vs a
 *                         duplicate of a live event (same submission, and names differing
 *                         only in case, spaces or punctuation) vs a near-miss (different
 *                         time) vs a duplicate of a deleted event; duplicate submitted by
 *                         another user vs by the same user; concurrent submissions
 *   getEvent:             existing id; unknown id; deleted id (returned, marked deleted)
 *   returnFilteredEvents: event in vs not in a selected course; event exactly at afterDate
 *                         (included) vs exactly at beforeDate (excluded); no courses
 *                         selected; several events (sorted by time); deleted event
 *   deleteEvent:          live event; already deleted; unknown id
 *   updateEvent:          live event; change to another kind of event; unknown id;
 *                         deleted id; invalid new name
 *   addVote:              UPVOTE vs DOWNVOTE vs REMOVE; a first vote vs changing a vote vs
 *                         repeating it vs removing with no earlier vote; deadline vs study
 *                         session; marks fewer than / equal to / more than endorsements;
 *                         enough endorsements to confirm, then a mark; the creator removing
 *                         their own endorsement; unknown id; event deleted by votes vs by
 *                         deleteEvent; a null argument; concurrent votes and marks
 *   persistence:          a new model on the same file sees earlier data
 *
 * Not tested yet (later milestones): creator-only and study-session-only rules for
 * updateEvent and deleteEvent (week 3, needs cookies).
 */
class SharedCalendarModelTest {

    private static final UserID ALICE = new UserID(1);
    private static final UserID BOB = new UserID(2);
    private static final UserID CAROL = new UserID(3);
    private static final UserID DAVE = new UserID(4);

    // Times in UTC. Vancouver is UTC-7, so midnight Nov 1 there is 07:00 UTC.
    private static final Instant NOV_1 = Instant.parse("2026-11-01T07:00:00Z");
    private static final Instant NOV_20 = Instant.parse("2026-11-21T06:59:00Z"); // 11:59 pm Nov 20
    private static final Instant DEC_1 = Instant.parse("2026-12-01T07:00:00Z");

    @TempDir
    Path tempDir; // JUnit makes an empty folder for each test and deletes it afterwards

    private SharedCalendarModel model;

    @BeforeEach
    void setUp() throws SQLException {
        // A brand-new database for every test, so no test can see another test's data.
        model = new SharedCalendarModel(Database.open(tempDir.resolve("test.db").toString()));
    }

    // ---------- helpers ----------

    private static URI url(String text) {
        return URI.create(text);
    }

    /** Adds a deadline with no link. */
    private Event addDeadline(UserID who, String name, Course course, Instant due) throws SQLException {
        return model.addEvent(who, course, name, new TypeField.Deadline(due, null));
    }

    /** Every non-deleted event, in any course, at any time. */
    private List<Event> everything() throws SQLException {
        return model.returnFilteredEvents(Course.values(), Instant.MAX, Instant.MIN);
    }

    // ---------- addEvent and getEvent ----------

    @Test
    @DisplayName("every kind of event comes back from getEvent unchanged")
    void everyKindOfEventRoundTrips() throws Exception {
        List<TypeField> kinds = List.of(
                new TypeField.Deadline(NOV_20, url("https://canvas.ubc.ca/courses/1")),
                new TypeField.Exam(NOV_20, NOV_20.plusSeconds(90 * 60), "HEBB 100"),
                new TypeField.OnlineStudySession(NOV_20, null, url("https://ubc.zoom.us/j/1")),
                new TypeField.InPersonStudySession(NOV_20, NOV_20.plusSeconds(60 * 60), "IKB 3F"));

        int n = 0;
        for (TypeField details : kinds) {
            String name = "Event " + n++; // different names, so none counts as a duplicate
            Event added = model.addEvent(ALICE, Course.MATH253, name, details);
            Event read = model.getEvent(added.eid());

            assertNotNull(read);
            assertEquals(name, read.name());
            assertEquals(Course.MATH253, read.course());
            assertEquals(ALICE, read.creator());
            assertFalse(read.deleted());
            assertEquals(details.toString(), read.typeField().toString());
        }
    }

    @Test
    @DisplayName("#24 the creator's endorsement is stored and comes back on reload")
    void creatorEndorsementIsStored() throws SQLException {
        Event added = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        Event read = model.getEvent(added.eid());

        assertEquals(1, read.score());
        assertEquals(Vote.UPVOTE, read.votes().get(ALICE));
    }

    @Test
    @DisplayName("#49 two events get different ids")
    void eventsGetDistinctIds() throws SQLException {
        Event first = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        Event second = addDeadline(ALICE, "MP4", Course.CPEN221, NOV_20);
        assertNotEquals(first.eid(), second.eid());
    }

    @Test
    @DisplayName("#21 a name of exactly 35 characters is accepted")
    void nameOf35CharactersIsAccepted() throws SQLException {
        String longest = "x".repeat(35);
        Event added = addDeadline(ALICE, longest, Course.CPEN221, NOV_20);
        assertEquals(longest, model.getEvent(added.eid()).name());
    }

    @Test
    @DisplayName("#21 a name of 36 characters is rejected and nothing is stored")
    void nameOf36CharactersStoresNothing() throws SQLException {
        assertThrows(IllegalArgumentException.class,
                () -> addDeadline(ALICE, "x".repeat(36), Course.CPEN221, NOV_20));
        // The important half: the rollback removed the row, so loading still works.
        assertEquals(List.of(), everything());
    }

    @Test
    @DisplayName("a null argument throws NullPointerException")
    void nullArgumentThrows() {
        assertThrows(NullPointerException.class,
                () -> model.addEvent(null, Course.CPEN221, "MP3", new TypeField.Deadline(NOV_20, null)));
    }

    @Test
    @DisplayName("getEvent on an unknown id throws NoSuchElementException")
    void unknownIdThrows() {
        assertThrows(NoSuchElementException.class, () -> model.getEvent(new EventID(999)));
    }

    // ---------- duplicates (#18) ----------

    @Test
    @DisplayName("#18 the same submission from another user endorses the existing event")
    void duplicateFromAnotherUserEndorsesExisting() throws SQLException {
        Event original = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        Event result = addDeadline(BOB, "MP3", Course.CPEN221, NOV_20);

        assertEquals(original.eid(), result.eid());
        assertEquals(ALICE, result.creator());            // still Alice's event
        assertEquals(Vote.UPVOTE, result.votes().get(BOB)); // Bob now endorses it
        assertEquals(2, result.score());
        assertEquals(1, everything().size());              // no second event
    }

    @Test
    @DisplayName("#18 names differing only in case, spaces or punctuation are duplicates")
    void duplicateIgnoresCaseSpacesAndPunctuation() throws SQLException {
        Event original = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        assertEquals(original.eid(), addDeadline(BOB, "mp 3", Course.CPEN221, NOV_20).eid());
        assertEquals(original.eid(), addDeadline(new UserID(3), "M.P.3", Course.CPEN221, NOV_20).eid());
        assertEquals(1, everything().size());
    }

    @Test
    @DisplayName("#18 resubmitting your own event doesn't count your vote twice")
    void duplicateFromSameUserDoesNotDoubleCount() throws SQLException {
        addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        Event again = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        assertEquals(1, again.score());
        assertEquals(1, everything().size());
    }

    @Test
    @DisplayName("#18 the same name at a different time is a separate event")
    void differentTimeIsNotDuplicate() throws SQLException {
        Event first = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        Event second = addDeadline(BOB, "MP3", Course.CPEN221, NOV_20.plusSeconds(60));

        assertNotEquals(first.eid(), second.eid());
        assertEquals(2, everything().size());
    }

    @Test
    @DisplayName("#18 resubmitting a deleted event creates a new one")
    void duplicateOfDeletedEventCreatesNew() throws SQLException {
        Event original = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        model.deleteEvent(ALICE, original.eid());

        Event resubmitted = addDeadline(BOB, "MP3", Course.CPEN221, NOV_20);

        assertNotEquals(original.eid(), resubmitted.eid());
        assertEquals(BOB, resubmitted.creator());
        assertEquals(1, resubmitted.score());
    }

    // ---------- returnFilteredEvents ----------

    @Test
    @DisplayName("#13 only events in the selected courses come back")
    void filtersByCourse() throws SQLException {
        Event cpen = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        addDeadline(ALICE, "WW5", Course.MATH220, NOV_20);

        List<Event> result = model.returnFilteredEvents(new Course[] {Course.CPEN221}, DEC_1, NOV_1);

        assertEquals(1, result.size());
        assertEquals(cpen.eid(), result.get(0).eid());
    }

    @Test
    @DisplayName("an event exactly at afterDate is included; one exactly at beforeDate is not")
    void rangeIncludesStartAndExcludesEnd() throws SQLException {
        Event atStart = addDeadline(ALICE, "At Nov 1", Course.CPEN221, NOV_1);
        addDeadline(ALICE, "At Dec 1", Course.CPEN221, DEC_1);

        List<Event> november = model.returnFilteredEvents(Course.values(), DEC_1, NOV_1);

        assertEquals(1, november.size());
        assertEquals(atStart.eid(), november.get(0).eid());
    }

    @Test
    @DisplayName("no courses selected gives an empty list")
    void noCoursesGivesEmptyList() throws SQLException {
        addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        assertEquals(List.of(), model.returnFilteredEvents(new Course[0], DEC_1, NOV_1));
    }

    @Test
    @DisplayName("results are sorted by time, not by when they were added")
    void resultsAreSortedByTime() throws SQLException {
        Event later = addDeadline(ALICE, "Later", Course.CPEN221, NOV_20);
        Event earlier = addDeadline(ALICE, "Earlier", Course.CPEN221, NOV_1);

        List<Event> result = model.returnFilteredEvents(Course.values(), DEC_1, NOV_1);

        assertEquals(earlier.eid(), result.get(0).eid());
        assertEquals(later.eid(), result.get(1).eid());
    }

    @Test
    @DisplayName("loaded events include their votes")
    void filteredEventsIncludeVotes() throws SQLException {
        addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        addDeadline(BOB, "MP3", Course.CPEN221, NOV_20); // duplicate, so Bob endorses

        assertEquals(2, everything().get(0).score());
    }

    // ---------- deleteEvent ----------

    @Test
    @DisplayName("#16 a deleted event disappears, and deleting it again gives null")
    void deletedEventDisappears() throws SQLException {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        Event deleted = model.deleteEvent(BOB, event.eid());

        assertNotNull(deleted);
        assertEquals(event.eid(), deleted.eid());
        assertEquals("MP3", deleted.name());
        assertTrue(deleted.deleted());
        assertEquals(List.of(), everything());
        assertNull(model.deleteEvent(BOB, event.eid()));
    }

    @Test
    @DisplayName("getEvent still finds a deleted event, marked as deleted")
    void getEventReturnsDeletedEventMarkedDeleted() throws SQLException {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        model.deleteEvent(BOB, event.eid());

        Event read = model.getEvent(event.eid());

        assertNotNull(read); // so the route can answer 410 Gone, not 404 Not Found
        assertEquals(event.eid(), read.eid());
        assertEquals("MP3", read.name());
        assertTrue(read.deleted());
        assertFalse(read.confirmed());
    }

    @Test
    @DisplayName("deleting an unknown id gives null")
    void deletingUnknownIdGivesNull() throws SQLException {
        assertNull(model.deleteEvent(BOB, new EventID(999)));
    }

    // ---------- updateEvent ----------

    @Test
    @DisplayName("update changes the details but keeps the id, creator and votes")
    void updateChangesDetailsKeepsIdCreatorAndVotes() throws Exception {
        Event session = model.addEvent(ALICE, Course.MATH253, "Study",
                new TypeField.InPersonStudySession(NOV_20, null, "IKB 3F"));
        TypeField online = new TypeField.OnlineStudySession(NOV_20, null, url("https://ubc.zoom.us/j/1"));

        Event updated = model.updateEvent(BOB, session.eid(), Course.MATH253, "Study online", online);
        Event read = model.getEvent(session.eid());

        assertNotNull(updated);
        assertEquals(session.eid(), read.eid());
        assertEquals("Study online", read.name());
        assertEquals(ALICE, read.creator()); // Bob edited it, but Alice still created it
        assertEquals(1, read.score());       // Alice's endorsement survived the edit
        // The old location is gone: the event is now purely an online session.
        assertEquals(online.toString(), read.typeField().toString());
    }

    @Test
    @DisplayName("an invalid new name is rejected and the event is left unchanged")
    void updateWithInvalidNameChangesNothing() throws SQLException {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        assertThrows(IllegalArgumentException.class, () -> model.updateEvent(ALICE, event.eid(),
                Course.CPEN221, "x".repeat(36), new TypeField.Deadline(NOV_20, null)));

        assertEquals("MP3", model.getEvent(event.eid()).name());
    }

    @Test
    @DisplayName("updating an unknown or deleted event gives null")
    void updatingUnknownOrDeletedGivesNull() throws SQLException {
        TypeField details = new TypeField.Deadline(NOV_20, null);
        assertNull(model.updateEvent(ALICE, new EventID(999), Course.CPEN221, "MP3", details));

        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        model.deleteEvent(ALICE, event.eid());
        assertNull(model.updateEvent(ALICE, event.eid(), Course.CPEN221, "MP3 fixed", details));
    }

    // ---------- addVote ----------

    @Test
    @DisplayName("#26 an endorsement is stored and counted")
    void endorsementIsStoredAndCounted() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        VoteRecord record = model.addVote(BOB, event.eid(), Vote.UPVOTE);

        assertEquals(2, record.score()); // Alice's automatic endorsement plus Bob's
        assertEquals(Vote.UPVOTE, record.myVote());
        assertFalse(record.deleted());
        assertEquals(Vote.UPVOTE, model.getEvent(event.eid()).votes().get(BOB));
    }

    @Test
    @DisplayName("#30 a user's latest vote replaces their earlier one")
    void latestVoteReplacesEarlierVote() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        model.addVote(BOB, event.eid(), Vote.UPVOTE);
        VoteRecord record = model.addVote(BOB, event.eid(), Vote.DOWNVOTE);

        assertEquals(0, record.score()); // Alice +1, Bob -1
        Event read = model.getEvent(event.eid());
        assertEquals(Vote.DOWNVOTE, read.votes().get(BOB));
        assertEquals(2, read.votes().size());
    }

    @Test
    @DisplayName("voting the same way twice counts once")
    void repeatedVoteCountsOnce() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        model.addVote(BOB, event.eid(), Vote.UPVOTE);
        VoteRecord record = model.addVote(BOB, event.eid(), Vote.UPVOTE);

        assertEquals(2, record.score());
        assertFalse(record.changed());
        assertEquals(2, model.getEvent(event.eid()).votes().size());
    }

    @Test
    @DisplayName("REMOVE takes back a vote")
    void removeTakesBackVote() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        model.addVote(BOB, event.eid(), Vote.UPVOTE);

        VoteRecord record = model.addVote(BOB, event.eid(), Vote.REMOVE);

        assertEquals(1, record.score());
        assertEquals(Vote.REMOVE, record.myVote());
        assertFalse(model.getEvent(event.eid()).votes().containsKey(BOB));
    }

    @Test
    @DisplayName("REMOVE without an earlier vote changes nothing")
    void removeWithoutVoteChangesNothing() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        VoteRecord record = model.addVote(BOB, event.eid(), Vote.REMOVE);

        assertEquals(1, record.score());
        assertFalse(record.changed());
        assertEquals(1, model.getEvent(event.eid()).votes().size());
    }

    @Test
    @DisplayName("changed is true exactly when the user's vote is different from before")
    void changedReportsWhetherTheVoteChanged() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        assertTrue(model.addVote(BOB, event.eid(), Vote.UPVOTE).changed());    // none -> up
        assertFalse(model.addVote(BOB, event.eid(), Vote.UPVOTE).changed());   // up -> up
        assertTrue(model.addVote(BOB, event.eid(), Vote.DOWNVOTE).changed());  // up -> down
        assertTrue(model.addVote(BOB, event.eid(), Vote.REMOVE).changed());    // down -> none
        assertFalse(model.addVote(BOB, event.eid(), Vote.REMOVE).changed());   // none -> none
    }

    @Test
    @DisplayName("the creator can't vote on their own event in any way, and nothing changes")
    void creatorCannotVoteOnOwnEvent() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        for (Vote vote : Vote.values()) {   // UPVOTE, DOWNVOTE and REMOVE
            assertThrows(OwnEventVoteException.class, () -> model.addVote(ALICE, event.eid(), vote));
        }

        Event after = model.getEvent(event.eid());
        assertEquals(Map.of(ALICE, Vote.UPVOTE), after.votes()); // the automatic endorsement stays
        assertFalse(after.deleted());
    }

    @Test
    @DisplayName("other users can still vote on an event its creator can't")
    void othersCanVoteWhereCreatorCannot() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        assertThrows(OwnEventVoteException.class, () -> model.addVote(ALICE, event.eid(), Vote.UPVOTE));
        assertEquals(2, model.addVote(BOB, event.eid(), Vote.UPVOTE).score());
    }

    @Test
    @DisplayName("a deleted event reports EventDeletedException even to its creator")
    void deletedBeatsOwnEventForTheCreator() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        model.deleteEvent(ALICE, event.eid());
        assertThrows(EventDeletedException.class, () -> model.addVote(ALICE, event.eid(), Vote.UPVOTE));
    }

    @Test
    @DisplayName("#41 enough endorsements confirm an event, and a mark can take it away")
    void endorsementsConfirmAndAMarkUnconfirms() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        assertFalse(model.addVote(BOB, event.eid(), Vote.UPVOTE).confirmed());   // 2 to 0
        assertTrue(model.addVote(CAROL, event.eid(), Vote.UPVOTE).confirmed());  // 3 to 0
        assertTrue(model.getEvent(event.eid()).confirmed());
        assertFalse(model.addVote(DAVE, event.eid(), Vote.DOWNVOTE).confirmed()); // 3 to 1
    }

    @Test
    @DisplayName("#40 equal endorsements and marks don't delete the event")
    void equalMarksDoNotDelete() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        VoteRecord record = model.addVote(BOB, event.eid(), Vote.DOWNVOTE); // 1 to 1

        assertFalse(record.deleted());
        assertEquals(1, everything().size());
    }

    @Test
    @DisplayName("#40 more marks than endorsements deletes the event")
    void moreMarksDeletes() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        model.addVote(BOB, event.eid(), Vote.DOWNVOTE);

        VoteRecord record = model.addVote(CAROL, event.eid(), Vote.DOWNVOTE); // 1 to 2

        assertTrue(record.deleted());
        assertFalse(record.confirmed());
        assertTrue(model.getEvent(event.eid()).deleted());
        assertEquals(List.of(), everything());
    }

    @Test
    @DisplayName("#40 deletion is permanent: later votes are refused and change nothing")
    void votesOnDeletedEventAreRefused() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        model.addVote(BOB, event.eid(), Vote.DOWNVOTE);
        model.addVote(CAROL, event.eid(), Vote.DOWNVOTE); // deleted

        assertThrows(EventDeletedException.class,
                () -> model.addVote(DAVE, event.eid(), Vote.UPVOTE));
        assertThrows(EventDeletedException.class,
                () -> model.addVote(BOB, event.eid(), Vote.UPVOTE)); // changing their mind
        assertThrows(EventDeletedException.class,
                () -> model.addVote(BOB, event.eid(), Vote.REMOVE));

        Event read = model.getEvent(event.eid());
        assertTrue(read.deleted());
        assertEquals(3, read.votes().size());
        assertEquals(Vote.DOWNVOTE, read.votes().get(BOB));
    }

    @Test
    @DisplayName("voting on an event deleted with deleteEvent is refused")
    void votesOnEventDeletedByDeleteEventAreRefused() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        model.deleteEvent(ALICE, event.eid());

        assertThrows(EventDeletedException.class,
                () -> model.addVote(BOB, event.eid(), Vote.UPVOTE));
    }

    @Test
    @DisplayName("voting on an unknown event throws NoSuchElementException")
    void votingOnUnknownEventThrows() {
        assertThrows(NoSuchElementException.class,
                () -> model.addVote(BOB, new EventID(999), Vote.UPVOTE));
    }

    @Test
    @DisplayName("#27 #28 study sessions take RSVPs but can't be marked for deletion")
    void studySessionsTakeRsvpsButNotMarks() throws Exception {
        Event session = model.addEvent(ALICE, Course.MATH253, "Study",
                new TypeField.InPersonStudySession(NOV_20, null, "IKB 3F"));

        assertEquals(2, model.addVote(BOB, session.eid(), Vote.UPVOTE).score()); // Bob RSVPs

        assertThrows(IllegalArgumentException.class,
                () -> model.addVote(CAROL, session.eid(), Vote.DOWNVOTE));
        assertThrows(IllegalArgumentException.class,
                () -> model.addVote(BOB, session.eid(), Vote.DOWNVOTE));

        Event read = model.getEvent(session.eid());
        assertEquals(2, read.votes().size());
        assertFalse(read.votes().containsKey(CAROL));
        assertEquals(Vote.UPVOTE, read.votes().get(BOB)); // the refused vote changed nothing
    }

    @Test
    @DisplayName("a null argument to addVote throws NullPointerException")
    void addVoteNullArgumentThrows() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        assertThrows(NullPointerException.class, () -> model.addVote(null, event.eid(), Vote.UPVOTE));
        assertThrows(NullPointerException.class, () -> model.addVote(BOB, null, Vote.UPVOTE));
        assertThrows(NullPointerException.class, () -> model.addVote(BOB, event.eid(), null));
    }

    // ---------- persistence ----------

    @Test
    @DisplayName("a new model on the same file sees earlier data, as after a restart")
    void dataSurvivesReopening() throws SQLException {
        String file = tempDir.resolve("persist.db").toString();
        Event event = new SharedCalendarModel(Database.open(file))
                .addEvent(ALICE, Course.CPEN221, "MP3", new TypeField.Deadline(NOV_20, null));

        SharedCalendarModel afterRestart = new SharedCalendarModel(Database.open(file));

        Event read = afterRestart.getEvent(event.eid());
        assertNotNull(read);
        assertEquals(1, read.score());
    }

    // ---------- concurrency ----------

    @Test
    @DisplayName("#60 events added from many threads at once are all stored")
    void concurrentAddsAreAllStored() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Event>> results = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            String name = "Event " + i;
            results.add(pool.submit(() -> addDeadline(ALICE, name, Course.CPEN221, NOV_20)));
        }
        Set<EventID> ids = new HashSet<>();
        for (Future<Event> result : results) {
            ids.add(result.get().eid()); // get() rethrows anything a thread threw
        }
        pool.shutdown();

        assertEquals(40, ids.size());
        assertEquals(40, everything().size());
    }

    @Test
    @DisplayName("#18 #60 the same event submitted by many users at once is stored once")
    void concurrentDuplicatesAreStoredOnce() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Event>> results = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            UserID user = new UserID(100 + i);
            results.add(pool.submit(() -> addDeadline(user, "MP3", Course.CPEN221, NOV_20)));
        }
        for (Future<Event> result : results) {
            result.get();
        }
        pool.shutdown();

        List<Event> stored = everything();
        assertEquals(1, stored.size());        // only one event, despite 20 submissions
        assertEquals(20, stored.get(0).score()); // every submitter endorses it
    }

    @Test
    @DisplayName("#60 votes cast from many threads at once are all counted")
    void concurrentVotesAreAllCounted() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);

        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<VoteRecord>> results = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            UserID voter = new UserID(100 + i);
            results.add(pool.submit(() -> model.addVote(voter, event.eid(), Vote.UPVOTE)));
        }
        for (Future<VoteRecord> result : results) {
            result.get(); // get() rethrows anything a thread threw
        }
        pool.shutdown();

        assertEquals(41, model.getEvent(event.eid()).score()); // Alice plus 40 voters
    }

    @Test
    @DisplayName("#40 #60 simultaneous marks delete the event once, and later marks are refused")
    void concurrentMarksDeleteExactlyOnce() throws Exception {
        Event event = addDeadline(ALICE, "MP3", Course.CPEN221, NOV_20);
        for (int i = 0; i < 4; i++) {
            model.addVote(new UserID(10 + i), event.eid(), Vote.UPVOTE); // 5 endorsements in all
        }

        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<VoteRecord>> results = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            UserID marker = new UserID(100 + i);
            results.add(pool.submit(() -> model.addVote(marker, event.eid(), Vote.DOWNVOTE)));
        }
        int accepted = 0;
        int refused = 0;
        int deletions = 0;
        for (Future<VoteRecord> result : results) {
            try {
                if (result.get().deleted()) {
                    deletions++;
                }
                accepted++;
            } catch (ExecutionException e) {
                if (!(e.getCause() instanceof EventDeletedException)) {
                    throw e;
                }
                refused++;
            }
        }
        pool.shutdown();

        // Votes are applied one at a time, so the 6th mark (6 marks to 5 endorsements)
        // deletes the event and every mark after it is refused.
        assertEquals(6, accepted);
        assertEquals(14, refused);
        assertEquals(1, deletions);
        Event read = model.getEvent(event.eid());
        assertTrue(read.deleted());
        assertEquals(11, read.votes().size()); // 5 endorsements and 6 marks
    }
}
