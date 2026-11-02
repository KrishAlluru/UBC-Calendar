package ca.ubc.gdaay;

import java.io.Serializable;

public record UserID(int uid) implements Comparable<UserID>, Serializable {
    public int compareTo(UserID other) {
        return Integer.compare(uid, other.uid);
    }
}