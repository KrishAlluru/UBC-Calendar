package ca.ubc.gdaay;

import java.time.Instant;
import java.util.Objects;

public class DeadlineEvent extends Event {
    private static final long serialVersionUID = 1L;
    private TypeField.Deadline details;

    public DeadlineEvent(EventID eid, UserID creator, Course course, String name,
                         TypeField.Deadline details) {
        super(eid, creator, course, name);
        this.details = Objects.requireNonNull(details, "details");
    }

    public TypeField.Deadline getDetails() { return details; }

    public void setDetails(TypeField.Deadline details) {
        this.details = Objects.requireNonNull(details, "details");
    }

    @Override
    public TypeField getTypeField() { return details; }

    @Override
    public Instant getTime() { return details.dueAt(); }
}