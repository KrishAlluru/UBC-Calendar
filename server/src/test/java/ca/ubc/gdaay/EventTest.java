package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Tests the Event record and the TypeField records it holds. */
class EventTest {

    static final EventID EID = new EventID(1);
    static final UserID CREATOR = new UserID(new UUID(0, 100));
    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    static final Instant T1 = Instant.parse("2026-12-01T12:00:00Z");

    static URI url(String s) {
        return URI.create(s);
    }

    static final TypeField DEADLINE = new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp1"));

    static Event make(String name, TypeField tf) {
        return new Event(EID, CREATOR, Course.CPEN221, name, tf, Map.of(), false);
    }

    /** Returns a vote map where users 1..ups upvote and the next downs users downvote. */
    static Map<UserID, Vote> votes(int ups, int downs) {
        Map<UserID, Vote> votes = new HashMap<>();
        for (int i = 1; i <= ups; i++) {
            votes.put(new UserID(new UUID(0, i)), Vote.UPVOTE);
        }
        for (int i = ups + 1; i <= ups + downs; i++) {
            votes.put(new UserID(new UUID(0, i)), Vote.DOWNVOTE);
        }
        return votes;
    }

    /** Builds a deadline event with the given votes and deleted state. */
    static Event withVotes(int ups, int downs, boolean deleted) {
        return new Event(EID, CREATOR, Course.CPEN221, "MP1", DEADLINE, votes(ups, downs), deleted);
    }

    // ------------------------------------------------------------ Event

    @Test
    void constructorStoresComponents() {
        Map<UserID, Vote> votes = votes(3, 0);
        Event e = new Event(EID, CREATOR, Course.CPEN221, "MP1", DEADLINE, votes, false);
        assertEquals(EID, e.eid());
        assertEquals(CREATOR, e.creator());
        assertEquals(Course.CPEN221, e.course());
        assertEquals("MP1", e.name());
        assertEquals(DEADLINE, e.typeField());
        assertEquals(votes, e.votes());
        assertFalse(e.deleted());
    }

    @Test
    void votesAreCopiedAndUnmodifiable() {
        Map<UserID, Vote> votes = votes(1, 0);
        Event e = new Event(EID, CREATOR, Course.CPEN221, "MP1", DEADLINE, votes, false);
        votes.put(new UserID(new UUID(0, 99)), Vote.DOWNVOTE);   // changing the caller's map...
        assertEquals(1, e.votes().size());          // ...does not change the event
        assertThrows(UnsupportedOperationException.class,
                () -> e.votes().put(new UserID(new UUID(0, 99)), Vote.DOWNVOTE));
    }

    // ------------------------------------------------------------ score and confirmed

    @Test
    void scoreIsSumOfVotes() {
        assertEquals(0, withVotes(0, 0, false).score());
        assertEquals(3, withVotes(3, 0, false).score());
        assertEquals(-2, withVotes(0, 2, false).score());
        assertEquals(2, withVotes(5, 3, false).score());
    }

    @Test
    void noVotesIsNotConfirmed() {
        assertFalse(withVotes(0, 0, false).confirmed());
    }

    @Test
    void scoreBelowThresholdIsNotConfirmed() {
        // Unanimous, but the score is one short of the threshold.
        assertFalse(withVotes(Event.CONFIRMED_THRESHOLD - 1, 0, false).confirmed());
    }

    @Test
    void unanimousScoreAtThresholdIsConfirmed() {
        assertTrue(withVotes(Event.CONFIRMED_THRESHOLD, 0, false).confirmed());
    }

    @Test
    void highScoreWithLowRatioIsNotConfirmed() {
        // Score 3 reaches the threshold, but 5 of 7 voters upvoting is well below the ratio.
        assertFalse(withVotes(5, 2, false).confirmed());
    }

    @Test
    void highScoreWithHighRatioIsConfirmed() {
        // Score 9 from 11 voters: clearly above both the threshold and the ratio.
        assertTrue(withVotes(10, 1, false).confirmed());
    }

    @Test
    void exactlyEightyPercentUpvotesIsConfirmed() {
        // 4 of 5 voters upvote: exactly 80%, and the score (3) meets the threshold.
        // (Exactly 80% always means 4k up and k down, so the score is 3k: it can never be
        // below the threshold. scoreBelowThresholdIsNotConfirmed covers that case.)
        assertTrue(withVotes(4, 1, false).confirmed());
        // 8 of 10 and 12 of 15 are also exactly 80%, with higher scores.
        assertTrue(withVotes(8, 2, false).confirmed());
        assertTrue(withVotes(12, 3, false).confirmed());
    }

    @Test
    void justUnderEightyPercentUpvotesIsNotConfirmed() {
        // 7 of 9 voters is about 77.8%, even though the score (5) is above the threshold.
        assertFalse(withVotes(7, 2, false).confirmed());
        // 11 of 14 is about 78.6%.
        assertFalse(withVotes(11, 3, false).confirmed());
    }

    @Test
    void justOverEightyPercentUpvotesIsConfirmed() {
        // 9 of 11 voters is about 81.8%.
        assertTrue(withVotes(9, 2, false).confirmed());
    }

    @Test
    void eightyPercentButDeletedIsNotConfirmed() {
        assertFalse(withVotes(4, 1, true).confirmed());
    }

    @Test
    void deletedEventIsNeverConfirmed() {
        Event e = withVotes(Event.CONFIRMED_THRESHOLD + 5, 0, true);
        assertTrue(e.deleted());
        assertFalse(e.confirmed());
    }

    // ------------------------------------------------------------ deletion rule (#40)
    // Partitions: no votes; endorsements > marks; endorsements == marks; marks exactly one
    // more than endorsements; only marks.

    @Test
    void noVotesDoesNotMeetDeletionRule() {
        assertFalse(Event.meetsDeletionRule(votes(0, 0)));
    }

    @Test
    void moreEndorsementsThanMarksDoesNotMeetDeletionRule() {
        assertFalse(Event.meetsDeletionRule(votes(2, 1)));
        assertFalse(Event.meetsDeletionRule(votes(1, 0)));
    }

    @Test
    void equalEndorsementsAndMarksDoesNotMeetDeletionRule() {
        // "More marks than endorsements" is strict, so a tie keeps the event.
        assertFalse(Event.meetsDeletionRule(votes(1, 1)));
        assertFalse(Event.meetsDeletionRule(votes(3, 3)));
    }

    @Test
    void oneMoreMarkThanEndorsementsMeetsDeletionRule() {
        assertTrue(Event.meetsDeletionRule(votes(1, 2)));
        assertTrue(Event.meetsDeletionRule(votes(3, 4)));
    }

    @Test
    void onlyMarksMeetsDeletionRule() {
        assertTrue(Event.meetsDeletionRule(votes(0, 1)));
        assertTrue(Event.meetsDeletionRule(votes(0, 3)));
    }

    @Test
    void constructorRejectsNullComponents() {
        assertThrows(NullPointerException.class,
                () -> new Event(null, CREATOR, Course.CPEN221, "MP1", DEADLINE, Map.of(), false));
        assertThrows(NullPointerException.class,
                () -> new Event(EID, null, Course.CPEN221, "MP1", DEADLINE, Map.of(), false));
        assertThrows(NullPointerException.class,
                () -> new Event(EID, CREATOR, null, "MP1", DEADLINE, Map.of(), false));
        assertThrows(NullPointerException.class,
                () -> new Event(EID, CREATOR, Course.CPEN221, null, DEADLINE, Map.of(), false));
        assertThrows(NullPointerException.class,
                () -> new Event(EID, CREATOR, Course.CPEN221, "MP1", null, Map.of(), false));
    }

    @Test
    void nameLengthBoundaries() {
        assertThrows(IllegalArgumentException.class, () -> make("", DEADLINE));
        assertDoesNotThrow(() -> make("a", DEADLINE));
        assertDoesNotThrow(() -> make("a".repeat(Event.MAX_NAME_LENGTH), DEADLINE));
        assertThrows(IllegalArgumentException.class,
                () -> make("a".repeat(Event.MAX_NAME_LENGTH + 1), DEADLINE));
    }

    static Stream<Arguments> timeCases() {
        return Stream.of(
                Arguments.of("deadline", new TypeField.Deadline(T0, null), T0),
                Arguments.of("exam", new TypeField.Exam(T1, null, null), T1),
                Arguments.of("online", new TypeField.OnlineStudySession(T0, T1, url("https://zoom.us/j/1")), T0),
                Arguments.of("in person", new TypeField.InPersonStudySession(T1, null, "IKB"), T1));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("timeCases")
    void timeIsDueTimeOrStartTime(String label, TypeField tf, Instant expected) {
        assertEquals(expected, make("MP1", tf).time());
    }

    @Test
    void equalityIsByEventId() {
        // Same id, different everything else: equal.
        Event a = make("MP1", DEADLINE);
        Event b = new Event(EID, new UserID(new UUID(0, 7)), Course.MATH253, "MP2", new TypeField.Deadline(T1, null),
                Map.of(new UserID(new UUID(0, 7)), Vote.UPVOTE), false);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        // Different id, same everything else: not equal.
        assertNotEquals(a, new Event(new EventID(2), CREATOR, Course.CPEN221, "MP1", DEADLINE,
                Map.of(), false));
    }

    @Test
    void isDuplicateOfIgnoresIdCreatorVotesAndState() {
        Event a = new Event(EID, CREATOR, Course.CPEN221, "MP1", DEADLINE, Map.of(), false);
        Event b = new Event(new EventID(2), new UserID(new UUID(0, 7)), Course.CPEN221, "MP1", DEADLINE,
                Map.of(new UserID(new UUID(0, 7)), Vote.UPVOTE), false);
        assertTrue(a.isDuplicateOf(b));
        assertTrue(b.isDuplicateOf(a));
        assertFalse(a.isDuplicateOf(
                new Event(EID, CREATOR, Course.MATH253, "MP1", DEADLINE, Map.of(), false)));
        assertFalse(a.isDuplicateOf(make("MP2", DEADLINE)));
        assertFalse(a.isDuplicateOf(make("MP1", new TypeField.Deadline(T1, null))));
        assertThrows(NullPointerException.class, () -> a.isDuplicateOf(null));
    }

    @Test
    void isDuplicateOfIgnoresNameCase() {
        Event a = make("Midterm Review", DEADLINE);
        assertTrue(a.isDuplicateOf(make("midterm review", DEADLINE)));
        assertTrue(a.isDuplicateOf(make("MIDTERM REVIEW", DEADLINE)));
        assertTrue(make("midterm review", DEADLINE).isDuplicateOf(a));
        // Ignoring case must not make different names match.
        assertFalse(a.isDuplicateOf(make("Midterm Reviews", DEADLINE)));
        assertFalse(a.isDuplicateOf(make("Midterm Review 2", DEADLINE)));
    }

    @Test
    void isDuplicateOfIgnoresSpacesAndPunctuation() {
        Event a = make("Midterm Review", DEADLINE);
        assertTrue(a.isDuplicateOf(make("Midterm_Review", DEADLINE)));
        assertTrue(a.isDuplicateOf(make("midterm-review!", DEADLINE)));
        assertTrue(a.isDuplicateOf(make("  MidtermReview  ", DEADLINE)));
    }

    @Test
    void cleanKeepsOnlyLowercaseLettersAndDigits() {
        assertEquals("mp1review", Event.clean("MP-1: Review!"));
        assertEquals("cpen221", Event.clean("CPEN 221"));
        assertEquals("révision", Event.clean("Révision"));   // non-English letters are kept
        assertEquals("", Event.clean("!?-_ "));
        assertEquals("", Event.clean(""));
    }

    @Test
    void nameEqualsComparesCleanedNames() {
        assertTrue(Event.nameEquals("MP1", "mp-1"));
        assertTrue(Event.nameEquals("Lab 3", "LAB3"));
        assertFalse(Event.nameEquals("Lab 3", "Lab 4"));
        assertThrows(NullPointerException.class, () -> Event.nameEquals(null, "MP1"));
    }

    // ------------------------------------------------------------ TypeField

    @Test
    void deadlineValidation() {
        assertThrows(NullPointerException.class, () -> new TypeField.Deadline(null, null));
        assertNull(new TypeField.Deadline(T0, null).link());
    }

    static Stream<String> invalidLinks() {
        return Stream.of(
                "",                          // empty
                "canvas.ubc.ca/mp1",         // relative: no scheme
                "/courses/221",              // relative path
                "javascript:alert(1)",       // runs code when clicked
                "file:///etc/passwd",        // local file
                "ftp://files.ubc.ca/a.pdf",  // not http(s)
                "mailto:prof@ubc.ca",        // not a web page
                "https:///no-host");         // http(s) but no host
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidLinks")
    void invalidLinksAreRejected(String link) {
        assertThrows(IllegalArgumentException.class, () -> new TypeField.Deadline(T0, url(link)));
        assertThrows(IllegalArgumentException.class,
                () -> new TypeField.OnlineStudySession(T0, null, url(link)));
    }

    @Test
    void httpAndHttpsLinksAreAccepted() {
        assertDoesNotThrow(() -> new TypeField.Deadline(T0, url("http://canvas.ubc.ca/mp1")));
        assertDoesNotThrow(() -> new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp1")));
        assertDoesNotThrow(() -> new TypeField.Deadline(T0, url("HTTPS://CANVAS.UBC.CA/MP1")));
        assertDoesNotThrow(() -> new TypeField.OnlineStudySession(T0, null,
                url("https://ubc.zoom.us/j/123?pwd=abc#start")));
    }

    @Test
    void linksCompareAsTextWithoutLookingUpHosts() {
        // URI.equals compares text; URL.equals would resolve the hosts over the network.
        assertEquals(new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp1")),
                new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp1")));
        assertNotEquals(new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp1")),
                new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp2")));
    }

    @Test
    void examValidation() {
        assertThrows(NullPointerException.class, () -> new TypeField.Exam(null, T1, "DMP 110"));
        assertThrows(IllegalArgumentException.class, () -> new TypeField.Exam(T1, T0, "DMP 110"));
        assertThrows(IllegalArgumentException.class, () -> new TypeField.Exam(T0, T0, "DMP 110"));
        TypeField.Exam e = new TypeField.Exam(T0, null, null);
        assertNull(e.endAt());
        assertNull(e.location());
    }

    @Test
    void onlineSessionValidation() {
        assertThrows(NullPointerException.class,
                () -> new TypeField.OnlineStudySession(null, T1, url("https://zoom.us/j/1")));
        assertThrows(NullPointerException.class, () -> new TypeField.OnlineStudySession(T0, T1, null));
        assertThrows(IllegalArgumentException.class,
                () -> new TypeField.OnlineStudySession(T1, T0, url("https://zoom.us/j/1")));
        assertNull(new TypeField.OnlineStudySession(T0, null, url("https://zoom.us/j/1")).endAt());
    }

    @Test
    void inPersonSessionValidation() {
        assertThrows(NullPointerException.class, () -> new TypeField.InPersonStudySession(null, T1, "IKB"));
        assertThrows(NullPointerException.class, () -> new TypeField.InPersonStudySession(T0, T1, null));
        assertThrows(IllegalArgumentException.class, () -> new TypeField.InPersonStudySession(T0, T0, "IKB"));
        assertNull(new TypeField.InPersonStudySession(T0, null, "IKB").endAt());
    }
}
