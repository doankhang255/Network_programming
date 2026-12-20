package hust.chess.common.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** The list of message types and their field counts match the message list (28/11). */
class MessageTypeTest {

    /** Client -> server: type and number of fields. */
    private static final Map<String, Integer> REQUESTS = new TreeMap<>(Map.ofEntries(
            Map.entry("REGISTER", 2), Map.entry("LOGIN", 2),
            Map.entry("ACCEPT_FRIEND", 1), Map.entry("DECLINE_FRIEND", 1),
            Map.entry("CREATE_ROOM", 0), Map.entry("CLOSE_ROOM", 1),
            Map.entry("ADD_FRIEND", 1), Map.entry("LEADERBOARD", 0),
            Map.entry("FIND_MATCH", 1), Map.entry("CANCEL_MATCH", 0),
            Map.entry("INVITE", 1), Map.entry("ACCEPT_INVITE", 1), Map.entry("DECLINE_INVITE", 1), Map.entry("CANCEL_INVITE", 1),
            Map.entry("LOGOUT", 0),
            Map.entry("MOVE", 2), Map.entry("OFFER_DRAW", 1), Map.entry("ACCEPT_DRAW", 1),
            Map.entry("DECLINE_DRAW", 1), Map.entry("RESIGN", 1)));

    /** Server -> client: type and number of fixed fields (list messages add `count` elements). */
    private static final Map<String, Integer> SERVER = new TreeMap<>(Map.ofEntries(
            Map.entry("REGISTER_OK", 1), Map.entry("REGISTER_FAIL", 1),
            Map.entry("LOGIN_OK", 2), Map.entry("LOGIN_FAIL", 1),
            Map.entry("FRIEND_SENT", 1), Map.entry("FRIEND_REQUEST", 2), Map.entry("FRIEND_DECLINED", 1),
            Map.entry("CREATE_ROOM_OK", 1), Map.entry("CREATE_ROOM_FAIL", 1), Map.entry("CLOSE_ROOM_OK", 1),
            Map.entry("ONLINE_LIST", 1),
            Map.entry("ADD_FRIEND_OK", 2), Map.entry("ADD_FRIEND_FAIL", 1),
            Map.entry("LEADERBOARD", 2),
            Map.entry("FIND_MATCH_OK", 1), Map.entry("MATCH_TIMEOUT", 1), Map.entry("MATCH_FOUND", 6),
            Map.entry("CANCEL_MATCH_OK", 0),
            Map.entry("INVITE_OK", 1), Map.entry("INVITE_FAIL", 1), Map.entry("INVITED", 2),
            Map.entry("INVITE_DECLINED", 1), Map.entry("INVITE_EXPIRED", 2), Map.entry("CANCEL_INVITE_OK", 1),
            Map.entry("MOVED", 5), Map.entry("MOVE_REJECTED", 2), Map.entry("GAME_OVER", 4),
            Map.entry("DRAW_OFFERED", 1), Map.entry("DRAW_DECLINED", 1),
            Map.entry("ERROR", 2)));

    @Test
    void requestsMatchTheSpec() {
        Map<String, Integer> actual = new TreeMap<>();
        for (MessageType type : MessageType.values()) {
            type.signature(Direction.CLIENT_TO_SERVER).ifPresent(s -> actual.put(type.name(), s.fixedCount()));
        }
        assertEquals(REQUESTS, actual);
    }

    @Test
    void serverMessagesMatchTheSpec() {
        Map<String, Integer> actual = new TreeMap<>();
        for (MessageType type : MessageType.values()) {
            type.signature(Direction.SERVER_TO_CLIENT).ifPresent(s -> actual.put(type.name(), s.fixedCount()));
        }
        assertEquals(SERVER, actual);
    }

    @Test
    void onlyTheTwoListMessagesHaveAList() {
        for (MessageType type : MessageType.values()) {
            for (Direction direction : Direction.values()) {
                type.signature(direction).ifPresent(s -> assertEquals(
                        (type == MessageType.ONLINE_LIST || type == MessageType.LEADERBOARD)
                                && direction == Direction.SERVER_TO_CLIENT,
                        s.hasList(), type + " " + direction));
            }
        }
    }

    @Test
    void everyTypeIsSentSomehowAndRemovedTypesAreGone() {
        for (MessageType type : MessageType.values()) {
            assertTrue(type.isRequest() || type.isSentByServer(), type.name());
        }
        for (String removed : new String[] {"LEAVE_GAME", "GAME_START", "SEARCHING", "LIST_ONLINE", "PING", "PONG", "CHANGE_ID"}) {
            assertTrue(MessageType.fromName(removed).isEmpty(), removed);
        }
    }
}
