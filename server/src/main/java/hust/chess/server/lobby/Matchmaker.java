package hust.chess.server.lobby;

import hust.chess.common.protocol.Values.MatchMode;
import hust.chess.server.session.Session;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The matchmaking queues (C1). Only used by the Lobby thread, so not thread-safe.
 * <ul>
 *   <li>RANDOM: first come, first matched.</li>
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

    /** Two players to put in a game; {@code first} has waited longer. */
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

    /** Finds every pair that can be matched now and removes those players from the queue. */
    List<Pair> match(long now) {
        List<Pair> pairs = new ArrayList<>();
        Set<Entry> taken = new HashSet<>();

        Entry waitingRandom = null;
        for (Entry entry : queue) {
            if (entry.mode() != MatchMode.RANDOM) {
                continue;
            }
            if (waitingRandom == null) {
                waitingRandom = entry;
            } else {
                pairs.add(new Pair(waitingRandom, entry));
                taken.add(waitingRandom);
                taken.add(entry);
                waitingRandom = null;
            }
        }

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
