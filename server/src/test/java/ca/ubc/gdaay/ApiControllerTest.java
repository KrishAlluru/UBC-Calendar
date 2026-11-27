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
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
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
    void mineIsTrueOnlyForTheCreator() throws Exception {
        HttpResponse<String> created = send("POST", "/api/events", MP1, null);
        String alice = sessionCookie(created).orElseThrow();
        assertTrue(json(created).get("event").get("mine").asBoolean());
        JsonNode forAlice = json(send("GET", "/api/events", null, alice)).get("events").get(0);
        JsonNode forBob = json(send("GET", "/api/events", null, null)).get("events").get(0);
        assertTrue(forAlice.get("mine").asBoolean());
        assertFalse(forBob.get("mine").asBoolean());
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

    // ---------- PATCH /api/events/{id} ----------

    private static String studySession(String name, String location) {
        return """
                {"event": {"name": "%s", "type": "studySession", "course": "CPEN221",
                  "typeFields": {"startAt": "2026-11-22T18:00:00Z", "endAt": null,
                                 "format": "inPerson", "locationOrLink": "%s"}}}""".formatted(name, location);
    }

    private static final String MP1_FIXED = """
            {"event": {"name": "MP1", "type": "deadline", "course": "CPEN221",
              "typeFields": {"dueAt": "2026-11-21T18:00:00Z", "link": "https://canvas.ubc.ca/"}}}""";

    /** A new user's session cookie, from a request that doesn't change anything. */
    private String newUser() throws Exception {
        // /api/events reads the session (so a new visitor gets a cookie); /api/courses doesn't
        return sessionCookie(send("GET", "/api/events", null, null)).orElseThrow();
    }

    private static int id(HttpResponse<String> response) throws Exception {
        return json(response).get("event").get("id").asInt();
    }

    @Test
    void creatorChangesStudySessionInPlace() throws Exception {
        HttpResponse<String> created = send("POST", "/api/events", studySession("Review", "IKB"), null);
        String alice = sessionCookie(created).orElseThrow();
        int sessionId = id(created);

        HttpResponse<String> changed = send("PATCH", "/api/events/" + sessionId,
                studySession("Review", "DMP 110"), alice);

        assertEquals(200, changed.statusCode());
        JsonNode event = json(changed).get("event");
        assertEquals(sessionId, event.get("id").asInt());   // same event, changed in place
        assertEquals("DMP 110", event.get("typeFields").get("locationOrLink").asText());
        assertEquals("DMP 110", json(send("GET", "/api/events/" + sessionId, null, alice))
                .get("event").get("typeFields").get("locationOrLink").asText());
    }

    @Test
    void otherUsersCannotChangeAStudySession() throws Exception {
        int sessionId = id(send("POST", "/api/events", studySession("Review", "IKB"), null));
        HttpResponse<String> response = send("PATCH", "/api/events/" + sessionId,
                studySession("Review", "DMP 110"), newUser());
        assertEquals(403, response.statusCode());
        assertTrue(json(response).get("reason").asText().contains(String.valueOf(sessionId)));
    }

    @Test
    void forbiddenResponseDoesNotRevealUserIds() throws Exception {
        HttpResponse<String> created = send("POST", "/api/events", studySession("Review", "IKB"), null);
        String alice = sessionCookie(created).orElseThrow();
        String bob = newUser();
        HttpResponse<String> response = send("PATCH", "/api/events/" + id(created),
                studySession("Review", "DMP 110"), bob);
        assertFalse(response.body().contains(alice.substring("session=".length())));
        assertFalse(response.body().contains(bob.substring("session=".length())));
    }

    @Test
    void correctingADeadlineCreatesANewEventAndMarksTheOriginal() throws Exception {
        int original = id(send("POST", "/api/events", MP1, null));
        String bob = newUser();

        HttpResponse<String> response = send("PATCH", "/api/events/" + original, MP1_FIXED, bob);

        assertEquals(201, response.statusCode());
        JsonNode corrected = json(response).get("event");
        assertTrue(corrected.get("id").asInt() != original);
        assertEquals("2026-11-21T18:00:00Z", corrected.get("typeFields").get("dueAt").asText());
        // Bob's vote on the original is now a mark for deletion.
        assertEquals(-1, json(send("GET", "/api/events/" + original, null, bob))
                .get("event").get("myVote").asInt());
    }

    @Test
    void correctionMatchingAnExistingEventReturns200() throws Exception {
        int original = id(send("POST", "/api/events", MP1, null));
        int existing = id(send("POST", "/api/events", MP1_FIXED, null));   // someone already added it

        HttpResponse<String> response = send("PATCH", "/api/events/" + original, MP1_FIXED, newUser());

        assertEquals(200, response.statusCode());
        assertEquals(existing, id(response));
    }

    @Test
    void updatingAnUnknownEventGives404() throws Exception {
        assertEquals(404, send("PATCH", "/api/events/12345", MP1_FIXED, null).statusCode());
    }

    @Test
    void updatingADeletedEventGives410() throws Exception {
        int original = id(send("POST", "/api/events", MP1, null));
        send("POST", "/api/events/" + original + "/vote", "{\"vote\": -1}", newUser());
        send("POST", "/api/events/" + original + "/vote", "{\"vote\": -1}", newUser());   // now deleted
        assertEquals(410, send("PATCH", "/api/events/" + original, MP1_FIXED, newUser()).statusCode());
    }

    @Test
    void changingTheKindOfEventGives400() throws Exception {
        HttpResponse<String> session = send("POST", "/api/events", studySession("Review", "IKB"), null);
        String alice = sessionCookie(session).orElseThrow();
        assertEquals(400, send("PATCH", "/api/events/" + id(session), MP1_FIXED, alice).statusCode());

        int deadline = id(send("POST", "/api/events", MP1, null));
        assertEquals(400, send("PATCH", "/api/events/" + deadline,
                studySession("Review", "IKB"), newUser()).statusCode());
    }

    @Test
    void malformedUpdatesGive400() throws Exception {
        int original = id(send("POST", "/api/events", MP1, null));
        assertEquals(400, send("PATCH", "/api/events/abc", MP1_FIXED, null).statusCode());
        assertEquals(400, send("PATCH", "/api/events/" + original, "not json", null).statusCode());
        assertEquals(400, send("PATCH", "/api/events/" + original, "{}", null).statusCode());
        String badLink = MP1_FIXED.replace("https://canvas.ubc.ca/", "javascript:alert(1)");
        assertEquals(400, send("PATCH", "/api/events/" + original, badLink, null).statusCode());
    }

    @Test
    void correctionsCountTowardTheRateLimit() throws Exception {
        String alice = newUser();
        for (int i = 0; i < ContributeController.MAX_PROPOSALS; i++) {
            String body = MP1.replace("\"MP1\"", "\"MP" + (100 + i) + "\"");
            assertEquals(201, send("POST", "/api/events", body, alice).statusCode());
        }
        int someoneElses = id(send("POST", "/api/events", MIDTERM, null));
        String fixed = MIDTERM.replace("HEBB 100", "HEBB 200");
        assertEquals(429, send("PATCH", "/api/events/" + someoneElses, fixed, alice).statusCode());
    }

    // ---------- DELETE /api/events/{id} ----------

    @Test
    void creatorDeletesTheirStudySession() throws Exception {
        HttpResponse<String> created = send("POST", "/api/events", studySession("Review", "IKB"), null);
        String alice = sessionCookie(created).orElseThrow();
        int sessionId = id(created);

        HttpResponse<String> response = send("DELETE", "/api/events/" + sessionId, null, alice);

        assertEquals(200, response.statusCode());
        JsonNode event = json(response).get("event");
        assertEquals(sessionId, event.get("id").asInt());
        assertTrue(event.get("deleted").asBoolean());
        // it is gone from every view afterwards
        assertEquals(410, send("GET", "/api/events/" + sessionId, null, alice).statusCode());
        assertEquals(0, json(send("GET", "/api/events", null, alice)).get("events").size());
    }

    @Test
    void otherUsersCannotDeleteAStudySession() throws Exception {
        int sessionId = id(send("POST", "/api/events", studySession("Review", "IKB"), null));
        HttpResponse<String> response = send("DELETE", "/api/events/" + sessionId, null, newUser());
        assertEquals(403, response.statusCode());
        assertEquals(200, send("GET", "/api/events/" + sessionId, null, null).statusCode());   // still there
    }

    @Test
    void forbiddenDeleteDoesNotRevealUserIds() throws Exception {
        HttpResponse<String> created = send("POST", "/api/events", studySession("Review", "IKB"), null);
        String alice = sessionCookie(created).orElseThrow();
        String bob = newUser();
        HttpResponse<String> response = send("DELETE", "/api/events/" + id(created), null, bob);
        assertFalse(response.body().contains(alice.substring("session=".length())));
        assertFalse(response.body().contains(bob.substring("session=".length())));
    }

    @Test
    void deadlinesAndExamsCannotBeDeleted() throws Exception {
        HttpResponse<String> deadline = send("POST", "/api/events", MP1, null);
        String alice = sessionCookie(deadline).orElseThrow();
        assertEquals(400, send("DELETE", "/api/events/" + id(deadline), null, alice).statusCode());

        HttpResponse<String> exam = send("POST", "/api/events", MIDTERM, alice);
        assertEquals(400, send("DELETE", "/api/events/" + id(exam), null, alice).statusCode());
        assertEquals(200, send("GET", "/api/events/" + id(exam), null, alice).statusCode());   // still there
    }

    @Test
    void deletingTwiceGives410() throws Exception {
        HttpResponse<String> created = send("POST", "/api/events", studySession("Review", "IKB"), null);
        String alice = sessionCookie(created).orElseThrow();
        assertEquals(200, send("DELETE", "/api/events/" + id(created), null, alice).statusCode());
        assertEquals(410, send("DELETE", "/api/events/" + id(created), null, alice).statusCode());
    }

    @Test
    void deletingAnUnknownEventGives404() throws Exception {
        assertEquals(404, send("DELETE", "/api/events/12345", null, null).statusCode());
    }

    @Test
    void deletingWithABadIdGives400() throws Exception {
        assertEquals(400, send("DELETE", "/api/events/abc", null, null).statusCode());
    }

    // ---------- error handlers ----------

    /** Makes every later database call fail with an SQLException ("no such table"). */
    private void breakDatabase() throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + tempDir.resolve("test.db"));
                Statement s = c.createStatement()) {
            s.execute("DROP TABLE votes");
            s.execute("DROP TABLE events");
        }
    }

    /** A model whose reads fail with an unexpected exception, standing in for a server bug. */
    private static final class BuggyModel extends SharedCalendarModel {
        static final String SECRET = "internal detail that must not reach the client";

        BuggyModel(javax.sql.DataSource db) {
            super(db);
        }

        @Override
        public List<Event> returnFilteredEvents(Course[] courses, Instant beforeDate, Instant afterDate) {
            throw new UnsupportedOperationException(SECRET);
        }

        @Override
        public Event getEvent(EventID eid) {
            throw new ArithmeticException(SECRET);
        }
    }

    /** Starts a second server on a buggy model; the caller must stop it. */
    private Javalin startBuggyApp() throws Exception {
        Javalin buggy = Main.create(new BuggyModel(Database.open(tempDir.resolve("buggy.db").toString())));
        buggy.start(0);
        return buggy;
    }

    private static HttpResponse<String> sendTo(Javalin server, String method, String path, String body)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + server.port() + path))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body))
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void databaseErrorsGive500WithAGenericReason() throws Exception {
        breakDatabase();
        for (String[] request : new String[][] {
                {"GET", "/api/events", null},
                {"GET", "/api/events/1", null},
                {"POST", "/api/events", MP1},
                {"POST", "/api/events/1/vote", "{\"vote\": 1}"}}) {
            HttpResponse<String> response = send(request[0], request[1], request[2], null);
            String what = request[0] + " " + request[1];
            assertEquals(500, response.statusCode(), what);
            assertEquals("database error", json(response).get("reason").asText(), what);
            // the SQLite message ("no such table: events") stays in the server log
            assertFalse(response.body().contains("no such table"), what);
        }
    }

    @Test
    void unexpectedErrorsGive500WithoutDetails() throws Exception {
        Javalin buggy = startBuggyApp();
        try {
            for (String path : new String[] {"/api/events", "/api/events/1"}) {
                HttpResponse<String> response = sendTo(buggy, "GET", path, null);
                assertEquals(500, response.statusCode(), path);
                assertEquals("internal error", json(response).get("reason").asText(), path);
                assertFalse(response.body().contains(BuggyModel.SECRET), path);
            }
        } finally {
            buggy.stop();
        }
    }

    @Test
    void badRequestsStill400WithTheCatchAllHandler() throws Exception {
        // BadRequestException is more specific than Exception, so its handler must still win.
        HttpResponse<String> response = send("POST", "/api/events", "not json", null);
        assertEquals(400, response.statusCode());
        assertEquals("body is not valid json", json(response).get("reason").asText());
    }

    @Test
    void handledErrorsAreNotTurnedInto500() throws Exception {
        // Errors the routes handle themselves keep their own status.
        assertEquals(404, send("GET", "/api/events/12345", null, null).statusCode());
        assertEquals(404, send("POST", "/api/events/12345/vote", "{\"vote\": 1}", null).statusCode());
    }
}
