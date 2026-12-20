package hust.chess.server.db;

import hust.chess.server.friend.FriendStore;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashSet;
import java.util.Set;

/** {@link FriendStore} on the MySQL table {@code friends} (db/schema.sql). Thread-safe. */
public final class MySqlFriendStore implements FriendStore {

    private final Database db;

    public MySqlFriendStore(Database db) {
        this.db = db;
    }

    @Override
    public boolean add(String userId, String friendId) {
        try {
            db.withConnection(c -> {
                try (PreparedStatement s = c.prepareStatement(
                        "INSERT INTO friends (user_id, friend_id) VALUES (?, ?)")) {
                    s.setString(1, userId);
                    s.setString(2, friendId);
                    return s.executeUpdate();
                }
            });
            return true;
        } catch (StoreException e) {
            if (MySqlUserStore.isDuplicateKey(e)) {
                return false; // already added
            }
            throw e; // e.g. a player id that does not exist (foreign key)
        }
    }

    @Override
    public boolean remove(String userId, String friendId) {
        return db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement("DELETE FROM friends WHERE user_id = ? AND friend_id = ?")) {
                s.setString(1, userId);
                s.setString(2, friendId);
                return s.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean isFriend(String userId, String friendId) {
        return db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "SELECT 1 FROM friends WHERE user_id = ? AND friend_id = ?")) {
                s.setString(1, userId);
                s.setString(2, friendId);
                try (ResultSet r = s.executeQuery()) {
                    return r.next();
                }
            }
        });
    }

    @Override
    public Set<String> friendsOf(String userId) {
        return ids("SELECT friend_id FROM friends WHERE user_id = ?", userId);
    }

    @Override
    public Set<String> followersOf(String id) {
        return ids("SELECT user_id FROM friends WHERE friend_id = ?", id);
    }

    private Set<String> ids(String sql, String param) {
        return db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement(sql)) {
                s.setString(1, param);
                try (ResultSet r = s.executeQuery()) {
                    Set<String> result = new HashSet<>();
                    while (r.next()) {
                        result.add(r.getString(1));
                    }
                    return Set.copyOf(result);
                }
            }
        });
    }
}
