# Architecture

### MonthView

* This view represents the calendar of the web app.

### AddView

* This view represents the menu in charge of adding new crowdsourced events
* This view only communicates to ContributeController
   * The view can ask ContributeController to store a new crowdsourced event with the given properties and update MonthView and DayView of all viewers accordingly

### EventView

* This view represents a detailed view of any given event.

### DayView

* This view represents a detailed view of any given day, listing events on that day.

### FilterView

* This view represents the menu in charge of selecting filters to filter events shown in MonthView
* This view only communicates with the FilteredController.
   * It can ask FilteredController to update MonthView and DayView in accordance to the selected filters

### ContributeController

* This controller manages user submissions and contributions from AddView; it handles incoming data when users add/edit and validates the inputs before saving them
* After validating and saving the new contributions, it notifies the calendar models so the updated event can be seen across the active views
* Also handles error responses if the user input validation fails

### FilteredController

* This controller manages ShareCalendarModel updating of MonthView and DayView in accordance to the filters the users selected in FilterView

### UpdateController

* This controller manages the updating of the information and deletion of events on SharedCalendarModel in accordance to UpdateView

### SharedCalendarModel

* This model stores all the events that have ever been added to any course calendar.
* This model resides on the server
* This model communicates to ContributeController, UpdateController, and FilteredController
   * ContributeController can ask the model to store a new event and update MonthView and DayView of all viewers accordingly
   * UpdateController can ask the model to update the information of a given event and update MonthView and DayView of all viewers accordingly
   * UpdateController can ask the model to delete a given event and update MonthView and DayView of all viewers accordingly
   * FilteredController can ask the model to update MonthView and DayView with the filtered events
