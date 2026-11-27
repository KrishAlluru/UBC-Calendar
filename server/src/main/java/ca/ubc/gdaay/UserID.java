package ca.ubc.gdaay;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/**
 * Identifies one user. The id is the uuid in that user's session cookie.
 */
public record UserID(UUID uid) implements Comparable<UserID>, Serializable {

    /**
     * @throws NullPointerException if uid is null
     */
    public UserID {
        Objects.requireNonNull(uid, "uid");
    }

    /**
     * @return a new user id that no other user has, with overwhelming probability
     */
    public static UserID random() {
        return new UserID(UUID.randomUUID());
    }

    @Override
    public int compareTo(UserID other) {
        return uid.compareTo(other.uid);
    }
}
