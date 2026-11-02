package ca.ubc.gdaay;


import java.io.Serializable;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
public abstract class Event implements Serializable {
    private static final long serialVersionUID = 1L;
    private final EventID eid;
    private final UserID creator;
    private String name;
    private Course course;
    private final Map<UserID, Vote> userVotes; 
    private int score;
    private boolean deleted;
    private boolean confirmed;
    protected Event(EventID eid, UserID creator, Course course, String name) {
        this.eid = Objects.requireNonNull(eid, "eid");
        this.creator = Objects.requireNonNull(creator, "creator");
        this.course = Objects.requireNonNull(course, "course");
        this.name = Objects.requireNonNull(name, "name");
        this.userVotes = new HashMap<>();
        this.score = 0;
        this.deleted = false;
        this.confirmed = false;
    }

    public EventID getEid() { return eid; }
    public UserID getCreator() { return creator; }
    public String getName() { return name; }
    public Course getCourse() { return course; }
    public Map<UserID, Vote> getUserVotes() {return Collections.unmodifiableMap(userVotes);}
    public int getscore() {return score;}

    public void setName(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }

    public void setCourse(Course course) {
        this.course = Objects.requireNonNull(course, "course");
    }
    public VoteRecord applyVote(UserID user, Vote vote) {
        if (vote == Vote.REMOVE) {
            if(userVotes.containsKey(user)){
                score -= userVotes.get(user).getValue();
                userVotes.remove(user);
            }
        } else {
            if (!userVotes.containsKey(user)) { score += vote.getValue(); }
            else { score += vote.getValue() - userVotes.get(user).getValue(); }
            userVotes.put(user,vote);
        }
        // TODO: Add threshold for confirmed
        return new VoteRecord(score, confirmed, deleted, vote);
    }
    public void delete(){
        this.deleted = true;
    }
    public void restore(){
        this.deleted = false;
    }
    /** The type-specific data for this event. */
    public abstract TypeField getTypeField();

    /** The main time of the event: due time for deadlines, start time otherwise. Used for filtering. */
    public abstract Instant getTime();
}