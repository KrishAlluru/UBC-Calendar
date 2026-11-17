package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.MalformedURLException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests the Event contract. Every test that takes an EventFactory runs once per
 * subtype, so each subtype is checked against Event's spec (true subtyping).
 *
 * Assertions are enabled in Gradle tests by default, so checkInvariant() runs
 * inside every mutator and any rep invariant violation fails the test.
 */
class EventTest {

    static final EventID EID = new EventID(1);
    static final UserID CREATOR = new UserID(100);
    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    static final Instant T1 = Instant.parse("2026-12-01T12:00:00Z");

    /** Builds an event of one subtype from the shared Event constructor arguments. */
    @FunctionalInterface
    interface EventFactory {
        Event make(EventID eid, UserID creator, Course course, String name);
    }

    static URL url(String s) {
        try {
            return new URI(s).toURL();
        } catch (URISyntaxException | MalformedURLException e) {
            throw new IllegalArgumentException(e);
        }
    }

    static Stream<Arguments> subtypes() {
        EventFactory deadline = (e, c, course, n) ->
                new DeadlineEvent(e, c, course, n, new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp1")));
        EventFactory exam = (e, c, course, n) ->
                new ExamEvent(e, c, course, n, new TypeField.Exam(T0, T1, "DMP 110"));
        EventFactory online = (e, c, course, n) ->
                new StudySessionEvent(e, c, course, n,
                        new TypeField.OnlineStudySession(T0, T1, url("https://zoom.us/j/1")));
        EventFactory inPerson = (e, c, course, n) ->
                new StudySessionEvent(e, c, course, n,
                        new TypeField.InPersonStudySession(T0, null, "IKB 2nd floor"));
        return Stream.of(
                Arguments.of("DeadlineEvent", deadline),
                Arguments.of("ExamEvent", exam),
                Arguments.of("StudySessionEvent (online)", online),
                Arguments.of("StudySessionEvent (in person)", inPerson));
    }

    static Event make(EventFactory f) {
        return f.make(EID, CREATOR, Course.CPEN221, "MP1");
    }

    /** Casts the given votes from users 1..votes.length, in order. */
    static VoteRecord castVotes(Event e, Vote... votes) {
        VoteRecord last = null;
        for (int i = 0; i < votes.length; i++) {
            last = e.applyVote(new UserID(i + 1), votes[i]);
        }
        return last;
    }

    static Vote[] repeat(Vote v, int n) {
        Vote[] out = new Vote[n];
        java.util.Arrays.fill(out, v);
        return out;
    }

    static Vote[] concat(Vote[] a, Vote[] b) {
        Vote[] out = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    // ---------------------------------------------------------------- sanity

    @Test
    void assertionsAreEnabled() {
        boolean enabled = false;
        assert enabled = true;
        assertTrue(enabled, "run tests with -ea so checkInvariant() is active");
    }

    // ---------------------------------------------------------------- constructor spec

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void constructorStoresArguments(String label, EventFactory f) {
        Event e = f.make(EID, CREATOR, Course.MATH220, "Midterm 2");
        assertEquals(EID, e.getEid());
        assertEquals(CREATOR, e.getCreator());
        assertEquals(Course.MATH220, e.getCourse());
        assertEquals("Midterm 2", e.getName());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void newEventHasNoVotes(String label, EventFactory f) {
        Event e = make(f);
        assertTrue(e.getUserVotes().isEmpty());
        assertEquals(0, e.getScore());
        e.checkInvariant();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void constructorRejectsNullArguments(String label, EventFactory f) {
        assertThrows(NullPointerException.class, () -> f.make(null, CREATOR, Course.CPEN221, "MP1"));
        assertThrows(NullPointerException.class, () -> f.make(EID, null, Course.CPEN221, "MP1"));
        assertThrows(NullPointerException.class, () -> f.make(EID, CREATOR, null, "MP1"));
        assertThrows(NullPointerException.class, () -> f.make(EID, CREATOR, Course.CPEN221, null));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void constructorNameLengthBoundaries(String label, EventFactory f) {
        assertThrows(IllegalArgumentException.class, () -> f.make(EID, CREATOR, Course.CPEN221, ""));
        assertThrows(IllegalArgumentException.class,
                () -> f.make(EID, CREATOR, Course.CPEN221, "x".repeat(36)));
        assertEquals("x", f.make(EID, CREATOR, Course.CPEN221, "x").getName());
        assertEquals("x".repeat(35), f.make(EID, CREATOR, Course.CPEN221, "x".repeat(35)).getName());
    }

    // ---------------------------------------------------------------- setters spec

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void setNameChangesOnlyName(String label, EventFactory f) {
        Event e = make(f);
        e.setName("MP1 (extended)");
        assertEquals("MP1 (extended)", e.getName());
        assertEquals(EID, e.getEid());
        assertEquals(CREATOR, e.getCreator());
        assertEquals(Course.CPEN221, e.getCourse());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void setNameRejectsBadNamesAndKeepsOldName(String label, EventFactory f) {
        Event e = make(f);
        assertThrows(NullPointerException.class, () -> e.setName(null));
        assertThrows(IllegalArgumentException.class, () -> e.setName(""));
        assertThrows(IllegalArgumentException.class, () -> e.setName("x".repeat(36)));
        assertEquals("MP1", e.getName());
        e.setName("x".repeat(35));
        assertEquals("x".repeat(35), e.getName());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void setCourseChangesCourseAndRejectsNull(String label, EventFactory f) {
        Event e = make(f);
        e.setCourse(Course.MATH253);
        assertEquals(Course.MATH253, e.getCourse());
        assertThrows(NullPointerException.class, () -> e.setCourse(null));
        assertEquals(Course.MATH253, e.getCourse());
    }

    // ---------------------------------------------------------------- applyVote spec

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void applyVoteRejectsNulls(String label, EventFactory f) {
        Event e = make(f);
        assertThrows(NullPointerException.class, () -> e.applyVote(null, Vote.UPVOTE));
        assertThrows(NullPointerException.class, () -> e.applyVote(new UserID(1), null));
        assertTrue(e.getUserVotes().isEmpty());
        assertEquals(0, e.getScore());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void firstVotesChangeScoreByTheirValue(String label, EventFactory f) {
        Event e = make(f);
        UserID a = new UserID(1);
        UserID b = new UserID(2);
        assertEquals(1, e.applyVote(a, Vote.UPVOTE).score());
        assertEquals(0, e.applyVote(b, Vote.DOWNVOTE).score());
        assertEquals(Map.of(a, Vote.UPVOTE, b, Vote.DOWNVOTE), e.getUserVotes());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void changingVoteReplacesOldVote(String label, EventFactory f) {
        Event e = make(f);
        UserID a = new UserID(1);
        e.applyVote(a, Vote.DOWNVOTE);
        assertEquals(-1, e.getScore());
        e.applyVote(a, Vote.UPVOTE);
        assertEquals(1, e.getScore(), "switching DOWNVOTE to UPVOTE moves the score by 2");
        assertEquals(Map.of(a, Vote.UPVOTE), e.getUserVotes());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void repeatingSameVoteChangesNothing(String label, EventFactory f) {
        Event e = make(f);
        UserID a = new UserID(1);
        e.applyVote(a, Vote.UPVOTE);
        e.applyVote(a, Vote.UPVOTE);
        assertEquals(1, e.getScore());
        assertEquals(1, e.getUserVotes().size());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void removeDeletesExistingVote(String label, EventFactory f) {
        Event e = make(f);
        UserID a = new UserID(1);
        e.applyVote(a, Vote.UPVOTE);
        VoteRecord r = e.applyVote(a, Vote.REMOVE);
        assertEquals(0, r.score());
        assertFalse(e.getUserVotes().containsKey(a));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void removeFromNonVoterIsNoOp(String label, EventFactory f) {
        Event e = make(f);
        e.applyVote(new UserID(1), Vote.UPVOTE);
        Map<UserID, Vote> before = new HashMap<>(e.getUserVotes());
        VoteRecord r = e.applyVote(new UserID(2), Vote.REMOVE);
        assertEquals(1, r.score());
        assertEquals(before, e.getUserVotes());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void voteRecordEchoesVoteArgument(String label, EventFactory f) {
        Event e = make(f);
        for (Vote v : Vote.values()) {
            assertSame(v, e.applyVote(new UserID(1), v).myVote());
        }
    }

    // ---------------------------------------------------------------- deleted / confirmed thresholds

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void negativeScoreIsDeletedNotConfirmed(String label, EventFactory f) {
        VoteRecord r = castVotes(make(f), Vote.DOWNVOTE);
        assertEquals(-1, r.score());
        assertTrue(r.deleted());
        assertFalse(r.confirmed());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void zeroScoreIsNeither(String label, EventFactory f) {
        VoteRecord r = castVotes(make(f), Vote.UPVOTE, Vote.DOWNVOTE);
        assertEquals(0, r.score());
        assertFalse(r.deleted());
        assertFalse(r.confirmed());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void scoreOfTwoIsNotConfirmedEvenIfUnanimous(String label, EventFactory f) {
        VoteRecord r = castVotes(make(f), Vote.UPVOTE, Vote.UPVOTE);
        assertFalse(r.confirmed());
        assertFalse(r.deleted());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void scoreOfThreeUnanimousIsConfirmed(String label, EventFactory f) {
        VoteRecord r = castVotes(make(f), repeat(Vote.UPVOTE, 3));
        assertEquals(3, r.score());
        assertTrue(r.confirmed());
        assertFalse(r.deleted());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void ratioExactlyPointEightIsNotConfirmed(String label, EventFactory f) {
        // 9 up, 1 down: score 8, 10 voters, 8/10 = 0.80, which is not > 0.80
        VoteRecord r = castVotes(make(f), concat(repeat(Vote.UPVOTE, 9), repeat(Vote.DOWNVOTE, 1)));
        assertEquals(8, r.score());
        assertFalse(r.confirmed());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void ratioAbovePointEightIsConfirmed(String label, EventFactory f) {
        // 10 up, 1 down: score 9, 11 voters, 9/11 > 0.80
        VoteRecord r = castVotes(make(f), concat(repeat(Vote.UPVOTE, 10), repeat(Vote.DOWNVOTE, 1)));
        assertEquals(9, r.score());
        assertTrue(r.confirmed());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void highScoreWithLowRatioIsNotConfirmed(String label, EventFactory f) {
        // 4 up, 1 down: score 3, 5 voters, 3/5 = 0.6
        VoteRecord r = castVotes(make(f), concat(repeat(Vote.UPVOTE, 4), repeat(Vote.DOWNVOTE, 1)));
        assertEquals(3, r.score());
        assertFalse(r.confirmed());
        assertFalse(r.deleted());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void deletedEventRecoversWhenScoreRises(String label, EventFactory f) {
        Event e = make(f);
        assertTrue(e.applyVote(new UserID(1), Vote.DOWNVOTE).deleted());
        VoteRecord r = e.applyVote(new UserID(1), Vote.REMOVE);
        assertFalse(r.deleted());
        assertFalse(r.confirmed());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void confirmedEventLosesConfirmationWhenVoteRemoved(String label, EventFactory f) {
        Event e = make(f);
        assertTrue(castVotes(e, repeat(Vote.UPVOTE, 3)).confirmed());
        assertFalse(e.applyVote(new UserID(3), Vote.REMOVE).confirmed());
    }

    // ---------------------------------------------------------------- rep invariant

    /** Applies many random votes and checks the invariant and the observers after each one. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void randomVoteSequencesPreserveInvariant(String label, EventFactory f) {
        Event e = make(f);
        Map<UserID, Vote> expected = new HashMap<>();
        Random rng = new Random(221);
        for (int step = 0; step < 2000; step++) {
            UserID u = new UserID(rng.nextInt(15));
            Vote v = Vote.values()[rng.nextInt(Vote.values().length)];
            VoteRecord r = e.applyVote(u, v);
            if (v == Vote.REMOVE) {
                expected.remove(u);
            } else {
                expected.put(u, v);
            }
            e.checkInvariant();

            int sum = expected.values().stream().mapToInt(Vote::getValue).sum();
            int n = expected.size();
            assertEquals(expected, e.getUserVotes());
            assertEquals(sum, e.getScore());
            assertEquals(sum, r.score());
            assertEquals(sum < 0, r.deleted());
            assertEquals(sum > 2 && (double) sum / n > 0.80, r.confirmed());
            assertFalse(r.deleted() && r.confirmed());
            assertFalse(e.getUserVotes().containsValue(Vote.REMOVE));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void invariantHoldsAfterEveryMutator(String label, EventFactory f) {
        Event e = make(f);
        e.checkInvariant();
        e.setName("Renamed");
        e.checkInvariant();
        e.setCourse(Course.CPEN281);
        e.checkInvariant();
        castVotes(e, Vote.UPVOTE, Vote.DOWNVOTE, Vote.REMOVE);
        e.checkInvariant();
    }

    // ---------------------------------------------------------------- immutability / rep exposure

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void userVotesViewCannotBeModified(String label, EventFactory f) {
        Event e = make(f);
        e.applyVote(new UserID(1), Vote.UPVOTE);
        Map<UserID, Vote> view = e.getUserVotes();
        assertThrows(UnsupportedOperationException.class, () -> view.put(new UserID(2), Vote.UPVOTE));
        assertThrows(UnsupportedOperationException.class, () -> view.remove(new UserID(1)));
        assertThrows(UnsupportedOperationException.class, view::clear);
        assertThrows(UnsupportedOperationException.class,
                () -> view.entrySet().iterator().next().setValue(Vote.DOWNVOTE));
        assertEquals(1, e.getScore());
        e.checkInvariant();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void userVotesViewReflectsLaterVotes(String label, EventFactory f) {
        Event e = make(f);
        Map<UserID, Vote> view = e.getUserVotes();
        e.applyVote(new UserID(1), Vote.UPVOTE);
        assertEquals(Vote.UPVOTE, view.get(new UserID(1)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void idAndCreatorNeverChange(String label, EventFactory f) {
        Event e = make(f);
        e.setName("Other");
        e.setCourse(Course.MATH253);
        castVotes(e, Vote.UPVOTE, Vote.DOWNVOTE, Vote.UPVOTE);
        assertEquals(EID, e.getEid());
        assertEquals(CREATOR, e.getCreator());
    }

    // ---------------------------------------------------------------- subtype contract for abstract methods

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void typeFieldAndTimeAreNonNull(String label, EventFactory f) {
        Event e = make(f);
        assertNotNull(e.getTypeField());
        assertNotNull(e.getTime());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void votingDoesNotChangeTypeFieldOrTime(String label, EventFactory f) {
        Event e = make(f);
        TypeField details = e.getTypeField();
        Instant time = e.getTime();
        castVotes(e, Vote.UPVOTE, Vote.UPVOTE, Vote.UPVOTE);
        e.setName("Other");
        assertSame(details, e.getTypeField());
        assertEquals(time, e.getTime());
    }

    // ---------------------------------------------------------------- abstraction function

    /**
     * AF: user u has cast vote v iff getUserVotes().get(u) == v; every other user has
     * not voted. Checks this for users who voted, changed, removed, and never voted.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void abstractVoteStateMatchesHistory(String label, EventFactory f) {
        Event e = make(f);
        UserID up = new UserID(1);
        UserID flipped = new UserID(2);
        UserID removed = new UserID(3);
        UserID never = new UserID(4);
        e.applyVote(up, Vote.UPVOTE);
        e.applyVote(flipped, Vote.UPVOTE);
        e.applyVote(flipped, Vote.DOWNVOTE);
        e.applyVote(removed, Vote.UPVOTE);
        e.applyVote(removed, Vote.REMOVE);

        assertEquals(Vote.UPVOTE, e.getUserVotes().get(up));
        assertEquals(Vote.DOWNVOTE, e.getUserVotes().get(flipped));
        assertNull(e.getUserVotes().get(removed));
        assertNull(e.getUserVotes().get(never));
        assertEquals(0, e.getScore());
    }

    /** Two events built from the same history represent the same abstract value. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void sameHistoryGivesSameAbstractValue(String label, EventFactory f) {
        Event a = make(f);
        Event b = make(f);
        castVotes(a, Vote.UPVOTE, Vote.DOWNVOTE, Vote.UPVOTE);
        // Different order and an extra cancelled vote: same final abstract state.
        b.applyVote(new UserID(3), Vote.UPVOTE);
        b.applyVote(new UserID(2), Vote.UPVOTE);
        b.applyVote(new UserID(2), Vote.DOWNVOTE);
        b.applyVote(new UserID(9), Vote.UPVOTE);
        b.applyVote(new UserID(9), Vote.REMOVE);
        b.applyVote(new UserID(1), Vote.UPVOTE);
        assertSameAbstractValue(a, b);
    }

    /** Serialization must preserve the abstract value (Event is Serializable). */
    @ParameterizedTest(name = "{0}")
    @MethodSource("subtypes")
    void serializationPreservesAbstractValue(String label, EventFactory f)
            throws IOException, ClassNotFoundException {
        Event e = make(f);
        castVotes(e, Vote.UPVOTE, Vote.UPVOTE, Vote.DOWNVOTE);
        Event copy = roundTrip(e);
        assertSameAbstractValue(e, copy);
        copy.checkInvariant();
        assertEquals(e.getClass(), copy.getClass());
    }

    static void assertSameAbstractValue(Event a, Event b) {
        assertEquals(a.getEid(), b.getEid());
        assertEquals(a.getCreator(), b.getCreator());
        assertEquals(a.getName(), b.getName());
        assertEquals(a.getCourse(), b.getCourse());
        assertEquals(a.getUserVotes(), b.getUserVotes());
        assertEquals(a.getScore(), b.getScore());
        assertEquals(a.getTypeField(), b.getTypeField());
        assertEquals(a.getTime(), b.getTime());
        // deleted/confirmed are only observable through VoteRecord; a no-op REMOVE reveals them.
        UserID probe = new UserID(-1);
        assertEquals(a.applyVote(probe, Vote.REMOVE), b.applyVote(probe, Vote.REMOVE));
    }

    static Event roundTrip(Event e) throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(e);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (Event) in.readObject();
        }
    }
}
