package hust.chess.server.db;

import hust.chess.server.auth.IdGenerator;
import hust.chess.server.auth.UserStore;
import hust.chess.server.auth.UserStoreContract;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** The {@link UserStoreContract} on MySQL. */
@EnabledIfEnvironmentVariable(named = TestDb.ENV, matches = ".+")
class MySqlUserStoreTest extends UserStoreContract {

    private Database db;

    @Override
    protected UserStore emptyStore(IdGenerator ids) {
        db = TestDb.freshDatabase();
        return new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS), ids);
    }

    @Override
    protected void add(UserStore store, String username, String password, String id, int rating) {
        ((MySqlUserStore) store).add(username, password, id, rating);
    }

    @Override
    protected void tick() {
        try {
            Thread.sleep(2);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @AfterEach
    void close() {
        if (db != null) {
            db.close();
        }
    }
}
