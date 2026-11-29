package hust.chess.server.game;

/** Elo rating change with K = 32, used only for RANKED games. */
public final class Elo {

    public static final int K = 32;

    private Elo() {
    }

    /**
     * Rating change of player A; player B gets the opposite, so the total stays the same.
     *
     * @param scoreA 1 if A won, 0.5 for a draw, 0 if A lost
     */
    public static int change(int ratingA, int ratingB, double scoreA) {
        double expectedA = 1.0 / (1.0 + Math.pow(10, (ratingB - ratingA) / 400.0));
        return (int) Math.round(K * (scoreA - expectedA));
    }
}
