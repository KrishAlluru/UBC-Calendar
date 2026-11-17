package ca.ubc.gdaay;
import java.io.Serializable;

public record EventID(int eid) implements Comparable<EventID>, Serializable {
    @Override
    public int compareTo(EventID other) {
        return Integer.compare(eid, other.eid);
    }
}
