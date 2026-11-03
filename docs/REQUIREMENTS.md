# Requirements
Each requirement should be a single, precise, verifiable fact that must be true about our implementation. Each 
requirement should have a unique identifier linked to a GitHub issue for tracking. Every requirement should use the
word "shall"; if you can't structure a requirement to use this word its probably not a good requirement.

See more: [nasa.gov on requirements](https://www.nasa.gov/reference/appendix-c-how-to-write-a-good-requirement/)

#### Examples
\#X (Example) The default view of the app **shall** be a month calendar containing the current date in America/Vancouver.

\#Y (Example) All events **shall** have a start datetime field that the user must specify when they contribute to the calendar.

---

### Definitions
* [#5](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/5) All times and dates shall be displayed in the user’s device time.
* [#6](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/6) Times and dates shall be stored as UTC+0.
* [#7](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/7) ‘Time’ shall specify both a date and time uniquely.
* [#8](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/8) ‘User’ refers to a unique browser, identified by a value stored in a cookie and sent in each header request.
* [#9](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/9) ‘Votes’ refers to the amount of endorsements minus the amount of marks for deletion.

### Visual Style
* [#10](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/10) The app shall use a light mode theme with a background color of _______.
* [#11](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/11) All body text shall meet a 4.5:1 contrast ratio (WCAG 2.1 AA).
* [#12](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/12) All larger text shall meet a 3:1 contrast ratio (WCAG 2.1 AA).
* [#13](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/13) All touch interactive elements shall have a target area of at least 40x40px.
* [#14](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/14) The app shall support devices with viewport widths as small as 380px without horizontal scrolling or overflow.
* [#15](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/15) The app shall use the font family _________ with primary headings at size __px, secondary headings at size __px, and body text at size __px.
* [#16](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/16) Endorsed, Complete and incomplete states shall never be conveyed by color exclusively.

### User Interaction

#### Filtering
* [#17](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/17) Users shall be able to choose which supported courses are shown.
* [#18](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/18) Users shall be able to choose which event types are shown.
* [#19](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/19) Users shall be able to choose whether they see events they have marked as completed.
* [#20](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/20) Events confirmed deleted shall not be visible to the client or user.
* [#21](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/21) User defined filters shall persist through browser reloads.

#### Contributing
* [#22](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/22) Upon attempting to contribute an event with fields exactly matching an existing non deleted event (matched after reducing to alphanumeric characters and casting to lowercase), a user shall instead be marked as endorsing the existing event.
* [#23](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/23) Each deadline and exam in the day view shall display the “modify” action. It shall bring up the creation dialog with the event details prefilled in the editable fields. After the modified event is created, the original shall be marked for deletion by the user.
* [#24](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/24) Only the user who created a study session shall see the option to modify or delete it.
* [#25](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/25) Name, location, and link field lengths shall be capped at 35 characters, 35 characters, and 100 characters respectively and shall be checked by the server.
* [#26](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/26) Times shall fall within the current academic session and shall be checked by the server.
* [#27](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/27) An event’s end-at-time shall fall after its start-at-time, where applicable, and shall be checked by the server.
* [#28](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/28) Upon successful creation of an event, the creating user shall automatically be marked as endorsing that event.
* [#29](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/29) An individual user shall be limited to at most 20 event proposals per rolling 10-minute window.
* [#30](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/30) Each deadline or exam in the day view shall display the action to endorse it.
* [#31](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/31) Each study session in the day view shall display the action to “RSVP”/attend it (which internally uses the same system as endorsements to display attendance).
* [#32](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/32) Each deadline or exam in the day view shall display the action to mark it for deletion.
* [#33](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/33) Each deadline in the day view shall display the action to mark it as personally completed.
* [#34](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/34) A user shall not have a given event endorsed and marked for deletion simultaneously; their most recent action shall take precedence.

#### Viewing
* [#35](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/35) The app shall load to the current month with all courses and event types displayed until the user customizes their filters.
* [#36](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/36) The user shall be able to navigate between months.
* [#37](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/37) The user shall be able to select a specific day and see all events on that day that pass their filters.
* [#38](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/38) The day view shall display each event’s course code, name, type, applicable times, and their completion status.
* [#39](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/39) The day view shall display each deadline’s link, exam’s location, or study-session’s location/link, when present.
* [#40](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/40) Whenever a deadline or a study-session with an attached link is added, the link shall be checked against the list of verified UBC-affiliated domains below. If the linked site doesn’t belong to any of them, it shall display an “unverified” marker beside it. In the case a user attempts to follow such a link, they shall be prompted with a warning dialog.
   * \*.[ubc.ca](http://ubc.ca)
   * [ubc.ca1.qualtrics.com](http://ubc.ca1.qualtrics.com/)
   * us.prairielearn.com
   * us.prairietest.com
   * [classroom50.org](http://classroom50.org)
   * …

#### Identification
* [#41](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/41) On first visit, the client shall generate a random UUID as the user’s ID and store it in local storage.
* [#42](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/42) The user ID shall persist through reloads.
* [#43](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/43) All requests to create, endorse, edit, or delete an event shall require passing the user’s ID.
* [#44](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/44) An event shall be ‘deleted’ (retained in database with marked-as-deleted flag set to true) when there are as many or more requests for deletion than endorsements.
* [#45](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/45) An event shall be marked as ‘endorsed’ when it has 3 or more endorsements than marks for deletion AND the ratio of endorsements / (marks for deletion + endorsements) is 80% or greater.

### Event Specification
* [#46](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/46) All events shall either be of type deadline, exam, or study session.
* [#47](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/47) All events shall contain a name, event type, and course code entered by the user.
* [#48](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/48) Deadline events shall have a due-at-time and an optional link field entered by the user.
* [#49](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/49) Exam events shall have a start-at-time, optional end-at-time, and optional location entered by the user.
* [#50](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/50) Study-session events shall have a start-at-time, optional end-at-time, and format of either physical or online entered by the user.
* [#51](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/51) Physical study-session events shall have a location entered by the user.
* [#52](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/52) Online study-session events shall have a hyperlink entered by the user.
* [#53](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/53) All events shall contain a unique identifier field determined by the server.
* [#54](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/54) Every event shall contain a marked-as-deleted flag that is false on creation.
* [#55](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/55) Every event shall record the IDs of users who have endorsed it.
* [#56](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/56) Every event shall record the IDs of users who have marked it as deleted

### Course Specification
* [#57](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/57) The app shall support filtering and contributing events for the following courses: MATH 220, MATH 253, CPEN 221, CPEN 211, and CPEN 281.
* [#58](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/58) The server shall reject contributing any event whose course code does not match the above list.

### Deployment & Hosting
* [#59](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/59) The webapp shall be accessible to users on any network at a public domain (tbd) over HTTPS.
* [#60](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/60) The app shall never require downtime exceeding 10 minutes to deploy changes.
* [#61](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/61) Every push to branch main shall deploy as the latest version of the app for both the server and served web content.
* [#62](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/62) Branch main shall only accept changes through pull requests with a passing test suite.
* [#63](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/63) The event database shall persist through downtime and deployment.
* [#64](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/64) Concurrent submissions from multiple clients shall be stored without corruption or loss of data.
* [#65](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/65) All user-submitted text shall be prepared to prevent SQL injection and shall be rendered for other users with escaped strings such that no user provided text may execute arbitrary code.
* [#66](https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/issues/66) The server shall never send a user UUID to any client to prevent spoofing

### Other stretch goals
 - Provide an .ics file that users can subscribe to based on their current selection of filters.
 - Provide some notification system?
