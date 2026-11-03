# Milestone 2 — Architecture

## Where else to look for this submission
|  |  |
|---|---|
| Backend codestubs | [server/src/main/java/ca/ubc/gdaay/](server/src/main/java/ca/ubc/gdaay) |
| Frontend codestubs | [web/src/views](web/src/views) |
| API endpoints | [docs/APIproposal.md](docs/APIproposal.md) |

The documents `REQUIREMENTS.md` and `ARCHITECTURE.md` are for our own reference and tracking and are not part of this submission.

---

## Views

### MonthView

* This view represents the calendar of the web app. It renders a month grid, highlights the
  current day, and shows, for each day, the events that pass the user's current filters. It
  holds the client-side copy of the fetched events and the user's current filter selection.
* The view resides only on the client.
* MonthView communicates with FilteredController, FilterView and DayView:
  * MonthView can ask FilteredController for the events in the displayed month that pass the
    user's filters, passing the selected courses and the month's date range.
  * MonthView can ask FilterView to open, and receives the user's new filter selection back
    from it.
  * MonthView can ask DayView to open for a day the user selected, passing that day's events.

### DayView

* This view represents a detailed view of any given day, listing events on that day. For each
  event it shows the course code, name, type, applicable times and completion status, plus
  the per-event actions (endorse, mark for deletion, mark completed, RSVP, modify).
* The view resides only on the client.
* DayView communicates with MonthView, EventView, AddView, FilteredController,
  VoteController and UpdateController:
  * MonthView can ask DayView to open for one day; DayView asks MonthView to re-fetch after
    an action that changes an event.
  * DayView can ask FilteredController for all events on the selected day that pass the
    user's filters, passing the selected courses and that day as the date range.
  * DayView can ask VoteController to record this user's endorsement, mark for deletion,
    RSVP, or removal of any of these on an event, and receives the event's new vote state back.
  * DayView can ask UpdateController to delete a study session this user created.
  * DayView can ask AddView to open prefilled with an event's details, for the "modify" action.
  * DayView can ask EventView to open for one event, passing that event's id.

### EventView

* This view represents a detailed view of any given event, including the event's type-specific
  fields: a deadline's link, an exam's location, or a study session's location or link. It
  shows the “unverified” marker and the warning dialog for links outside the verified
  UBC-affiliated domains.
* The view resides only on the client.
* EventView communicates with DayView and GetController:
  * DayView can ask EventView to open for an event id.
  * EventView can ask GetController for the full stored details of one event by its id, and
    receives either the event, or a not-found or already-deleted answer.

### AddView

* This view represents the menu in charge of adding new crowdsourced events. It is also the
  dialog used by the “modify” action, prefilled with an existing event's details.
* The view resides only on the client.
* AddView communicates with ContributeController, UpdateController and DayView:
  * AddView can ask ContributeController to store a new crowdsourced event with the given
    properties, so that it is visible to all viewers as described under conventions above.
  * ContributeController can tell AddView that validation failed, or that an identical event
    already exists and this user was recorded as endorsing it instead; AddView shows either
    outcome to the user.
  * After a successful "modify", AddView can ask UpdateController to mark the original event
    for deletion by this user.
  * DayView can ask AddView to open prefilled with an existing event's details.

### FilterView

* This view represents the menu in charge of selecting filters to filter events shown in
  MonthView: which courses, which event types, and whether events the user marked completed
  are shown. It persists the selected filters in browser storage so they survive reloads.
* The view resides only on the client. It makes no request to the server; filters take effect
  by MonthView re-querying FilteredController.
* FilterView communicates only with MonthView:
  * MonthView can ask FilterView to open.
  * FilterView can tell MonthView the user's new filter selection, which causes MonthView and
    DayView to be re-populated in accordance with the selected filters.

## Controllers

### ContributeController

* This controller manages user submissions and contributions from AddView; it handles incoming
  data when users add/edit and validates the inputs before saving them. Validation covers the
  course being one of the supported courses, the name/location/link length caps, the times
  falling within the current academic session, end-at-time falling after start-at-time, and
  the per-user rate limit of 20 proposals per rolling 10-minute window.
* It also detects a submission identical to an existing non-deleted event and records the
  submitting user as endorsing that event instead of creating a duplicate, and records the
  creating user as endorsing any event it does create.
* After validating and saving the new contributions, it notifies the calendar model so the
  updated event can be seen across the active views.
* Also handles error responses if the user input validation fails.
* The controller resides only on the server. It is reached by AddView over
  `POST /api/events`.
* ContributeController communicates with AddView and SharedCalendarModel:
  * AddView can ask ContributeController to create an event from a user id, a course, a name
    and the type-specific fields (`addEvent(UserID, Course, String, TypeField)`); it answers
    with the stored event, with the existing event when the submission was a duplicate, or
    with a validation error.
  * ContributeController can ask SharedCalendarModel to store a new event, and receives the
    stored event back.
  * ContributeController can ask SharedCalendarModel to record the submitting user's
    endorsement of the event.

### FilteredController

* This controller manages SharedCalendarModel updating of MonthView and DayView in accordance
  to the filters the users selected in FilterView. It returns only non-deleted events.
* The controller resides only on the server. It is reached by the views over
  `GET /api/events` with the course and date-range query parameters.
* FilteredController communicates with MonthView, DayView and SharedCalendarModel:
  * MonthView and DayView can ask FilteredController for the list of non-deleted events
    matching a set of courses and a date range, as one `EventQuery`
    (`getEvents(EventQuery)`).
  * FilteredController can ask SharedCalendarModel for the events matching that query, and
    receives the matching events back.

### GetController

* This controller returns the stored details of a single event, so EventView can show one
  event without refetching a whole month.
* The controller resides only on the server. It is reached by EventView over
  `GET /api/events/{id}`.
* GetController communicates with EventView and SharedCalendarModel:
  * EventView can ask GetController for one event by its id (`getEvent(EventID)`); the answer
    is the event, not-found when no such event exists, or gone when the event is deleted.
  * GetController can ask SharedCalendarModel for the event with that id.

### UpdateController

* This controller manages the updating of the information and deletion of events on
  SharedCalendarModel. It enforces that only the user who created a study session may modify
  or delete it.
* The controller resides only on the server. It is reached by the views over
  `PATCH /api/events/{id}` and `DELETE /api/events/{id}` *(not yet in the API proposal)*.
* UpdateController communicates with AddView, DayView and SharedCalendarModel:
  * AddView can ask UpdateController to update a given event's course, name and type-specific
    fields (`updateEvent(UserID, EventID, Course, String, TypeField)`).
  * DayView can ask UpdateController to delete an event this user created
    (`deleteEvent(UserID, EventID)`).
  * UpdateController can ask the model to update the information of a given event, and
    receives the updated event back.
  * UpdateController can ask the model to delete a given event, and receives the deleted
    event back.

### VoteController

* This controller records a user's endorsement, mark for deletion, or removal of either, on
  one event, and returns the event's resulting score and its endorsed/deleted status. Study
  session RSVPs use this same path.
* The controller resides only on the server. It is reached by DayView over
  `POST /api/events/{id}/vote`.
* VoteController communicates with DayView and SharedCalendarModel:
  * DayView can ask VoteController to apply one user's vote on one event
    (`voteForEvent(UserID, EventID, Vote)`), where `Vote` is `UPVOTE` for an endorsement or
    RSVP, `DOWNVOTE` for a mark for deletion, and `REMOVE` to withdraw this user's vote.
  * VoteController answers with a `VoteRecord`: the event's new score, its endorsed flag
    (named `confirmed` in the code and the API), its deleted flag, and this user's own vote.
  * VoteController can ask SharedCalendarModel to record that vote and return that
    `VoteRecord`.

## Model

### SharedCalendarModel

* This model stores all the events that have ever been added to any course calendar,
  including the per-user endorsements and marks for deletion, and the marked-as-deleted flag
  that keeps deleted events in the database. It owns the threshold rules: an event becomes
  endorsed at 3 or more net endorsements with an 80% or greater endorsement ratio, and
  becomes deleted once marks for deletion are at least as many as endorsements.
* This model resides on the server, backed by a SQL database so that events persist through
  downtime and deployment, and so that concurrent submissions are stored without loss.
* This model communicates to ContributeController, UpdateController, GetController,
  VoteController, and FilteredController
  * ContributeController can ask the model to store a new event, which becomes visible to all
    viewers as described under conventions above.
  * UpdateController can ask the model to update the information of a given event, which
    becomes visible to all viewers in the same way.
  * UpdateController can ask the model to delete a given event, after which it is visible to
    no viewer.
  * GetController can ask the model for a single event by its id.
  * VoteController can ask the model to record a user's vote on an event and return the
    event's new vote state.
  * FilteredController can ask the model to return the non-deleted events matching a course
    set and date range, which is what MonthView and DayView display.