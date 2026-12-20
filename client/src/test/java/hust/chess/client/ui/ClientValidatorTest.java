package hust.chess.client.ui;

import static org.junit.jupiter.api.Assertions.assertThrows;

import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.MessageType;
import org.junit.jupiter.api.Test;

class ClientValidatorTest {
    private void rejects(Message request, String id, boolean searching, String room) {
        assertThrows(IllegalArgumentException.class, () -> ClientValidator.check(request, id, searching, room));
    }

    @Test
    void blocksMalformedRequestsAndInvalidAccounts() {
        rejects(Messages.login("x", "secret"), null, false, null);
        rejects(Messages.register("alice", "bad"), null, false, null);
        rejects(Messages.addFriend("XX"), "1001", false, null);
        rejects(Messages.addFriend("1001"), "1001", false, null);
        rejects(Messages.move("1001-1002", "z9"), "1001", false, "1001-1002");
        rejects(Messages.cancelMatchOk(), "1001", false, null);
    }

    @Test
    void checksRoomCommandsAndInGameFriendRequests() {
        Message create = Message.of(MessageType.CREATE_ROOM);
        ClientValidator.check(create, "1001", false, null);
        rejects(create, "1001", true, null);
        rejects(create, "1001", false, "R00000001");
        rejects(Message.of(MessageType.CLOSE_ROOM, "bad"), "1001", false, null);
        rejects(Message.of(MessageType.INVITE, "R00000001", "1001"), "1001", false, null);
        rejects(Message.of(MessageType.ACCEPT_FRIEND, "1001"), "1001", false, null);
        ClientValidator.check(Message.of(MessageType.ACCEPT_FRIEND, "1002"), "1001", false, "R00000001");
        ClientValidator.check(Messages.addFriend("1002"), "1001", false, "R00000001");
        rejects(Messages.move("R00000002", "e2e4"), "1001", false, "R00000001");
        rejects(Message.of(MessageType.MOVED, "R00000001", "e2e4"), "1001", false, "R00000001");
    }

    @Test
    void enforcesSessionAndRoomBeforeSending() {
        rejects(Messages.leaderboardRequest(), null, false, null);
        rejects(Messages.login("alice", "secret"), "1001", false, null);
        rejects(Messages.cancelMatch(), "1001", false, null);
        rejects(Messages.invite("1002"), "1001", true, null);
        rejects(Messages.resign("1001-1003"), "1001", false, "1001-1002");
        rejects(Messages.logout(), "1001", false, "1001-1002");
        ClientValidator.check(Messages.login("alice", "secret"), null, false, null);
        ClientValidator.check(Messages.cancelMatch(), "1001", true, null);
        ClientValidator.check(Messages.move("1001-1002", "e2e4"), "1001", false, "1001-1002");
    }
}
