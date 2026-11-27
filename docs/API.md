# API
This file is the source of truth for routes, fields, status codes and the session cookie. Server and client
code follow it; a pull request that changes either side of the wire format changes this file too. Rules
about what is valid (lengths, times, courses) live in docs/REQUIREMENTS.md and are linked by number here.

All API endpoints are accessible at `https://ubcdeadlines.ca/api/`. Only requests over `https` are accepted.

All error codes use the following format, and any request may also answer `500 Internal Server Error`
if the database fails:

`400 Bad Request`
```json
{
  "reason": "what you did wrong"
}
```
## Headers
All requests require `Accept: application/json` and `POST` requests require `Content-type: application/json`. Any request
without a valid session cookie (ie, missing or malformed UUID) is assigned a new one with the following response header
and processed normally:

`Set-Cookie: session={token}; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=31536000`

## Types
All events have the following fields:
```json
{
  "id": 0,
  "name": "Sample Event",
  "type": "deadline" | "exam" | "studySession",
  "course": "CPEN221",
  "deleted": false,
  "score": 0,
  "confirmed": false,
  "myVote": 0,
  "mine": false,
  "typeFields": {
    ...
  }
}
```
* `score` is endorsements minus marks for deletion. A study session can't be marked for deletion, so its
  score is the number of people attending.
* `confirmed` follows #41.
* `myVote` is this user's own vote: `1` endorse or attend, `-1` mark for deletion, `0` none.
* `mine` is `true` when this user created the event. The creator's user id itself is never sent (#62).

Deadlines have the following `typeFields`:
```json
"typeFields": {
  "dueAt": "2026-01-01T12:00:00Z",
  "link": "https://canvas.ubc.ca/"      | null
}
```

Exams have the following `typeFields`:
```json
"typeFields": {
  "startAt": "2026-01-01T12:00:00Z",
  "endAt": "2026-01-01T14:00:00Z"       | null,
  "location": "HEBB 100"                | null
}
```

Study sessions have the following `typeFields`:
```json
"typeFields": {
  "startAt": "2026-01-01T12:00:00Z",
  "endAt": "2026-01-01T14:00:00Z"       | null,
  "format": "inPerson" | "online",
  "locationOrLink": "a location or link"
}
```
Note that all times are in universal time with UTC=0.
## Endpoints

---
### GET /courses
Returns a list of all valid courses. Returns exactly the below for the MVP.

#### Responses
`200 OK`
```json
{
  "courses": [
    "CPEN281",
    "CPEN221",
    "CPEN211",
    "MATH253",
    "MATH220"
  ]
}
```
---

### GET /events[?course=][?type=][?before=][?after=][?confirmed=]
Returns a list of non-deleted events, optionally filtered by course, event type, timeframe and
whether they are confirmed. Each filter that is given narrows the result; a filter that is left out
does not restrict it. Events are sorted by time, then by `id`.

| Parameter | Values | Default when omitted |
|---|---|---|
| `course` | One or more course codes from `GET /courses`, comma-separated: `?course=CPEN221,MATH253`. Returns events in any of them. | All courses |
| `type` | One or more of `deadline`, `exam`, `studySession`, comma-separated: `?type=deadline,exam`. Returns events of any of them; `studySession` includes both in-person and online sessions. | All types |
| `after` | A date, `?after=2026-01-01`. Returns events at or after it. | No lower bound |
| `before` | A date, `?before=2026-01-01`. Returns events strictly before it. | No upper bound |
| `confirmed` | `true` or `false`. `?confirmed=true` returns only confirmed events; `false` returns events whether or not they are confirmed. | `false` |

Dates are UTC days, so a client showing a local month should ask for a day extra on each side and place
events by their local time. The date specified in `?after=` must be before or equal to the date specified
in `?before=`, otherwise the returned list will be empty.

Completion is stored only on the user's device (#29), so the server returns completed events like any other and the client hides them if the user chooses to.

#### Responses
`200 OK`
```json
{
  "events": [...]
}
```
`400 Bad Request` if a course, type, date or `confirmed` value is not one of the values above

---

### POST /events
Specifies a new event to be added to the database. The `id`, `deleted`, `score`, `confirmed`, `myVote` and
`mine` fields are not required and are ignored if present. Upon successful creation, this returns the event as stored in the database.

Every time in `typeFields` (`dueAt`, `startAt`, and `endAt` if present) must fall within the current academic
session, UBC Winter Session 2026: at or after `2026-09-08T07:00:00Z` and before `2027-05-01T07:00:00Z`
(8 September 2026 to the end of 30 April 2027, Vancouver time). Any other time is rejected with `400 Bad Request`.

#### Request Body
```json
{
  "event": {...}
}
```
#### Responses

`201 Created`
```json
{
  "event": {...}
}
```
`200 OK` if a matching non-deleted event already exists (#18). No new event is stored; the user is
recorded as endorsing the existing event instead, and it is returned with that endorsement. The client
can use this status to tell the user the event already existed.
```json
{
  "event": {...}
}
```
`400 Bad Request` if the event is malformed or breaks a rule in docs/REQUIREMENTS.md (#21, #22, #23,
#47, #48, #54)

`429 Too Many Requests` if the user exceeds rate limits

---

### GET /events/{id}
Returns the details for an event with the given `id`.
#### Responses
`200 OK`
```json
{
  "event": {...}
}
```
`410 Gone` if the specified event with `id` has been deleted.

`404 Not Found` if the specified `id` does not exist

---

### PATCH /events/{id}
Changes the event with the given `id`. The request body is the same as for `POST /events`, holding
the event as it should be after the change. What happens depends on the kind of event:

* A study session is changed in place, keeping its `id` and its RSVPs. Only the user who created it
  may change it (#20), and only into another study session.
* A deadline or exam is never changed in place (#19). The corrected event is added as if by
  `POST /events`, counting toward the same rate limit, and this user's vote on the original becomes a
  mark for deletion. Any user may do this, including the creator, whose automatic endorsement becomes
  the mark. The corrected event may be a deadline or an exam, but not a study session.

The response holds the event the client should show from now on. For a deadline or exam its `id` is
different from the one in the URL, unless nothing was changed.

#### Request Body
```json
{
  "event": {...}
}
```
#### Responses
`200 OK` if a study session was changed, or if a corrected deadline or exam matches an existing
non-deleted event, which this user is now recorded as endorsing
```json
{
  "event": {...}
}
```
`201 Created` if a corrected deadline or exam was stored as a new event
```json
{
  "event": {...}
}
```
`400 Bad Request` if the event is malformed or fails validation, or if it would change a study session
into another kind of event or the other way round

`403 Forbidden` if the event is a study session this user did not create

`410 Gone` if the specified event with `id` has been deleted.

`404 Not Found` if the specified `id` does not exist

`429 Too Many Requests` if the event is a deadline or exam and the user exceeds rate limits

---

### DELETE /events/{id}
Deletes the study session with the given `id`. Only the user who created it may delete it (#20).
Deletion is permanent: the session no longer appears in `GET /events`, and `GET /events/{id}` answers
`410 Gone`. Deadlines and exams can't be deleted this way; they are deleted when they have more marks for
deletion than endorsements (see `POST /events/{id}/vote`).

No request body is needed.

#### Responses
`200 OK`, returning the session as it was just before deletion, with `deleted` set to `true`
```json
{
  "event": {...}
}
```
`400 Bad Request` if the event is a deadline or exam, not a study session

`403 Forbidden` if the user did not create the study session

`410 Gone` if the specified event with `id` has already been deleted.

`404 Not Found` if the specified `id` does not exist

---

### POST /events/{id}/vote
Specify a new vote for this user to apply to this event, or `0` to remove their vote. Returns the new score, confirmation,
and deletion status of the event.

#### Request Body
```json
{
  "vote": -1 | 0 | 1
}
```
#### Responses
`200 OK`
```json
{
  "score": 1,
  "confirmed": false,
  "deleted": false,
  "myVote": 1,
  "changed": true
}
```
`changed` is `false` if the vote had no effect: the user voted the same way they already had, or
removed a vote they did not have.

`400 Bad Request` if `vote` is not `-1`, `0` or `1`, or if it is `-1` on a study session

`410 Gone` if the specified event with `id` has been deleted.

`404 Not Found` if the specified `id` does not exist

`403 Forbidden` if the user created the event. A creator endorses their event automatically when it is
created, and may not vote on it in any other way, including removing that endorsement with `0`.

---

### DELETE /events/{id}
Deletes a study session this user created (#20). The event is kept in the database with `deleted`
set to `true`, as votes do (#40). To change a study session, the client deletes it and adds a new one.
Deadlines and exams can't be deleted this way; they are deleted by votes.

#### Responses
`204 No Content` if the study session was deleted

`400 Bad Request` if the event is not a study session

`403 Forbidden` if this user did not create the event

`410 Gone` if the specified event with `id` has been deleted.

`404 Not Found` if the specified `id` does not exist

`429 Too Many Requests` if the user exceeds rate limits
