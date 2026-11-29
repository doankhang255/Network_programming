package hust.chess.server.auth;

import hust.chess.common.protocol.Protocol;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * TEMPORARY account store kept in memory, so the server works before the database exists.
 * Usernames are compared exactly (case-sensitive); ids are upper case.
 * {@code rating_updated_at} is a counter: a smaller value means "reached this rating earlier".
 */
public final class InMemoryUserStore implements UserStore {

    private static final class Entry {
        final String id;
        final String username;
        final String password;
        int rating;
        long ratingUpdatedAt;

        Entry(String id, String username, String password, int rating, long ratingUpdatedAt) {
            this.id = id;
            this.username = username;
            this.password = password;
            this.rating = rating;
            this.ratingUpdatedAt = ratingUpdatedAt;
        }

        UserAccount account() {
            return new UserAccount(id, username, rating);
        }
    }

    private final Map<String, Entry> byUsername = new HashMap<>();
    private final Map<String, Entry> byId = new HashMap<>();
    private long clock;

    /** Adds an account directly (test accounts). */
    public synchronized void add(String username, String password, String id, int rating) {
        Entry entry = new Entry(Protocol.normalizeId(id), username, password, rating, ++clock);
        byUsername.put(username, entry);
        byId.put(entry.id, entry);
    }

    /** The test accounts listed in README.md and in the demo guide. */
    public static InMemoryUserStore withTestAccounts() {
        InMemoryUserStore store = new InMemoryUserStore();
        store.add("khang", "123456", "1001", 1500);
        store.add("minh", "123456", "1002", 1450);
        store.add("lan", "123456", "1003", 1200);
        store.add("anh", "123456", "1004", 1320);
        store.add("binh", "123456", "1005", 1610);
        return store;
    }

    @Override
    public synchronized Optional<UserAccount> authenticate(String username, String password) {
        Entry entry = byUsername.get(username);
        if (entry == null || !MessageDigest.isEqual(bytes(entry.password), bytes(password))) {
            return Optional.empty();
        }
        return Optional.of(entry.account());
    }

    @Override
    public synchronized RegisterResult register(String username, String password, String id) {
        if (byUsername.containsKey(username)) {
            return RegisterResult.USERNAME_TAKEN;
        }
        if (byId.containsKey(id)) {
            return RegisterResult.ID_TAKEN;
        }
        add(username, password, id, Protocol.INITIAL_RATING);
        return RegisterResult.OK;
    }

    @Override
    public synchronized Optional<UserAccount> findById(String id) {
        Entry entry = byId.get(Protocol.normalizeId(id));
        return entry == null ? Optional.empty() : Optional.of(entry.account());
    }

    @Override
    public synchronized List<UserAccount> ranking() {
        List<Entry> entries = new ArrayList<>(byId.values());
        entries.sort(Comparator.comparingInt((Entry e) -> -e.rating)
                .thenComparingLong(e -> e.ratingUpdatedAt)
                .thenComparing(e -> e.id));
        List<UserAccount> result = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            result.add(entry.account());
        }
        return result;
    }

    @Override
    public synchronized void updateRatings(Map<String, Integer> newRatingById) {
        long now = ++clock;
        for (Map.Entry<String, Integer> update : newRatingById.entrySet()) {
            Entry entry = byId.get(update.getKey());
            if (entry != null) {
                entry.rating = update.getValue();
                entry.ratingUpdatedAt = now;
            }
        }
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
