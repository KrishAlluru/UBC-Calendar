package ca.ubc.gdaay;
import java.time.Instant;
import java.util.List;

/**
 * An immutable description of which events to fetch: those that belong to one of a set of
 * courses, are of one of a set of event types, whose time ({@link Event#time()}) falls
 * within a date range, and, if asked for, are confirmed. Used by FilteredController to
 * answer {@code GET /api/events}.
 *
 * <p>An event {@code e} matches this query iff all of these hold:
 * <ul>
 *   <li>{@code e.course()} is in {@code courses};</li>
 *   <li>{@code e.typeField()} is an instance of at least one class in {@code eventTypes}
 *       (see {@link #includesType});</li>
 *   <li>{@code afterDate <= e.time() < beforeDate}: the lower bound is inclusive and the
 *       upper bound is exclusive;</li>
 *   <li>if {@code confirmedOnly} is true, {@code e.confirmed()} is true (see
 *       {@link #includesConfirmation}). If it is false, confirmed and unconfirmed events
 *       both match.</li>
 * </ul>
 *
 * <p>Event types are given as {@link TypeField} classes. A concrete record class matches
 * one kind of event, for example {@code TypeField.Deadline.class}. An interface matches
 * every kind that implements it, so {@code TypeField.StudySession.class} matches both
 * online and in-person study sessions.
 *
 * <p>Any component except {@code confirmedOnly} may be given as {@code null} to mean "no
 * restriction":
 * <ul>
 *   <li>a null {@code courses} means every {@link Course};</li>
 *   <li>a null {@code eventTypes} means every event type ({@link #ALL_EVENT_TYPES});</li>
 *   <li>a null {@code afterDate} means no lower bound ({@link Instant#MIN});</li>
 *   <li>a null {@code beforeDate} means no upper bound ({@link Instant#MAX}).</li>
 * </ul>
 * An empty (non-null) {@code courses} or {@code eventTypes} list is different from null:
 * it matches no events.
 *
 * @param courses    the courses to include (duplicates are allowed and have no effect);
 *                   never null after construction
 * @param eventTypes the event types to include, as TypeField classes (duplicates and
 *                   overlapping classes are allowed and have no effect); never null after
 *                   construction
 * @param afterDate  the inclusive lower bound on event time; never null after construction
 * @param beforeDate the exclusive upper bound on event time; never null after construction
 * @param confirmedOnly true to match only confirmed events, false to match events whether
 *                   or not they are confirmed
 */
public record EventQuery(List<Course> courses, List<Class<? extends TypeField>> eventTypes,
                         Instant afterDate, Instant beforeDate, boolean confirmedOnly) {
    /*
     * Rep invariant:
     *   courses, eventTypes, afterDate, beforeDate != null
     *   courses and eventTypes contain no null elements and are unmodifiable
     *   !beforeDate.isBefore(afterDate)
     *
     * Abstraction function:
     *   AF(r) = the set of events e with e.course() in r.courses,
     *           c.isInstance(e.typeField()) for some c in r.eventTypes,
     *           r.afterDate <= e.time() < r.beforeDate, and
     *           e.confirmed() if r.confirmedOnly
     *
     * Safety from rep exposure:
     *   courses and eventTypes are unmodifiable copies (List.copyOf) of the caller's
     *   lists, so neither the caller nor anyone reading them can change them. Instant,
     *   Course and Class are immutable, and confirmedOnly is a primitive.
     */

    /** Every event type: deadlines, exams, and both kinds of study session. */
    public static final List<Class<? extends TypeField>> ALL_EVENT_TYPES = List.of(
            TypeField.Deadline.class,
            TypeField.Exam.class,
            TypeField.OnlineStudySession.class,
            TypeField.InPersonStudySession.class);

    /**
     * Creates a query, replacing each null component with "no restriction".
     *
     * @param courses    the courses to include, or null for every course
     * @param eventTypes the event types to include, or null for every event type
     * @param afterDate  the inclusive lower bound on event time, or null for none
     * @param beforeDate the exclusive upper bound on event time, or null for none
     * @param confirmedOnly true to match only confirmed events
     * @throws NullPointerException     if courses or eventTypes is non-null and contains a
     *                                  null element
     * @throws IllegalArgumentException if beforeDate is before afterDate (after nulls are
     *                                  replaced)
     */
    public EventQuery {
        courses = (courses == null) ? List.of(Course.values()) : List.copyOf(courses);
        eventTypes = (eventTypes == null) ? ALL_EVENT_TYPES : List.copyOf(eventTypes);
        afterDate = (afterDate == null) ? Instant.MIN : afterDate;
        beforeDate = (beforeDate == null) ? Instant.MAX : beforeDate;

        if (beforeDate.isBefore(afterDate)) {
            throw new IllegalArgumentException("beforeDate must not be before afterDate");
        }
    }

    /**
     * Creates a query that matches events whether or not they are confirmed; the same as
     * {@code new EventQuery(courses, eventTypes, afterDate, beforeDate, false)}.
     *
     * @param courses    the courses to include, or null for every course
     * @param eventTypes the event types to include, or null for every event type
     * @param afterDate  the inclusive lower bound on event time, or null for none
     * @param beforeDate the exclusive upper bound on event time, or null for none
     * @throws NullPointerException     if courses or eventTypes is non-null and contains a
     *                                  null element
     * @throws IllegalArgumentException if beforeDate is before afterDate (after nulls are
     *                                  replaced)
     */
    public EventQuery(List<Course> courses, List<Class<? extends TypeField>> eventTypes,
                      Instant afterDate, Instant beforeDate) {
        this(courses, eventTypes, afterDate, beforeDate, false);
    }

    /**
     * Checks whether an event with the given confirmation state is included by this
     * query's {@code confirmedOnly} setting.
     *
     * @param confirmed whether the event is confirmed ({@link Event#confirmed()})
     * @return true iff {@code confirmedOnly} is false or {@code confirmed} is true
     */
    public boolean includesConfirmation(boolean confirmed) {
        return !confirmedOnly || confirmed;
    }

    /**
     * Checks whether events with the given type-specific data are of a type this query
     * includes.
     *
     * @param typeField the type-specific data of an event
     * @return true iff {@code typeField} is an instance of at least one class in
     *         {@code eventTypes}
     * @throws NullPointerException if typeField is null
     */
    public boolean includesType(TypeField typeField) {
        java.util.Objects.requireNonNull(typeField, "typeField");
        for (Class<? extends TypeField> type : eventTypes) {
            if (type.isInstance(typeField)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return a query matching every event: all courses, all event types, no date bounds,
     *         confirmed or not
     */
    public static EventQuery all() {
        return new EventQuery(null, null, null, null);
    }

    /**
     * @param courses the courses to include; passing none gives a query that matches no
     *                events
     * @return a query matching events of every type in any of {@code courses}, with no date
     *         bounds
     * @throws NullPointerException if courses is null or contains a null element
     */
    public static EventQuery forCourses(Course... courses) {
        return new EventQuery(List.of(courses), null, null, null);
    }

    /**
     * @param eventTypes the event types to include, as TypeField classes; passing none
     *                   gives a query that matches no events
     * @return a query matching events of any of {@code eventTypes} in every course, with no
     *         date bounds
     * @throws NullPointerException if eventTypes is null or contains a null element
     */
    @SafeVarargs
    public static EventQuery forEventTypes(Class<? extends TypeField>... eventTypes) {
        return new EventQuery(null, List.of(eventTypes), null, null);
    }

    /**
     * @param afterDate  the inclusive lower bound on event time, or null for none
     * @param beforeDate the exclusive upper bound on event time, or null for none
     * @return a query matching events of every type in every course with
     *         {@code afterDate <= time < beforeDate}
     * @throws IllegalArgumentException if beforeDate is before afterDate
     */
    public static EventQuery between(Instant afterDate, Instant beforeDate) {
        return new EventQuery(null, null, afterDate, beforeDate);
    }

    /**
     * @param beforeDate the exclusive upper bound on event time, or null for none
     * @return a query matching events of every type in every course whose time is before
     *         {@code beforeDate}
     */
    public static EventQuery before(Instant beforeDate) {
        return new EventQuery(null, null, null, beforeDate);
    }

    /**
     * @param afterDate the inclusive lower bound on event time, or null for none
     * @return a query matching events of every type in every course whose time is at or
     *         after {@code afterDate}
     */
    public static EventQuery after(Instant afterDate) {
        return new EventQuery(null, null, afterDate, null);
    }

    /**
     * @param courses the courses to include instead of this query's; passing none gives a
     *                query that matches no events
     * @return a query with the given courses and this query's event types, date bounds and
     *         confirmedOnly setting;
     *         this query is unchanged
     * @throws NullPointerException if courses is null or contains a null element
     */
    public EventQuery withCourses(Course... courses) {
        return new EventQuery(List.of(courses), eventTypes, afterDate, beforeDate, confirmedOnly);
    }

    /**
     * @param eventTypes the event types to include instead of this query's, as TypeField
     *                   classes; passing none gives a query that matches no events
     * @return a query with the given event types and this query's courses, date bounds and
     *         confirmedOnly setting;
     *         this query is unchanged
     * @throws NullPointerException if eventTypes is null or contains a null element
     */
    @SafeVarargs
    public final EventQuery withEventTypes(Class<? extends TypeField>... eventTypes) {
        return new EventQuery(courses, List.of(eventTypes), afterDate, beforeDate, confirmedOnly);
    }

    /**
     * @param afterDate the new inclusive lower bound on event time, or null for none
     * @return a query with this query's courses, event types, upper bound and
     *         confirmedOnly setting and the given
     *         lower bound; this query is unchanged
     * @throws IllegalArgumentException if this query's beforeDate is before afterDate
     */
    public EventQuery withAfter(Instant afterDate) {
        return new EventQuery(courses, eventTypes, afterDate, beforeDate, confirmedOnly);
    }

    /**
     * @param beforeDate the new exclusive upper bound on event time, or null for none
     * @return a query with this query's courses, event types, lower bound and
     *         confirmedOnly setting and the given
     *         upper bound; this query is unchanged
     * @throws IllegalArgumentException if beforeDate is before this query's afterDate
     */
    public EventQuery withBefore(Instant beforeDate) {
        return new EventQuery(courses, eventTypes, afterDate, beforeDate, confirmedOnly);
    }

    /**
     * @param confirmedOnly true to match only confirmed events, false to match events
     *                      whether or not they are confirmed
     * @return a query with the given setting and this query's courses, event types and
     *         date bounds; this query is unchanged
     */
    public EventQuery withConfirmedOnly(boolean confirmedOnly) {
        return new EventQuery(courses, eventTypes, afterDate, beforeDate, confirmedOnly);
    }
}
