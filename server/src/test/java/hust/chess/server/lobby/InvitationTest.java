package hust.chess.server.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.server.FakeSink;
import hust.chess.server.TestWorld;
import hust.chess.server.session.Session;
import hust.chess.server.session.SessionState;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * D1–D5: only a friend can be invited (both players must agree); a player has at most one
 * invitation out but may receive several; INVITE_EXPIRED says why an invitation ended; CANCEL_INVITE.
 */
class InvitationTest {

    private TestWorld world;
    private FakeSink alice; // 1001
    private FakeSink bob;   // 1002

    @BeforeEach
    void setUp() {
        world = new TestWorld().withExampleAccounts();
        alice = world.login("alice", "secret1");
        bob = world.login("bob", "secret2");
        world.send(alice, "ADD_FRIEND|1002");
        world.send(bob, "ACCEPT_FRIEND|1001");
        TestWorld.clearAll(alice, bob);
    }

    @Test
    void inviteThenAccept() {
        world.send(alice, "INVITE|1002");
        assertEquals(List.of("INVITE_OK|1002"), alice.lines());
        assertEquals(List.of("INVITED|1001|alice"), bob.lines());
        assertEquals(SessionState.IDLE, world.state(alice), "states do not change on INVITE");

        world.send(bob, "ACCEPT_INVITE|1001");
        assertEquals("MATCH_FOUND|R00000001|WHITE|bob|1450|INVITE|600", alice.lines().get(1));
        assertEquals("MATCH_FOUND|R00000001|BLACK|alice|1200|INVITE|600", bob.lines().get(1));
        assertEquals("ONLINE_LIST|1|1002:bob:1450:PLAYING:Y", alice.last());
        assertEquals("ONLINE_LIST|1|1001:alice:1200:PLAYING:Y", bob.last(), "one list each, after both changed");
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
        assertEquals(List.of("INVITE_EXPIRED|1002|TIMEOUT"), alice.lines(), "otherId = the other player");
        assertEquals(List.of("INVITE_EXPIRED|1001|TIMEOUT"), bob.lines());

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
    void inviteFailuresInOrder() {
        world.send(alice, "INVITE|9999");
        assertEquals("INVITE_FAIL|USER_NOT_FOUND", alice.last());
        world.send(alice, "INVITE|1001");
        assertEquals("INVITE_FAIL|SELF_TARGET", alice.last());
        world.send(alice, "INVITE|K7X2");
        assertEquals("INVITE_FAIL|NOT_FRIEND", alice.last(), "NOT_FRIEND is checked before OFFLINE");
        world.send(alice, "ADD_FRIEND|K7X2");
        world.send(alice, "INVITE|K7X2");
        assertEquals("INVITE_FAIL|NOT_FRIEND", alice.last());
        FakeSink carol = world.login("carol", "secret3");
        world.send(carol, "ACCEPT_FRIEND|1001");
        world.send(carol, "LOGOUT");
        world.send(alice, "INVITE|K7X2");
        assertEquals("INVITE_FAIL|OFFLINE", alice.last());
    }

    @Test
    void inviteNeedsTheInviterToHaveAddedTheInvitee() {
        FakeSink carol = world.login("carol", "secret3");
        world.send(alice, "ADD_FRIEND|K7X2"); // alice added carol, carol has not added alice
        world.send(carol, "INVITE|1001");
        assertEquals("INVITE_FAIL|NOT_FRIEND", carol.last(), "both players must agree");
        world.send(carol, "ACCEPT_FRIEND|1001");
        world.send(carol, "INVITE|1001");
        assertEquals("INVITE_OK|1001", carol.last());
    }

    @Test
    void invitePendingIsCheckedBeforeBusy() { // inviting the same player again
        world.send(alice, "INVITE|1002");
        world.send(alice, "INVITE|1002");
        assertEquals("INVITE_FAIL|INVITE_PENDING", alice.last());
    }

    @Test
    void busyOnlyWhenSearchingOrPlaying() {
        FakeSink carol = world.login("carol", "secret3");
        world.send(carol, "ADD_FRIEND|1002");
        world.send(bob, "ACCEPT_FRIEND|K7X2");
        world.send(carol, "ADD_FRIEND|1001");
        world.send(alice, "ACCEPT_FRIEND|K7X2");

        world.send(alice, "INVITE|1002");
        world.send(carol, "INVITE|1002");
        assertEquals("INVITE_OK|1002", carol.last(), "bob already has an invitation: he can receive another");
        world.send(carol, "CANCEL_INVITE|1002");
        world.send(carol, "INVITE|1001");
        assertEquals("INVITE_OK|1001", carol.last(), "alice has an invitation out: she can still receive one");
        world.send(carol, "CANCEL_INVITE|1001");

        world.send(bob, "DECLINE_INVITE|1001");
        world.send(bob, "FIND_MATCH|RANKED");
        world.send(carol, "INVITE|1002");
        assertEquals("INVITE_FAIL|BUSY", carol.last(), "bob is SEARCHING");
    }

    @Test
    void severalInvitationsThenOneIsAccepted() {
        // the example of the message list: binh, khang and nam invite alice; alice accepts khang
        FakeSink carol = world.login("carol", "secret3");
        FakeSink dung = world.login("dung", "secret4");
        world.send(carol, "ADD_FRIEND|1001");
        world.send(alice, "ACCEPT_FRIEND|K7X2");
        world.send(dung, "ADD_FRIEND|1001");
        world.send(alice, "ACCEPT_FRIEND|2001");
        TestWorld.clearAll(alice, bob, carol, dung);

        world.send(bob, "INVITE|1001");
        world.send(carol, "INVITE|1001");
        world.send(dung, "INVITE|1001");
        assertEquals(List.of("INVITED|1002|bob", "INVITED|K7X2|carol", "INVITED|2001|dung"), alice.lines());
        assertEquals(3, world.lobby.receivedCount("1001"));
        TestWorld.clearAll(alice, bob, carol, dung);

        world.send(alice, "ACCEPT_INVITE|K7X2");
        assertEquals("MATCH_FOUND|R00000001|BLACK|carol|1500|INVITE|600", alice.lines().get(0));
        assertEquals("MATCH_FOUND|R00000001|WHITE|alice|1200|INVITE|600", carol.lines().get(0));
        assertEquals("INVITE_EXPIRED|1001|ACCEPTED_OTHER", bob.lines().get(0), "alice started another game");
        assertEquals("INVITE_EXPIRED|1001|ACCEPTED_OTHER", dung.lines().get(0));
        assertTrue(alice.linesOf("INVITE_EXPIRED").isEmpty(), "alice chose herself: MATCH_FOUND is enough");
        assertTrue(carol.linesOf("INVITE_EXPIRED").isEmpty());
        assertFalse(world.lobby.hasInvitation("1001"));
        assertFalse(world.lobby.hasInvitation("1002"));
        assertFalse(world.lobby.hasInvitation("2001"));

        world.clock.advanceSeconds(30);
        assertEquals(1, bob.linesOf("INVITE_EXPIRED").size(), "no second INVITE_EXPIRED when the 30 s pass");
    }

    @Test
    void acceptingEndsTheAcceptorsOwnInvitationToo() {
        FakeSink carol = world.login("carol", "secret3");
        world.send(carol, "ADD_FRIEND|1001");
        world.send(alice, "ACCEPT_FRIEND|K7X2");
        world.send(alice, "INVITE|1002");     // alice's own invitation, still waiting
        world.send(carol, "INVITE|1001");
        TestWorld.clearAll(alice, bob, carol);
        world.send(alice, "ACCEPT_INVITE|K7X2");
        assertEquals("INVITE_EXPIRED|1001|ACCEPTED_OTHER", bob.lines().get(0), "bob's window from alice closes");
        world.send(bob, "ACCEPT_INVITE|1001");
        assertEquals("ERROR|INVALID_STATE|ACCEPT_INVITE", bob.last());
    }

    @Test
    void twoPlayersWhoInviteEachOtherStartTheGame() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        world.send(bob, "INVITE|1001");      // bob invites alice while her invitation to him is waiting
        assertEquals("MATCH_FOUND|R00000001|BLACK|alice|1200|INVITE|600", bob.lines().get(0), "no INVITE_OK");
        assertEquals("MATCH_FOUND|R00000001|WHITE|bob|1450|INVITE|600", alice.lines().get(0));
        assertEquals(SessionState.PLAYING, world.state(alice));
        assertFalse(world.lobby.hasInvitation("1001"));
    }

    @Test
    void cancelInvite() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        world.send(alice, "CANCEL_INVITE|1002");
        assertEquals(List.of("CANCEL_INVITE_OK|1002"), alice.lines());
        assertEquals(List.of("INVITE_EXPIRED|1001|CANCELLED"), bob.lines());
        world.send(bob, "ACCEPT_INVITE|1001");
        assertEquals("ERROR|INVALID_STATE|ACCEPT_INVITE", bob.last(), "too late: the invitation is gone");
        world.send(alice, "CANCEL_INVITE|1002");
        assertEquals("ERROR|INVALID_STATE|CANCEL_INVITE", alice.last(), "nothing to cancel any more");
        world.send(alice, "INVITE|1002");
        assertEquals("INVITE_OK|1002", alice.last(), "a new invitation can be sent");
    }

    @Test
    void cancelAfterTheInviteeAcceptedIsRefused() {
        world.send(alice, "INVITE|1002");
        world.send(bob, "ACCEPT_INVITE|1001"); // came first: the game started
        world.send(alice, "CANCEL_INVITE|1002");
        assertEquals("ERROR|INVALID_STATE|CANCEL_INVITE", alice.last(), "alice is PLAYING");
    }

    @Test
    void findMatchEndsAllInvitationsOfThePlayer() {
        FakeSink carol = world.login("carol", "secret3");
        world.send(carol, "ADD_FRIEND|1002");
        world.send(bob, "ACCEPT_FRIEND|K7X2");
        world.send(alice, "INVITE|1002");
        world.send(carol, "INVITE|1002");
        TestWorld.clearAll(alice, bob, carol);
        world.send(bob, "FIND_MATCH|RANDOM");
        assertEquals("FIND_MATCH_OK|RANDOM", bob.lines().get(0), "bob caused it: FIND_MATCH_OK is enough");
        assertTrue(bob.linesOf("INVITE_EXPIRED").isEmpty());
        assertEquals("INVITE_EXPIRED|1002|SEARCHING", alice.lines().get(0));
        assertEquals("INVITE_EXPIRED|1002|SEARCHING", carol.lines().get(0));
    }

    @Test
    void logoutEndsTheInvitationsForTheOthers() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        world.send(alice, "LOGOUT");
        assertEquals(List.of("INVITE_EXPIRED|1001|LEFT", "ONLINE_LIST|0"), bob.lines());
        assertEquals(List.of(), alice.lines());
    }

    @Test
    void lostConnectionEndsTheInvitationsForTheOthers() {
        world.send(alice, "INVITE|1002");
        TestWorld.clearAll(alice, bob);
        Session bobSession = world.session(bob);
        world.disconnect(bob);
        assertEquals(List.of("INVITE_EXPIRED|1002|LEFT"), alice.lines().subList(0, 1));
        assertEquals(SessionState.DISCONNECTED, bobSession.state());
        world.send(alice, "INVITE|1002");
        assertEquals("INVITE_FAIL|OFFLINE", alice.last());
    }
}
