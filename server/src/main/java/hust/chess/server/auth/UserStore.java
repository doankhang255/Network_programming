package hust.chess.server.auth;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Player accounts (table {@code users}: id UNIQUE, username UNIQUE, password_hash, rating,
 * rating_updated_at). {@link InMemoryUserStore} is the temporary version; the MySQL UserDao
 * (member 2's task) replaces it without changes elsewhere. Implementations must be thread-safe.
 */
public interface UserStore {

    enum RegisterResult { OK, USERNAME_TAKEN, ID_TAKEN }

    /** @return the account if the password is correct, otherwise empty */
    Optional<UserAccount> authenticate(String username, String password);

    /**
     * A1: creates an account with rating 1200. The arguments are already valid and the id is upper case;
     * this only checks that username and id are free, atomically (like UNIQUE columns).
     */
    RegisterResult register(String username, String password, String id);

    Optional<UserAccount> findById(String id);

    /**
     * B3: every player, best first: rating high to low; equal rating → whoever reached that
     * rating earlier (smaller rating_updated_at) first.
     */
    List<UserAccount> ranking();

    /** F2: saves the new ratings of both players of a RANKED game together (one transaction). */
    void updateRatings(Map<String, Integer> newRatingById);
}
