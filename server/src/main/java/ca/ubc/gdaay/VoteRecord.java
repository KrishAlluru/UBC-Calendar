package ca.ubc.gdaay;

/**
 * The result of one user's vote on an event, as returned by
 * {@link SharedCalendarModel#addVote}.
 *
 * @param score     the event's score after the vote: endorsements minus marks for deletion
 * @param confirmed whether the event is confirmed after the vote (see {@link Event#confirmed()})
 * @param deleted   whether the event is deleted after the vote
 * @param myVote    the user's vote after the vote; {@link Vote#REMOVE} if they now have none
 * @param changed   true iff the vote changed the user's vote; false if they voted the same
 *                  way they already had, or removed a vote they did not have
 */
public record VoteRecord(int score, boolean confirmed, boolean deleted, Vote myVote,
                         boolean changed) {
}
