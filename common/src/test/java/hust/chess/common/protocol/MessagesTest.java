package hust.chess.common.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
import hust.chess.common.protocol.Values.PlayerStatus;
import hust.chess.common.protocol.Values.RegisterFail;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The typed builders produce exactly the lines of the message-list PDFs. */
class MessagesTest {

    private static String client(Message m) {
        return MessageCodec.encodeRequest(m);
    }

    private static String server(Message m) {
        return MessageCodec.encodeServerMessage(m);
    }

    @Test
    void clientMessages() {
        assertEquals("REGISTER|alice|secret1", client(Messages.register("alice", "secret1")));
        assertEquals("LOGIN|alice|secret1", client(Messages.login("alice", "secret1")));
        assertEquals("ADD_FRIEND|1002", client(Messages.addFriend("1002")));
        assertEquals("LEADERBOARD", client(Messages.leaderboardRequest()));
        assertEquals("FIND_MATCH|RANKED", client(Messages.findMatch(MatchMode.RANKED)));
        assertEquals("CANCEL_MATCH", client(Messages.cancelMatch()));
        assertEquals("INVITE|1002", client(Messages.invite("1002")));
        assertEquals("ACCEPT_INVITE|1001", client(Messages.acceptInvite("1001")));
        assertEquals("DECLINE_INVITE|1001", client(Messages.declineInvite("1001")));
        assertEquals("LOGOUT", client(Messages.logout()));
        String room = Protocol.roomId("1001", "1002");
        assertEquals("MOVE|1001-1002|e2e4", client(Messages.move(room, "e2e4")));
        assertEquals("OFFER_DRAW|1001-1002", client(Messages.offerDraw(room)));
        assertEquals("ACCEPT_DRAW|1001-1002", client(Messages.acceptDraw(room)));
        assertEquals("DECLINE_DRAW|1001-1002", client(Messages.declineDraw(room)));
        assertEquals("RESIGN|1001-1002", client(Messages.resign(room)));
    }

    @Test
    void serverMessages() {
        String room = "1001-1002";
        assertEquals("REGISTER_OK|1001", server(Messages.registerOk("1001")));
        assertEquals("REGISTER_OK|NQ1M", server(Messages.registerOk("nq1m")));
        assertEquals("REGISTER_FAIL|USERNAME_TAKEN", server(Messages.registerFail(RegisterFail.USERNAME_TAKEN)));
        assertEquals("LOGIN_OK|1200|1001", server(Messages.loginOk(1200, "1001")));
        assertEquals("LOGIN_FAIL|ALREADY_ONLINE", server(Messages.loginFail(LoginFail.ALREADY_ONLINE)));
        assertEquals("ONLINE_LIST|2|1002:bob:1450:IDLE:Y|K7X2:carol:1500:PLAYING:N", server(Messages.onlineList(List.of(
                new OnlinePlayer("1002", "bob", 1450, PlayerStatus.IDLE, true),
                new OnlinePlayer("k7x2", "carol", 1500, PlayerStatus.PLAYING, false)))));
        assertEquals("ONLINE_LIST|0", server(Messages.onlineList(List.of())));
        assertEquals("ADD_FRIEND_OK|1002|bob", server(Messages.addFriendOk("1002", "bob")));
        assertEquals("ADD_FRIEND_FAIL|USER_NOT_FOUND", server(Messages.addFriendFail(AddFriendFail.USER_NOT_FOUND)));
        assertEquals("LEADERBOARD|35|3|1:1002:bob:1650|2:K7X2:carol:1500|3:2001:dung:1480", server(Messages.leaderboard(35, List.of(
                new LeaderboardRow(1, "1002", "bob", 1650),
                new LeaderboardRow(2, "K7X2", "carol", 1500),
                new LeaderboardRow(3, "2001", "dung", 1480)))));
        assertEquals("FIND_MATCH_OK|RANKED", server(Messages.findMatchOk(MatchMode.RANKED)));
        assertEquals("MATCH_TIMEOUT|RANKED", server(Messages.matchTimeout(MatchMode.RANKED)));
        assertEquals("MATCH_FOUND|1001-1002|WHITE|bob|1450|RANKED|600",
                server(Messages.matchFound(room, Colour.WHITE, "bob", 1450, GameMode.RANKED, 600)));
        assertEquals("CANCEL_MATCH_OK", server(Messages.cancelMatchOk()));
        assertEquals("INVITE_OK|1002", server(Messages.inviteOk("1002")));
        assertEquals("INVITE_FAIL|BUSY", server(Messages.inviteFail(InviteFail.BUSY)));
        assertEquals("INVITED|1001|alice", server(Messages.invited("1001", "alice")));
        assertEquals("INVITE_DECLINED|1002", server(Messages.inviteDeclined("1002")));
        assertEquals("INVITE_EXPIRED|1002|TIMEOUT", server(Messages.inviteExpired("1002", InviteExpired.TIMEOUT)));
        assertEquals("INVITE_EXPIRED|1002|ACCEPTED_OTHER",
                server(Messages.inviteExpired("1002", InviteExpired.ACCEPTED_OTHER)));
        assertEquals("CANCEL_INVITE|1002", client(Messages.cancelInvite("1002")));
        assertEquals("CANCEL_INVITE_OK|1002", server(Messages.cancelInviteOk("1002")));
        assertEquals("MOVED|1001-1002|e2e4|" + Examples.FEN_AFTER_E4 + "|600000|600000",
                server(Messages.moved(room, "e2e4", Examples.FEN_AFTER_E4, 600000, 600000)));
        assertEquals("MOVE_REJECTED|1001-1002|NOT_YOUR_TURN", server(Messages.moveRejected(room, MoveRejected.NOT_YOUR_TURN)));
        assertEquals("GAME_OVER|1001-1002|WHITE_WIN|DISCONNECT|+26",
                server(Messages.gameOver(room, GameResult.WHITE_WIN, EndReason.DISCONNECT, 26)));
        assertEquals("GAME_OVER|1001-1002|DRAW|DRAW_RULE|-10",
                server(Messages.gameOver(room, GameResult.DRAW, EndReason.DRAW_RULE, -10)));
        assertEquals("GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0",
                server(Messages.gameOver(room, GameResult.WHITE_WIN, EndReason.RESIGN, 0)));
        assertEquals("GAME_OVER|1001-1002|BLACK_WIN|TIMEOUT|+26",
                server(Messages.gameOver(room, GameResult.BLACK_WIN, EndReason.TIMEOUT, 26)));
        assertEquals("GAME_OVER|1001-1002|ABORTED|NO_FIRST_MOVE|0",
                server(Messages.gameOver(room, GameResult.ABORTED, EndReason.NO_FIRST_MOVE, 0)));
        assertEquals("DRAW_OFFERED|1001-1002", server(Messages.drawOffered(room)));
        assertEquals("DRAW_DECLINED|1001-1002", server(Messages.drawDeclined(room)));
        assertEquals("ERROR|INVALID_STATE|MOVE", server(Messages.error(ErrorCode.INVALID_STATE, "MOVE")));
        assertEquals("ERROR|BAD_FORMAT|", server(Messages.error(ErrorCode.BAD_FORMAT, "")));
    }

    @Test
    void readOnlineList() throws ProtocolException {
        Messages.OnlineList list = Messages.readOnlineList(MessageCodec.parseServerMessage(
                "ONLINE_LIST|2|1002:bob:1450:IDLE:Y|K7X2:carol:1500:PLAYING:N"));
        assertEquals(List.of(new OnlinePlayer("1002", "bob", 1450, PlayerStatus.IDLE, true),
                new OnlinePlayer("K7X2", "carol", 1500, PlayerStatus.PLAYING, false)), list.players());
        assertEquals(List.of(), Messages.readOnlineList(MessageCodec.parseServerMessage("ONLINE_LIST|0")).players());
    }

    @Test
    void readLeaderboard() throws ProtocolException {
        Messages.Leaderboard board = Messages.readLeaderboard(MessageCodec.parseServerMessage(
                "LEADERBOARD|35|3|1:1002:bob:1650|2:K7X2:carol:1500|3:2001:dung:1480"));
        assertEquals(35, board.myRank());
        assertEquals(new LeaderboardRow(2, "K7X2", "carol", 1500), board.rows().get(1));
    }

    @Test
    void typedFieldAccess() throws ProtocolException {
        Message over = MessageCodec.parseServerMessage("GAME_OVER|1001-1002|WHITE_WIN|DISCONNECT|+26");
        assertEquals(26, over.intField(3));
        assertEquals(GameResult.WHITE_WIN, over.enumField(1, GameResult.class));
        Message found = MessageCodec.parseServerMessage("MATCH_FOUND|1001-1002|BLACK|alice|1200|INVITE|600");
        assertEquals(Colour.BLACK, found.enumField(1, Colour.class));
        assertEquals(GameMode.INVITE, found.enumField(4, GameMode.class));
        assertEquals(600, found.intField(5));
    }

    @Test
    void signedRatingChange() {
        assertEquals("+12", Messages.signed(12));
        assertEquals("-12", Messages.signed(-12));
        assertEquals("0", Messages.signed(0));
    }

    @Test
    void roomIdIsWhiteThenBlack() {
        assertEquals("1001-K7X2", Protocol.roomId("1001", "k7x2"));
    }

    @Test
    void readerRejectsOtherType() {
        assertThrows(IllegalArgumentException.class, () -> Messages.readOnlineList(Messages.registerOk("1001")));
    }
}
