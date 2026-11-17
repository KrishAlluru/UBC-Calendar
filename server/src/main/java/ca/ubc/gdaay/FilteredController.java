package ca.ubc.gdaay;
import java.util.List;
class FilteredController {
    private final SharedCalendarModel model;

    /**
     * Creates a controller that works on the given shared model.
     * @param model the shared calendar model
     * @throws NullPointerException if model is null
     */
    FilteredController(SharedCalendarModel model) {
        this.model = java.util.Objects.requireNonNull(model, "model");
    }

    public List<Event> getEvents(EventQuery query) {
        //TODO get events from SharedCalendarModel and filter using
        // query.courses(), query.afterDate(), query.beforeDate()
        return null;
    }
}
