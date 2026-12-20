package hust.chess.server.auth;

import hust.chess.common.protocol.Protocol;
import hust.chess.server.game.GameRecord;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;

/**
 * Account store kept in memory (used when the server runs without {@code --db}). Lost when the server stops.
 * Usernames are not case-sensitive (Alice = alice) but are kept as typed for display; ids are upper case.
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

    private final Map<String, Entry> byUsernameKey = new HashMap<>();
    private final Map<String, Entry> byId = new HashMap<>();
    private final List<MoveRecord> moves = new ArrayList<>();

    @Override
    public synchronized void saveMove(MoveRecord move) {
        moves.add(move);
    }

    public synchronized List<MoveRecord> moves() {
        return List.copyOf(moves);
    }

    private final List<GameRecord> games = new ArrayList<>();
    private final IdGenerator ids;
    private long clock;

    /** Random ids for new accounts. */
    public InMemoryUserStore() {
        this(IdGenerator.random());
    }

    /** @param ids where the ids of new accounts come from (tests give fixed ids) */
    public InMemoryUserStore(IdGenerator ids) {
        this.ids = ids;
    }

    /** Adds an account directly with a chosen id (test accounts). */
    public synchronized void add(String username, String password, String id, int rating) {
        Entry entry = new Entry(Protocol.normalizeId(id), username, password, rating, ++clock);
        byUsernameKey.put(Protocol.usernameKey(username), entry);
        byId.put(entry.id, entry);
    }

    /** The test accounts listed in README.md and in the demo guide. */
    public static InMemoryUserStore withTestAccounts() {
        return withTestAccounts(IdGenerator.random());
    }

    /** The test accounts, and {@code ids} for the accounts registered later (tests). */
    public static InMemoryUserStore withTestAccounts(IdGenerator ids) {
        InMemoryUserStore store = new InMemoryUserStore(ids);
        for (TestAccounts.Account a : TestAccounts.ALL) {
            store.add(a.username(), a.password(), a.id(), a.rating());
        }
        return store;
    }

    @Override
    public synchronized Optional<UserAccount> authenticate(String username, String password) {
        Entry entry = byUsernameKey.get(Protocol.usernameKey(username));
        if (entry == null || !MessageDigest.isEqual(bytes(entry.password), bytes(password))) {
            return Optional.empty();
        }
        return Optional.of(entry.account());
    }

    @Override
    public synchronized Registration register(String username, String password) {
        if (byUsernameKey.containsKey(Protocol.usernameKey(username))) {
            return Registration.usernameTaken();
        }
        String id = ids.next();
        while (byId.containsKey(id)) { // taken: generate another one
            id = ids.next();
        }
        add(username, password, id, Protocol.INITIAL_RATING);
        return Registration.ok(id);
    }

    @Override
    public synchronized Optional<UserAccount> findById(String id) {
        Entry entry = byId.get(Protocol.normalizeId(id));
        return entry == null ? Optional.empty() : Optional.of(entry.account());
    }

    /** B3 order: rating high to low, then who reached it earlier, then id. */
    private static final Comparator<Entry> RANKING = Comparator.comparingInt((Entry e) -> -e.rating)
            .thenComparingLong(e -> e.ratingUpdatedAt)
            .thenComparing(e -> e.id);

    /** B3 without sorting everybody: one pass keeps the best {@code size} and counts who is above {@code id}. */
    @Override
    public synchronized Leaderboard leaderboard(String id, int size) {
        Entry me = byId.get(Protocol.normalizeId(id));
        PriorityQueue<Entry> best = new PriorityQueue<>(size + 1, RANKING.reversed()); // worst of the best on top
        int above = 0;
        for (Entry e : byId.values()) {
            if (me != null && RANKING.compare(e, me) < 0) {
                above++;
            }
            best.add(e);
            if (best.size() > size) {
                best.poll();
            }
        }
        List<Entry> top = new ArrayList<>(best);
        top.sort(RANKING);
        List<UserAccount> accounts = new ArrayList<>(top.size());
        for (Entry e : top) {
            accounts.add(e.account());
        }
        return new Leaderboard(me == null ? 0 : above + 1, accounts);
    }

    @Override
    public synchronized List<UserAccount> ranking() {
        List<Entry> entries = new ArrayList<>(byId.values());
        entries.sort(RANKING);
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

    @Override
    public synchronized void saveGame(GameRecord game, UUID matchId) {
        games.add(game);
        if (game.ranked()) {
            updateRatings(Map.of(game.whiteId(), game.whiteRatingAfter(), game.blackId(), game.blackRatingAfter()));
        }
    }

    /** The games saved so far, oldest first (tests). */
    public synchronized List<GameRecord> games() {
        return List.copyOf(games);
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
