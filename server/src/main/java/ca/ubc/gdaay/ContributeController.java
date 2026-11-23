package ca.ubc.gdaay;
class ContributeController {
    private final SharedCalendarModel model;

    /**
     * Creates a controller that works on the given shared model.
     * @param model the shared calendar model
     * @throws NullPointerException if model is null
     */
    ContributeController(SharedCalendarModel model) {
        this.model = java.util.Objects.requireNonNull(model, "model");
    }

    public EventID addEvent(UserID uid, Course course, String name, TypeField typeFields) {
        //TODO: add event to SharedCalendarModel
        return null;
    }
}
