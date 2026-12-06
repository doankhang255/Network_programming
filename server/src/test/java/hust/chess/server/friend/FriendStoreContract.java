package hust.chess.server.friend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What every {@link FriendStore} must do; run on each implementation like {@code UserStoreContract}. */
public abstract class FriendStoreContract {

    /** A new, empty store in which the players with these ids exist. */
    protected abstract FriendStore emptyStore(String... playerIds);

    private FriendStore s;

    @BeforeEach
    void create() {
        s = emptyStore("1001", "1002", "1003", "K7X2");
    }

    @Test
    void addOnce() {
        assertTrue(s.add("1001", "1002"));
        assertFalse(s.add("1001", "1002"));
        assertTrue(s.isFriend("1001", "1002"));
    }

    @Test
    void friendshipIsOneWay() {
        s.add("1001", "1002");
        assertFalse(s.isFriend("1002", "1001"));
        assertEquals(Set.of("1002"), s.friendsOf("1001"));
        assertEquals(Set.of(), s.friendsOf("1002"));
        assertEquals(Set.of("1001"), s.followersOf("1002"));
        assertEquals(Set.of(), s.followersOf("1001"));
    }

    @Test
    void bothWaysAreTwoRows() {
        assertTrue(s.add("1001", "1002"));
        assertTrue(s.add("1002", "1001"));
        assertTrue(s.isFriend("1002", "1001"));
    }

    @Test
    void severalFriendsAndFollowers() {
        s.add("1001", "1002");
        s.add("1001", "1003");
        s.add("1001", "K7X2");
        s.add("1003", "K7X2");
        assertEquals(Set.of("1002", "1003", "K7X2"), s.friendsOf("1001"));
        assertEquals(Set.of("1001", "1003"), s.followersOf("K7X2"));
    }

    @Test
    void noFriendsAtFirst() {
        assertEquals(Set.of(), s.friendsOf("1001"));
        assertEquals(Set.of(), s.followersOf("1001"));
        assertFalse(s.isFriend("1001", "1002"));
    }

    @Test
    void returnedSetsCannotChangeTheStore() {
        s.add("1001", "1002");
        Set<String> friends = s.friendsOf("1001");
        try {
            friends.clear();
        } catch (UnsupportedOperationException expected) {
            // immutable is fine too
        }
        assertEquals(Set.of("1002"), s.friendsOf("1001"));
    }
}
