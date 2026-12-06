package hust.chess.server.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import hust.chess.server.FakeSink;
import hust.chess.server.TestWorld;
import hust.chess.server.session.Session;
import hust.chess.server.session.SessionState;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** D1–D4 of the message list (28/11): no need to be friends. */
class InvitationTest {

    private TestWorld world;
    private FakeSink alice;
    private FakeSink bob;

    @BeforeEach
    void setUp() {
        world = new TestWorld().withExampleAccounts();
        alice = world.login("alice", "secret1");
        bob = world.login("bob", "secret2");
        world.send(alice, "ADD_FRIEND|1002");
        TestWorld.clearAll(alice, bob);
    }

    @Test
    void inviteThenAccept() {
        world.send(alice, "INVITE|1002");
        assertEquals(List.of("INVITE_OK|1002"), alice.lines());
        assertEquals(List.of("INVITED|1001|alice"), bob.lines());
        assertEquals(SessionState.IDLE, world.state(alice), "states do not change on INVITE");

        world.send(bob, "ACCEPT_INVITE|1001");
        assertEquals("MATCH_FOUND|1001-1002|WHITE|bob|1450|INVITE|600", alice.lines().get(1));
        assertEquals("MATCH_FOUND|1001-1002|BLACK|alice|1200|INVITE|600", bob.lines().get(1));
        assertEquals("ONLINE_LIST|1|1002:bob:1450:PLAYING:Y", alice.last(), "alice added bob");
        assertEquals("ONLINE_LIST|1|1001:alice:1200:PLAYING:N", bob.last(), "one list each, after both changed");
        assertEquals(3, alice.lines().size());
        assertEquals(SessionState.PLAYING, world.state(bob));
        assertFalse(world.lobby.hasInvitation("1001"));
    }

    @Test
    void declineTellsOnlyTheInviter() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        world.send(bob, "DECLINE_INVITE|1001");
        assertEquals(List.of("INVITE_DECLINED|1002"), alice.lines());
        assertEquals(List.of(), bob.lines());
        assertEquals(SessionState.IDLE, world.state(alice));
    }

    @Test
    void expiresAfter30SecondsForBoth() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        world.clock.advanceSeconds(29);
        assertEquals(List.of(), alice.lines());
        world.clock.advanceSeconds(1);
        assertEquals(List.of("INVITE_EXPIRED|1002"), alice.lines(), "otherId = the other player");
        assertEquals(List.of("INVITE_EXPIRED|1001"), bob.lines());

        world.send(bob, "ACCEPT_INVITE|1001");
        assertEquals("ERROR|INVALID_STATE|ACCEPT_INVITE", bob.last());
    }

    @Test
    void answeredInvitationDoesNotExpireLater() {
        world.send(alice, "INVITE|1002");
        world.send(bob, "DECLINE_INVITE|1001");
        TestWorld.clearAll(alice, bob);
        world.clock.advanceSeconds(60);
        assertEquals(List.of(), alice.lines());
        assertEquals(List.of(), bob.lines());
    }

    @Test
    void acceptOrDeclineWithoutInvitationIsInvalidState() {
        world.send(bob, "ACCEPT_INVITE|1001");
        assertEquals("ERROR|INVALID_STATE|ACCEPT_INVITE", bob.last());
        world.send(alice, "INVITE|1002");
        world.send(bob, "DECLINE_INVITE|K7X2");
        assertEquals("ERROR|INVALID_STATE|DECLINE_INVITE", bob.last(), "wrong inviter id");
        world.send(alice, "ACCEPT_INVITE|1002");
        assertEquals("ERROR|INVALID_STATE|ACCEPT_INVITE", alice.last(), "the inviter cannot accept");
    }

    @Test
    void inviteFailures() {
        world.send(alice, "INVITE|9999");
        assertEquals("INVITE_FAIL|USER_NOT_FOUND", alice.last());
        world.send(alice, "INVITE|1001");
        assertEquals("INVITE_FAIL|SELF_TARGET", alice.last());
        world.send(alice, "INVITE|K7X2");
        assertEquals("INVITE_FAIL|OFFLINE", alice.last(), "carol is not a friend: the error is OFFLINE");
        world.send(alice, "ADD_FRIEND|K7X2");
        world.send(alice, "INVITE|K7X2");
        assertEquals("INVITE_FAIL|OFFLINE", alice.last());
    }

    @Test
    void inviteWithoutBeingFriends() {
        world.send(bob, "INVITE|1001"); // bob never added alice
        assertEquals(List.of("INVITE_OK|1001"), bob.lines());
        assertEquals(List.of("INVITED|1002|bob"), alice.lines());
    }

    @Test
    void invitePendingIsCheckedBeforeBusy() { // test guide D6: inviting the same player again
        world.send(alice, "INVITE|1002");
        world.send(alice, "INVITE|1002");
        assertEquals("INVITE_FAIL|INVITE_PENDING", alice.last());
    }

    @Test
    void inviteeBusyWhenNotIdleOrAlreadyInvited() {
        FakeSink carol = world.login("carol", "secret3");
        world.send(carol, "ADD_FRIEND|1002");
        world.send(alice, "ADD_FRIEND|K7X2");

        world.send(alice, "INVITE|1002");
        world.send(carol, "INVITE|1002");
        assertEquals("INVITE_FAIL|BUSY", carol.last(), "bob already has an invitation");
        world.send(carol, "INVITE|1001");
        assertEquals("INVITE_FAIL|BUSY", carol.last(), "alice already has an invitation (sent)");

        world.send(alice, "INVITE|K7X2");
        assertEquals("INVITE_FAIL|INVITE_PENDING", alice.last(), "alice already has one");

        world.send(bob, "DECLINE_INVITE|1001");
        world.send(bob, "FIND_MATCH|RANKED");
        world.send(carol, "INVITE|1002");
        assertEquals("INVITE_FAIL|BUSY", carol.last(), "bob is SEARCHING");
    }

    @Test
    void invitedPlayerAlsoCountsAsHavingAnInvitation() {
        world.login("carol", "secret3"); // carol only has to be online
        world.send(bob, "ADD_FRIEND|K7X2");
        world.send(alice, "INVITE|1002");
        world.send(bob, "INVITE|K7X2");
        assertEquals("INVITE_FAIL|INVITE_PENDING", bob.last(), "a received invitation is pending too");
    }

    @Test
    void findMatchCancelsTheInvitationForBoth() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        world.send(bob, "FIND_MATCH|RANDOM");
        assertEquals(List.of("INVITE_EXPIRED|1001", "FIND_MATCH_OK|RANDOM", "ONLINE_LIST|1|1001:alice:1200:IDLE:N"),
                bob.lines());
        assertEquals(List.of("INVITE_EXPIRED|1002", "ONLINE_LIST|1|1002:bob:1450:SEARCHING:Y"), alice.lines());
    }

    @Test
    void logoutCancelsTheInvitationForTheOther() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        world.send(alice, "LOGOUT");
        assertEquals(List.of("INVITE_EXPIRED|1001", "ONLINE_LIST|0"), bob.lines());
        assertEquals(List.of(), alice.lines());
    }

    @Test
    void lostConnectionCancelsTheInvitationForTheOther() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        Session bobSession = world.session(bob);
        world.disconnect(bob);
        assertEquals(List.of("INVITE_EXPIRED|1002"), alice.lines().subList(0, 1));
        assertEquals(SessionState.DISCONNECTED, bobSession.state());
        world.send(alice, "INVITE|1002");
        assertEquals("INVITE_FAIL|OFFLINE", alice.last());
    }
}
