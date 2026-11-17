package ca.ubc.gdaay;
import java.time.Instant;
import java.util.List;
public record EventQuery(List<Course> courses, Instant afterDate, Instant beforeDate) {

    public EventQuery {
        courses = (courses == null) ? List.of(Course.values()) : List.copyOf(courses);
        afterDate = (afterDate == null) ? Instant.MIN : afterDate;
        beforeDate = (beforeDate == null) ? Instant.MAX : beforeDate;

        if (beforeDate.isBefore(afterDate)) {
            throw new IllegalArgumentException("beforeDate must not be before afterDate");
        }
    }

    // All courses, all dates
    public static EventQuery all() {
        return new EventQuery(null, null, null);
    }

    public static EventQuery forCourses(Course... courses) {
        return new EventQuery(List.of(courses), null, null);
    }

    public static EventQuery between(Instant afterDate, Instant beforeDate) {
        return new EventQuery(null, afterDate, beforeDate);
    }

    public static EventQuery before(Instant beforeDate) {
        return new EventQuery(null, null, beforeDate);
    }

    public static EventQuery after(Instant afterDate) {
        return new EventQuery(null, afterDate, null);
    }

    // "With" methods to refine a query
    public EventQuery withCourses(Course... courses) {
        return new EventQuery(List.of(courses), afterDate, beforeDate);
    }

    public EventQuery withAfter(Instant afterDate) {
        return new EventQuery(courses, afterDate, beforeDate);
    }

    public EventQuery withBefore(Instant beforeDate) {
        return new EventQuery(courses, afterDate, beforeDate);
    }
}
