package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.Javalin;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ApiControllerTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private static final String MP1 = """
            {"event": {"name": "MP1", "type": "deadline", "course": "CPEN221",
              "typeFields": {"dueAt": "2026-11-20T18:00:00Z", "link": "https://canvas.ubc.ca/"}}}""";
    private static final String MIDTERM = """
            {"event": {"name": "Midterm", "type": "exam", "course": "MATH253",
              "typeFields": {"startAt": "2026-11-25T18:00:00Z", "endAt": null, "location": "HEBB 100"}}}""";

    @TempDir
    Path tempDir;
    private Javalin app;

    @BeforeEach
    void setUp() throws Exception {
        app = Main.create(new SharedCalendarModel(Database.open(tempDir.resolve("test.db").toString())));
        app.start(0);
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpResponse<String> send(String method, String path, String body, String cookie)
            throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + app.port() + path))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode json(HttpResponse<String> response) throws Exception {
        return JSON.readTree(response.body());
    }

    /** @return the "session=..." part of the response's Set-Cookie header, if any */
    private static Optional<String> sessionCookie(HttpResponse<String> response) {
        return response.headers().firstValue("Set-Cookie").map(c -> c.split(";")[0]);
    }

    @Test
    void listsCourses() throws Exception {
        HttpResponse<String> response = send("GET", "/api/courses", null, null);
        assertEquals(200, response.statusCode());
        assertEquals(Course.values().length, json(response).get("courses").size());
    }

    @Test
    void newVisitorGetsSessionCookieOnlyOnce() throws Exception {
        HttpResponse<String> first = send("GET", "/api/events", null, null);
        String cookie = sessionCookie(first).orElseThrow();
        assertTrue(cookie.startsWith("session="));
        assertTrue(first.headers().firstValue("Set-Cookie").orElseThrow().contains("HttpOnly"));

        HttpResponse<String> second = send("GET", "/api/events", null, cookie);
        assertFalse(sessionCookie(second).isPresent());
    }

    @Test
    void malformedCookieIsReplaced() throws Exception {
        HttpResponse<String> response = send("GET", "/api/events", null, "session=not-a-uuid");
        assertEquals(200, response.statusCode());
        assertTrue(sessionCookie(response).isPresent());
    }

    @Test
    void createdEventIsReturnedInApiShapeWithoutUserIds() throws Exception {
        HttpResponse<String> response = send("POST", "/api/events", MP1, null);
        assertEquals(201, response.statusCode());
        JsonNode event = json(response).get("event");
        assertEquals("MP1", event.get("name").asText());
        assertEquals("deadline", event.get("type").asText());
        assertEquals("CPEN221", event.get("course").asText());
        assertEquals(1, event.get("score").asInt());
        assertEquals(1, event.get("myVote").asInt());
        assertEquals("2026-11-20T18:00:00Z", event.get("typeFields").get("dueAt").asText());

        String uuid = sessionCookie(response).orElseThrow().substring("session=".length());
        assertFalse(response.body().contains(uuid));
    }

    @Test
    void myVoteIsPerUser() throws Exception {
        String alice = sessionCookie(send("POST", "/api/events", MP1, null)).orElseThrow();
        JsonNode forAlice = json(send("GET", "/api/events", null, alice)).get("events").get(0);
        JsonNode forBob = json(send("GET", "/api/events", null, null)).get("events").get(0);
        assertEquals(1, forAlice.get("myVote").asInt());
        assertEquals(0, forBob.get("myVote").asInt());
    }

    @Test
    void rejectsInvalidEvents() throws Exception {
        String tooLong = MP1.replace("\"MP1\"", "\"" + "x".repeat(Event.MAX_NAME_LENGTH + 1) + "\"");
        String badCourse = MP1.replace("CPEN221", "CPEN999");
        String badType = MP1.replace("\"deadline\"", "\"party\"");
        String missingDue = MP1.replace("\"dueAt\"", "\"due\"");
        String outsideSession = MP1.replace("2026-11-20", "2029-11-15");
        String javascriptLink = MP1.replace("https://canvas.ubc.ca/", "javascript:alert(1)");
        for (String body : new String[] {tooLong, badCourse, badType, missingDue, outsideSession,
                javascriptLink, "{}", "not json"}) {
            HttpResponse<String> response = send("POST", "/api/events", body, null);
            assertEquals(400, response.statusCode(), body);
            assertTrue(json(response).has("reason"), body);
        }
    }

    @Test
    void filtersByCourseTypeAndDate() throws Exception {
        send("POST", "/api/events", MP1, null);
        send("POST", "/api/events", MIDTERM, null);

        assertEquals(2, json(send("GET", "/api/events", null, null)).get("events").size());
        JsonNode exams = json(send("GET", "/api/events?type=exam", null, null)).get("events");
        assertEquals(1, exams.size());
        assertEquals("Midterm", exams.get(0).get("name").asText());
        JsonNode cpen = json(send("GET", "/api/events?course=CPEN221", null, null)).get("events");
        assertEquals("MP1", cpen.get(0).get("name").asText());
        // before is exclusive, so the midterm on the 25th is left out
        assertEquals(1, json(send("GET", "/api/events?after=2026-11-01&before=2026-11-25", null, null))
                .get("events").size());
    }

    @Test
    void afterLaterThanBeforeGivesEmptyList() throws Exception {
        send("POST", "/api/events", MP1, null);
        HttpResponse<String> response = send("GET", "/api/events?after=2026-12-01&before=2026-11-01", null, null);
        assertEquals(200, response.statusCode());
        assertEquals(0, json(response).get("events").size());
    }

    @Test
    void rejectsBadQueryParameters() throws Exception {
        for (String query : new String[] {"course=CPEN999", "type=party", "after=tomorrow",
                "confirmed=maybe"}) {
            assertEquals(400, send("GET", "/api/events?" + query, null, null).statusCode(), query);
        }
    }

    @Test
    void rejectsBadVoteBodies() throws Exception {
        for (String body : new String[] {"{\"vote\": 2}", "{\"vote\": \"1\"}", "{}"}) {
            assertEquals(400, send("POST", "/api/events/1/vote", body, null).statusCode(), body);
        }
        assertEquals(400, send("POST", "/api/events/abc/vote", "{\"vote\": 1}", null).statusCode());
    }
}
