package hust.chess.server.db;

import hust.chess.common.protocol.Protocol;
import hust.chess.server.auth.IdGenerator;
import hust.chess.server.auth.TestAccounts;
import hust.chess.server.auth.UserAccount;
import hust.chess.server.auth.UserStore;
import hust.chess.server.game.GameRecord;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.Optional;

/**
 * {@link UserStore} on the MySQL tables {@code users} and {@code games} (db/schema.sql). Usernames are
 * compared without case by the column's collation (utf8mb4_0900_ai_ci). Passwords are stored as
 * PBKDF2 hashes; the hash is computed and checked outside the connection, so a connection is
 * only held for the SQL itself. Thread-safe (every call takes its own connection from the pool).
 */
public final class MySqlUserStore implements UserStore {

    /** MySQL error code for a duplicate key (UNIQUE / PRIMARY KEY). */
    static final int DUPLICATE_KEY = 1062;

    /** Attempts to find a free random id before giving up (36^4 = 1.6 million ids, so this never happens in practice). */
    static final int MAX_ID_ATTEMPTS = 50;

    private final Database db;
    private final PasswordHasher hasher;
    private final IdGenerator ids;

    public MySqlUserStore(Database db, PasswordHasher hasher) {
        this(db, hasher, IdGenerator.random());
    }

    public MySqlUserStore(Database db, PasswordHasher hasher, IdGenerator ids) {
        this.db = db;
        this.hasher = hasher;
        this.ids = ids;
    }

    private record StoredUser(UserAccount account, String passwordHash) {
    }

    @Override
    public Optional<UserAccount> authenticate(String username, String password) {
        Optional<StoredUser> stored = db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "SELECT id, username, rating, password_hash FROM users WHERE username = ?")) {
                s.setString(1, username);
                try (ResultSet r = s.executeQuery()) {
                    return r.next()
                            ? Optional.of(new StoredUser(account(r), r.getString("password_hash")))
                            : Optional.<StoredUser>empty();
                }
            }
        });
        return stored.filter(u -> hasher.verify(password, u.passwordHash())).map(StoredUser::account);
    }

    /**
     * A1: generate a random id and insert. Duplicate username (UNIQUE) → USERNAME_TAKEN;
     * duplicate id (PRIMARY KEY) → generate another id and insert again.
     */
    @Override
    public Registration register(String username, String password) {
        if (usernameTaken(username)) { // cheap check before the slow hash
            return Registration.usernameTaken();
        }
        String hash = hasher.hash(password);
        for (int attempt = 0; attempt < MAX_ID_ATTEMPTS; attempt++) {
            String id = ids.next();
            try {
                insert(username, hash, id, Protocol.INITIAL_RATING);
                return Registration.ok(id);
            } catch (StoreException e) {
                if (!isDuplicateKey(e)) {
                    throw e;
                }
                if (usernameTaken(username)) { // someone registered the same name at the same time
                    return Registration.usernameTaken();
                }
                // the id was taken: try another one
            }
        }
        throw new StoreException("no free id after " + MAX_ID_ATTEMPTS + " attempts");
    }

    /** Adds an account directly (test accounts, benchmark). */
    public void add(String username, String password, String id, int rating) {
        insert(username, hasher.hash(password), Protocol.normalizeId(id), rating);
    }

    /** Adds the test accounts of README.md if the table is empty. @return true if they were added */
    public boolean addTestAccountsIfEmpty() {
        if (count() > 0) {
            return false;
        }
        for (TestAccounts.Account a : TestAccounts.ALL) {
            add(a.username(), a.password(), a.id(), a.rating());
        }
        return true;
    }

    public int count() {
        return db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement("SELECT COUNT(*) FROM users");
                 ResultSet r = s.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        });
    }

    @Override
    public Optional<UserAccount> findById(String id) {
        String normalized = Protocol.normalizeId(id);
        return db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement("SELECT id, username, rating FROM users WHERE id = ?")) {
                s.setString(1, normalized);
                try (ResultSet r = s.executeQuery()) {
                    return r.next() ? Optional.of(account(r)) : Optional.<UserAccount>empty();
                }
            }
        });
    }

    @Override
    public List<UserAccount> ranking() {
        return db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "SELECT id, username, rating FROM users ORDER BY rating DESC, rating_updated_at, id");
                 ResultSet r = s.executeQuery()) {
                List<UserAccount> result = new ArrayList<>();
                while (r.next()) {
                    result.add(account(r));
                }
                return result;
            }
        });
    }

    /**
     * B3 as the message list says: the first {@code size} rows by the ranking index (LIMIT), and
     * myRank = number of players ranked above + 1 (COUNT on the same index), instead of reading the whole table.
     */
    @Override
    public Leaderboard leaderboard(String id, int size) {
        String normalized = Protocol.normalizeId(id);
        return db.withConnection(c -> {
            List<UserAccount> top = new ArrayList<>(size);
            try (PreparedStatement s = c.prepareStatement(
                    "SELECT id, username, rating FROM users ORDER BY rating DESC, rating_updated_at, id LIMIT ?")) {
                s.setInt(1, size);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        top.add(account(r));
                    }
                }
            }
            int myRank = 0;
            try (PreparedStatement s = c.prepareStatement(
                    "SELECT 1 + (SELECT COUNT(*) FROM users o WHERE o.rating > u.rating OR (o.rating = u.rating AND"
                            + " (o.rating_updated_at < u.rating_updated_at OR (o.rating_updated_at = u.rating_updated_at"
                            + " AND o.id < u.id)))) FROM users u WHERE u.id = ?")) {
                s.setString(1, normalized);
                try (ResultSet r = s.executeQuery()) {
                    if (r.next()) {
                        myRank = r.getInt(1);
                    }
                }
            }
            return new Leaderboard(myRank, top);
        });
    }

    @Override
    public void updateRatings(Map<String, Integer> newRatingById) {
        if (newRatingById.isEmpty()) {
            return;
        }
        db.inTransaction(c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "UPDATE users SET rating = ?, rating_updated_at = CURRENT_TIMESTAMP(3) WHERE id = ?")) {
                for (Map.Entry<String, Integer> e : newRatingById.entrySet()) {
                    s.setInt(1, e.getValue());
                    s.setString(2, e.getKey());
                    s.addBatch();
                }
                s.executeBatch();
            }
            return null;
        });
    }

    private void insert(String username, String passwordHash, String id, int rating) {
        db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "INSERT INTO users (id, username, password_hash, rating) VALUES (?, ?, ?, ?)")) {
                s.setString(1, id);
                s.setString(2, username);
                s.setString(3, passwordHash);
                s.setInt(4, rating);
                s.executeUpdate();
            }
            return null;
        });
    }

    /** Not case-sensitive: the column's collation compares alice and Alice as equal. */
    private boolean usernameTaken(String username) {
        return db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement("SELECT 1 FROM users WHERE username = ?")) {
                s.setString(1, username);
                try (ResultSet r = s.executeQuery()) {
                    return r.next();
                }
            }
        });
    }

    @Override
    public void saveMove(MoveRecord move) {
        db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "INSERT INTO game_moves (match_uuid, ply, room, player_id, uci, fen, white_ms, black_ms)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                s.setString(1, move.matchId().toString());
                s.setInt(2, move.ply());
                s.setString(3, move.room());
                s.setString(4, move.player());
                s.setString(5, move.uci());
                s.setString(6, move.fen());
                s.setLong(7, move.whiteMs());
                s.setLong(8, move.blackMs());
                s.executeUpdate();
            }
            return null;
        });
    }

    /** F2: one row in games and, for RANKED, both new ratings, in one transaction (all or nothing). */
    @Override
    public void saveGame(GameRecord game, UUID matchId) {
        db.inTransaction(c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "INSERT INTO games (room, white_id, black_id, mode, result, reason, white_change, black_change,"
                            + " started_at, ended_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                s.setString(1, game.room());
                s.setString(2, game.whiteId());
                s.setString(3, game.blackId());
                s.setString(4, game.mode().name());
                s.setString(5, game.result().name());
                s.setString(6, game.reason().name());
                s.setInt(7, game.whiteChange());
                s.setInt(8, game.blackChange());
                s.setTimestamp(9, new Timestamp(game.startedAt()));
                s.setTimestamp(10, new Timestamp(game.endedAt()));
                s.executeUpdate();
                try (ResultSet keys = s.getGeneratedKeys();
                     PreparedStatement link = c.prepareStatement(
                             "UPDATE game_moves SET game_id = ? WHERE match_uuid = ? AND game_id IS NULL")) {
                    if (!keys.next()) {
                        throw new SQLException("Missing game id");
                    }
                    link.setInt(1, keys.getInt(1));
                    link.setString(2, matchId.toString());
                    link.executeUpdate();
                }
            }
            if (game.ranked()) {
                try (PreparedStatement s = c.prepareStatement(
                        "UPDATE users SET rating = ?, rating_updated_at = CURRENT_TIMESTAMP(3) WHERE id = ?")) {
                    s.setInt(1, game.whiteRatingAfter());
                    s.setString(2, game.whiteId());
                    s.addBatch();
                    s.setInt(1, game.blackRatingAfter());
                    s.setString(2, game.blackId());
                    s.addBatch();
                    s.executeBatch();
                }
            }
            return null;
        });
    }

    /** Number of rows in games (tests). */
    public int gameCount() {
        return db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement("SELECT COUNT(*) FROM games");
                 ResultSet r = s.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        });
    }

    static boolean isDuplicateKey(StoreException e) {
        return e.getCause() instanceof SQLException sql && sql.getErrorCode() == DUPLICATE_KEY;
    }

    private static UserAccount account(ResultSet r) throws SQLException {
        return new UserAccount(r.getString("id"), r.getString("username"), r.getInt("rating"));
    }
}
