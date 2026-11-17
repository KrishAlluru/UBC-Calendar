package ca.ubc.gdaay;

import static ca.ubc.gdaay.EventTest.CREATOR;
import static ca.ubc.gdaay.EventTest.EID;
import static ca.ubc.gdaay.EventTest.T0;
import static ca.ubc.gdaay.EventTest.T1;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ExamEventTest {

    private static ExamEvent make(TypeField.Exam d) {
        return new ExamEvent(EID, CREATOR, Course.MATH253, "Midterm", d);
    }

    @Test
    void constructorRejectsNullDetails() {
        assertThrows(NullPointerException.class, () -> make(null));
    }

    @Test
    void detailsRequireStartTime() {
        assertThrows(NullPointerException.class, () -> new TypeField.Exam(null, T1, "DMP 110"));
    }

    @Test
    void endMustBeAfterStart() {
        assertThrows(IllegalArgumentException.class, () -> new TypeField.Exam(T1, T0, "DMP 110"));
        assertThrows(IllegalArgumentException.class, () -> new TypeField.Exam(T0, T0, "DMP 110"));
    }

    @Test
    void endAndLocationAreOptional() {
        ExamEvent e = make(new TypeField.Exam(T0, null, null));
        assertNull(e.getDetails().endAt());
        assertNull(e.getDetails().location());
    }

    @Test
    void getTimeIsStartTime() {
        ExamEvent e = make(new TypeField.Exam(T0, T1, "DMP 110"));
        assertEquals(T0, e.getTime());
    }

    @Test
    void getTypeFieldIsSameObjectAsGetDetails() {
        TypeField.Exam d = new TypeField.Exam(T0, T1, "DMP 110");
        ExamEvent e = make(d);
        assertSame(d, e.getDetails());
        assertSame(e.getDetails(), e.getTypeField());
    }

    @Test
    void setDetailsReplacesDetailsAndTime() {
        ExamEvent e = make(new TypeField.Exam(T0, T1, "DMP 110"));
        TypeField.Exam moved = new TypeField.Exam(T1, null, "SWNG 121");
        e.setDetails(moved);
        assertSame(moved, e.getDetails());
        assertSame(moved, e.getTypeField());
        assertEquals(T1, e.getTime());
        e.checkInvariant();
    }

    @Test
    void setDetailsRejectsNullAndKeepsOldDetails() {
        TypeField.Exam d = new TypeField.Exam(T0, T1, "DMP 110");
        ExamEvent e = make(d);
        assertThrows(NullPointerException.class, () -> e.setDetails(null));
        assertSame(d, e.getDetails());
    }

    @Test
    void usableAsEvent() {
        Event e = make(new TypeField.Exam(T0, T1, "DMP 110"));
        e.applyVote(new UserID(1), Vote.DOWNVOTE);
        assertEquals(-1, e.getScore());
        assertEquals(T0, e.getTime());
    }
}
