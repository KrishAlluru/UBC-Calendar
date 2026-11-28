package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.NoSuchElementException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests VoteController.voteForEvent against a real SQLite file.
 *
 * Testing strategy (each line partitions the inputs or state; every part is covered):
 *   vote:          UPVOTE vs DOWNVOTE vs REMOVE; a first vote vs changing a vote vs the
 *                  same vote again vs removing a vote the user doesn't have
 *   voter:         another user vs the event's creator; any UserID (no user list)
 *   event:         deadline vs study session; live vs deleted before the vote vs never
 *                  existed; the vote that deletes it; enough votes to confirm it
 *   arguments:     each argument null
 *   rate limit:    20 votes (allowed) vs the 21st (rejected); votes that change nothing
 *                  count; other users unaffected; window expiry at exactly 10 minutes vs
 *                  just under; each kind of rejected vote doesn't count; rate-limit
 *                  rejections don't count
 *   result:        matches what is stored afterwards
 *   concurrency:   one user voting from many threads; many users voting at once
 */
class VoteControllerTest {

    private static final UserID ALICE = new UserID(new UUID(0, 1));   // creates the events
    private static final UserID BOB = new UserID(new UUID(0, 2));
    private static final UserID CAROL = new UserID(new UUID(0, 3));
    private static final UserID DAVE = new UserID(new UUID(0, 4));

    private static final Instant NOV_20 = Instant.parse("2026-11-21T06:59:00Z");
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
    private VoteController controller;

    @BeforeEach
    void setUp() throws SQLException {
        // A brand-new database for every test, so no test can see another test's data.
        model = new SharedCalendarModel(Database.open(tempDir.resolve("test.db").toString()));
        clock = new MutableClock(NOW);
        controller = new VoteController(model, clock);
    }

    // ---------- helpers ----------

    /** A deadline created (and so endorsed) by Alice. */
    private Event deadline(String name) throws SQLException {
        return model.addEvent(ALICE, Course.CPEN221, name, new TypeField.Deadline(NOV_20, null));
    }

    /** An in-person study session created (and so RSVP'd to) by Alice. */
    private Event studySession(String name) throws SQLException {
        return model.addEvent(ALICE, Course.CPEN221, name,
                new TypeField.InPersonStudySession(NOV_20, null, "IKB"));
    }

    /** Makes {@code n} accepted votes by {@code who}, alternating UPVOTE and REMOVE. */
    private void voteMany(UserID who, EventID eid, int n) throws Exception {
        for (int i = 0; i < n; i++) {
            controller.voteForEvent(who, eid, i % 2 == 0 ? Vote.UPVOTE : Vote.REMOVE);
        }
    }

    // ---------- recording votes ----------

    @Test
    void upvoteIsRecorded() throws Exception {
        Event e = deadline("MP1");
        VoteRecord r = controller.voteForEvent(BOB, e.eid(), Vote.UPVOTE);
        assertEquals(2, r.score());   // Alice's automatic endorsement + Bob's
        assertEquals(Vote.UPVOTE, r.myVote());
        assertTrue(r.changed());
        assertFalse(r.deleted());
        assertEquals(Map.of(ALICE, Vote.UPVOTE, BOB, Vote.UPVOTE), model.getEvent(e.eid()).votes());
    }

    @Test
    void downvoteIsRecorded() throws Exception {
        Event e = deadline("MP1");
        VoteRecord r = controller.voteForEvent(BOB, e.eid(), Vote.DOWNVOTE);
        assertEquals(0, r.score());
        assertEquals(Vote.DOWNVOTE, r.myVote());
        assertTrue(r.changed());
        assertFalse(r.deleted());   // 1 endorsement, 1 mark: not more marks than endorsements
    }

    @Test
    void changingAVoteReplacesIt() throws Exception {
        Event e = deadline("MP1");
        controller.voteForEvent(BOB, e.eid(), Vote.UPVOTE);
        VoteRecord r = controller.voteForEvent(BOB, e.eid(), Vote.DOWNVOTE);
        assertEquals(0, r.score());
        assertTrue(r.changed());
        assertEquals(Vote.DOWNVOTE, model.getEvent(e.eid()).votes().get(BOB));
    }

    @Test
    void removeTakesTheVoteBack() throws Exception {
        Event e = deadline("MP1");
        controller.voteForEvent(BOB, e.eid(), Vote.UPVOTE);
        VoteRecord r = controller.voteForEvent(BOB, e.eid(), Vote.REMOVE);
        assertEquals(1, r.score());
        assertEquals(Vote.REMOVE, r.myVote());
        assertTrue(r.changed());
        assertFalse(model.getEvent(e.eid()).votes().containsKey(BOB));
    }

    @Test
    void sameVoteTwiceChangesNothingAndIsNotAnError() throws Exception {
        Event e = deadline("MP1");
        controller.voteForEvent(BOB, e.eid(), Vote.UPVOTE);
        VoteRecord r = controller.voteForEvent(BOB, e.eid(), Vote.UPVOTE);
        assertFalse(r.changed());
        assertEquals(2, r.score());
    }

    @Test
    void removingAVoteYouDontHaveChangesNothing() throws Exception {
        Event e = deadline("MP1");
        VoteRecord r = controller.voteForEvent(BOB, e.eid(), Vote.REMOVE);
        assertFalse(r.changed());
        assertEquals(1, r.score());
    }

    @Test
    void anyUserIdIsAccepted() {
        assertDoesNotThrow(() -> controller.voteForEvent(new UserID(new UUID(0, 987654)), deadline("MP1").eid(), Vote.UPVOTE));
    }

    @Test
    void studySessionCanBeRsvpd() throws Exception {
        Event s = studySession("Review");
        VoteRecord r = controller.voteForEvent(BOB, s.eid(), Vote.UPVOTE);
        assertEquals(2, r.score());
    }

    @Test
    void enoughEndorsementsConfirmTheEvent() throws Exception {
        Event e = deadline("MP1");
        assertFalse(controller.voteForEvent(BOB, e.eid(), Vote.UPVOTE).confirmed());   // score 2
        assertTrue(controller.voteForEvent(CAROL, e.eid(), Vote.UPVOTE).confirmed());  // score 3, 100%
    }

    @Test
    void voteThatDeletesTheEventIsReturnedNormally() throws Exception {
        Event e = deadline("MP1");
        controller.voteForEvent(BOB, e.eid(), Vote.DOWNVOTE);                 // 1 up, 1 down
        VoteRecord r = controller.voteForEvent(CAROL, e.eid(), Vote.DOWNVOTE); // 1 up, 2 down
        assertTrue(r.deleted());
        assertFalse(r.confirmed());
        assertEquals(-1, r.score());
    }

    @Test
    void resultMatchesWhatIsStored() throws Exception {
        Event e = deadline("MP1");
        controller.voteForEvent(BOB, e.eid(), Vote.UPVOTE);
        VoteRecord r = controller.voteForEvent(CAROL, e.eid(), Vote.DOWNVOTE);
        Event stored = model.getEvent(e.eid());
        assertEquals(stored.score(), r.score());
        assertEquals(stored.confirmed(), r.confirmed());
        assertEquals(stored.deleted(), r.deleted());
        assertEquals(stored.votes().get(CAROL), r.myVote());
    }

    // ---------- errors ----------

    @Test
    void nullArgumentsAreRejected() throws SQLException {
        EventID eid = deadline("MP1").eid();
        assertThrows(NullPointerException.class, () -> controller.voteForEvent(null, eid, Vote.UPVOTE));
        assertThrows(NullPointerException.class, () -> controller.voteForEvent(BOB, null, Vote.UPVOTE));
        assertThrows(NullPointerException.class, () -> controller.voteForEvent(BOB, eid, null));
    }

    @Test
    void creatorCannotVoteOnOwnStudySessionInAnyWay() throws SQLException {
        Event s = studySession("Review");
        for (Vote vote : Vote.values()) {
            assertThrows(OwnEventVoteException.class, () -> controller.voteForEvent(ALICE, s.eid(), vote));
        }
        assertEquals(Map.of(ALICE, Vote.UPVOTE), model.getEvent(s.eid()).votes());
    }

    @Test
    void creatorCanVoteOnOwnDeadline() throws Exception {
        Event e = deadline("MP1");
        VoteRecord r = controller.voteForEvent(ALICE, e.eid(), Vote.DOWNVOTE);
        assertTrue(r.changed());
        assertEquals(Vote.DOWNVOTE, r.myVote());
        assertTrue(r.deleted());   // Alice's endorsement became a mark: -1 < 0 (#40)
    }

    @Test
    void unknownEventIsRejected() {
        assertThrows(NoSuchElementException.class,
                () -> controller.voteForEvent(BOB, new EventID(12345), Vote.UPVOTE));
    }

    @Test
    void eventDeletedBeforeTheVoteIsRejected() throws Exception {
        Event e = studySession("MP1"); // deleteEvent only deletes study sessions
        model.deleteEvent(ALICE, e.eid());
        assertThrows(EventDeletedException.class, () -> controller.voteForEvent(BOB, e.eid(), Vote.UPVOTE));
    }

    @Test
    void eventDeletedByVotesTakesNoMoreVotes() throws Exception {
        Event e = deadline("MP1");
        controller.voteForEvent(BOB, e.eid(), Vote.DOWNVOTE);
        controller.voteForEvent(CAROL, e.eid(), Vote.DOWNVOTE);   // deletes it
        assertThrows(EventDeletedException.class, () -> controller.voteForEvent(DAVE, e.eid(), Vote.UPVOTE));
    }

    @Test
    void studySessionCannotBeMarkedForDeletion() throws SQLException {
        Event s = studySession("Review");
        assertThrows(IllegalArgumentException.class, () -> controller.voteForEvent(BOB, s.eid(), Vote.DOWNVOTE));
        assertFalse(model.getEvent(s.eid()).votes().containsKey(BOB));   // nothing changed
    }

    // ---------- rate limit ----------

    @Test
    void twentyVotesAreAllowedAndTheTwentyFirstIsRejected() throws Exception {
        EventID eid = deadline("MP1").eid();
        voteMany(BOB, eid, VoteController.MAX_PROPOSALS);
        assertThrows(IllegalStateException.class, () -> controller.voteForEvent(BOB, eid, Vote.UPVOTE));
    }

    @Test
    void rateLimitRejectionChangesNothing() throws Exception {
        EventID eid = deadline("MP1").eid();
        voteMany(BOB, eid, VoteController.MAX_PROPOSALS);   // ends on REMOVE
        assertThrows(IllegalStateException.class, () -> controller.voteForEvent(BOB, eid, Vote.UPVOTE));
        assertFalse(model.getEvent(eid).votes().containsKey(BOB));
    }

    @Test
    void votesThatChangeNothingStillCount() throws Exception {
        EventID eid = deadline("MP1").eid();
        for (int i = 0; i < VoteController.MAX_PROPOSALS; i++) {
            controller.voteForEvent(BOB, eid, Vote.REMOVE);   // changed == false every time
        }
        assertThrows(IllegalStateException.class, () -> controller.voteForEvent(BOB, eid, Vote.UPVOTE));
    }

    @Test
    void rateLimitIsPerUser() throws Exception {
        EventID eid = deadline("MP1").eid();
        voteMany(BOB, eid, VoteController.MAX_PROPOSALS);
        assertDoesNotThrow(() -> controller.voteForEvent(CAROL, eid, Vote.UPVOTE));
    }

    @Test
    void votesExactlyTenMinutesOldNoLongerCount() throws Exception {
        EventID eid = deadline("MP1").eid();
        voteMany(BOB, eid, VoteController.MAX_PROPOSALS);
        clock.advance(Duration.ofMinutes(VoteController.RATE_WINDOW_MINUTES));
        assertDoesNotThrow(() -> controller.voteForEvent(BOB, eid, Vote.UPVOTE));
    }

    @Test
    void votesJustUnderTenMinutesOldStillCount() throws Exception {
        EventID eid = deadline("MP1").eid();
        voteMany(BOB, eid, VoteController.MAX_PROPOSALS);
        clock.advance(Duration.ofMinutes(VoteController.RATE_WINDOW_MINUTES).minusSeconds(1));
        assertThrows(IllegalStateException.class, () -> controller.voteForEvent(BOB, eid, Vote.UPVOTE));
    }

    @Test
    void rateLimitRejectionsDoNotCount() throws Exception {
        EventID eid = deadline("MP1").eid();
        voteMany(BOB, eid, VoteController.MAX_PROPOSALS);
        for (int i = 0; i < 5; i++) {
            assertThrows(IllegalStateException.class, () -> controller.voteForEvent(BOB, eid, Vote.UPVOTE));
        }
        clock.advance(Duration.ofMinutes(VoteController.RATE_WINDOW_MINUTES));
        assertDoesNotThrow(() -> voteMany(BOB, eid, VoteController.MAX_PROPOSALS));
    }

    @Test
    void ownEventVotesDoNotCount() throws Exception {
        EventID own = studySession("Review").eid();
        for (int i = 0; i < VoteController.MAX_PROPOSALS; i++) {
            assertThrows(OwnEventVoteException.class, () -> controller.voteForEvent(ALICE, own, Vote.UPVOTE));
        }
        EventID other = model.addEvent(BOB, Course.CPEN221, "MP2", new TypeField.Deadline(NOV_20, null)).eid();
        assertDoesNotThrow(() -> voteMany(ALICE, other, VoteController.MAX_PROPOSALS));
    }

    @Test
    void votesOnDeletedEventsDoNotCount() throws Exception {
        Event gone = studySession("Gone"); // deleteEvent only deletes study sessions
        model.deleteEvent(ALICE, gone.eid());
        for (int i = 0; i < VoteController.MAX_PROPOSALS; i++) {
            assertThrows(EventDeletedException.class, () -> controller.voteForEvent(BOB, gone.eid(), Vote.UPVOTE));
        }
        assertDoesNotThrow(() -> voteMany(BOB, deadline("MP1").eid(), VoteController.MAX_PROPOSALS));
    }

    @Test
    void votesOnUnknownEventsDoNotCount() throws Exception {
        for (int i = 0; i < VoteController.MAX_PROPOSALS; i++) {
            assertThrows(NoSuchElementException.class,
                    () -> controller.voteForEvent(BOB, new EventID(12345), Vote.UPVOTE));
        }
        assertDoesNotThrow(() -> voteMany(BOB, deadline("MP1").eid(), VoteController.MAX_PROPOSALS));
    }

    @Test
    void rejectedStudySessionDownvotesDoNotCount() throws Exception {
        EventID session = studySession("Review").eid();
        for (int i = 0; i < VoteController.MAX_PROPOSALS; i++) {
            assertThrows(IllegalArgumentException.class,
                    () -> controller.voteForEvent(BOB, session, Vote.DOWNVOTE));
        }
        assertDoesNotThrow(() -> voteMany(BOB, session, VoteController.MAX_PROPOSALS));
    }

    // ---------- concurrency ----------

    @Test
    void concurrentVotesByOneUserRespectTheLimit() throws Exception {
        EventID eid = deadline("MP1").eid();
        int attempts = VoteController.MAX_PROPOSALS * 2;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<VoteRecord>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                Vote vote = i % 2 == 0 ? Vote.UPVOTE : Vote.REMOVE;
                results.add(pool.submit(() -> controller.voteForEvent(BOB, eid, vote)));
            }
            int accepted = 0;
            int limited = 0;
            for (Future<VoteRecord> result : results) {
                try {
                    result.get();
                    accepted++;
                } catch (ExecutionException e) {
                    assertEquals(IllegalStateException.class, e.getCause().getClass());
                    limited++;
                }
            }
            assertEquals(VoteController.MAX_PROPOSALS, accepted);
            assertEquals(attempts - VoteController.MAX_PROPOSALS, limited);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentVotesByManyUsersAreAllRecorded() throws Exception {
        EventID eid = deadline("MP1").eid();
        int users = 30;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<VoteRecord>> results = new ArrayList<>();
            for (int i = 0; i < users; i++) {
                UserID who = new UserID(new UUID(0, 100 + i));
                results.add(pool.submit(() -> controller.voteForEvent(who, eid, Vote.UPVOTE)));
            }
            for (Future<VoteRecord> result : results) {
                result.get();
            }
            assertEquals(users + 1, model.getEvent(eid).score());   // plus Alice's endorsement
        } finally {
            pool.shutdownNow();
        }
    }
}
