package ca.ubc.gdaay;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;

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
import java.util.UUID;

/**
 * Routes each endpoint in docs/API.md to the internal controller that handles it. This is
 * the only class that uses Javalin's Context: it reads the request, calls one controller,
 * and writes back what the controller returns. It holds no calendar logic of its own.
 */
class ApiController {
    static final String SESSION_COOKIE = "session";
    private static final int SESSION_MAX_AGE_SECONDS = 31_536_000;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final GetController getController;
    private final FilteredController filteredController;
    private final ContributeController contributeController;
    private final VoteController voteController;

    /**
     * @param model the shared calendar model every controller works on
     * @throws NullPointerException if model is null
     */
    ApiController(SharedCalendarModel model) {
        this.getController = new GetController(model);
        this.filteredController = new FilteredController(model);
        this.contributeController = new ContributeController(model);
        this.voteController = new VoteController(model);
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
        routes.exception(BadRequestException.class, (e, ctx) ->
                ctx.status(HttpStatus.BAD_REQUEST).json(Map.of("reason", e.getMessage())));
        routes.exception(SQLException.class, (e, ctx) ->
                ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).json(Map.of("reason", "database error")));
    }

    private void getCourses(Context ctx) {
        ctx.json(Map.of("courses", Arrays.stream(Course.values()).map(Course::name).toList()));
    }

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

    private void getEvent(Context ctx) {
        UserID user = user(ctx);
        EventID eid = parseId(ctx.pathParam("id"));
        Event event = getController.getEvent(eid);
        if (event == null) {
            notImplemented(ctx);
            return;
        }
        ctx.json(Map.of("event", EventJson.from(event, user)));
    }

    private void addEvent(Context ctx) throws SQLException {
        UserID user = user(ctx);
        JsonNode event = parseBody(ctx).get("event");
        if (event == null || !event.isObject()) {
            throw new BadRequestException("body must be {\"event\": {...}}");
        }
        String name = requiredText(event, "name");
        Course course = parseCourse(requiredText(event, "course"));
        String type = requiredText(event, "type");
        Event stored;
        try {
            // the TypeField constructors also reject bad values, such as a javascript: link
            TypeField fields = parseTypeFields(type, event.get("typeFields"));
            stored = contributeController.addEvent(user, course, name, fields);
        } catch (IllegalStateException e) {
            ctx.status(HttpStatus.TOO_MANY_REQUESTS).json(Map.of("reason", e.getMessage()));
            return;
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(e.getMessage());
        }
        ctx.status(HttpStatus.CREATED).json(Map.of("event", EventJson.from(stored, user)));
    }

    private void vote(Context ctx) {
        UserID user = user(ctx);
        EventID eid = parseId(ctx.pathParam("id"));
        JsonNode value = parseBody(ctx).get("vote");
        Vote vote = switch (value == null || !value.isInt() ? 2 : value.asInt()) {
            case -1 -> Vote.DOWNVOTE;
            case 0 -> Vote.REMOVE;
            case 1 -> Vote.UPVOTE;
            default -> throw new BadRequestException("body must be {\"vote\": -1 | 0 | 1}");
        };
        VoteRecord result = voteController.voteForEvent(user, eid, vote);
        if (result == null) {
            notImplemented(ctx);
            return;
        }
        // LinkedHashMap keeps the field order shown in docs/API.md
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("score", result.score());
        body.put("confirmed", result.confirmed());
        body.put("deleted", result.deleted());
        body.put("myVote", result.myVote().getValue());
        ctx.json(body);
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

    private static String requiredText(JsonNode node, String field) {
        String text = optionalText(node, field);
        if (text == null) {
            throw new BadRequestException(field + " is required");
        }
        return text;
    }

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

    private static Instant requiredTime(JsonNode node, String field) {
        return parseTime(field, requiredText(node, field));
    }

    private static Instant optionalTime(JsonNode node, String field) {
        String text = optionalText(node, field);
        return text == null ? null : parseTime(field, text);
    }

    private static Instant parseTime(String field, String text) {
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            throw new BadRequestException(field + " must be a utc time like 2026-01-01T12:00:00Z");
        }
    }

    private static URI optionalLink(JsonNode node, String field) {
        String text = optionalText(node, field);
        return text == null ? null : link(text);
    }

    private static URI link(String text) {
        try {
            return new URI(text);
        } catch (java.net.URISyntaxException e) {
            throw new BadRequestException("'" + text + "' is not a valid link");
        }
    }

    private static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static EventID parseId(String text) {
        try {
            return new EventID(Integer.parseInt(text));
        } catch (NumberFormatException e) {
            throw new BadRequestException("event id must be an integer, got '" + text + "'");
        }
    }

    private static Course parseCourse(String name) {
        try {
            return Course.valueOf(name.trim());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("unknown course '" + name.trim() + "'");
        }
    }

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

    private static void notImplemented(Context ctx) {
        ctx.status(HttpStatus.NOT_IMPLEMENTED).json(Map.of("reason", "not implemented yet"));
    }

    /** A malformed request; becomes a 400 response with its message as the reason */
    private static class BadRequestException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        BadRequestException(String reason) {
            super(reason);
        }
    }
}
