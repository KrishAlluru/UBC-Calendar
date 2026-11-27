package ca.ubc.gdaay;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An event in the json shape described in docs/API.md. Jackson serializes this record
 * as-is, so its component names are the json field names. The creator is left out on
 * purpose so that no user id ever reaches a client (#62).
 */
record EventJson(int id, String name, String type, String course, boolean deleted,
                 int score, boolean confirmed, int myVote, Map<String, Object> typeFields) {

    /**
     * @param event  the event to convert
     * @param viewer the user the response is for, used for {@code myVote}
     * @return {@code event} in the api's json shape, with times as iso-8601 utc strings
     * @throws NullPointerException if event or viewer is null
     */
    static EventJson from(Event event, UserID viewer) {
        // LinkedHashMap because optional fields are null, which Map.of rejects
        Map<String, Object> fields = new LinkedHashMap<>();
        String type = switch (event.typeField()) {
            case TypeField.Deadline d -> {
                fields.put("dueAt", iso(d.dueAt()));
                fields.put("link", text(d.link()));
                yield "deadline";
            }
            case TypeField.Exam e -> {
                fields.put("startAt", iso(e.startAt()));
                fields.put("endAt", iso(e.endAt()));
                fields.put("location", e.location());
                yield "exam";
            }
            case TypeField.OnlineStudySession s -> {
                fields.put("startAt", iso(s.startAt()));
                fields.put("endAt", iso(s.endAt()));
                fields.put("format", "online");
                fields.put("locationOrLink", text(s.link()));
                yield "studySession";
            }
            case TypeField.InPersonStudySession s -> {
                fields.put("startAt", iso(s.startAt()));
                fields.put("endAt", iso(s.endAt()));
                fields.put("format", "inPerson");
                fields.put("locationOrLink", s.location());
                yield "studySession";
            }
        };
        Vote mine = event.votes().get(viewer);
        return new EventJson(event.eid().eid(), event.name(), type, event.course().name(),
                event.deleted(), event.score(), event.confirmed(),
                mine == null ? 0 : mine.getValue(), fields);
    }

    private static String iso(Instant time) {
        return time == null ? null : time.toString();
    }

    private static String text(URI link) {
        return link == null ? null : link.toString();
    }
}
