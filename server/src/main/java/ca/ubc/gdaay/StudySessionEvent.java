package ca.ubc.gdaay;

import java.time.Instant;
import java.util.Objects;

public class StudySessionEvent extends Event {
    private static final long serialVersionUID = 1L;
    private TypeField.StudySession details;

    /**
     * Constructs a new {@code StudySessionEvent} with the given parameters. <br>
     * Creates new {@code userVotes} {@code HashMap}, sets {@code score}
     * to 0 and initializes {@code deleted} and {@code confirmed} as false.
     * @param eid
     * @param creator
     * @param course
     * @param name
     * @param details the study session's online or in-person details
     * @throws NullPointerException if eid, creator, course, name, or details are null
     * @throws IllegalArgumentException if name is empty or longer than 35 characters
     */
    public StudySessionEvent(EventID eid, UserID creator, Course course, String name,
                             TypeField.StudySession details) {
        super(eid, creator, course, name);
        this.details = Objects.requireNonNull(details, "details");
    }

    /**
     * @return the non-null, immutable study session details (online or in-person) of this event
     */
    public TypeField.StudySession getDetails() {
        return details;
    }

    public void setDetails(TypeField.StudySession details) {
        this.details = Objects.requireNonNull(details, "details");
    }

    /**
     * @return the same object as getDetails()
     */
    @Override
    public TypeField getTypeField() {
        return details;
    }

    /**
     * @return the non-null start time of this study session
     */
    @Override
    public Instant getTime() {
        return details.startAt();
    }
}
