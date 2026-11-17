package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.time.Instant;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Tests the Event record and the TypeField records it holds. */
class EventTest {

    static final EventID EID = new EventID(1);
    static final UserID CREATOR = new UserID(100);
    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    static final Instant T1 = Instant.parse("2026-12-01T12:00:00Z");

    static URL url(String s) {
        try {
            return new URI(s).toURL();
        } catch (URISyntaxException | MalformedURLException e) {
            throw new IllegalArgumentException(e);
        }
    }

    static final TypeField DEADLINE = new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp1"));

    static Event make(String name, TypeField tf) {
        return new Event(EID, CREATOR, Course.CPEN221, name, tf, Map.of(), 0, false, false);
    }

    // ------------------------------------------------------------ Event

    @Test
    void constructorStoresComponents() {
        Event e = new Event(EID, CREATOR, Course.CPEN221, "MP1", DEADLINE, Map.of(), 3, true, false);
        assertEquals(EID, e.eid());
        assertEquals(CREATOR, e.creator());
        assertEquals(Course.CPEN221, e.course());
        assertEquals("MP1", e.name());
        assertEquals(DEADLINE, e.typeField());
        assertEquals(3, e.score());
        assertEquals(true, e.confirmed());
        assertEquals(false, e.deleted());
    }

    @Test
    void constructorRejectsNullComponents() {
        assertThrows(NullPointerException.class,
                () -> new Event(null, CREATOR, Course.CPEN221, "MP1", DEADLINE, Map.of(), 0, false, false));
        assertThrows(NullPointerException.class,
                () -> new Event(EID, null, Course.CPEN221, "MP1", DEADLINE, Map.of(), 0, false, false));
        assertThrows(NullPointerException.class,
                () -> new Event(EID, CREATOR, null, "MP1", DEADLINE, Map.of(), 0, false, false));
        assertThrows(NullPointerException.class,
                () -> new Event(EID, CREATOR, Course.CPEN221, null, DEADLINE, Map.of(), 0, false, false));
        assertThrows(NullPointerException.class,
                () -> new Event(EID, CREATOR, Course.CPEN221, "MP1", null, Map.of(), 0, false, false));
    }

    @Test
    void nameLengthBoundaries() {
        assertThrows(IllegalArgumentException.class, () -> make("", DEADLINE));
        assertDoesNotThrow(() -> make("a", DEADLINE));
        assertDoesNotThrow(() -> make("a".repeat(Event.MAX_NAME_LENGTH), DEADLINE));
        assertThrows(IllegalArgumentException.class,
                () -> make("a".repeat(Event.MAX_NAME_LENGTH + 1), DEADLINE));
    }

    @Test
    void cannotBeBothConfirmedAndDeleted() {
        assertThrows(IllegalArgumentException.class,
                () -> new Event(EID, CREATOR, Course.CPEN221, "MP1", DEADLINE, Map.of(), 0, true, true));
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
        Event b = new Event(EID, new UserID(7), Course.MATH253, "MP2", new TypeField.Deadline(T1, null),
                Map.of(new UserID(7), Vote.UPVOTE), 3, true, false);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        // Different id, same everything else: not equal.
        assertNotEquals(a, new Event(new EventID(2), CREATOR, Course.CPEN221, "MP1", DEADLINE,
                Map.of(), 0, false, false));
    }

    @Test
    void isDuplicateOfIgnoresIdCreatorVotesAndState() {
        Event a = new Event(EID, CREATOR, Course.CPEN221, "MP1", DEADLINE, Map.of(), 0, false, false);
        Event b = new Event(new EventID(2), new UserID(7), Course.CPEN221, "MP1", DEADLINE,
                Map.of(new UserID(7), Vote.UPVOTE), 3, true, false);
        assertTrue(a.isDuplicateOf(b));
        assertTrue(b.isDuplicateOf(a));
        assertFalse(a.isDuplicateOf(
                new Event(EID, CREATOR, Course.MATH253, "MP1", DEADLINE, Map.of(), 0, false, false)));
        assertFalse(a.isDuplicateOf(make("MP2", DEADLINE)));
        assertFalse(a.isDuplicateOf(make("MP1", new TypeField.Deadline(T1, null))));
        assertThrows(NullPointerException.class, () -> a.isDuplicateOf(null));
    }

    // ------------------------------------------------------------ TypeField

    @Test
    void deadlineValidation() {
        assertThrows(NullPointerException.class, () -> new TypeField.Deadline(null, null));
        assertNull(new TypeField.Deadline(T0, null).link());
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
