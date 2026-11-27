package ca.ubc.gdaay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EventJsonTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final UserID USER = UserID.random();
    private static final Instant START = Instant.parse("2026-11-20T18:00:00Z");

    private static Event event(int id, Course course, String name, TypeField fields) {
        return new Event(new EventID(id), USER, course, name, fields, Map.of(), false);
    }

    private static JsonNode toJson(Event event) {
        return JSON.valueToTree(EventJson.from(event, USER));
    }

    @Test
    void deadlineHasCommonFieldsAndDueAt() {
        JsonNode json = toJson(event(7, Course.CPEN221, "MP1",
                new TypeField.Deadline(START, URI.create("https://canvas.ubc.ca/"))));
        assertEquals(7, json.get("id").asInt());
        assertEquals("MP1", json.get("name").asText());
        assertEquals("deadline", json.get("type").asText());
        assertEquals("CPEN221", json.get("course").asText());
        assertEquals(false, json.get("deleted").asBoolean());
        assertEquals(0, json.get("score").asInt());
        assertEquals(false, json.get("confirmed").asBoolean());
        assertEquals("2026-11-20T18:00:00Z", json.get("typeFields").get("dueAt").asText());
        assertEquals("https://canvas.ubc.ca/", json.get("typeFields").get("link").asText());
    }

    @Test
    void examWritesMissingOptionalFieldsAsNull() {
        JsonNode fields = toJson(event(1, Course.MATH253, "Midterm",
                new TypeField.Exam(START, null, null))).get("typeFields");
        assertEquals("2026-11-20T18:00:00Z", fields.get("startAt").asText());
        assertTrue(fields.get("endAt").isNull());
        assertTrue(fields.get("location").isNull());
    }

    @Test
    void studySessionsUseFormatAndLocationOrLink() {
        JsonNode inPerson = toJson(event(1, Course.CPEN221,
                "Review", new TypeField.InPersonStudySession(START, null, "ICICS X150")));
        assertEquals("studySession", inPerson.get("type").asText());
        assertEquals("inPerson", inPerson.get("typeFields").get("format").asText());
        assertEquals("ICICS X150", inPerson.get("typeFields").get("locationOrLink").asText());

        JsonNode online = toJson(event(2, Course.CPEN221,
                "Review", new TypeField.OnlineStudySession(START, null,
                        URI.create("https://ubc.zoom.us/j/1"))));
        assertEquals("online", online.get("typeFields").get("format").asText());
        assertEquals("https://ubc.zoom.us/j/1", online.get("typeFields").get("locationOrLink").asText());
    }
}
