package hust.chess.common.protocol;

import java.util.List;

/**
 * Example lines taken from the message-list PDFs (28/11/2026) and the test guide (30/11/2026).
 * Every (type, direction) pair of the protocol has at least one example.
 */
final class Examples {

    static final String FEN_AFTER_E4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1";

    static final List<String> CLIENT = List.of(
            "REGISTER|alice|secret1",
            "REGISTER|Alice|abc123",           // parses; the handler answers REGISTER_FAIL|USERNAME_TAKEN
            "REGISTER|al|pass1",               // parses; the handler answers REGISTER_FAIL|INVALID_USERNAME
            "LOGIN|alice|secret1",
            "LOGIN|ALICE|secret1",
            "ACCEPT_FRIEND|1001", "DECLINE_FRIEND|1002", "CREATE_ROOM", "CLOSE_ROOM|R00123456",
            "INVITE|R00123456|1002", "ACCEPT_INVITE|R00123456|1001",
            "DECLINE_INVITE|R00123456|1001", "CANCEL_INVITE|R00123456|1002",
            "ADD_FRIEND|1002",
            "ADD_FRIEND|9999",
            "LEADERBOARD",
            "FIND_MATCH|RANKED",
            "FIND_MATCH|RANDOM",
            "CANCEL_MATCH",
            "INVITE|1002",
            "INVITE|K7X2",
            "ACCEPT_INVITE|1001",
            "DECLINE_INVITE|1001",
            "CANCEL_INVITE|1002",
            "LOGOUT",
            "MOVE|1001-1002|e2e4",
            "MOVE|1001-1002|d2d4",
            "MOVE|1001-1002|e7e4",             // parses; the game room answers MOVE_REJECTED|...|ILLEGAL_MOVE
            "MOVE|1001-1002|e7e8q",
            "MOVE|1001-1002|e1g1",
            "OFFER_DRAW|1001-1002",
            "ACCEPT_DRAW|1001-1002",
            "DECLINE_DRAW|1001-1002",
            "RESIGN|1001-1002");

    static final List<String> SERVER = List.of(
            "REGISTER_OK|1001",
            "REGISTER_OK|NQ1M",
            "REGISTER_FAIL|USERNAME_TAKEN",
            "REGISTER_FAIL|INVALID_USERNAME",
            "REGISTER_FAIL|INVALID_PASSWORD",
            "LOGIN_OK|1200|1001",
            "LOGIN_FAIL|ALREADY_ONLINE",
            "LOGIN_FAIL|WRONG_CREDENTIALS",
            "ONLINE_LIST|2|1002:bob:1450:IDLE:Y|K7X2:carol:1500:PLAYING:N",
            "ONLINE_LIST|1|1002:bob:1450:IDLE:N",
            "ONLINE_LIST|1|1001:alice:1200:PLAYING:N",
            "ONLINE_LIST|0",
            "FRIEND_SENT|1002", "FRIEND_REQUEST|1001|alice", "FRIEND_DECLINED|1002",
            "CREATE_ROOM_OK|R00123456", "CREATE_ROOM_FAIL|BUSY", "CLOSE_ROOM_OK|R00123456",
            "INVITED|R00123456|1001|alice", "ADD_FRIEND_OK|1002|bob",
            "ADD_FRIEND_FAIL|USER_NOT_FOUND",
            "LEADERBOARD|35|3|1:1002:bob:1650|2:K7X2:carol:1500|3:2001:dung:1480",
            "FIND_MATCH_OK|RANKED",
            "MATCH_TIMEOUT|RANKED",
            "MATCH_FOUND|1001-1002|WHITE|bob|1450|RANKED|600",
            "MATCH_FOUND|1001-1002|BLACK|alice|1200|INVITE|600",
            "MATCH_FOUND|1001-1002|WHITE|bob|1450|RANDOM|20",
            "CANCEL_MATCH_OK",
            "INVITE_OK|1002",
            "INVITE_FAIL|BUSY",
            "INVITE_FAIL|OFFLINE",
            "INVITE_FAIL|INVITE_PENDING",
            "INVITED|1001|alice",
            "INVITE_DECLINED|1002",
            "INVITE_EXPIRED|1002|TIMEOUT",
            "INVITE_EXPIRED|1002|ACCEPTED_OTHER",
            "CANCEL_INVITE_OK|1002",
            "MOVED|1001-1002|e2e4|" + FEN_AFTER_E4 + "|600000|600000",
            "MOVED|1001-1002|e2e4|" + FEN_AFTER_E4 + "|20000|20000",
            "MOVE_REJECTED|1001-1002|NOT_YOUR_TURN",
            "MOVE_REJECTED|1001-1002|ILLEGAL_MOVE",
            "GAME_OVER|1001-1002|WHITE_WIN|DISCONNECT|+26",
            "GAME_OVER|1001-1002|DRAW|DRAW_RULE|+10",
            "GAME_OVER|1001-1002|DRAW|DRAW_RULE|-10",
            "GAME_OVER|1001-1002|BLACK_WIN|RESIGN|-6",
            "GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0",
            "GAME_OVER|1001-1002|WHITE_WIN|TIMEOUT|+26",
            "GAME_OVER|1001-1002|ABORTED|NO_FIRST_MOVE|0",
            "GAME_OVER|1001-1002|WHITE_WIN|CHECKMATE|0",
            "GAME_OVER|1001-1002|DRAW|STALEMATE|0",
            "GAME_OVER|1001-1002|DRAW|AGREED|-2",
            "DRAW_OFFERED|1001-1002",
            "DRAW_DECLINED|1001-1002",
            "ERROR|BAD_FORMAT|REGISTER",
            "ERROR|BAD_FORMAT|HELLO",
            "ERROR|INVALID_STATE|CANCEL_MATCH",
            "ERROR|BAD_FORMAT|");

    private Examples() {
    }
}
