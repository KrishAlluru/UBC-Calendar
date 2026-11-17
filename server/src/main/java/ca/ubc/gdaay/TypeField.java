package ca.ubc.gdaay;
import java.io.Serializable;
import java.net.URL;
import java.time.Instant;
import java.util.Objects;

public sealed interface TypeField extends Serializable {

    record Deadline(Instant dueAt, URL link) implements TypeField {
        public Deadline {
            Objects.requireNonNull(dueAt, "dueAt");
            // link may be null
        }
    }

    record Exam(Instant startAt, Instant endAt, String location) implements TypeField {
        public Exam {
            Objects.requireNonNull(startAt, "startAt");
            validateEndAfterStart(startAt, endAt);
            // endAt and location may be null
        }
    }

    sealed interface StudySession extends TypeField {
        Instant startAt();
        Instant endAt();
    }

    record OnlineStudySession(Instant startAt, Instant endAt, URL link)
            implements StudySession {
        public OnlineStudySession {
            Objects.requireNonNull(startAt, "startAt");
            Objects.requireNonNull(link, "link");
            validateEndAfterStart(startAt, endAt);
            // endAt may be null
        }
    }

    record InPersonStudySession(Instant startAt, Instant endAt, String location)
            implements StudySession {
        public InPersonStudySession {
            Objects.requireNonNull(startAt, "startAt");
            Objects.requireNonNull(location, "location");
            validateEndAfterStart(startAt, endAt);
            // endAt may be null
        }
    }

    // startAt is already known to be non-null when this is called.
    // endAt is optional, so the ordering check only applies when it is present.
    private static void validateEndAfterStart(Instant startAt, Instant endAt) {
        if (endAt != null && !endAt.isAfter(startAt)) {
            throw new IllegalArgumentException("endAt must be after startAt");
        }
    }
}
