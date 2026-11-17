package ca.ubc.gdaay;

import static ca.ubc.gdaay.EventTest.CREATOR;
import static ca.ubc.gdaay.EventTest.EID;
import static ca.ubc.gdaay.EventTest.T0;
import static ca.ubc.gdaay.EventTest.T1;
import static ca.ubc.gdaay.EventTest.url;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class StudySessionEventTest {

    private static StudySessionEvent make(TypeField.StudySession d) {
        return new StudySessionEvent(EID, CREATOR, Course.CPEN221, "Review", d);
    }

    private static TypeField.OnlineStudySession online() {
        return new TypeField.OnlineStudySession(T0, T1, url("https://zoom.us/j/1"));
    }

    private static TypeField.InPersonStudySession inPerson() {
        return new TypeField.InPersonStudySession(T1, null, "IKB 2nd floor");
    }

    @Test
    void constructorRejectsNullDetails() {
        assertThrows(NullPointerException.class, () -> make(null));
    }

    @Test
    void onlineSessionValidation() {
        assertThrows(NullPointerException.class,
                () -> new TypeField.OnlineStudySession(null, T1, url("https://zoom.us/j/1")));
        assertThrows(NullPointerException.class, () -> new TypeField.OnlineStudySession(T0, T1, null));
        assertThrows(IllegalArgumentException.class,
                () -> new TypeField.OnlineStudySession(T1, T0, url("https://zoom.us/j/1")));
        assertNull(new TypeField.OnlineStudySession(T0, null, url("https://zoom.us/j/1")).endAt());
    }

    @Test
    void inPersonSessionValidation() {
        assertThrows(NullPointerException.class, () -> new TypeField.InPersonStudySession(null, T1, "IKB"));
        assertThrows(NullPointerException.class, () -> new TypeField.InPersonStudySession(T0, T1, null));
        assertThrows(IllegalArgumentException.class, () -> new TypeField.InPersonStudySession(T0, T0, "IKB"));
        assertNull(new TypeField.InPersonStudySession(T0, null, "IKB").endAt());
    }

    @Test
    void getTimeIsStartTimeForBothKinds() {
        assertEquals(T0, make(online()).getTime());
        assertEquals(T1, make(inPerson()).getTime());
    }

    @Test
    void getTypeFieldIsSameObjectAsGetDetails() {
        TypeField.StudySession d = online();
        StudySessionEvent e = make(d);
        assertSame(d, e.getDetails());
        assertSame(e.getDetails(), e.getTypeField());
    }

    @Test
    void setDetailsCanSwitchBetweenOnlineAndInPerson() {
        StudySessionEvent e = make(online());
        TypeField.InPersonStudySession d = inPerson();
        e.setDetails(d);
        assertInstanceOf(TypeField.InPersonStudySession.class, e.getDetails());
        assertSame(d, e.getTypeField());
        assertEquals(T1, e.getTime());
        e.checkInvariant();
    }

    @Test
    void setDetailsRejectsNullAndKeepsOldDetails() {
        TypeField.StudySession d = online();
        StudySessionEvent e = make(d);
        assertThrows(NullPointerException.class, () -> e.setDetails(null));
        assertSame(d, e.getDetails());
    }

    @Test
    void usableAsEvent() {
        Event e = make(inPerson());
        EventTest.castVotes(e, Vote.UPVOTE, Vote.UPVOTE, Vote.UPVOTE);
        assertEquals(3, e.getScore());
        assertEquals(T1, e.getTime());
    }
}
