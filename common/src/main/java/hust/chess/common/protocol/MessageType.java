package hust.chess.common.protocol;

import static hust.chess.common.protocol.FieldKind.COLOUR;
import static hust.chess.common.protocol.FieldKind.END_REASON;
import static hust.chess.common.protocol.FieldKind.ERROR_CODE;
import static hust.chess.common.protocol.FieldKind.ERROR_TYPE;
import static hust.chess.common.protocol.FieldKind.FEN;
import static hust.chess.common.protocol.FieldKind.GAME_MODE;
import static hust.chess.common.protocol.FieldKind.GAME_RESULT;
import static hust.chess.common.protocol.FieldKind.ID;
import static hust.chess.common.protocol.FieldKind.LEADERBOARD_ROW;
import static hust.chess.common.protocol.FieldKind.MATCH_MODE;
import static hust.chess.common.protocol.FieldKind.NAME;
import static hust.chess.common.protocol.FieldKind.NUMBER;
import static hust.chess.common.protocol.FieldKind.ONLINE_PLAYER;
import static hust.chess.common.protocol.FieldKind.POSITIVE;
import static hust.chess.common.protocol.FieldKind.RATING_CHANGE;
import static hust.chess.common.protocol.FieldKind.ROOM;
import static hust.chess.common.protocol.FieldKind.TEXT;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Every message of the protocol, with its fields in each direction it is sent.
 * The code (A1, B2, ...) is the row in "Message list – Online Chess" (28/11/2026).
 * {@code LEADERBOARD} is sent both ways: the request has no field, the answer has the table.
 */
public enum MessageType {

    // ---- A. account ----
    /** A1 {@code REGISTER|user|pass}. Fields are checked by the handler, which answers REGISTER_FAIL. */
    REGISTER(request(TEXT, TEXT), null),
    /** {@code REGISTER_OK|id}: the id the server generated for the new account. */
    REGISTER_OK(null, reply(ID)),
    REGISTER_FAIL(null, reply(FieldKind.REGISTER_FAIL)),
    /** A2 {@code LOGIN|user|pass}. */
    LOGIN(request(TEXT, TEXT), null),
    /** {@code LOGIN_OK|rating|id}: with REGISTER_OK, the only messages that send the receiver's own id. */
    LOGIN_OK(null, reply(NUMBER, ID)),
    LOGIN_FAIL(null, reply(FieldKind.LOGIN_FAIL)),

    // ---- B. online list, friends, leaderboard ----
    /** B1 {@code ONLINE_LIST|count|player|...}, player = {@code id:name:rating:status:friend}. Server only. */
    ONLINE_LIST(null, Signature.list(ONLINE_PLAYER, 0, NUMBER)),
    /** B2 {@code ADD_FRIEND|id}. */
    ADD_FRIEND(request(ID), null),
    FRIEND_SENT(null, reply(ID)),
    FRIEND_REQUEST(null, reply(ID, NAME)),
    ACCEPT_FRIEND(request(ID), null),
    DECLINE_FRIEND(request(ID), null),
    FRIEND_DECLINED(null, reply(ID)),
    ADD_FRIEND_OK(null, reply(ID, NAME)),
    ADD_FRIEND_FAIL(null, reply(FieldKind.ADD_FRIEND_FAIL)),
    /** B3 {@code LEADERBOARD} / {@code LEADERBOARD|myRank|count|row|...}, row = {@code rank:id:name:rating}. */
    LEADERBOARD(request(), Signature.list(LEADERBOARD_ROW, 1, POSITIVE, NUMBER)),

    // ---- C. matchmaking ----
    /** C1 {@code FIND_MATCH|mode}. */
    FIND_MATCH(request(MATCH_MODE), null),
    FIND_MATCH_OK(null, reply(MATCH_MODE)),
    MATCH_TIMEOUT(null, reply(MATCH_MODE)),
    /** C2 {@code MATCH_FOUND|room|colour|opponentName|opponentRating|mode|clock}, clock = seconds per side. */
    MATCH_FOUND(null, reply(ROOM, COLOUR, NAME, NUMBER, GAME_MODE, POSITIVE)),
    /** C3 {@code CANCEL_MATCH}. */
    CANCEL_MATCH(request(), null),
    CANCEL_MATCH_OK(null, reply()),

    // ---- D. invitations ----
    CREATE_ROOM(request(), null),
    CREATE_ROOM_OK(null, reply(ROOM)),
    CREATE_ROOM_FAIL(null, reply(TEXT)),
    CLOSE_ROOM(request(ROOM), null),
    CLOSE_ROOM_OK(null, reply(ROOM)),
    /** D1 {@code INVITE|inviteeId}. */
    INVITE(request(ID), null),
    INVITE_OK(null, reply(ID)),
    INVITE_FAIL(null, reply(FieldKind.INVITE_FAIL)),
    /** {@code INVITED|inviterId|inviterName}, to the invitee. */
    INVITED(null, reply(ID, NAME)),
    /** D2 {@code ACCEPT_INVITE|inviterId}. */
    ACCEPT_INVITE(request(ID), null),
    /** D3 {@code DECLINE_INVITE|inviterId}. */
    DECLINE_INVITE(request(ID), null),
    /** {@code INVITE_DECLINED|inviteeId}, to the inviter. */
    INVITE_DECLINED(null, reply(ID)),
    /** D4 {@code INVITE_EXPIRED|otherId|reason}: the invitation with otherId ended; reason = why (see Values). */
    INVITE_EXPIRED(null, reply(ID, FieldKind.INVITE_EXPIRED)),
    /** D5 {@code CANCEL_INVITE|inviteeId}: the inviter takes the invitation back. */
    CANCEL_INVITE(request(ID), null),
    CANCEL_INVITE_OK(null, reply(ID)),

    // ---- E. leaving ----
    /** E1 {@code LOGOUT}. No answer. */
    LOGOUT(request(), null),

    // ---- F. game ----
    /** F1 {@code MOVE|room|move}. */
    MOVE(request(ROOM, FieldKind.MOVE), null),
    /**
     * {@code MOVED|room|move|board|whiteMs|blackMs}, to both players: the move the server accepted and the board
     * (FEN) after it. The side to move next is the 2nd field of the FEN (w/b).
     */
    MOVED(null, reply(ROOM, FieldKind.MOVE, FEN, NUMBER, NUMBER)),
    MOVE_REJECTED(null, reply(ROOM, FieldKind.MOVE_REJECTED)),
    /** F2 {@code GAME_OVER|room|result|reason|ratingChange}. */
    GAME_OVER(null, reply(ROOM, GAME_RESULT, END_REASON, RATING_CHANGE)),
    /** F3 {@code OFFER_DRAW|room}. */
    OFFER_DRAW(request(ROOM), null),
    DRAW_OFFERED(null, reply(ROOM)),
    /** F4 {@code ACCEPT_DRAW|room}. */
    ACCEPT_DRAW(request(ROOM), null),
    /** F5 {@code DECLINE_DRAW|room}. */
    DECLINE_DRAW(request(ROOM), null),
    DRAW_DECLINED(null, reply(ROOM)),
    /** F6 {@code RESIGN|room}. */
    RESIGN(request(ROOM), null),

    // ---- G. errors ----
    /** G1 {@code ERROR|code|type}, type = type of the bad message (empty for an empty line). */
    ERROR(null, reply(ERROR_CODE, ERROR_TYPE));

    private static final Map<String, MessageType> BY_NAME = new HashMap<>();

    static {
        for (MessageType type : values()) {
            BY_NAME.put(type.name(), type);
        }
    }

    private final Signature request;
    private final Signature reply;

    MessageType(Signature request, Signature reply) {
        this.request = request;
        this.reply = reply;
    }

    private static Signature request(FieldKind... fields) {
        return Signature.of(fields);
    }

    private static Signature reply(FieldKind... fields) {
        return Signature.of(fields);
    }

    /** The fields when sent in this direction, or empty if this type is never sent that way. */
    public Optional<Signature> signature(Direction direction) {
        return Optional.ofNullable(direction == Direction.CLIENT_TO_SERVER ? request : reply);
    }

    public boolean isRequest() {
        return request != null;
    }

    public boolean isSentByServer() {
        return reply != null;
    }

    /** Case-sensitive lookup: types are upper case. */
    public static Optional<MessageType> fromName(String name) {
        return Optional.ofNullable(BY_NAME.get(name));
    }
}
