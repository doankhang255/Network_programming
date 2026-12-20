package hust.chess.server.friend;

import java.util.Set;

/**
 * Directed requests (both directions = confirmed friendship) (table {@code friends}: user_id, friend_id, primary key (user_id, friend_id);
 * one row = user_id added friend_id). "Friends of X" = the players X added;
 * "followers of X" = the players who added X. {@link InMemoryFriendStore} is the temporary version.
 * Implementations must be thread-safe.
 */
public interface FriendStore {

    /** @return true if added, false if {@code userId} had already added {@code friendId} */
    boolean add(String userId, String friendId);

    /** Withdraw a single unconfirmed edge. The lobby serializes friendship decisions. */
    boolean remove(String userId, String friendId);

    boolean isFriend(String userId, String friendId);

    /** The ids {@code userId} added. */
    Set<String> friendsOf(String userId);

    /** The ids of the players who added {@code id}. */
    Set<String> followersOf(String id);
}
