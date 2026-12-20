package hust.chess.server.dispatch;

import static hust.chess.common.protocol.MessageType.*;
import static hust.chess.server.session.SessionState.CONNECTED;
import static hust.chess.server.session.SessionState.IDLE;
import static hust.chess.server.session.SessionState.PLAYING;
import static hust.chess.server.session.SessionState.SEARCHING;

import hust.chess.common.protocol.MessageType;
import hust.chess.server.session.SessionState;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Which request is accepted in which state: column "Gửi khi" of the short message list.
 * Anything else gets {@code ERROR|INVALID_STATE|type}. Server-only types are never accepted.
 *
 * <p>Some rows also need a condition the table cannot see (ACCEPT_INVITE: "đang có lời mời"; CANCEL_INVITE: "đang mời người đó";
 * ACCEPT_DRAW: "đối thủ đang đề nghị"; game messages: the room must be the sender's room).
 * The Lobby / game room checks those and answers INVALID_STATE as well.
 */
public final class StateTable {

    /** Who does the work for a request ("Xử lý đồng thời" in the full message list). */
    public enum Route {
        /** The Lobby thread: shared data (online list, matchmaking queue, invitations), one message at a time. */
        LOBBY,
        /** The game room, under the room's lock. */
        GAME_ROOM
    }

    private static final Map<SessionState, Set<MessageType>> ALLOWED = new EnumMap<>(SessionState.class);
    private static final Map<MessageType, Route> ROUTES = new EnumMap<>(MessageType.class);

    static {
        for (SessionState state : SessionState.values()) {
            ALLOWED.put(state, EnumSet.noneOf(MessageType.class));
        }
        allow(CONNECTED, REGISTER, LOGIN);
        allow(IDLE, ACCEPT_FRIEND, DECLINE_FRIEND, CREATE_ROOM, CLOSE_ROOM, ADD_FRIEND, LEADERBOARD, FIND_MATCH, INVITE, ACCEPT_INVITE, DECLINE_INVITE, CANCEL_INVITE, LOGOUT);
        allow(SEARCHING, CANCEL_MATCH, LOGOUT, ACCEPT_FRIEND, DECLINE_FRIEND);
        // ADD_FRIEND while PLAYING: add the opponent as a friend during the game (still handled by the Lobby)
        allow(PLAYING, MOVE, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW, RESIGN, ADD_FRIEND, ACCEPT_FRIEND, DECLINE_FRIEND);

        for (MessageType type : new MessageType[] {REGISTER, LOGIN, ACCEPT_FRIEND, DECLINE_FRIEND, CREATE_ROOM, CLOSE_ROOM, ADD_FRIEND, LEADERBOARD, FIND_MATCH,
                CANCEL_MATCH, INVITE, ACCEPT_INVITE, DECLINE_INVITE, CANCEL_INVITE, LOGOUT}) {
            ROUTES.put(type, Route.LOBBY);
        }
        for (MessageType type : new MessageType[] {MOVE, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW, RESIGN}) {
            ROUTES.put(type, Route.GAME_ROOM);
        }
    }

    private StateTable() {
    }

    private static void allow(SessionState state, MessageType... types) {
        Collections.addAll(ALLOWED.get(state), types);
    }

    public static boolean isAllowed(SessionState state, MessageType type) {
        return ALLOWED.get(state).contains(type);
    }

    /** The requests accepted in a state (read-only). */
    public static Set<MessageType> allowedIn(SessionState state) {
        return Collections.unmodifiableSet(ALLOWED.get(state));
    }

    /** @throws IllegalArgumentException for a type the client never sends */
    public static Route route(MessageType type) {
        Route route = ROUTES.get(type);
        if (route == null) {
            throw new IllegalArgumentException(type + " is not a request");
        }
        return route;
    }
}
