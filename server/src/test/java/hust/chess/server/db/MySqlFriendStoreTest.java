package hust.chess.server.db;

import hust.chess.server.friend.FriendStore;
import hust.chess.server.friend.FriendStoreContract;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** The {@link FriendStoreContract} on MySQL (players must exist: foreign keys). */
@EnabledIfEnvironmentVariable(named = TestDb.ENV, matches = ".+")
class MySqlFriendStoreTest extends FriendStoreContract {

    private Database db;

    @Override
    protected FriendStore emptyStore(String... playerIds) {
        db = TestDb.freshDatabase();
        MySqlUserStore users = new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS));
        int n = 0;
        for (String id : playerIds) {
            users.add("player" + n++, "123456", id, 1200);
        }
        return new MySqlFriendStore(db);
    }

    @AfterEach
    void close() {
        if (db != null) {
            db.close();
        }
    }
}
