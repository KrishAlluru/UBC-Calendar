package ca.ubc.gdaay;

import static ca.ubc.gdaay.EventTest.url;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests EventQuery.
 *
 * Testing strategy:
 *   construction: each component null / non-null; courses and eventTypes empty /
 *     non-empty / containing null; afterDate before / equal to / after beforeDate
 *   rep exposure: caller's lists changed after construction; returned lists modified
 *   includesType: concrete class, interface, TypeField itself, no types, null argument;
 *     each of the four TypeField kinds
 *   factories (all, forCourses, forEventTypes, between, before, after): set only their
 *     own component, leave the rest unrestricted
 *   with... methods: replace only their own component, leave this query unchanged, and
 *     reject crossing date bounds
 */
class EventQueryTest {

    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    static final Instant T1 = Instant.parse("2026-12-01T12:00:00Z");

    static final TypeField DEADLINE = new TypeField.Deadline(T0, null);
    static final TypeField EXAM = new TypeField.Exam(T0, T1, "DMP 110");
    static final TypeField ONLINE = new TypeField.OnlineStudySession(T0, T1, url("https://zoom.us/j/1"));
    static final TypeField IN_PERSON = new TypeField.InPersonStudySession(T0, null, "IKB");

    static Stream<TypeField> allKinds() {
        return Stream.of(DEADLINE, EXAM, ONLINE, IN_PERSON);
    }

    // ------------------------------------------------------------ construction

    @Test
    void nullComponentsMeanNoRestriction() {
        EventQuery q = new EventQuery(null, null, null, null);
        assertEquals(Arrays.asList(Course.values()), q.courses());
        assertEquals(EventQuery.ALL_EVENT_TYPES, q.eventTypes());
        assertEquals(Instant.MIN, q.afterDate());
        assertEquals(Instant.MAX, q.beforeDate());
    }

    @Test
    void nonNullComponentsAreKept() {
        EventQuery q = new EventQuery(List.of(Course.CPEN221),
                List.of(TypeField.Exam.class), T0, T1);
        assertEquals(List.of(Course.CPEN221), q.courses());
        assertEquals(List.of(TypeField.Exam.class), q.eventTypes());
        assertEquals(T0, q.afterDate());
        assertEquals(T1, q.beforeDate());
    }

    @Test
    void emptyListsAreKeptEmpty() {
        // Empty means "match nothing", unlike null.
        EventQuery q = new EventQuery(List.of(), List.of(), null, null);
        assertTrue(q.courses().isEmpty());
        assertTrue(q.eventTypes().isEmpty());
    }

    @Test
    void duplicatesAreAllowed() {
        assertDoesNotThrow(() -> new EventQuery(List.of(Course.CPEN221, Course.CPEN221),
                List.of(TypeField.Exam.class, TypeField.Exam.class), null, null));
    }

    @Test
    void nullElementsAreRejected() {
        List<Course> courses = new ArrayList<>();
        courses.add(null);
        List<Class<? extends TypeField>> types = new ArrayList<>();
        types.add(null);
        assertThrows(NullPointerException.class, () -> new EventQuery(courses, null, null, null));
        assertThrows(NullPointerException.class, () -> new EventQuery(null, types, null, null));
    }

    @Test
    void beforeDateBeforeAfterDateIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new EventQuery(null, null, T1, T0));
    }

    @Test
    void equalDatesAreAllowed() {
        // The range [T0, T0) is empty but valid.
        assertDoesNotThrow(() -> new EventQuery(null, null, T0, T0));
    }

    @Test
    void oneSidedBoundsAreAllowed() {
        assertDoesNotThrow(() -> new EventQuery(null, null, T1, null));
        assertDoesNotThrow(() -> new EventQuery(null, null, null, T0));
    }

    // ------------------------------------------------------------ rep exposure

    @Test
    void callerListsAreCopied() {
        List<Course> courses = new ArrayList<>(List.of(Course.CPEN221));
        List<Class<? extends TypeField>> types = new ArrayList<>(List.of(TypeField.Exam.class));
        EventQuery q = new EventQuery(courses, types, null, null);
        courses.add(Course.MATH253);
        types.add(TypeField.Deadline.class);
        assertEquals(List.of(Course.CPEN221), q.courses());
        assertEquals(List.of(TypeField.Exam.class), q.eventTypes());
    }

    @Test
    void returnedListsAreUnmodifiable() {
        EventQuery q = EventQuery.all();
        assertThrows(UnsupportedOperationException.class, () -> q.courses().add(Course.CPEN221));
        assertThrows(UnsupportedOperationException.class,
                () -> q.eventTypes().add(TypeField.Exam.class));
    }

    // ------------------------------------------------------------ includesType

    @ParameterizedTest
    @MethodSource("allKinds")
    void defaultIncludesEveryKind(TypeField tf) {
        assertTrue(EventQuery.all().includesType(tf));
    }

    @ParameterizedTest
    @MethodSource("allKinds")
    void noTypesIncludesNothing(TypeField tf) {
        assertFalse(EventQuery.forEventTypes().includesType(tf));
    }

    @ParameterizedTest
    @MethodSource("allKinds")
    void typeFieldInterfaceIncludesEveryKind(TypeField tf) {
        assertTrue(EventQuery.forEventTypes(TypeField.class).includesType(tf));
    }

    @Test
    void concreteClassIncludesOnlyThatKind() {
        EventQuery q = EventQuery.forEventTypes(TypeField.Deadline.class);
        assertTrue(q.includesType(DEADLINE));
        assertFalse(q.includesType(EXAM));
        assertFalse(q.includesType(ONLINE));
        assertFalse(q.includesType(IN_PERSON));
    }

    @Test
    void studySessionInterfaceIncludesBothKindsOfSession() {
        EventQuery q = EventQuery.forEventTypes(TypeField.StudySession.class);
        assertTrue(q.includesType(ONLINE));
        assertTrue(q.includesType(IN_PERSON));
        assertFalse(q.includesType(DEADLINE));
        assertFalse(q.includesType(EXAM));
    }

    @Test
    void severalTypesIncludeAnyOfThem() {
        EventQuery q = EventQuery.forEventTypes(TypeField.Exam.class,
                TypeField.OnlineStudySession.class);
        assertTrue(q.includesType(EXAM));
        assertTrue(q.includesType(ONLINE));
        assertFalse(q.includesType(DEADLINE));
        assertFalse(q.includesType(IN_PERSON));
    }

    @Test
    void includesTypeRejectsNull() {
        assertThrows(NullPointerException.class, () -> EventQuery.all().includesType(null));
    }

    // ------------------------------------------------------------ factories

    @Test
    void allHasNoRestrictions() {
        assertEquals(new EventQuery(null, null, null, null), EventQuery.all());
    }

    @Test
    void forCoursesSetsOnlyCourses() {
        EventQuery q = EventQuery.forCourses(Course.CPEN221, Course.MATH253);
        assertEquals(new EventQuery(List.of(Course.CPEN221, Course.MATH253), null, null, null), q);
    }

    @Test
    void forCoursesWithNoneMatchesNoCourse() {
        assertTrue(EventQuery.forCourses().courses().isEmpty());
    }

    @Test
    void forCoursesRejectsNulls() {
        assertThrows(NullPointerException.class, () -> EventQuery.forCourses((Course[]) null));
        assertThrows(NullPointerException.class, () -> EventQuery.forCourses(Course.CPEN221, null));
    }

    @Test
    void forEventTypesSetsOnlyEventTypes() {
        EventQuery q = EventQuery.forEventTypes(TypeField.Exam.class);
        assertEquals(new EventQuery(null, List.of(TypeField.Exam.class), null, null), q);
    }

    @Test
    void forEventTypesRejectsNullElement() {
        assertThrows(NullPointerException.class,
                () -> EventQuery.forEventTypes(TypeField.Exam.class, null));
    }

    @Test
    void betweenSetsOnlyDates() {
        assertEquals(new EventQuery(null, null, T0, T1), EventQuery.between(T0, T1));
        assertThrows(IllegalArgumentException.class, () -> EventQuery.between(T1, T0));
    }

    @Test
    void beforeSetsOnlyUpperBound() {
        EventQuery q = EventQuery.before(T1);
        assertEquals(Instant.MIN, q.afterDate());
        assertEquals(T1, q.beforeDate());
    }

    @Test
    void afterSetsOnlyLowerBound() {
        EventQuery q = EventQuery.after(T0);
        assertEquals(T0, q.afterDate());
        assertEquals(Instant.MAX, q.beforeDate());
    }

    // ------------------------------------------------------------ with... methods

    static final EventQuery BASE = new EventQuery(List.of(Course.CPEN221),
            List.of(TypeField.Exam.class), T0, T1);

    @Test
    void withCoursesReplacesOnlyCourses() {
        EventQuery q = BASE.withCourses(Course.MATH253);
        assertEquals(new EventQuery(List.of(Course.MATH253), List.of(TypeField.Exam.class), T0, T1), q);
        assertEquals(List.of(Course.CPEN221), BASE.courses());   // original unchanged
    }

    @Test
    void withEventTypesReplacesOnlyEventTypes() {
        EventQuery q = BASE.withEventTypes(TypeField.Deadline.class);
        assertEquals(new EventQuery(List.of(Course.CPEN221), List.of(TypeField.Deadline.class), T0, T1), q);
        assertEquals(List.of(TypeField.Exam.class), BASE.eventTypes());   // original unchanged
    }

    @Test
    void withAfterReplacesOnlyLowerBound() {
        Instant mid = Instant.parse("2026-12-01T11:00:00Z");
        EventQuery q = BASE.withAfter(mid);
        assertEquals(new EventQuery(List.of(Course.CPEN221), List.of(TypeField.Exam.class), mid, T1), q);
        assertEquals(T0, BASE.afterDate());   // original unchanged
    }

    @Test
    void withAfterNullRemovesLowerBound() {
        assertEquals(Instant.MIN, BASE.withAfter(null).afterDate());
    }

    @Test
    void withAfterRejectsCrossingUpperBound() {
        assertThrows(IllegalArgumentException.class,
                () -> BASE.withAfter(T1.plusSeconds(1)));
    }

    @Test
    void withBeforeReplacesOnlyUpperBound() {
        Instant later = T1.plusSeconds(3600);
        EventQuery q = BASE.withBefore(later);
        assertEquals(new EventQuery(List.of(Course.CPEN221), List.of(TypeField.Exam.class), T0, later), q);
        assertEquals(T1, BASE.beforeDate());   // original unchanged
    }

    @Test
    void withBeforeNullRemovesUpperBound() {
        assertEquals(Instant.MAX, BASE.withBefore(null).beforeDate());
    }

    @Test
    void withBeforeRejectsCrossingLowerBound() {
        assertThrows(IllegalArgumentException.class,
                () -> BASE.withBefore(T0.minusSeconds(1)));
    }

    // ------------------------------------------------------------ confirmedOnly

    @Test
    void confirmedOnlyDefaultsToFalse() {
        assertFalse(EventQuery.all().confirmedOnly());
        assertFalse(new EventQuery(null, null, null, null).confirmedOnly());
        assertFalse(EventQuery.forCourses(Course.CPEN221).confirmedOnly());
        assertFalse(EventQuery.between(T0, T1).confirmedOnly());
    }

    @Test
    void canonicalConstructorKeepsConfirmedOnly() {
        assertTrue(new EventQuery(null, null, null, null, true).confirmedOnly());
        assertFalse(new EventQuery(null, null, null, null, false).confirmedOnly());
    }

    @Test
    void withConfirmedOnlyReplacesOnlyThatSetting() {
        EventQuery q = BASE.withConfirmedOnly(true);
        assertEquals(new EventQuery(List.of(Course.CPEN221), List.of(TypeField.Exam.class), T0, T1, true), q);
        assertFalse(BASE.confirmedOnly());   // original unchanged
        assertFalse(q.withConfirmedOnly(false).confirmedOnly());
    }

    @Test
    void otherWithMethodsKeepConfirmedOnly() {
        EventQuery q = BASE.withConfirmedOnly(true);
        assertTrue(q.withCourses(Course.MATH253).confirmedOnly());
        assertTrue(q.withEventTypes(TypeField.Deadline.class).confirmedOnly());
        assertTrue(q.withAfter(null).confirmedOnly());
        assertTrue(q.withBefore(null).confirmedOnly());
    }

    @Test
    void includesConfirmationWhenNotConfirmedOnly() {
        EventQuery q = EventQuery.all();
        assertTrue(q.includesConfirmation(true));
        assertTrue(q.includesConfirmation(false));
    }

    @Test
    void includesConfirmationWhenConfirmedOnly() {
        EventQuery q = EventQuery.all().withConfirmedOnly(true);
        assertTrue(q.includesConfirmation(true));
        assertFalse(q.includesConfirmation(false));
    }
}
