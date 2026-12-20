package hust.chess.server.auth;

import hust.chess.server.game.GameRecord;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Player accounts (table {@code users}: id PRIMARY KEY, username UNIQUE and not case-sensitive,
 * password_hash, rating, rating_updated_at) and finished games (table {@code games}).
 * {@link InMemoryUserStore} keeps them in RAM; {@code MySqlUserStore} in MySQL. Implementations must be thread-safe.
 */
public interface UserStore {

    enum RegisterResult { OK, USERNAME_TAKEN }

    /**
     * Answer of {@link #register}.
     *
     * @param id the id generated for the new account (upper case), or null if the username is taken
     */
    record Registration(RegisterResult result, String id) {
        public static Registration ok(String id) {
            return new Registration(RegisterResult.OK, id);
        }

        public static Registration usernameTaken() {
            return new Registration(RegisterResult.USERNAME_TAKEN, null);
        }
    }

    /** A2: username not case-sensitive, password case-sensitive. @return the account if both are right */
    Optional<UserAccount> authenticate(String username, String password);

    /**
     * A1: creates an account with rating 1200 and a new random id. The arguments are already valid.
     * Username not case-sensitive (Alice = alice) and kept as typed for display. If the generated id
     * is taken, another one is generated. Atomic, like the UNIQUE / PRIMARY KEY columns.
     */
    Registration register(String username, String password);

    Optional<UserAccount> findById(String id);

    /**
     * B3: every player, best first: rating high to low; equal rating → whoever reached that
     * rating earlier (smaller rating_updated_at) first; then id.
     */
    List<UserAccount> ranking();

    /** B3 answer: the first {@code size} players of {@link #ranking()} and the rank of one player (1, 2, …). */
    record Leaderboard(int myRank, List<UserAccount> top) {
        public Leaderboard {
            top = List.copyOf(top);
        }
    }

    /**
     * B3: the top {@code size} and the rank of {@code id} (number of players above + 1; 0 if no such id).
     * This default reads the whole ranking; the stores do it without that.
     */
    default Leaderboard leaderboard(String id, int size) {
        List<UserAccount> all = ranking();
        int myRank = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(id)) {
                myRank = i + 1;
                break;
            }
        }
        return new Leaderboard(myRank, all.subList(0, Math.min(size, all.size())));
    }

    /** Saves new ratings of several players together (one transaction). */
    void updateRatings(Map<String, Integer> newRatingById);

    /**
     * F2 step 2: in one transaction, adds the game to {@code games} and, for a RANKED game, saves both
     * new ratings. Not called for an ABORTED game.
     */
    default void saveGame(GameRecord game) {
        saveGame(game, UUID.randomUUID());
    }

    void saveGame(GameRecord game, UUID matchId);

    record MoveRecord(UUID matchId, int ply, String room, String player, String uci,
                      String fen, long whiteMs, long blackMs) {}

    void saveMove(MoveRecord move);
}
