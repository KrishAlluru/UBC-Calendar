package ca.ubc.gdaay;

public enum Vote {
    DOWNVOTE(-1),
    UPVOTE(1),
    REMOVE(0);

    private final int value;

    Vote(int value) {
        this.value = value;
    }

    /**
     * @return the score contribution of this vote: +1 for UPVOTE, -1 for DOWNVOTE, 0 for REMOVE
     */
    public int getValue() {
        return value;
    }
}
