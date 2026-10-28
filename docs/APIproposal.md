# API
All API endpoints are accessible at `https://<root>/api/`. Only requests over `https` are accepted.

All error codes use the following format:

`400 Bad Request`
```json
{
  "reason": "what you did wrong"
}
```
## Headers
All requests require `Accept: application/json` and `POST`/`PATCH` requests require `Content-type: application/json`. Any request
without a valid session cookie (ie, missing or malformed UUID) is assigned a new one with the following response header
and processed normally:

`Set-Cookie: session={token}; HttpOnly; Secure; SameSite=Lax; Max-Age=31536000`

## Types
All events have the following fields:
```json
{
  "id": 0,
  "name": "Sample Event",
  "type": "deadline" | "exam" | "studySession",
  "course": "CPEN100",
  "deleted": false,
  
  ? --- These fields TBD --- ?
  "score": 0,
  "confirmed": false,
  "myVote": 0,
  ? ------------------------ ?
  
  "typeFields": {
    ...
  }
}
```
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

### GET /events[?course=][?before=][?after=]
Returns a list of non-deleted events, optionally filtered by course. If a filter is specified,
this will only return courses matching at least one filtered course and within the timeframe specified by the user. Specify multiple courses
with `?course=CPEN100,CPEN200,...`. Specify events before a given date with `?before=2026-01-01` and after a given date with `?after=2026-01-01`. 
The date specified in `?after=` must be before or equal to the date specified in `?before=`, otherwise the returned list will be empty.

#### Responses
`200 OK`
```json
{
  "events": [...]
}
```
---

### POST /events
Specifies a new event to be added to the database. The `id`, `score`, `myVote` and `confirmed` fields are
not required and are ignored if present. Upon successful creation, this returns the event as stored in the database.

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
`400 Bad Request` if the event is malformed or fails validation

`409 Conflict` if a matching event already exists, returning the existing event
```json
{
  "event": {...}
}
```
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

Specifies the exact new state to be proposed for an undeleted, unconfirmed event's `typeFields`. Upon successful patching, this returns the
event as stored in the database.

#### Request Body
```json
{
  "typeFields": {...}
}
```
#### Responses

`200 OK`
```json
{
  "event": {...}
}
```
`400 Bad Request` if the `typeFields` are malformed or fail validation

`409 Conflict` if the specified event with `id` has been confirmed and can no longer be edited

`410 Gone` if the specified event with `id` has been deleted.

`404 Not Found` if the specified `id` does not exist

`429 Too Many Requests` if the user exceeds rate limits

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
  "myVote": 1
}
```
`410 Gone` if the specified event with `id` has been deleted.

`404 Not Found` if the specified `id` does not exist
