package ca.ubc.gdaay;

public enum Vote {
    DOWNVOTE(-1),
    UPVOTE(1),
    REMOVE(0);

    private final int value;

    Vote(int value) {
        this.value = value;
    }

    public int getValue() {
        return value;
    }
}