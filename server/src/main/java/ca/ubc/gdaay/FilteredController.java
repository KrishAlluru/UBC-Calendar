package ca.ubc.gdaay;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;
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

    /**
     * Returns the stored events that match {@code query}.
     *
     * <p>An event is included iff it matches {@code query} (see {@link EventQuery}) and
     * is not deleted ({@link Event#deleted()} is false). Events of every type in
     * {@code query.eventTypes()} are included, as decided by
     * {@link EventQuery#includesType}. In particular, if {@code query.courses()} or
     * {@code query.eventTypes()} is empty, the result is empty.
     *
     * <p>If {@code query.confirmedOnly()} is true, only confirmed events
     * ({@link Event#confirmed()}) are included; otherwise events are included whether or
     * not they are confirmed (see {@link EventQuery#includesConfirmation}).
     *
     * <p>Events the user marked as completed are not filtered here; the client filters
     * them (requirement #15).
     *
     * <p>Both date bounds are rounded down to a whole second before comparing, because
     * the database stores times in whole seconds. For example, an {@code afterDate} of
     * 10:00:00.5 includes an event at 10:00:00.
     *
     * <p>The events are sorted by ascending {@link Event#time()}; events with the same
     * time are sorted by ascending {@link EventID}. Each stored event appears at most once.
     *
     * <p>Each returned event is a snapshot of the database at some moment during the call;
     * changes made later are not reflected. An event that is added, changed or voted on
     * while the call is running may or may not be included, and may show its state from
     * before or after the change.
     *
     * <p>Thread safety: safe to call from many threads at once. Nothing in the database
     * is changed.
     *
     * @param query the events to include
     * @return a new, unmodifiable list of the matching events, in the order above; never
     *         null, and empty if no events match
     * @throws NullPointerException  if query is null
     * @throws java.sql.SQLException if the database cannot be read
     */
    public List<Event> getEvents(EventQuery query) throws SQLException{
        if (query == null) {
            throw new NullPointerException("query cannot be null");
        }
        if (query.courses().isEmpty() || query.eventTypes().isEmpty()) {
            return List.of();
        }
        List<Event> filteredEvents = model.returnFilteredEvents((Course[]) query.courses().toArray(Course[]::new), 
            query.beforeDate(), query.afterDate());
        if(query.confirmedOnly()) {
            return List.copyOf(filteredEvents.stream().filter((e) -> e.confirmed()).filter((e) -> query.includesType(e.typeField())).collect(Collectors.toList()));
        }
        return List.copyOf(filteredEvents.stream().filter((e) -> query.includesType(e.typeField())).collect(Collectors.toList()));
    }
}
