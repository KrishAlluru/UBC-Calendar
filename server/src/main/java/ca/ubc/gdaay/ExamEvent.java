package ca.ubc.gdaay;

import java.time.Instant;
import java.util.Objects;

public class ExamEvent extends Event {
    private static final long serialVersionUID = 1L;
    private TypeField.Exam details;

    public ExamEvent(EventID eid, UserID creator, Course course, String name,
                     TypeField.Exam details) {
        super(eid, creator, course, name);
        this.details = Objects.requireNonNull(details, "details");
    }

    public TypeField.Exam getDetails() { return details; }

    public void setDetails(TypeField.Exam details) {
        this.details = Objects.requireNonNull(details, "details");
    }

    @Override
    public TypeField getTypeField() { return details; }

    @Override
    public Instant getTime() { return details.startAt(); }
}