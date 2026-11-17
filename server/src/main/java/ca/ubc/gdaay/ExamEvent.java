package ca.ubc.gdaay;

import java.time.Instant;
import java.util.Objects;

public class ExamEvent extends Event {
    private static final long serialVersionUID = 1L;
    private TypeField.Exam details;

    /**
     * Constructs a new {@code ExamEvent} with the given parameters. <br>
     * Creates new {@code userVotes} {@code HashMap}, sets {@code score}
     * to 0 and initializes {@code deleted} and {@code confirmed} as false.
     * @param eid
     * @param creator
     * @param course
     * @param name
     * @param details the exam's start time, optional end time, and optional location
     * @throws NullPointerException if eid, creator, course, name, or details are null
     * @throws IllegalArgumentException if name is empty or longer than 35 characters
     */
    public ExamEvent(EventID eid, UserID creator, Course course, String name,
                     TypeField.Exam details) {
        super(eid, creator, course, name);
        this.details = Objects.requireNonNull(details, "details");
    }

    /**
     * @return the non-null, immutable exam details (start, optional end, optional location) of this event
     */
    public TypeField.Exam getDetails() {
        return details;
    }

    public void setDetails(TypeField.Exam details) {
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
     * @return the non-null start time of this exam
     */
    @Override
    public Instant getTime() {
        return details.startAt();
    }
}
