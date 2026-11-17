package ca.ubc.gdaay;

import static ca.ubc.gdaay.EventTest.CREATOR;
import static ca.ubc.gdaay.EventTest.EID;
import static ca.ubc.gdaay.EventTest.T0;
import static ca.ubc.gdaay.EventTest.T1;
import static ca.ubc.gdaay.EventTest.url;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class DeadlineEventTest {

    private static DeadlineEvent make(TypeField.Deadline d) {
        return new DeadlineEvent(EID, CREATOR, Course.CPEN221, "MP1", d);
    }

    @Test
    void constructorRejectsNullDetails() {
        assertThrows(NullPointerException.class, () -> make(null));
    }

    @Test
    void detailsRequireDueTime() {
        assertThrows(NullPointerException.class, () -> new TypeField.Deadline(null, null));
    }

    @Test
    void linkIsOptional() {
        DeadlineEvent e = make(new TypeField.Deadline(T0, null));
        assertNull(e.getDetails().link());
    }

    @Test
    void getTimeIsDueTime() {
        DeadlineEvent e = make(new TypeField.Deadline(T0, url("https://canvas.ubc.ca/mp1")));
        assertEquals(T0, e.getTime());
    }

    @Test
    void getTypeFieldIsSameObjectAsGetDetails() {
        TypeField.Deadline d = new TypeField.Deadline(T0, null);
        DeadlineEvent e = make(d);
        assertSame(d, e.getDetails());
        assertSame(e.getDetails(), e.getTypeField());
    }

    @Test
    void setDetailsReplacesDetailsAndTime() {
        DeadlineEvent e = make(new TypeField.Deadline(T0, null));
        TypeField.Deadline later = new TypeField.Deadline(T1, null);
        e.setDetails(later);
        assertSame(later, e.getDetails());
        assertSame(later, e.getTypeField());
        assertEquals(T1, e.getTime());
        e.checkInvariant();
    }

    @Test
    void setDetailsRejectsNullAndKeepsOldDetails() {
        TypeField.Deadline d = new TypeField.Deadline(T0, null);
        DeadlineEvent e = make(d);
        assertThrows(NullPointerException.class, () -> e.setDetails(null));
        assertSame(d, e.getDetails());
    }

    @Test
    void detailsAreValueObjects() {
        // Records are immutable and compare by value, so sharing them is safe.
        assertEquals(new TypeField.Deadline(T0, null), new TypeField.Deadline(T0, null));
    }

    @Test
    void usableAsEvent() {
        Event e = make(new TypeField.Deadline(T0, null));
        e.applyVote(new UserID(1), Vote.UPVOTE);
        assertEquals(1, e.getScore());
        assertEquals(T0, e.getTime());
    }
}
