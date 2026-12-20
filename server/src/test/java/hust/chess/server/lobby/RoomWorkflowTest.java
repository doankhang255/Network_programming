package hust.chess.server.lobby;

import hust.chess.server.FakeSink;
import hust.chess.server.TestWorld;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RoomWorkflowTest {
    private final TestWorld world = new TestWorld().withExampleAccounts();
    private final FakeSink a = world.login("alice", "secret1");
    private final FakeSink b = world.login("bob", "secret2");
    private final FakeSink c = world.login("carol", "secret3");

    private void friends(FakeSink from, FakeSink to) {
        String sender = world.session(from).id();
        String target = world.session(to).id();
        world.send(from, "ADD_FRIEND|" + target);
        assertEquals("FRIEND_SENT|" + target, from.last());
        world.send(to, "ACCEPT_FRIEND|" + sender);
        assertTrue(to.last().contains(":IDLE:Y"));
    }

    private String open(FakeSink owner) {
        world.send(owner, "CREATE_ROOM");
        assertTrue(owner.last().matches("CREATE_ROOM_OK[|]R[0-9A-F]{8}"));
        return owner.last().substring("CREATE_ROOM_OK|".length());
    }

    @Test
    void strangerOrDeclinedRequestCannotInvite() {
        String code = open(a);
        world.send(a, "ADD_FRIEND|1002");
        world.send(a, "INVITE|" + code + "|1002");
        assertEquals("INVITE_FAIL|NOT_FRIEND", a.last());
        world.send(c, "ACCEPT_FRIEND|1001");
        assertEquals("ERROR|INVALID_STATE|ACCEPT_FRIEND", c.last());
        world.send(b, "DECLINE_FRIEND|1001");
        assertEquals("FRIEND_DECLINED|1002", a.last());
        world.send(a, "INVITE|" + code + "|1002");
        assertEquals("INVITE_FAIL|NOT_FRIEND", a.last());
        friends(a, b);
        world.send(b, "DECLINE_FRIEND|1001");
        assertEquals("ERROR|INVALID_STATE|DECLINE_FRIEND", b.last());
        world.send(a, "INVITE|" + code + "|1002");
        assertEquals("INVITED|" + code + "|1001|alice", b.last());
    }

    @Test
    void closeAndReopenRejectsStaleRepliesAndWrongOwner() {
        friends(a, b);
        String first = open(a);
        world.send(a, "CREATE_ROOM");
        assertEquals("CREATE_ROOM_FAIL|BUSY", a.last());
        world.send(a, "FIND_MATCH|RANDOM");
        assertEquals("ERROR|INVALID_STATE|FIND_MATCH", a.last());
        world.send(b, "CLOSE_ROOM|" + first);
        assertEquals("ERROR|INVALID_STATE|CLOSE_ROOM", b.last());
        world.send(b, "INVITE|" + first + "|1001");
        assertEquals("ERROR|INVALID_STATE|INVITE", b.last());
        world.send(a, "INVITE|" + first + "|1002");
        world.send(a, "CLOSE_ROOM|" + first);
        assertEquals("INVITE_EXPIRED|1001|CANCELLED", b.last());
        assertEquals("CLOSE_ROOM_OK|" + first, a.last());
        String second = open(a);
        assertNotEquals(first, second);
        world.send(a, "INVITE|" + second + "|1002");
        for (String stale : new String[]{"ACCEPT_INVITE|" + first + "|1001", "ACCEPT_INVITE|1001"}) {
            world.send(b, stale);
            assertEquals("ERROR|INVALID_STATE|ACCEPT_INVITE", b.last());
        }
        world.send(b, "ACCEPT_INVITE|" + second + "|1001");
        assertEquals(second, world.session(b).room().id());
    }

    @Test
    void crossedInvitesUseFirstRoomOnly() {
        friends(a, b);
        String first = open(a);
        String second = open(b);
        world.send(a, "INVITE|" + first + "|1002");
        world.send(b, "INVITE|" + second + "|1001");
        assertEquals(1, world.lobby.roomCount());
        assertEquals(first, world.session(a).room().id());
        assertSame(world.session(a).room(), world.session(b).room());
        world.send(a, "RESIGN|" + first);
        assertNotEquals(second, open(b));
    }

    @Test
    void acceptingOneOfSeveralClosesOtherInvitationsAndOwnRoom() {
        friends(a, b);
        friends(c, b);
        String first = open(a);
        String second = open(c);
        String own = open(b);
        world.send(a, "INVITE|" + first + "|1002");
        world.send(c, "INVITE|" + second + "|1002");
        assertEquals(2, b.linesOf("INVITED").size());
        world.send(b, "ACCEPT_INVITE|" + second + "|K7X2");
        assertEquals("INVITE_EXPIRED|1002|ACCEPTED_OTHER", a.lastOf("INVITE_EXPIRED"));
        world.send(b, "ACCEPT_INVITE|" + first + "|1001");
        assertEquals("ERROR|INVALID_STATE|ACCEPT_INVITE", b.last());
        assertEquals(1, world.lobby.roomCount());
        assertEquals(second, world.session(b).room().id());
        world.send(b, "RESIGN|" + second);
        assertNotEquals(own, open(b));
        world.send(a, "CLOSE_ROOM|" + first);
        assertEquals("CLOSE_ROOM_OK|" + first, a.last());
    }

    @Test
    void waitingRoomSurvivesTimeoutButNotDisconnect() {
        friends(a, b);
        String code = open(a);
        world.send(a, "INVITE|" + code + "|1002");
        world.clock.advanceSeconds(30);
        assertEquals("INVITE_EXPIRED|1001|TIMEOUT", b.last());
        world.send(a, "INVITE|" + code + "|1002");
        world.disconnect(a);
        assertEquals("INVITE_EXPIRED|1001|LEFT", b.lastOf("INVITE_EXPIRED"));
        assertNotEquals(code, open(world.login("alice", "secret1")));
    }
}
