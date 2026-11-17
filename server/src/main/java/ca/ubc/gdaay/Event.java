package ca.ubc.gdaay;


import java.io.Serializable;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
public abstract class Event implements Serializable {
    /*
     * Rep invariant:
     *   eid, creator, course, name, userVotes != null
     *   0 < name.length() <= MAX_NAME_LENGTH
     *   userVotes contains no null keys, no null values, and no Vote.REMOVE values
     *   score == sum of v.getValue() for every v in userVotes.values()
     *   total == userVotes.size()
     *   deleted == (score < 0)
     *   confirmed == (score > 2 && (double) score / total > 0.80)
     *   (so deleted and confirmed are never both true)
     *   (Uniqueness of eid across events is an invariant of SharedCalendarModel,
     *    not of a single Event.)
     *
     * Abstraction function:
     *   AF(r) = a calendar event identified by r.eid, created by user r.creator,
     *           titled r.name, for course r.course, whose type-specific data and
     *           time are given by the subclass (getTypeField(), getTime()), where
     *           - each user u in r.userVotes.keySet() has cast the vote r.userVotes.get(u),
     *             and every other user has not voted,
     *           - the event's community score is r.score from r.total voters,
     *           - the event is considered deleted iff r.deleted,
     *           - the event is considered confirmed iff r.confirmed.
     *
     * Safety from rep exposure:
     *   eid, creator, course, and name are immutable types. userVotes is never
     *   returned directly; getUserVotes() returns an unmodifiable view, and Vote
     *   and UserID are immutable. Subclass details are immutable records.
     */
    private static final int MAX_NAME_LENGTH = 35;
    private static final long serialVersionUID = 1L;
    private final EventID eid;
    private final UserID creator;
    private String name;
    private Course course;
    private final Map<UserID, Vote> userVotes; 
    private int score;
    private int total;
    private boolean deleted;
    private boolean confirmed;
    /**
     * Constructs a new {@code Event} with the given parameters. <br>
     * Creates new {@code userVotes} {@code HashMap}, sets {@code score} 
     * to 0 and initializes {@code deleted} and {@code confirmed} as false.
     * @param eid 
     * @param creator
     * @param course
     * @param name
     * @throws NullPointerException if eid, creator, course, or name are null
     * @throws IllegalArgumentException if name is empty or longer than 35 characters
     */
    protected Event(EventID eid, UserID creator, Course course, String name) {
        this.eid = Objects.requireNonNull(eid, "eid");
        this.creator = Objects.requireNonNull(creator, "creator");
        this.course = Objects.requireNonNull(course, "course");
        this.name = validateName(name);
        this.userVotes = new HashMap<>();
        this.score = 0;
        this.total = 0;
        this.deleted = false;
        this.confirmed = false;
        checkInvariant();
    }

    private static String validateName(String name) {
        Objects.requireNonNull(name, "name");
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "name must be 1 to " + MAX_NAME_LENGTH + " characters");
        }
        return name;
    }
    /**
     * @return the unique, non-null ID of this event
     */
    public EventID getEid() { 
        return eid; 
    }

    /**
     * @return the non-null ID of the user who created this event
     */
    public UserID getCreator() { 
        return creator; 
    }

    /**
     * @return the non-null name of this event
     */
    public String getName() {
        return name;
    }

    /**
     * @return the non-null course this event belongs to
     */
    public Course getCourse() {
        return course;
    }

    /**
     * @return an unmodifiable, read-only view of each user's current vote on this event;
     *         users who have not voted (or removed their vote) are absent, and no value is
     *         Vote.REMOVE. The view reflects later votes applied to this event.
     */
    public Map<UserID, Vote> getUserVotes() {
        return Collections.unmodifiableMap(userVotes);
    }

    /**
     * @return the current score of this event: the sum of the values of all votes in
     *         getUserVotes()
     */
    public int getScore() {
        return score;
    }

    /**
     * Changes the name of this event.
     * @param name the new name, 1 to 35 characters
     * @throws NullPointerException if name is null
     * @throws IllegalArgumentException if name is empty or longer than 35 characters
     */
    public void setName(String name) {
        this.name = validateName(name);
        checkInvariant();
    }

    /**
     * Changes the course of this event.
     * @param course the new course
     * @throws NullPointerException if course is null
     */
    public void setCourse(Course course) {
        this.course = Objects.requireNonNull(course, "course");
        checkInvariant();
    }
    /**
     * Records {@code user}'s vote on this event, replacing any vote they cast before.
     * If {@code vote} is {@code UPVOTE} or {@code DOWNVOTE}, {@code user}'s current
     * vote becomes {@code vote}. If {@code vote} is {@code REMOVE}, {@code user}'s
     * existing vote, if any, is removed; if {@code user} has not voted, the votes
     * are unchanged. <br>
     *
     * After the vote, {@code getScore()} is the sum of {@code getValue()} over all
     * current votes in {@code getUserVotes()}. Let n be the number of users with a
     * current vote. Then:
     * <ul>
     *   <li>if {@code getScore() < 0}, the event is deleted and not confirmed;</li>
     *   <li>else if {@code getScore() > 2} and {@code getScore() / n > 0.80}, the
     *       event is confirmed and not deleted;</li>
     *   <li>otherwise it is neither deleted nor confirmed.</li>
     * </ul>
     *
     * Modifies: this event
     * @param user the voting user
     * @param vote the user's vote
     * @return a VoteRecord holding the score after this vote, whether the event is
     *         now confirmed, whether it is now deleted, and {@code vote}
     * @throws NullPointerException if user or vote is null
     */
    public VoteRecord applyVote(UserID user, Vote vote) {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(vote, "vote");
        if (vote == Vote.REMOVE) {
            if (userVotes.containsKey(user)) {
                score -= userVotes.get(user).getValue();
                userVotes.remove(user);
                total--;
            }
        } else {
            if (!userVotes.containsKey(user)) {
                score += vote.getValue();
                total++;
            } else {
                score += vote.getValue() - userVotes.get(user).getValue();
            }
            userVotes.put(user, vote);
        }
        if (score < 0) {
            deleted = true;
            confirmed = false;
        } else if (score > 2 && ((double) score) / total > 0.80) {
            deleted = false;
            confirmed = true;
        } else {
            deleted = false;
            confirmed = false;
        }
        checkInvariant();
        return new VoteRecord(score, confirmed, deleted, vote);
    }
    /**
     * @return the non-null, immutable type-specific data for this event
     */
    public abstract TypeField getTypeField();

    /**
     * @return the non-null main time of the event: the due time for deadlines, the start
     *         time otherwise. Used for filtering.
     */
    public abstract Instant getTime();

    /**
     * Checks that the rep invariant holds. Assertions only run with {@code java -ea}.
     */
    protected void checkInvariant() {
        assert eid != null : "eid is null";
        assert creator != null : "creator is null";
        assert course != null : "course is null";
        assert name != null : "name is null";
        assert !name.isEmpty() && name.length() <= MAX_NAME_LENGTH : "bad name length";
        assert userVotes != null : "userVotes is null";

        int sum = 0;
        for (Map.Entry<UserID, Vote> entry : userVotes.entrySet()) {
            assert entry.getKey() != null : "null voter";
            assert entry.getValue() != null : "null vote";
            assert entry.getValue() != Vote.REMOVE : "REMOVE stored as a vote";
            sum += entry.getValue().getValue();
        }
        assert score == sum : "score does not match votes";
        assert total == userVotes.size() : "total does not match number of voters";
        assert deleted == (score < 0) : "deleted is inconsistent with score";
        assert confirmed == (score > 2 && (double) score / total > 0.80)
                : "confirmed is inconsistent with score/total";
    }
}      
