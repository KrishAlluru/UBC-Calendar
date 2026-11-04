package ca.ubc.gdaay;

import java.io.Serializable;
/**
 * Represents an integer UserID.
 */
public record UserID(int uid) implements Comparable<UserID>, Serializable {
    @Override 
    public int compareTo(UserID other) {
        return Integer.compare(uid, other.uid);
    }
}
