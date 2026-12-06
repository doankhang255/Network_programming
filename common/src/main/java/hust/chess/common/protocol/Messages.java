package hust.chess.common.protocol;

import static hust.chess.common.protocol.MessageType.*;

import hust.chess.common.protocol.Values.AddFriendFail;
import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.common.protocol.Values.InviteExpired;
import hust.chess.common.protocol.Values.InviteFail;
import hust.chess.common.protocol.Values.LoginFail;
import hust.chess.common.protocol.Values.MatchMode;
import hust.chess.common.protocol.Values.MoveRejected;
import hust.chess.common.protocol.Values.RegisterFail;
import java.util.ArrayList;
import java.util.List;

/**
 * Typed builders for every message, so client and server never join strings by hand,
 * plus readers for the two list messages. Codes (A1, B1, ...) refer to the short message list.
 */
public final class Messages {

    private Messages() {
    }

    // ===================== client -> server =====================

    /** A1 */
    public static Message register(String username, String password) {
        return Message.of(REGISTER, username, password);
    }

    /** A2 */
    public static Message login(String username, String password) {
        return Message.of(LOGIN, username, password);
    }

    /** B2 */
    public static Message addFriend(String id) {
        return Message.of(ADD_FRIEND, id);
    }

    /** B3 request */
    public static Message leaderboardRequest() {
        return Message.of(LEADERBOARD);
    }

    /** C1 */
    public static Message findMatch(MatchMode mode) {
        return Message.of(FIND_MATCH, mode);
    }

    /** C3 */
    public static Message cancelMatch() {
        return Message.of(CANCEL_MATCH);
    }

    /** D1 */
    public static Message invite(String inviteeId) {
        return Message.of(INVITE, inviteeId);
    }

    /** D2 */
    public static Message acceptInvite(String inviterId) {
        return Message.of(ACCEPT_INVITE, inviterId);
    }

    /** D3 */
    public static Message declineInvite(String inviterId) {
        return Message.of(DECLINE_INVITE, inviterId);
    }

    /** D5 {@code CANCEL_INVITE|inviteeId}. */
    public static Message cancelInvite(String inviteeId) {
        return Message.of(CANCEL_INVITE, inviteeId);
    }

    /** E1 */
    public static Message logout() {
        return Message.of(LOGOUT);
    }

    /** F1 */
    public static Message move(String room, String uci) {
        return Message.of(MOVE, room, uci);
    }

    /** F3 */
    public static Message offerDraw(String room) {
        return Message.of(OFFER_DRAW, room);
    }

    /** F4 */
    public static Message acceptDraw(String room) {
        return Message.of(ACCEPT_DRAW, room);
    }

    /** F5 */
    public static Message declineDraw(String room) {
        return Message.of(DECLINE_DRAW, room);
    }

    /** F6 */
    public static Message resign(String room) {
        return Message.of(RESIGN, room);
    }

    // ===================== server -> client =====================

    /** {@code REGISTER_OK|id}: the id the server generated. */
    public static Message registerOk(String id) {
        return Message.of(REGISTER_OK, Protocol.normalizeId(id));
    }

    public static Message registerFail(RegisterFail reason) {
        return Message.of(REGISTER_FAIL, reason);
    }

    public static Message loginOk(int rating, String id) {
        return Message.of(LOGIN_OK, rating, Protocol.normalizeId(id));
    }

    public static Message loginFail(LoginFail reason) {
        return Message.of(LOGIN_FAIL, reason);
    }

    /** B1 {@code ONLINE_LIST|count|player|...}: everybody online except the receiver, in the order given. */
    public static Message onlineList(List<OnlinePlayer> players) {
        List<String> fields = new ArrayList<>(players.size() + 1);
        fields.add(String.valueOf(players.size()));
        for (OnlinePlayer player : players) {
            fields.add(player.encode());
        }
        return new Message(ONLINE_LIST, fields);
    }

    public static Message addFriendOk(String id, String name) {
        return Message.of(ADD_FRIEND_OK, Protocol.normalizeId(id), name);
    }

    public static Message addFriendFail(AddFriendFail reason) {
        return Message.of(ADD_FRIEND_FAIL, reason);
    }

    /** B3 answer {@code LEADERBOARD|myRank|count|row|...}. */
    public static Message leaderboard(int myRank, List<LeaderboardRow> rows) {
        List<String> fields = new ArrayList<>(rows.size() + 2);
        fields.add(String.valueOf(myRank));
        fields.add(String.valueOf(rows.size()));
        for (LeaderboardRow row : rows) {
            fields.add(row.encode());
        }
        return new Message(LEADERBOARD, fields);
    }

    public static Message findMatchOk(MatchMode mode) {
        return Message.of(FIND_MATCH_OK, mode);
    }

    public static Message matchTimeout(MatchMode mode) {
        return Message.of(MATCH_TIMEOUT, mode);
    }

    /** C2, one copy per player: the receiver's colour, the opponent's name and rating, seconds per side. */
    public static Message matchFound(String room, Colour colour, String opponentName, int opponentRating, GameMode mode,
                                     int clockSeconds) {
        return Message.of(MATCH_FOUND, room, colour, opponentName, opponentRating, mode, clockSeconds);
    }

    public static Message cancelMatchOk() {
        return Message.of(CANCEL_MATCH_OK);
    }

    public static Message inviteOk(String inviteeId) {
        return Message.of(INVITE_OK, Protocol.normalizeId(inviteeId));
    }

    public static Message inviteFail(InviteFail reason) {
        return Message.of(INVITE_FAIL, reason);
    }

    public static Message invited(String inviterId, String inviterName) {
        return Message.of(INVITED, Protocol.normalizeId(inviterId), inviterName);
    }

    public static Message inviteDeclined(String inviteeId) {
        return Message.of(INVITE_DECLINED, Protocol.normalizeId(inviteeId));
    }

    /** D4, with the id of the other player of the invitation and why it ended. */
    public static Message inviteExpired(String otherId, InviteExpired reason) {
        return Message.of(INVITE_EXPIRED, Protocol.normalizeId(otherId), reason);
    }

    public static Message cancelInviteOk(String inviteeId) {
        return Message.of(CANCEL_INVITE_OK, Protocol.normalizeId(inviteeId));
    }

    /** F1 to both players: the move, the board after it (FEN), milliseconds left for white and black. */
    public static Message moved(String room, String uci, String fen, long whiteMs, long blackMs) {
        return Message.of(MOVED, room, uci, fen, whiteMs, blackMs);
    }

    public static Message moveRejected(String room, MoveRejected reason) {
        return Message.of(MOVE_REJECTED, room, reason);
    }

    /** F2, one copy per player with that player's own rating change. */
    public static Message gameOver(String room, GameResult result, EndReason reason, int ratingChange) {
        return Message.of(GAME_OVER, room, result, reason, signed(ratingChange));
    }

    public static Message drawOffered(String room) {
        return Message.of(DRAW_OFFERED, room);
    }

    public static Message drawDeclined(String room) {
        return Message.of(DRAW_DECLINED, room);
    }

    /** G1 {@code ERROR|code|type}. */
    public static Message error(ErrorCode code, String type) {
        return Message.of(ERROR, code, type == null ? "" : type);
    }

    /** Rating change as the protocol writes it: {@code +12}, {@code -12}, {@code 0}. */
    public static String signed(int value) {
        return value > 0 ? "+" + value : String.valueOf(value);
    }

    // ===================== readers for list messages =====================

    /** Content of {@code ONLINE_LIST}: everybody online except the receiver. */
    public record OnlineList(List<OnlinePlayer> players) {
        public OnlineList {
            players = List.copyOf(players);
        }
    }

    /** Content of the {@code LEADERBOARD} answer. */
    public record Leaderboard(int myRank, List<LeaderboardRow> rows) {
        public Leaderboard {
            rows = List.copyOf(rows);
        }
    }

    /** Reads a parsed ONLINE_LIST (from {@link MessageCodec#parseServerMessage}). */
    public static OnlineList readOnlineList(Message message) {
        requireType(message, ONLINE_LIST);
        List<OnlinePlayer> players = new ArrayList<>();
        for (String element : message.fields().subList(1, message.fields().size())) {
            players.add(OnlinePlayer.tryParse(element));
        }
        return new OnlineList(players);
    }

    /** Reads a parsed LEADERBOARD answer (from {@link MessageCodec#parseServerMessage}). */
    public static Leaderboard readLeaderboard(Message message) {
        requireType(message, LEADERBOARD);
        List<LeaderboardRow> rows = new ArrayList<>();
        for (String element : message.fields().subList(2, message.fields().size())) {
            rows.add(LeaderboardRow.tryParse(element));
        }
        return new Leaderboard(message.intField(0), rows);
    }

    private static void requireType(Message message, MessageType type) {
        if (message.type() != type) {
            throw new IllegalArgumentException("expected " + type + ", got " + message.type());
        }
    }
}
