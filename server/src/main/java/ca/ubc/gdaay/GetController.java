package ca.ubc.gdaay;
class GetController {
    private final SharedCalendarModel model;

    /**
     * Creates a controller that works on the given shared model.
     * @param model the shared calendar model
     * @throws NullPointerException if model is null
     */
    GetController(SharedCalendarModel model) {
        this.model = java.util.Objects.requireNonNull(model, "model");
    }

    public Event getEvent(EventID eid) {
        //TODO get event from SharedCalendarModel with eid
        return null;
    }
}
