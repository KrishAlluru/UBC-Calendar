package ca.ubc.gdaay;
class UpdateController {
    private final SharedCalendarModel model;

    /**
     * Creates a controller that works on the given shared model.
     * @param model the shared calendar model
     * @throws NullPointerException if model is null
     */
    UpdateController(SharedCalendarModel model) {
        this.model = java.util.Objects.requireNonNull(model, "model");
    }

    public void updateEvent(UserID uid, EventID eid, String course, String name, TypeField typeFields) {
        //TODO update event in sharedCalendarModel
    }
    public void deleteEvent(UserID uid, EventID eid) {
        //TODO delete event if userID created said event
    }
}
