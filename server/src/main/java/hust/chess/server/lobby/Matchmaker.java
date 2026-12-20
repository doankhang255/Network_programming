package hust.chess.server.lobby;

import hust.chess.common.protocol.Values.MatchMode;
import hust.chess.server.session.Session;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * The matchmaking queues (C1). Only used by the Lobby thread, so not thread-safe.
 * <ul>
 *   <li>RANDOM: keep the oldest player first and shuffle all other candidates.</li>
 *   <li>RANKED: go through the queue from the player who has waited longest; pair them with the
 *       player whose rating is closest, if the gap is within the range of the one who waited longer
 *       (range = 100 + 50 × floor(waited / 10 s)).</li>
 * </ul>
 * A player's rating is taken when they join the queue.
 */
final class Matchmaker {

    /** One waiting player. {@code joinedAt} in ms; queue order breaks ties. */
    record Entry(Session session, MatchMode mode, int rating, long joinedAt) {
    }

    /** Two players to put in a game; {@code first} has waited longer in RANKED. */
    record Pair(Entry first, Entry second) {
    }

    private final LobbyConfig config;
    private final List<Entry> queue = new ArrayList<>(); // in join order

    Matchmaker(LobbyConfig config) {
        this.config = config;
    }

    Entry add(Session session, MatchMode mode, int rating, long now) {
        Entry entry = new Entry(session, mode, rating, now);
        queue.add(entry);
        return entry;
    }

    boolean remove(Session session) {
        return queue.removeIf(e -> e.session() == session);
    }

    Optional<Entry> entryOf(Session session) {
        return queue.stream().filter(e -> e.session() == session).findFirst();
    }

    int size() {
        return queue.size();
    }

    boolean hasRandomPair() {
        return queue.stream().filter(e -> e.mode() == MatchMode.RANDOM).limit(2).count() == 2;
    }

    List<Pair> matchRandom(Random random) {
        List<Entry> pool = new ArrayList<>();
        for (Entry entry : queue) {
            if (entry.mode() == MatchMode.RANDOM) {
                pool.add(entry);
            }
        }
        if (pool.size() < 2) {
            return List.of();
        }
        // Keep the oldest player in the draw even for an odd pool. Their opponent
        // is uniform over the other candidates, as are the remaining pairings.
        Collections.shuffle(pool.subList(1, pool.size()), random);
        List<Pair> pairs = new ArrayList<>();
        for (int i = 1; i < pool.size(); i += 2) {
            pairs.add(new Pair(pool.get(i - 1), pool.get(i)));
        }
        Entry leftover = pool.size() % 2 == 1 ? pool.get(pool.size() - 1) : null;
        queue.removeIf(e -> e.mode() == MatchMode.RANDOM && e != leftover);
        return pairs;
    }

    List<Pair> matchRanked(long now) {
        List<Pair> pairs = new ArrayList<>();
        Set<Entry> taken = new HashSet<>();

        List<Entry> ranked = queue.stream().filter(e -> e.mode() == MatchMode.RANKED).toList();
        for (int i = 0; i < ranked.size(); i++) {
            Entry longest = ranked.get(i);
            if (taken.contains(longest)) {
                continue;
            }
            int range = config.rankedRange(now - longest.joinedAt());
            Entry best = null;
            for (int j = i + 1; j < ranked.size(); j++) {
                Entry other = ranked.get(j);
                if (taken.contains(other)) {
                    continue;
                }
                int gap = Math.abs(longest.rating() - other.rating());
                if (gap <= range && (best == null || gap < Math.abs(longest.rating() - best.rating()))) {
                    best = other;
                }
            }
            if (best != null) {
                pairs.add(new Pair(longest, best));
                taken.add(longest);
                taken.add(best);
            }
        }

        queue.removeAll(taken);
        return pairs;
    }
}
