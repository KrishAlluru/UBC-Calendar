# Milestone 2 Requirements

## Where else to look for this submission
|  |  |
|---|---|
| Backend codestubs | [server/src/main/java/ca/ubc/gdaay/](server/src/main/java/ca/ubc/gdaay) |
| Frontend codestubs | [web/src/views](web/src/views) |
| API endpoints | [docs/APIproposal.md](docs/APIproposal.md) |

The documents `REQUIREMENTS.md` and `ARCHITECTURE.md` are for our own reference and tracking and are not part of this submission.

---

## Definitions

*These definitions apply to every requirement in this document.*

* All times and dates shall be displayed in the user’s device time.
* Times and dates shall be stored as UTC+0.
* ‘Time’ shall specify both a date and time uniquely.
* ‘User’ refers to a unique browser, identified by a value stored in a cookie and sent in each header request.
* ‘Votes’ refers to the amount of endorsements minus the amount of marks for deletion.
* Values followed with `[?]` are subject to changes as we iterate the design.

## Visual Style

* The app shall use a light mode theme with a background color of `#FFFFFF` `[?]`.
* All body text shall meet a 4.5:1 contrast ratio (WCAG 2.1 AA).
* All larger text shall meet a 3:1 contrast ratio (WCAG 2.1 AA).
* All touch interactive elements shall have a target area of at least 40x40px.
* The app shall support devices with viewport widths as small as 380px without horizontal scrolling or overflow.
* The app shall use the font family Inter `[?]` with primary headings at size 18 px `[?]`, secondary headings at size 16 px `[?]`, and body text at size 12 px `[?]`.
* Endorsed, Complete and incomplete states shall never be conveyed by color exclusively.

## User Interaction

### Filtering

* Users shall be able to choose which supported courses are shown.
* Users shall be able to choose which event types are shown.
* Users shall be able to choose whether they see events they have marked as completed.
* Events confirmed deleted shall not be visible to the client or user.
* User defined filters shall persist through browser reloads.

### Contributing

* Upon attempting to contribute an event with fields exactly matching an existing non deleted event (matched after reducing to alphanumeric characters and casting to lowercase), a user shall instead be marked as endorsing the existing event.
* Each deadline and exam in the day view shall display the “modify” action. It shall bring up the creation dialog with the event details prefilled in the editable fields. After the modified event is created, the original shall be marked for deletion by the user.
* Only the user who created a study session shall see the option to modify or delete it.
* Name, location, and link field lengths shall be capped at 35 `[?]` characters, 35 `[?]` characters, and 100 `[?]` characters respectively and shall be checked by the server.
* Times shall fall within the current academic session and shall be checked by the server.
* An event’s end-at-time shall fall after its start-at-time, where applicable, and shall be checked by the server.
* Upon successful creation of an event, the creating user shall automatically be marked as endorsing that event.
* An individual user shall be limited to at most 20 `[?]` event proposals per rolling 10-minute `[?]` window.
* Each deadline or exam in the day view shall display the action to endorse it.
* Each study session in the day view shall display the action to “RSVP”/attend it (which internally uses the same system as endorsements to display attendance).
* Each deadline or exam in the day view shall display the action to mark it for deletion.
* Each deadline in the day view shall display the action to mark it as personally completed.
* A user shall not have a given event endorsed and marked for deletion simultaneously; their most recent action shall take precedence.

### Viewing

* The app shall load to the current month with all courses and event types displayed until the user customizes their filters.
* The user shall be able to navigate between months.
* The user shall be able to select a specific day and see all events on that day that pass their filters.
* The day view shall display each event’s course code, name, type, applicable times, and their completion status.
* The day view shall display each deadline’s link, exam’s location, or study-session’s location/link, when present.
* Whenever a deadline or a study-session with an attached link is added, the link shall be checked against the list of verified UBC-affiliated domains below. If the linked site doesn’t belong to any of them, it shall display an “unverified” marker beside it. In the case a user attempts to follow such a link, they shall be prompted with a warning dialog.
   * *.[ubc.ca](http://ubc.ca)
   * [ubc.ca1.qualtrics.com](http://ubc.ca1.qualtrics.com/)
   * us.prairielearn.com
   * us.prairietest.com
   * [classroom50.org](http://classroom50.org)
   * `[?]`

### Identification

* On first request, the server shall serve a secure session identification cookie required for all future requests.
* The user ID shall persist through reloads.
* All requests to create, endorse, edit, or delete an event shall require passing the user’s ID.
* An event shall be ‘deleted’ (retained in database with marked-as-deleted flag set to true) when there are as many or more requests for deletion than endorsements.
* An event shall be marked as ‘endorsed’ when it has 3 `[?]` or more endorsements than marks for deletion AND the ratio of endorsements / (marks for deletion + endorsements) is 80% `[?]` or greater.

## Event Specification

* All events shall either be of type deadline, exam, or study session.
* All events shall contain a name, event type, and course code entered by the user.
* Deadline events shall have a due-at-time and an optional link field entered by the user.
* Exam events shall have a start-at-time, optional end-at-time, and optional location entered by the user.
* Study-session events shall have a start-at-time, optional end-at-time, and format of either physical or online entered by the user.
* Physical study-session events shall have a location entered by the user.
* Online study-session events shall have a hyperlink entered by the user.
* All events shall contain a unique identifier field determined by the server.
* Every event shall contain a marked-as-deleted flag that is false on creation.
* Every event shall record the IDs of users who have endorsed it.
* Every event shall record the IDs of users who have marked it as deleted

## Course Specification

* The app shall support filtering and contributing events for the following courses: MATH 220, MATH 253, CPEN 221, CPEN 211, and CPEN 281.
* The server shall reject contributing any event whose course code does not match the above list.

## Deployment & Hosting

* The webapp shall be accessible to users on any network at a public domain (tbd) over HTTPS.
* The app shall never require downtime exceeding 10 minutes to deploy changes.
* Every push to branch main shall deploy as the latest version of the app for both the server and served web content.
* Branch main shall only accept changes through pull requests with a passing test suite.
* The event database shall persist through downtime and deployment.
* Concurrent submissions from multiple clients shall be stored without corruption or loss of data.
* All user-submitted text shall be prepared to prevent SQL injection and shall be rendered for other users with escaped strings such that no user provided text may execute arbitrary code.
* The server shall never send a user UUID to any client to prevent spoofing

## Stretch Goals

*These aren't strict requirements but if we have time we'd like to implement them*

 - Provide an .ics file that users can subscribe to based on their current selection of filters.
 - Provide some opt-in notification system
