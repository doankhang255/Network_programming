package hust.chess.server.friend;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** TEMPORARY friend store kept in memory; replaced by the MySQL table {@code friends}. */
public final class InMemoryFriendStore implements FriendStore {

    private final Map<String, Set<String>> friends = new HashMap<>();
    private final Map<String, Set<String>> followers = new HashMap<>();

    @Override
    public synchronized boolean add(String userId, String friendId) {
        if (!friends.computeIfAbsent(userId, k -> new HashSet<>()).add(friendId)) {
            return false;
        }
        followers.computeIfAbsent(friendId, k -> new HashSet<>()).add(userId);
        return true;
    }

    @Override
    public synchronized boolean remove(String userId, String friendId) {
        Set<String> targets = friends.get(userId);
        if (targets == null || !targets.remove(friendId)) {
            return false;
        }
        followers.get(friendId).remove(userId);
        return true;
    }

    @Override
    public synchronized boolean isFriend(String userId, String friendId) {
        return friends.getOrDefault(userId, Set.of()).contains(friendId);
    }

    @Override
    public synchronized Set<String> friendsOf(String userId) {
        return Set.copyOf(friends.getOrDefault(userId, Set.of()));
    }

    @Override
    public synchronized Set<String> followersOf(String id) {
        return Set.copyOf(followers.getOrDefault(id, Set.of()));
    }
}
