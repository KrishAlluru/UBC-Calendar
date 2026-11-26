package ca.ubc.gdaay;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
/**
 * An immutable snapshot of one calendar event, as read from the database.
 * The database is the source of truth; an {@code Event} is only a representation
 * of a row at the time it was read and does not change when the database does.
 *
 * <p>The kind of event (deadline, exam, online or in-person study session) is given
 * by the runtime type of {@code typeField}.
 *
 * @param eid       the unique, non-null ID of this event
 * @param creator   the non-null ID of the user who created this event
 * @param course    the non-null course this event belongs to
 * @param name      the non-null name of this event, 1 to 35 characters
 * @param typeField the non-null, immutable type-specific data for this event
 * @param deleted   whether the event is deleted by the community
 */
public record Event(EventID eid, UserID creator, Course course, String name,
                    TypeField typeField, Map<UserID,Vote> votes, boolean deleted) {
    /*
     * Rep invariant:
     *   eid, creator, course, name, typeField != null
     *   0 < name.length() <= MAX_NAME_LENGTH
     *   !(deleted && confirmed)
     *   (Whether score, confirmed and deleted agree with the stored votes is an
     *    invariant of the database / SharedCalendarModel, not of a single Event.)
     *
     * Abstraction function:
     *   AF(r) = the calendar event r.eid, created by r.creator, titled r.name, for
     *           course r.course, with type-specific data r.typeField, community score
     *           r.score, confirmed iff r.confirmed and deleted iff r.deleted.
     */
    public static final int MAX_NAME_LENGTH = 35;
    /** The most characters allowed in a location. */
    public static final int MAX_LOCATION_LENGTH = 100;
    /** The most characters allowed in a link. */
    public static final int MAX_LINK_LENGTH = 2048;
    /** The number more endorsements an event needs to have than deletion votes */
    public static final int CONFIRMED_THRESHOLD = 3;
    /** The ratio of endorsements to total votes needed for an endorsement */
    public static final double CONFIRMED_RATIO = 0.80;
    
    /**
     * @throws NullPointerException if eid, creator, course, name, or typeField are null
     * @throws IllegalArgumentException if name is empty or longer than {@value MAX_NAME_LENGTH} 
     * characters, if location is empty or longer than {@value MAX_LOCATION_LENGTH} in the case of a
     * InPersonStudySession or Exam (when added), if link is empty or longer than 
     * {@value MAX_LINK_LENGTH} in the case of an OnlineStudySession, or if the event is both 
     * confirmed and deleted
     */
    public Event {
        Objects.requireNonNull(eid, "eid");
        Objects.requireNonNull(creator, "creator");
        Objects.requireNonNull(course, "course");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(typeField, "typeField");
        Objects.requireNonNull(votes, "votes");
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "name must be 1 to " + MAX_NAME_LENGTH + " characters");
        }
        if(typeField instanceof TypeField.InPersonStudySession inPersonStudySession
            && (inPersonStudySession.location().length() < 1 
            || inPersonStudySession.location().length() > MAX_LOCATION_LENGTH)) {
                throw new IllegalArgumentException(
                    "location must be 1 to " + MAX_LOCATION_LENGTH + " characters");
        }
        if (typeField instanceof TypeField.Exam exam
            && exam.location() != null
            && (exam.location().length() < 1 
            || exam.location().length() > MAX_LOCATION_LENGTH)){
            throw new IllegalArgumentException(
                "location must be 1 to " + MAX_LOCATION_LENGTH + " characters");
        }
        if(typeField instanceof TypeField.OnlineStudySession onlineStudySession
            && onlineStudySession.link().toString().length() > MAX_LINK_LENGTH) {
                throw new IllegalArgumentException(
                    "link must be maximum " + MAX_LINK_LENGTH + " characters");
        }
        if(typeField instanceof TypeField.Deadline deadline
            && deadline.link() != null
            && (deadline.link().toString().length() > MAX_LINK_LENGTH)){
                throw new IllegalArgumentException(
                    "link must be maximum " + MAX_LINK_LENGTH + " characters");
        }
        votes = Map.copyOf(votes);
    }

    /**
     * @return the non-null main time of the event: the due time for deadlines, the start
     *         time otherwise. Used for filtering.
     */
    public Instant time() {
        return switch (typeField) {
            case TypeField.Deadline d -> d.dueAt();
            case TypeField.Exam e -> e.startAt();
            case TypeField.StudySession s -> s.startAt();
        };
    }
    public int score() {
        return votes.values().stream().mapToInt(Vote::getValue).sum();
    }

    /** @return true iff this event is not deleted, its score is at or above {@value CONFIRMED_THRESHOLD} 
     *          and the ratio of endorsements to total votes is at or above {@value CONFIRMED_RATIO}*/
    public boolean confirmed() {
        double endorsements = 0;
        for(Vote vote : votes.values()){
            if(vote.equals(Vote.UPVOTE)) {
                endorsements++;
            }
        }
        return !deleted && score() >= CONFIRMED_THRESHOLD && ((double) endorsements/votes.size() >= CONFIRMED_RATIO);
    }
    /**
     * @param votes every user's current vote on one event
     * @return true iff there are more marks for deletion than endorsements (#40), which
     *         is the same as the score being below zero
     */
    public static boolean meetsDeletionRule(Map<UserID, Vote> votes) {
        int score = 0;
        for (Vote vote : votes.values()) {
            score += vote.getValue();
        }
        return score < 0;
    }
    /**
     * Two events are equal if they have the same id, i.e. they are snapshots of the same
     * stored event. Snapshots read at different times are equal even if the event's
     * details or votes changed in between.
     * @param o the object to compare with
     * @return true iff {@code o} is an Event with the same eid
     * 
     */
    @Override
    public boolean equals(Object o) {
        return o instanceof Event other && eid.equals(other.eid);
    }

    /**
     * @return a hash code consistent with {@link #equals}: it depends only on eid
     */
    @Override
    public int hashCode() {
        return eid.hashCode();
    }

    /**
     * Checks whether this event and {@code other} describe the same proposed event: they
     * have the same course, the same name (as according to {@link nameEquals}), and equal 
     * type-specific data. The id, creator, votes, score, confirmed and deleted state are 
     * not compared, so a resubmission of an existing event is a duplicate of it even 
     * though it has a different id or votes.
     *
     * @param other the event to compare with
     * @return true iff {@code other} has the same course, name and typeField as this event
     * @throws NullPointerException if other is null
     */
    public boolean isDuplicateOf(Event other) {
        Objects.requireNonNull(other, "other");
        return course == other.course
                && nameEquals(this.name(),other.name())
                && typeField.equals(other.typeField);
    }
    /**
     * Checks whether two names are the same once cleaned (see {@link #clean}), so names
     * that differ only in case, spaces or punctuation are treated as equal.
     *
     * @param name1 a name
     * @param name2 another name
     * @return true iff clean(name1) equals clean(name2)
     * @throws NullPointerException if name1 or name2 is null
     */
    public static boolean nameEquals(String name1, String name2) {
        String cleanedName1 = clean(name1);
        String cleanedName2 = clean(name2);
        return cleanedName1.equals(cleanedName2);
    }

    /** Matches every character that is not a letter or a digit (in any language). */
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^\\p{L}\\p{N}]");

    /**
     * Reduces {@code s} to its letters and digits, in lowercase. For example,
     * {@code "MP-1: Review!"} becomes {@code "mp1review"}.
     *
     * @param s the string to clean
     * @return {@code s} with every character that is not a letter or digit removed,
     *         converted to lowercase
     * @throws NullPointerException if s is null
     */
    static String clean(String s) {
        return NON_ALPHANUMERIC.matcher(s).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** @return true iff this event has a link whose host is not on the trusted list */
    public boolean hasUntrustedLink() { 
        //TODO: Test for trusted sites
        return false;
    }
}
