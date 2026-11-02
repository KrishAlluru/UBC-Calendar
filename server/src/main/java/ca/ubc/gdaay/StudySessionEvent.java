package ca.ubc.gdaay;

import java.time.Instant;
import java.util.Objects;

public class StudySessionEvent extends Event {
    private static final long serialVersionUID = 1L;
    private TypeField.StudySession details;

    public StudySessionEvent(EventID eid, UserID creator, Course course, String name,
                             TypeField.StudySession details) {
        super(eid, creator, course, name);
        this.details = Objects.requireNonNull(details, "details");
    }

    public TypeField.StudySession getDetails() { return details; }

    public void setDetails(TypeField.StudySession details) {
        this.details = Objects.requireNonNull(details, "details");
    }

    @Override
    public TypeField getTypeField() { return details; }

    @Override
    public Instant getTime() { return details.startAt(); }
}