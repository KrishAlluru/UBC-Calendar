package ca.ubc.gdaay;

import java.time.Instant;
import java.util.Objects;

public class DeadlineEvent extends Event {
    private static final long serialVersionUID = 1L;
    private TypeField.Deadline details;

    /**
     * Constructs a new {@code DeadlineEvent} with the given parameters. <br>
     * Creates new {@code userVotes} {@code HashMap}, sets {@code score}
     * to 0 and initializes {@code deleted} and {@code confirmed} as false.
     * @param eid
     * @param creator
     * @param course
     * @param name
     * @param details the deadline's due time and optional link
     * @throws NullPointerException if eid, creator, course, name, or details are null
     * @throws IllegalArgumentException if name is empty or longer than 35 characters
     */
    public DeadlineEvent(EventID eid, UserID creator, Course course, String name,
                         TypeField.Deadline details) {
        super(eid, creator, course, name);
        this.details = Objects.requireNonNull(details, "details");
    }

    /**
     * @return the non-null, immutable deadline details (due time and optional link) of this event
     */
    public TypeField.Deadline getDetails() {
        return details;
    }

    public void setDetails(TypeField.Deadline details) {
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
     * @return the non-null time this deadline is due
     */
    @Override
    public Instant getTime() {
        return details.dueAt();
    }
}
