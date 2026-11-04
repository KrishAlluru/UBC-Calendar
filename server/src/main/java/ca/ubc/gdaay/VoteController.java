package ca.ubc.gdaay;

public class VoteController {
    private final SharedCalendarModel model;

    /**
     * Creates a controller that works on the given shared model.
     * @param model the shared calendar model
     * @throws NullPointerException if model is null
     */
    VoteController(SharedCalendarModel model) {
        this.model = java.util.Objects.requireNonNull(model, "model");
    }

    public VoteRecord voteForEvent(UserID uid, EventID eid, Vote vote) {
        // TODO add vote/delete vote from sharedCalendarModel
        return null;
    }
}
