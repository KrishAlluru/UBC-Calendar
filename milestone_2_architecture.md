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

* This view represents the calendar of the web app.
* This view resides only on the client
* This view communicates with FilteredController, FilterView and DayView
   * The view can ask FilteredController for the events in the displayed month that pass the user's filters
   * The view can ask FilterView to open, and FilterView can tell the view the user's new filter selection
   * The view can ask DayView to open for a day the user selected

### DayView

* This view represents a detailed view of any given day, listing events on that day.
* This view resides only on the client
* This view communicates with MonthView, EventView, AddView, FilteredController, UpdateController and VoteController
   * MonthView can ask the view to open for one day
   * The view can ask FilteredController for the events on that day that pass the user's filters
   * The view can ask VoteController to record this user's endorsement, mark for deletion, RSVP, or removal of any of these on an event, and receives the event's new vote state back
   * The view can ask UpdateController to delete a study session this user created
   * The view can ask AddView to open prefilled with an event's details, for the modify action
   * The view can ask EventView to open for one event

### EventView

* This view represents a detailed view of any given event.
* This view resides only on the client
* This view communicates with DayView and GetController
   * DayView can ask the view to open for one event
   * The view can ask GetController for the full stored details of that event, and receives either the event, or a not-found or already-deleted answer

### AddView

* This view represents the menu in charge of adding new crowdsourced events
* This view resides only on the client
* This view only communicates to ContributeController
   * The view can ask ContributeController to store a new crowdsourced event with the given properties and update MonthView and DayView of all viewers accordingly
   * ContributeController can tell the view that validation failed, which the view shows to the user

### FilterView

* This view represents the menu in charge of selecting filters to filter events shown in MonthView
* This view resides only on the client, and makes no request to the server
* This view only communicates with the FilteredController.
   * It can ask FilteredController to update MonthView and DayView in accordance to the selected filters

## Controllers

### ContributeController

* This controller manages user submissions and contributions from AddView; it handles incoming data when users add/edit and validates the inputs before saving them
* After validating and saving the new contributions, it notifies the calendar models so the updated event can be seen across the active views
* Also handles error responses if the user input validation fails
* This controller resides only on the server
* This controller communicates with AddView and SharedCalendarModel
   * AddView can ask the controller to store a new crowdsourced event with the given properties, and receives the stored event or a validation error back
   * The controller can ask SharedCalendarModel to store that event and update MonthView and DayView of all viewers accordingly

### FilteredController

* This controller manages ShareCalendarModel updating of MonthView and DayView in accordance to the filters the users selected in FilterView
* This controller resides only on the server
* This controller communicates with MonthView, DayView and SharedCalendarModel
   * MonthView and DayView can ask the controller for the events matching a set of courses and a date range
   * The controller can ask SharedCalendarModel for the events matching that query, and receives the matching events back

### GetController

* This controller returns the stored details of a single event, so EventView can show one event without refetching a whole month
* This controller resides only on the server
* This controller communicates with EventView and SharedCalendarModel
   * EventView can ask the controller for one event by its id, and receives the event, not-found, or already-deleted back
   * The controller can ask SharedCalendarModel for the event with that id

### UpdateController

* This controller manages the updating of the information and deletion of events on SharedCalendarModel in accordance to UpdateView
* This controller resides only on the server
* This controller communicates with AddView, DayView and SharedCalendarModel
   * AddView can ask the controller to update a given event's information
   * DayView can ask the controller to delete an event this user created
   * The controller can ask SharedCalendarModel to update or delete that event and update MonthView and DayView of all viewers accordingly

### VoteController

* This controller records a user's endorsement, mark for deletion, or removal of either, on one event, and returns the event's resulting score and its endorsed and deleted status
* This controller resides only on the server
* This controller communicates with DayView and SharedCalendarModel
   * DayView can ask the controller to apply one user's vote on one event, and receives the event's new vote state back
   * The controller can ask SharedCalendarModel to record that vote and return that vote state

## Model

### SharedCalendarModel

* This model stores all the events that have ever been added to any course calendar.
* This model resides on the server
* This model communicates to ContributeController, UpdateController, GetController, VoteController, and FilteredController
   * ContributeController can ask the model to store a new event and update MonthView and DayView of all viewers accordingly
   * UpdateController can ask the model to update the information of a given event and update MonthView and DayView of all viewers accordingly
   * UpdateController can ask the model to delete a given event and update MonthView and DayView of all viewers accordingly
   * GetController can ask the model for a single event by its id
   * VoteController can ask the model to record a user's vote on an event and return the event's new vote state
   * FilteredController can ask the model to update MonthView and DayView with the filtered events
