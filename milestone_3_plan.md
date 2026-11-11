# Milestone 3

## 1. Coordination

 - **Who** the PM will manage the API structure between the two teams. The PM will assign tasks based on our timeline below each week to specific people, but ultimately each person decides which specific tasks they want to do (and lets the PM know). We will review our individual workloads during our Wednesday meetings to make sure that no one is overloaded, and maintain a communication channel to update our current task so we don't double-dip.
 - **Project Management** All assigned tasks will have a deadline (a bit flexible). If they are significantly late and blocking other work (2+ days), we will communicate with them through Discord. After that, either the PM will pick up that task and help out or figure out if other resources are needed. If something really can't be finished within the deadline, we can turn to using Gen AI or adjusting our scope for the MVP.
 - **Meetings** We have a 2 hour in person meeting scheduled every Wednesday at IKB, but people can join on Discord if they are sick or cannot come in. The PM plans what will be covered in the meeting and encourages all members to participate. Usually we will spend the time making decisions and ensuring work is balanced, while working through decisions that affect multiple member's components. If we have extra time, we'll just use the time to work on our tasks. At the end we make sure everyone is clear on their task before the next meeting.

## 2. Communication

We are primarily using **Discord** with text and voice channels to communicate and host virtual meetings. As well, we will use **GitHub**'s Issues and Pull Request Review features to ensure all work is seen by multiple people before commiting to `main`.

## 3. Ownership

The below table outlines our tentative ownership; if we proceed through the weeks and realize some components are more closely interlinked and it would make more sense to switch them to match, we will.

| Component                      | Owner |
|--------------------------------|-------|
| MonthView                      | Leo   |
| EventView                      | Leo   |
| DayView                        | Krish |
| AddView                        | Krish |
| FilterView                     | Krish |
| ContributeController           | Adam  |
| UpdateController               | Adam  |
| VoteController                 | Adam  |
| FilteredController             | Ryan  |
| SharedCalendarModel            | Ryan  |
| HTTPController                 | Keene |
| MainView (frontend API caller) | Keene |

## 4. Timeline

 1. Week 0 (Before Nov 6)
    1. Assign individual tasks for the frontend components, and backend components. There should be someone who takes primary responsibility for each component, but multiple people can work on it if they want. At the end of the week, if the task is unfinished, then it is the primary person’s responsibility.
    2. Should already be set up: GitHub repo with libraries, class structures, etc., are all in so that we know what resources we are using. (set up like a skeleton structure for classes)
    3. Event class has needed methods to be displayed (votes/status unnecessary here)
 2. Week 1 (Nov 7 - Nov 13)
    1. Basic Calendar functionality: SharedCalendarModel, ContributeController have basic functionality; basic calendar UI present including AddView and MonthView skeletons
    2. Basic API implementation on both sides, at least event GET requests
 3. Week 2 (Nov 14 - Nov 20)
    1. ContributeController and FilteredController are functionally present serverside
    2. Basic voting visuals and Vue (cookie and authorization not present yet)
    3. Completed DayView, EventView and FilterView
    4. Serverside field checking
 4. Week 3 (Nov 21 - Nov 27)
    1. Clientside checking and errorcode handling
    2. Finalize voting with authentication and basic abuse prevention, require cookies for requests for launch
    3. Outbound link warnings in place
 5. Reach Goals (if we have time)
    1. Parallel safety on backend
    2. .ics file provided and updated for personal calendar subscriptions
    3. Some sort of notification system

## 5. Acceptance Testing Plan

We have reproduced our updated requirements list and added below each how we will verify it has been met. We will only
close issue requests when that requirement has the verified has evidence it is complete. We have tests run on every pull request opened to main
and we will never merge a request with a failing test suite.

#### Definitions
* All times and dates shall be displayed in the user’s device time.
* Times and dates shall be stored as UTC+0.
* ‘Time’ shall specify both a date and time uniquely.
* ‘User’ refers to a unique browser, identified by a value stored in a cookie and sent in each header request.
* ‘Votes’ refers to the amount of endorsements minus the amount of marks for deletion.

#### Visual Style
* [#6](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/6) The app shall use a light mode theme with a background color of _______.
  * Visual inspection, checking HTML root element and 60% of the screen takes this color in MonthView
* [#7](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/7) All body text shall meet a 4.5:1 contrast ratio (WCAG 2.1 AA).
  * Inspect element on text regions provides WCAG level, Lighthouse check
* [#8](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/8) All larger text shall meet a 3:1 contrast ratio (WCAG 2.1 AA).
  * Inspect element on text regions provides WCAG level, Lighthouse check
* [#9](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/9) All touch interactive elements shall have a target area of at least 40x40px.
  * Check dev tools calculated region for all elements, Lighthouse check
* [#10](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/10) The app shall support devices with viewport widths as small as 380px without horizontal scrolling or overflow.
  * Visual inspection in a 380px-wide window
* [#11](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/11) The app shall use the font family _________ with primary headings at size __px, secondary headings at size __px, and body text at size __px.
  * Check external/cached requests from font sites, ensure HTML root element has correct family set
* [#12](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/12) Endorsed, Complete and incomplete states shall never be conveyed by color exclusively.
  * Will require visual inspection and testing between these three states, make sure components are differentiable even with a grayscale filter on

#### User Interaction

###### Filtering
* [#13](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/13) Users shall be able to choose which supported courses are shown.
  * FilterView correctly adds ‘hidden’ tags to the elements outside the selected courses, visually not present and does not reflow site
* [#14](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/14) Users shall be able to choose which event types are shown.
  * FilterView correctly adds ‘hidden’ tags to the elements outside the selected events, visually not present and does not reflow site
* [#15](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/15) Users shall be able to choose whether they see events they have marked as completed.
  * FilterView correctly adds ‘hidden’ tags to the elements outside the events marked completed, visually not present and does not reflow site
* [#16](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/16) Events confirmed deleted shall not be visible to the client or user.
  * Test API to ensure it cannot serve stale deleted events, and make sure all get requests for a deleted event show it is correctly tagged as deleted bypassing caches
* [#17](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/17) User defined filters shall persist through browser reloads.
  * Visual inspection with browser reload

###### Contributing
* [#18](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/18) Upon attempting to contribute an event with fields exactly matching an existing non deleted event (matched after reducing to alphanumeric characters and casting to lowercase), a user shall instead be marked as endorsing the existing event.
  * Call ContributeController with fields matching existing event, check vote field in request response
* [#19](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/19) Each deadline and exam in the day view shall display the “modify” action. It shall bring up the creation dialog with the event details prefilled in the editable fields. After the modified event is created, the original shall be marked for deletion by the user.
  * Button present in vue event view, ensure it makes outbound POST for both vote and event endpoints
* [#20](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/20) Only the user who created a study session shall see the option to modify or delete it.
  * Visual inspection on frontend with different browser sessions
* [#21](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/21) Name, location, and link field lengths shall be capped at 35 characters, 35 characters, and 100 characters respectively and shall be checked by the server.
  * Test endpoint with faulty requests, with each request failing the name, location, and link field cap respectively, ensure all have 400 response
* [#22](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/22) Times shall fall within the current academic session and shall be checked by the server.
  * Test endpoint with faulty request for November 15, 2029, ensure 400 response
* [#23](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/23) An event’s end-at-time shall fall after its start-at-time, where applicable, and shall be checked by the server.
  * Test endpoint with event requests: Start Nov 15 2026 and end Nov 15, 2026 passes; start Nov 15 2026 and end Nov 16 2026 passes; start Nov 15 2026 and end Nov 14 2026 fails;
* [#24](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/24) Upon successful creation of an event, the creating user shall automatically be marked as endorsing that event.
  * Test endpoint with new contribute request, ensure responses’s myVote field is +1.
* [#25](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/25) An individual user shall be limited to at most 20 event proposals per rolling 10-minute window.
  * Attempt to create more than 20 event proposals in 10 minutes, check for 429 response
* [#26](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/26) Each deadline or exam in the day view shall display the action to endorse it.
  * Visual inspection, ensure vue component has endorsement button
* [#27](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/27) Each study session in the day view shall display the action to “RSVP”/attend it (which internally uses the same system as endorsements to display attendance).
  * Visual inspection, ensure vue component has attend button
* [#28](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/28) Each deadline or exam in the day view shall display the action to mark it for deletion.
  * Visual inspection, ensure vue component has downvote button
* [#29](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/29) Each deadline in the day view shall display the action to mark it as personally completed.
  * Visual inspection, ensure vue component has completion button
* [#30](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/30) A user shall not have a given event endorsed and marked for deletion simultaneously; their most recent action shall take precedence.
  * Attempt vote requests with +1 then -1, ensure it responds -1 and the total score of the event is 1 less than before both requests
  * Attempt vice versa test of above

###### Viewing
* [#31](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/31) The app shall load to the current month with all courses and event types displayed until the user customizes their filters.
  * Fresh, uncached load of page has proper get request of events and visually displays events
* [#32](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/32) The user shall be able to navigate between months.
  * Visual inspection of functionality, ensure deadlines set in future months are viewable when navigating
* [#33](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/33) The user shall be able to select a specific day and see all events on that day that pass their filters.
  * Manually check that clicking a day element in MonthView brings up a corresponding DayView
* [#34](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/34) The day view shall display each event’s course code, name, type, applicable times, and their completion status.
  * DayView vue component embeds corresponding EventView(s)
  * EventView vue component unconditionally includes display items for each of course code, name, type and startAt, and also includes endAt when the event prop has endAt specified.
  * Visual inspection
* [#35](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/35) The day view shall display each deadline’s link, exam’s location, or study-session’s location/link, when present.
  * DayView vue component embeds corresponding EventView(s)
  * EventView vue component includes a display element for link if the event type is deadline or studySession and the prop has link specified
  * EventView vue component includes a display element for location if the event type is exam or studySession and the prop has location specified
  * EventView vue component includes a display element for completion status if the event type is deadline
  * Visual inspection
* [#36](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/36) Whenever a deadline or a study-session with an attached link is added, the link shall be checked against the list of verified UBC-affiliated domains below. If the linked site doesn’t belong to any of them, it shall display an “unverified” marker beside it. In the case a user attempts to follow such a link, they shall be prompted with a warning dialog.
   * \*.[ubc.ca](http://ubc.ca)
   * [ubc.ca1.qualtrics.com](http://ubc.ca1.qualtrics.com/)
   * us.prairielearn.com
   * us.prairietest.com
   * [classroom50.org](http://classroom50.org)
   * …

  Verification:
  * Add events with both verified and unverified links, visually inspect marker is present in only the latter case
  * Manually check that clicking an unverified link brings up a warning dialog with options to “Go back” (or equivalent) or “Continue” (or equivalent)
  * Manually check that clicking “Go back” dismisses the dialog and clicking “Continue” follows the link

#### Identification
* [#37](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/37) On first visit, the client shall generate a random UUID as the user’s ID and store it in local storage.
  * Go to the storage and check if it generated and stored a random UUID key/value. (To open DevTools: F12, expand storage and confirm key/val pair is generated)
* [#38](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/38) The user ID shall persist through reloads.
  * Check storage before reload and make sure the specific UUID key/value is there, then reload and ensure that it remains in storage. (Reload: Ctrl F5)
* [#39](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/39) All requests to create, endorse, edit, or delete an event shall require passing the user’s ID.
  * Once any of the specified operations are called, ensure that it only passes after it gets the user’s ID, and otherwise returns 401 Unauthorized
* [#40](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/40) An event shall be ‘deleted’ (retained in database with marked-as-deleted flag set to true) when there are more requests for deletion than endorsements.
  * Send delete and endorsement requests for an event until the total deletion requests exceed the total endorsements. Then check the database if it has correctly set the event’s ‘mark-as-deleted’ flag to true.
* [#41](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/41) An event shall be marked as ‘endorsed’ when it has 3 or more endorsements than marks for deletion AND the ratio of endorsements / (marks for deletion + endorsements) is 80% or greater.
  * After sending deletion and endorsement requests, once an event has more than 3 endorsements than deletion marks && (ratio of endorsements/marks for deletion + endorsements) >= 80%, check the database whether the event is marked as endorsed once the mentioned condition is met.

#### Event Specification
* [#42](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/42) All events shall either be of type deadline, exam, or study session.
  * Use test cases:
    * When event type is valid (deadline, exam, study session) ensure that it returns true
    * When event type invalid (null or unspecified eventtype) ensure that the system rejects, so returns false
* [#43](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/43) All events shall contain a name, event type, and course code entered by the user.
  * Check if the event's fields contain a value entered by the user for all three fields: name, event type, and course code.
* [#44](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/44) Deadline events shall have a due-at-time and an optional link field entered by the user.
  * Test when deadline events are created, if they have both valid timestamps and the optional links (null is accepted) then successful. Verify that the system requires a due-at-time and treat the link as optional.
* [#45](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/45) Exam events shall have a start-at-time, optional end-at-time, and optional location entered by the user.
  * Verify that events of type ‘exam’ have a start-at-time, optional end-at-time, and optional location. Check if missing the start-at-time field leads to the exam event not being valid.
* [#46](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/46) Study-session events shall have a start-at-time, optional end-at-time, and format of either physical or online entered by the user.
  * Verify that events of type ‘study-session’ accept only the following fields: start-at-time, optional end-at-time, and format which includes either physical or online.
* [#47](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/47) Physical study-session events shall have a location entered by the user.
  * Verify that events of type ‘study-session’ accept only a plain text string as the location field, and that post requests with these events complete successfully
* [#48](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/48) Online study-session events shall have a hyperlink entered by the user.
  * Verify that events of type ‘study-session’ accept only a hyperlink as the link field, and that post requests with these events complete successfully
* [#49](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/49) All events shall contain a unique identifier field determined by the server.
  * Create multiple events, including simultaneously from different user endpoints and ensure each has a unique ID internally.
* [#50](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/50) Every event shall contain a marked-as-deleted flag that is false on creation.
  * Test Event constructor such that a new event has boolean ‘deleted’ == false
* [#51](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/51) Every event shall record the IDs of users who have endorsed it.
  * Test the votes field of the internal event representation; add endorse requests from multiple IDs and ensure each is recorded in its most recent state,
* [#52](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/52) Every event shall record the IDs of users who have marked it as deleted
  * Test the votes field of the internal event representation; add delete requests from multiple IDs and ensure each is recorded in its most recent state,

#### Course Specification
* [#53](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/53) The app shall support filtering and contributing events for the following courses: MATH 220, MATH 253, CPEN 221, CPEN 211, and CPEN 281.
  * Course is an enumerator that only holds these valid courses. Any method that adds or filters requires a Course argument, so it can never be a non-valid course.
  * Manual test: FilterView only shows these valid courses.
  * Manual test: AddView only shows these valid courses.
* [#54](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/54) The server shall reject contributing any event whose course code does not match the above list.
  * Attempt the endpoint with a properly formatted event with a course code not matching the list. Ensure the server responds with a 400 bad request error.

#### Deployment & Hosting
* [#55](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/55) The webapp shall be accessible to users on any network at a public domain (tbd) over HTTPS.
  * Using a non-server device on a different network, open the public webapp through HTTPS. The webapp loading and being intractable is verification.
* [#56](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/56) The app shall never require downtime exceeding 10 minutes to deploy changes.
  * Near the end of development, run the webapp on a server and ensure that every commit to main updates the server within 10 minutes.
* [#57](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/57) Every push to branch main shall deploy as the latest version of the app for both the server and served web content.
  * Near the end of development, run the webapp on a server and ensure that every commit to main updates the server.
* [#58](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/58) Branch main shall only accept changes through pull requests with a passing test suite.
  * Establish group rule where all contributors are required to have run a test suite before merging to main.
* [#59](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/59) The event database shall persist through downtime and deployment.
  * Near the end of development, run the webapp on a server as a test run, where contributors can spend time modifying the calendar.
  * Shut the server off at some point and ensure that data persists when it is back online.
  * Merge a test commit to main to ensure that data persists across deployments.
* [#60](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/60) Concurrent submissions from multiple clients shall be stored without corruption or loss of data.
* [#61](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/61) All user-submitted text shall be prepared to prevent SQL injection and shall be rendered for other users with escaped strings such that no user provided text may execute arbitrary code.
  * On pull requests of vue components, ensure all strings sourced from users use the standard escaping
  * On pull requests of SQL modifying code, ensure all strings sourced from users use prepared statements
* [#62](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/62) The server shall never send a user UUID to any client to prevent spoofing
  * On pull requests for API modifying code, ensure the response can never include a user UUID
