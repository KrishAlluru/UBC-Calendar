package ca.ubc.gdaay;

import java.net.URI;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Routes each endpoint in docs/API.md to the internal controller that handles it. This is
 * the only class that uses Javalin's Context: it reads the request, calls one controller,
 * and writes back what the controller returns. It holds no calendar logic of its own.
 */
class ApiController {
    static final String SESSION_COOKIE = "session";
    private static final int SESSION_MAX_AGE_SECONDS = 31_536_000;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = LoggerFactory.getLogger(ApiController.class);

    private final GetController getController;
    private final FilteredController filteredController;
    private final ContributeController contributeController;
    private final VoteController voteController;
    private final UpdateController updateController;

    /**
     * @param model the shared calendar model every controller works on
     * @throws NullPointerException if model is null
     */
    ApiController(SharedCalendarModel model) {
        this.getController = new GetController(model);
        this.filteredController = new FilteredController(model);
        this.contributeController = new ContributeController(model);
        this.voteController = new VoteController(model);
        // Shares contributeController, so replacing a deadline or exam counts toward the
        // same rate limit as adding one.
        this.updateController = new UpdateController(model, contributeController);
    }

    /**
     * Adds every /api route to {@code routes}.
     */
    void register(RoutesConfig routes) {
        routes.get("/api/courses", this::getCourses);
        routes.get("/api/events", this::getEvents);
        routes.post("/api/events", this::addEvent);
        routes.get("/api/events/{id}", this::getEvent);
        routes.post("/api/events/{id}/vote", this::vote);
        routes.patch("/api/events/{id}", this::updateEvent);
        routes.delete("/api/events/{id}", this::deleteEvent);
        routes.exception(BadRequestException.class, (e, ctx) ->
                ctx.status(HttpStatus.BAD_REQUEST).json(Map.of("reason", e.getMessage())));
        routes.exception(SQLException.class, (e, ctx) -> {
            // The client only learns that it was a database error; the details stay in the log.
            LOG.error("database error handling {} {}", ctx.method(), ctx.path(), e);
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).json(Map.of("reason", "database error"));
        });
        // Anything not handled above is a bug in the server, not a bad request. Javalin uses
        // the most specific matching handler, so the two handlers above still take priority.
        routes.exception(Exception.class, (e, ctx) -> {
            LOG.error("unexpected error handling {} {}", ctx.method(), ctx.path(), e);
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).json(Map.of("reason", "internal error"));
        });
    }

    /** GET /api/courses: lists every supported course code. Doesn't need a session. */
    private void getCourses(Context ctx) {
        ctx.json(Map.of("courses", Arrays.stream(Course.values()).map(Course::name).toList()));
    }

    /**
     * GET /api/events: lists the non-deleted events matching the course, type, date and
     * confirmed query parameters (see {@link FilteredController#getEvents}). Dates are UTC
     * days: {@code after} includes its day and {@code before} excludes its day. An
     * {@code after} later than {@code before} gives an empty list rather than an error.
     */
    private void getEvents(Context ctx) throws SQLException {
        UserID user = user(ctx);
        List<Course> courses = parseCourses(ctx.queryParam("course"));
        List<Class<? extends TypeField>> types = parseTypes(ctx.queryParam("type"));
        LocalDate after = parseDate("after", ctx.queryParam("after"));
        LocalDate before = parseDate("before", ctx.queryParam("before"));
        boolean confirmedOnly = parseBoolean("confirmed", ctx.queryParam("confirmed"));
        if (after != null && before != null && after.isAfter(before)) {
            ctx.json(Map.of("events", List.of()));
            return;
        }
        EventQuery query = new EventQuery(courses, types,
                after == null ? null : startOfDay(after),
                before == null ? null : startOfDay(before),
                confirmedOnly);
        List<Event> events = filteredController.getEvents(query);
        ctx.json(Map.of("events", events.stream().map(e -> EventJson.from(e, user)).toList()));
    }

    /**
     * GET /api/events/{id}: returns one event, as the user sees it (with their own vote).
     * Answers 404 if no event has that id and 410 if it has been deleted.
     */
    private void getEvent(Context ctx) throws SQLException {
        UserID user = user(ctx);
        EventID eid = parseId(ctx.pathParam("id"));
        try {
            Event event = getController.getEvent(eid);
            if (event.deleted()) {
                ctx.status(HttpStatus.GONE).json(Map.of("reason", "event with id " + eid.eid() + " has been deleted"));
                return;
            }
            ctx.json(Map.of("event", EventJson.from(event, user)));
        } catch (NoSuchElementException e) {
            ctx.status(HttpStatus.NOT_FOUND).json(Map.of("reason", e.getMessage()));
        }
    }

    /**
     * POST /api/events: proposes a new event (see {@link ContributeController#addEvent}).
     * Answers 201 if it was stored as a new event, or 200 if it matched an existing event,
     * which the user is now recorded as endorsing.
     */
    private void addEvent(Context ctx) throws SQLException {
        UserID user = user(ctx);
        Submission event = parseSubmission(ctx);
        Contribution stored;
        try {
            stored = contributeController.addEvent(
                    user, event.course(), event.name(), event.fields());
        } catch (IllegalStateException e) {
            ctx.status(HttpStatus.TOO_MANY_REQUESTS).json(Map.of("reason", e.getMessage()));
            return;                                             // <- needed
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());      // throwing also leaves the method
        }

        // Only reached if addEvent succeeded, so stored is definitely assigned here.
        HttpStatus status = stored.created() ? HttpStatus.CREATED : HttpStatus.OK;
        ctx.status(status).json(Map.of("event", EventJson.from(stored.event(), user)));
    }

    /**
     * PATCH /api/events/{id}: changes a study session in place, or replaces a deadline or
     * exam with a corrected one (see {@link UpdateController#updateEvent}).
     */
    private void updateEvent(Context ctx) throws SQLException {
        UserID user = user(ctx);
        EventID eid = parseId(ctx.pathParam("id"));
        Submission event = parseSubmission(ctx);
        Contribution result;
        try {
            result = updateController.updateEvent(
                    user, eid, event.course(), event.name(), event.fields());
        } catch (NoSuchElementException e) {
            ctx.status(HttpStatus.NOT_FOUND).json(Map.of("reason", e.getMessage()));
            return;
        } catch (EventDeletedException e) {
            ctx.status(HttpStatus.GONE).json(Map.of("reason", e.getMessage()));
            return;
        } catch (NotCreatorException e) {
            // the message names only the event, never a user id (#62)
            ctx.status(HttpStatus.FORBIDDEN).json(Map.of("reason", e.getMessage()));
            return;
        } catch (IllegalStateException e) {
            ctx.status(HttpStatus.TOO_MANY_REQUESTS).json(Map.of("reason", e.getMessage()));
            return;
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }

        // 200 for a changed study session or a replacement that matched an existing event,
        // 201 for a replacement stored as a new event.
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        ctx.status(status).json(Map.of("event", EventJson.from(result.event(), user)));
    }

    /**
     * DELETE /api/events/{id}: lets the creator of a study session delete it (#20; see
     * {@link UpdateController#deleteEvent}). Deadlines and exams can't be deleted this way;
     * they are deleted by marks for deletion. Returns the session as it was just before
     * deletion, with {@code deleted} true.
     */
    private void deleteEvent(Context ctx) throws SQLException {
        UserID user = user(ctx);
        EventID eid = parseId(ctx.pathParam("id"));
        Event deleted;
        try {
            deleted = updateController.deleteEvent(user, eid);
        } catch (NoSuchElementException e) {
            ctx.status(HttpStatus.NOT_FOUND).json(Map.of("reason", e.getMessage()));
            return;
        } catch (EventDeletedException e) {
            ctx.status(HttpStatus.GONE).json(Map.of("reason", e.getMessage()));
            return;
        } catch (NotCreatorException e) {
            // the message names only the event, never a user id (#62)
            ctx.status(HttpStatus.FORBIDDEN).json(Map.of("reason", e.getMessage()));
            return;
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());   // not a study session
        }
        ctx.json(Map.of("event", EventJson.from(deleted, user)));
    }

    /**
     * POST /api/events/{id}/vote: records the user's vote, -1, 0 or 1 (see
     * {@link VoteController#voteForEvent}), and returns the event's new score, confirmation
     * and deletion state.
     */
    private void vote(Context ctx) throws SQLException {
        UserID user = user(ctx);
        EventID eid = parseId(ctx.pathParam("id"));
        JsonNode value = parseBody(ctx).get("vote");
        Vote vote = switch (value == null || !value.isInt() ? 2 : value.asInt()) {
            case -1 -> Vote.DOWNVOTE;
            case 0 -> Vote.REMOVE;
            case 1 -> Vote.UPVOTE;
            default -> throw new BadRequestException("body must be {\"vote\": -1 | 0 | 1}");
        };
        try {
            VoteRecord result = voteController.voteForEvent(user, eid, vote);
            // LinkedHashMap keeps the field order shown in docs/API.md
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("score", result.score());
            body.put("confirmed", result.confirmed());
            body.put("deleted", result.deleted());
            body.put("myVote", result.myVote().getValue());
            body.put("changed", result.changed());
            ctx.json(body);
        } catch (EventDeletedException e) {
            ctx.status(HttpStatus.GONE).json(Map.of("reason", e.getMessage()));
        } catch (OwnEventVoteException e) {
            ctx.status(HttpStatus.FORBIDDEN).json(Map.of("reason", "you can't vote on an event you created"));
        } catch (NoSuchElementException e) {
            ctx.status(HttpStatus.NOT_FOUND).json(Map.of("reason", e.getMessage()));
        } catch (IllegalStateException e) {
            ctx.status(HttpStatus.TOO_MANY_REQUESTS).json(Map.of("reason", e.getMessage()));
        } catch (IllegalArgumentException e) {
            ctx.status(HttpStatus.BAD_REQUEST).json(Map.of("reason", e.getMessage()));
        }
    }

    /**
     * Reads the user from the session cookie. A request with a missing or malformed cookie
     * gets a new user id, sent back in a Set-Cookie header, and is then handled normally.
     * The id is cached on the request so the cookie is set at most once.
     */
    static UserID user(Context ctx) {
        UserID cached = ctx.attribute(SESSION_COOKIE);
        if (cached != null) {
            return cached;
        }
        UserID user = null;
        String cookie = ctx.cookie(SESSION_COOKIE);
        if (cookie != null) {
            try {
                user = new UserID(UUID.fromString(cookie));
            } catch (IllegalArgumentException e) {
                user = null;
            }
        }
        if (user == null) {
            user = UserID.random();
            ctx.header("Set-Cookie", SESSION_COOKIE + "=" + user.uid() + "; Path=/; HttpOnly; Secure;"
                    + " SameSite=Lax; Max-Age=" + SESSION_MAX_AGE_SECONDS);
        }
        ctx.attribute(SESSION_COOKIE, user);
        return user;
    }

    /** The parts of an {"event": {...}} request body that addEvent and updateEvent need. */
    private record Submission(String name, Course course, TypeField fields) {}

    /**
     * Reads an {"event": {...}} body, as sent to POST and PATCH /api/events.
     *
     * @throws BadRequestException if the body is malformed, or if the type-specific details
     *                             are rejected (for example a javascript: link or an end
     *                             time before the start)
     */
    private static Submission parseSubmission(Context ctx) {
        JsonNode event = parseBody(ctx).get("event");
        if (event == null || !event.isObject()) {
            throw new BadRequestException("body must be {\"event\": {...}}");
        }
        String name = requiredText(event, "name");
        Course course = parseCourse(requiredText(event, "course"));
        String type = requiredText(event, "type");
        try {
            // the TypeField constructors also reject bad values, such as a javascript: link
            return new Submission(name, course, parseTypeFields(type, event.get("typeFields")));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }
    }

    /**
     * Builds the type-specific details for an event of the given API {@code type}
     * (deadline, exam or studySession) from its {@code typeFields} object.
     *
     * @throws BadRequestException      if a field is missing or has the wrong form
     * @throws IllegalArgumentException if a TypeField constructor rejects a value
     */
    private static TypeField parseTypeFields(String type, JsonNode fields) {
        if (fields == null || !fields.isObject()) {
            throw new BadRequestException("typeFields must be an object");
        }
        return switch (type) {
            case "deadline" -> new TypeField.Deadline(
                    requiredTime(fields, "dueAt"), optionalLink(fields, "link"));
            case "exam" -> new TypeField.Exam(requiredTime(fields, "startAt"),
                    optionalTime(fields, "endAt"), optionalText(fields, "location"));
            case "studySession" -> {
                Instant start = requiredTime(fields, "startAt");
                Instant end = optionalTime(fields, "endAt");
                String locationOrLink = requiredText(fields, "locationOrLink");
                yield switch (requiredText(fields, "format")) {
                    case "inPerson" -> new TypeField.InPersonStudySession(start, end, locationOrLink);
                    case "online" -> new TypeField.OnlineStudySession(start, end, link(locationOrLink));
                    default -> throw new BadRequestException("format must be inPerson or online");
                };
            }
            default -> throw new BadRequestException("type must be deadline, exam or studySession");
        };
    }

    /** @return the request body as a json object; throws BadRequestException if it isn't one */
    private static JsonNode parseBody(Context ctx) {
        try {
            JsonNode body = JSON.readTree(ctx.body());
            if (body == null || !body.isObject()) {
                throw new BadRequestException("body must be a json object");
            }
            return body;
        } catch (JsonProcessingException e) {
            throw new BadRequestException("body is not valid json");
        }
    }

    /**
     * @return the string {@code field} of {@code node}; throws BadRequestException if
     * missing or not a string
     */
    private static String requiredText(JsonNode node, String field) {
        String text = optionalText(node, field);
        if (text == null) {
            throw new BadRequestException(field + " is required");
        }
        return text;
    }

    /**
     * @return the string {@code field} of {@code node}, or null if missing or null; throws
     * BadRequestException if not a string
     */
    private static String optionalText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw new BadRequestException(field + " must be a string");
        }
        return value.asText();
    }

    /**
     * @return the UTC time {@code field} of {@code node}; throws BadRequestException if
     * missing or malformed
     */
    private static Instant requiredTime(JsonNode node, String field) {
        return parseTime(field, requiredText(node, field));
    }

    /**
     * @return the UTC time {@code field} of {@code node}, or null if missing; throws
     * BadRequestException if malformed
     */
    private static Instant optionalTime(JsonNode node, String field) {
        String text = optionalText(node, field);
        return text == null ? null : parseTime(field, text);
    }

    /**
     * @return {@code text} as an instant like 2026-01-01T12:00:00Z; throws
     * BadRequestException otherwise
     */
    private static Instant parseTime(String field, String text) {
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            throw new BadRequestException(field + " must be a utc time like 2026-01-01T12:00:00Z");
        }
    }

    /**
     * @return the link {@code field} of {@code node}, or null if missing; throws
     * BadRequestException if not a valid URI
     */
    private static URI optionalLink(JsonNode node, String field) {
        String text = optionalText(node, field);
        return text == null ? null : link(text);
    }

    /**
     * @return {@code text} as a URI; throws BadRequestException if it isn't valid URI syntax.
     *         Whether it is a safe http(s) link is checked by TypeField.
     */
    private static URI link(String text) {
        try {
            return new URI(text);
        } catch (java.net.URISyntaxException e) {
            throw new BadRequestException("'" + text + "' is not a valid link");
        }
    }

    /** @return the first instant of {@code date} in UTC */
    private static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /** @return the event id in a path; throws BadRequestException if it isn't an integer */
    private static EventID parseId(String text) {
        try {
            return new EventID(Integer.parseInt(text));
        } catch (NumberFormatException e) {
            throw new BadRequestException("event id must be an integer, got '" + text + "'");
        }
    }

    /**
     * @return the course with this code (spaces around it are ignored); throws
     * BadRequestException if unknown
     */
    private static Course parseCourse(String name) {
        try {
            return Course.valueOf(name.trim());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("unknown course '" + name.trim() + "'");
        }
    }

    /**
     * @return the comma-separated courses in {@code text}, or null (every course) if it is
     * missing or blank
     */
    private static List<Course> parseCourses(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        List<Course> courses = new ArrayList<>();
        for (String name : text.split(",")) {
            courses.add(parseCourse(name));
        }
        return courses;
    }

    /**
     * @return the comma-separated event types in {@code text}, or null (every type) if it
     * is missing or blank
     */
    private static List<Class<? extends TypeField>> parseTypes(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        List<Class<? extends TypeField>> types = new ArrayList<>();
        for (String name : text.split(",")) {
            types.add(switch (name.trim()) {
                case "deadline" -> TypeField.Deadline.class;
                case "exam" -> TypeField.Exam.class;
                case "studySession" -> TypeField.StudySession.class;
                default -> throw new BadRequestException("unknown type '" + name.trim() + "'");
            });
        }
        return types;
    }

    /**
     * @return true or false from {@code text}, or false if it is missing or blank; throws
     * BadRequestException otherwise
     */
    private static boolean parseBoolean(String param, String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return switch (text) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new BadRequestException(param + " must be true or false");
        };
    }

    /**
     * @return the date like 2026-01-01 in {@code text}, or null if it is missing or blank;
     * throws BadRequestException otherwise
     */
    private static LocalDate parseDate(String param, String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new BadRequestException(param + " must be a date like 2026-01-01, got '" + text + "'");
        }
    }

    /** A malformed request; becomes a 400 response with its message as the reason. */
    private static class BadRequestException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        BadRequestException(String reason) {
            super(reason);
        }
    }
}
