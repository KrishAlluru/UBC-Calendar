package ca.ubc.gdaay;
import java.io.Serializable;
import java.net.URI;
import java.time.Instant;
import java.util.Objects;

/**
 * The type-specific details of a calendar event. Every event is exactly one of these
 * kinds, and the kind is given by the runtime type:
 * <ul>
 *   <li>{@link Deadline}: something due at a time, with an optional link;</li>
 *   <li>{@link Exam}: a sitting with a start time, and an optional end time and
 *       location;</li>
 *   <li>{@link StudySession}: either an {@link OnlineStudySession} with a link, or an
 *       {@link InPersonStudySession} with a location, each with a start time and an
 *       optional end time.</li>
 * </ul>
 *
 * <p>All implementations are immutable records, so two TypeFields are {@code equals}
 * iff they are the same kind and every component is equal. That is what
 * {@link Event#isDuplicateOf} relies on.
 *
 * <p>This interface only checks what makes a value well formed on its own: required
 * components are non-null, and an end time, if present, is after the start time. Rules
 * that depend on the rest of the app are checked elsewhere: length caps on locations
 * and links by {@link Event}, and times falling within the academic session by
 * {@link ContributeController}.
 *
 * <p>Links are stored as {@link URI}s, not {@link java.net.URL}s, because
 * {@code URL.equals} looks host names up on the network and treats different hosts
 * with the same address as equal. Every link must be an absolute {@code http} or
 * {@code https} URI with a host, so that a link shown to other users can never run
 * code (for example a {@code javascript:} link).
 *
 * <p>All times are instants in UTC.
 */
public sealed interface TypeField extends Serializable {

    /**
     * A deadline: something due at {@code dueAt}.
     *
     * <p>Rep invariant: {@code dueAt != null}; {@code link} is null or a valid link
     * (see {@link TypeField}).
     *
     * @param dueAt when the deadline is due; never null
     * @param link  a link with more information (for example the assignment page), or
     *              null if there is none; if present, an absolute http or https URI
     */
    record Deadline(Instant dueAt, URI link) implements TypeField {
        /**
         * @throws NullPointerException     if dueAt is null
         * @throws IllegalArgumentException if link is not null and is not an absolute
         *                                  http or https URI with a host
         */
        public Deadline {
            Objects.requireNonNull(dueAt, "dueAt");
            if (link != null) {
                validateLink(link);
            }
        }
    }

    /**
     * An exam that starts at {@code startAt}.
     *
     * <p>Rep invariant: {@code startAt != null}; if {@code endAt != null} then
     * {@code endAt} is strictly after {@code startAt}. {@code endAt} and {@code location}
     * may be null.
     *
     * @param startAt  when the exam starts; never null
     * @param endAt    when the exam ends, strictly after startAt, or null if not known
     * @param location where the exam is held, or null if not known
     */
    record Exam(Instant startAt, Instant endAt, String location) implements TypeField {
        /**
         * @throws NullPointerException     if startAt is null
         * @throws IllegalArgumentException if endAt is not null and is not strictly after
         *                                  startAt
         */
        public Exam {
            Objects.requireNonNull(startAt, "startAt");
            validateEndAfterStart(startAt, endAt);
            // endAt and location may be null
        }
    }

    /**
     * A study session, held either online ({@link OnlineStudySession}) or in person
     * ({@link InPersonStudySession}). Use {@code StudySession.class} to refer to both
     * kinds at once, for example in an {@link EventQuery}.
     */
    sealed interface StudySession extends TypeField {
        /**
         * @return when the session starts; never null
         */
        Instant startAt();

        /**
         * @return when the session ends, strictly after {@link #startAt()}, or null if not
         *         known
         */
        Instant endAt();
    }

    /**
     * A study session held online at {@code link}.
     *
     * <p>Rep invariant: {@code startAt != null}; {@code link} is a valid link (see
     * {@link TypeField}); if {@code endAt != null} then {@code endAt} is strictly after
     * {@code startAt}.
     *
     * @param startAt when the session starts; never null
     * @param endAt   when the session ends, strictly after startAt, or null if not known
     * @param link    where to join the session (for example a Zoom link); never null,
     *                and an absolute http or https URI
     */
    record OnlineStudySession(Instant startAt, Instant endAt, URI link)
            implements StudySession {
        /**
         * @throws NullPointerException     if startAt or link is null
         * @throws IllegalArgumentException if endAt is not null and is not strictly after
         *                                  startAt, or if link is not an absolute http or
         *                                  https URI with a host
         */
        public OnlineStudySession {
            Objects.requireNonNull(startAt, "startAt");
            Objects.requireNonNull(link, "link");
            validateLink(link);
            validateEndAfterStart(startAt, endAt);
            // endAt may be null
        }
    }

    /**
     * A study session held in person at {@code location}.
     *
     * <p>Rep invariant: {@code startAt != null} and {@code location != null}; if
     * {@code endAt != null} then {@code endAt} is strictly after {@code startAt}.
     *
     * @param startAt  when the session starts; never null
     * @param endAt    when the session ends, strictly after startAt, or null if not known
     * @param location where the session is held; never null
     */
    record InPersonStudySession(Instant startAt, Instant endAt, String location)
            implements StudySession {
        /**
         * @throws NullPointerException     if startAt or location is null
         * @throws IllegalArgumentException if endAt is not null and is not strictly after
         *                                  startAt
         */
        public InPersonStudySession {
            Objects.requireNonNull(startAt, "startAt");
            Objects.requireNonNull(location, "location");
            validateEndAfterStart(startAt, endAt);
            // endAt may be null
        }
    }

    /**
     * Checks that an optional end time is after its start time.
     *
     * @param startAt the start time; must not be null
     * @param endAt   the end time, or null if there is none
     * @throws IllegalArgumentException if endAt is not null and is not strictly after
     *                                  startAt
     */
    private static void validateEndAfterStart(Instant startAt, Instant endAt) {
        if (endAt != null && !endAt.isAfter(startAt)) {
            throw new IllegalArgumentException("endAt must be after startAt");
        }
    }

    /**
     * Checks that a link is safe to store and show: an absolute URI whose scheme is
     * {@code http} or {@code https} (in any case) and that has a host.
     *
     * @param link the link to check; must not be null
     * @throws IllegalArgumentException if link is relative, has another scheme (such as
     *                                  {@code javascript:} or {@code file:}), or has no
     *                                  host
     */
    private static void validateLink(URI link) {
        String scheme = link.getScheme();
        if (!link.isAbsolute()
                || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || link.getHost() == null) {
            throw new IllegalArgumentException(
                    "link must be an absolute http or https URL: " + link);
        }
    }
}
