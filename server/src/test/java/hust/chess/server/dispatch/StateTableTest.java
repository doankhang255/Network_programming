package hust.chess.server.dispatch;

import static hust.chess.common.protocol.MessageType.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import hust.chess.common.protocol.MessageType;
import hust.chess.server.dispatch.StateTable.Route;
import hust.chess.server.session.SessionState;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

/** Every state × every message type, against column "Gửi khi" of the short message list. */
class StateTableTest {

    private static final Map<SessionState, Set<MessageType>> EXPECTED = Map.of(
            SessionState.CONNECTED, EnumSet.of(REGISTER, LOGIN),
            SessionState.IDLE, EnumSet.of(ACCEPT_FRIEND, DECLINE_FRIEND, CREATE_ROOM, CLOSE_ROOM, ADD_FRIEND, LEADERBOARD, FIND_MATCH, INVITE, ACCEPT_INVITE, DECLINE_INVITE, CANCEL_INVITE, LOGOUT),
            SessionState.SEARCHING, EnumSet.of(CANCEL_MATCH, LOGOUT, ACCEPT_FRIEND, DECLINE_FRIEND),
            SessionState.PLAYING, EnumSet.of(MOVE, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW, RESIGN, ADD_FRIEND, ACCEPT_FRIEND, DECLINE_FRIEND),
            SessionState.DISCONNECTED, EnumSet.noneOf(MessageType.class));

    static Stream<Arguments> everyStateAndType() {
        List<Arguments> cases = new ArrayList<>();
        for (SessionState state : SessionState.values()) {
            for (MessageType type : MessageType.values()) {
                cases.add(Arguments.of(state, type));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} x {1}")
    @MethodSource("everyStateAndType")
    void matchesTheSpec(SessionState state, MessageType type) {
        assertEquals(EXPECTED.get(state).contains(type), StateTable.isAllowed(state, type));
    }

    @Test
    void everyRequestIsAllowedSomewhereAndServerMessagesNowhere() {
        for (MessageType type : MessageType.values()) {
            boolean allowedSomewhere = false;
            for (SessionState state : SessionState.values()) {
                allowedSomewhere |= StateTable.isAllowed(state, type);
            }
            assertEquals(type.isRequest(), allowedSomewhere, type.name());
        }
    }

    @Test
    void gameMessagesGoToTheGameRoomTheRestToTheLobby() {
        for (MessageType type : MessageType.values()) {
            if (!type.isRequest()) {
                assertThrows(IllegalArgumentException.class, () -> StateTable.route(type));
                continue;
            }
            // group F goes to the room; ADD_FRIEND is also allowed while PLAYING but stays with the Lobby
            Route expected = EnumSet.of(MOVE, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW, RESIGN).contains(type)
                    ? Route.GAME_ROOM : Route.LOBBY;
            assertEquals(expected, StateTable.route(type), type.name());
        }
    }
}
