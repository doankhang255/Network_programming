package hust.chess.common.protocol;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * What one field of a message may contain. {@link MessageCodec} checks every field against its kind
 * (a field that breaks its rule gives ERROR|BAD_FORMAT) and stores the normalized value.
 */
public enum FieldKind {

    /** Anything (even empty). Used for REGISTER/LOGIN: their handler answers REGISTER_FAIL / LOGIN_FAIL instead. */
    TEXT("any text", s -> true),

    /** Player id, 4 letters or digits. Not case-sensitive: stored in upper case. */
    ID("an id of 4 letters or digits", Protocol::isValidId, Protocol::normalizeId),

    /** Server room code or legacy pair of distinct player ids. Stored in upper case. */
    ROOM("a room Rxxxxxxxx or <id>-<id>", FieldKind::isRoom, s -> s.toUpperCase(Locale.ROOT)),

    /** Username shown to players. */
    NAME("a username of 3-16 letters, digits or _", Protocol::isValidUsername),

    /** 0, 1, 2, ... (rating, count, milliseconds left). */
    NUMBER("a number", Pattern.compile("0|[1-9][0-9]{0,8}").asMatchPredicate()),

    /** 1, 2, 3, ... (rank). */
    POSITIVE("a positive number", Pattern.compile("[1-9][0-9]{0,8}").asMatchPredicate()),

    /** Signed rating change: {@code +12}, {@code -12} or {@code 0}. */
    RATING_CHANGE("+N, -N or 0", Pattern.compile("0|[+-][1-9][0-9]{0,5}").asMatchPredicate()),

    /** UCI move: from square + to square, plus q/r/b/n for a promotion. */
    MOVE("a move like e2e4 or e7e8q", Pattern.compile("[a-h][1-8][a-h][1-8][qrbn]?").asMatchPredicate()),

    /** Board as a FEN string (format only; the rules of chess are not checked here). */
    FEN("a FEN board", FieldKind::isFen),

    MATCH_MODE("RANDOM or RANKED", oneOf(Values.MatchMode.class)),
    GAME_MODE("RANKED, RANDOM or INVITE", oneOf(Values.GameMode.class)),
    COLOUR("WHITE or BLACK", oneOf(Values.Colour.class)),
    PLAYER_STATUS("IDLE, SEARCHING or PLAYING", oneOf(Values.PlayerStatus.class)),
    GAME_RESULT("WHITE_WIN, BLACK_WIN, DRAW or ABORTED", oneOf(Values.GameResult.class)),
    END_REASON("a game-over reason", oneOf(Values.EndReason.class)),
    REGISTER_FAIL("a REGISTER_FAIL reason", oneOf(Values.RegisterFail.class)),
    LOGIN_FAIL("a LOGIN_FAIL reason", oneOf(Values.LoginFail.class)),
    ADD_FRIEND_FAIL("an ADD_FRIEND_FAIL reason", oneOf(Values.AddFriendFail.class)),
    INVITE_FAIL("an INVITE_FAIL reason", oneOf(Values.InviteFail.class)),
    INVITE_EXPIRED("an INVITE_EXPIRED reason", oneOf(Values.InviteExpired.class)),
    MOVE_REJECTED("a MOVE_REJECTED reason", oneOf(Values.MoveRejected.class)),
    ERROR_CODE("BAD_FORMAT or INVALID_STATE", oneOf(ErrorCode.class)),

    /** Type echoed in ERROR: the part before the first '|', or empty. */
    ERROR_TYPE("a message type or nothing", Pattern.compile("[A-Za-z0-9_]{0,32}").asMatchPredicate()),

    /** One element of ONLINE_LIST: {@code id:name:rating:status:friend}. */
    ONLINE_PLAYER("id:name:rating:status:friend", s -> OnlinePlayer.tryParse(s) != null, s -> OnlinePlayer.tryParse(s).encode()),

    /** One element of LEADERBOARD: {@code rank:id:name:rating}. */
    LEADERBOARD_ROW("rank:id:name:rating", s -> LeaderboardRow.tryParse(s) != null, s -> LeaderboardRow.tryParse(s).encode());

    private final String description;
    private final Predicate<String> rule;
    private final UnaryOperator<String> normalizer;

    FieldKind(String description, Predicate<String> rule) {
        this(description, rule, UnaryOperator.identity());
    }

    FieldKind(String description, Predicate<String> rule, UnaryOperator<String> normalizer) {
        this.description = description;
        this.rule = rule;
        this.normalizer = normalizer;
    }

    public String description() {
        return description;
    }

    public boolean accepts(String value) {
        return rule.test(value);
    }

    /** The canonical form of a value this kind accepts (e.g. ids in upper case). */
    public String normalize(String value) {
        return normalizer.apply(value);
    }

    private static <E extends Enum<E>> Predicate<String> oneOf(Class<E> values) {
        return s -> Arrays.stream(values.getEnumConstants()).anyMatch(v -> v.name().equals(s));
    }

    private static boolean isRoom(String s) {
        if (s.matches("[Rr][0-9A-Fa-f]{8}")) {
            return true;
        }
        int dash = s.indexOf('-');
        if (dash != 4 || s.length() != 9) {
            return false;
        }
        String white = s.substring(0, 4);
        String black = s.substring(5);
        return Protocol.isValidId(white) && Protocol.isValidId(black) && !white.equalsIgnoreCase(black);
    }

    private static final Pattern FEN_TAIL = Pattern.compile("[wb] (-|KQ?k?q?|Qk?q?|kq?|q) (-|[a-h][36]) (0|[1-9][0-9]{0,3}) [1-9][0-9]{0,3}");

    /** Checks the FEN layout: 8 ranks of 8 squares, side to move, castling, en passant, two counters. */
    private static boolean isFen(String s) {
        int space = s.indexOf(' ');
        if (space < 0) {
            return false;
        }
        String tail = s.substring(space + 1);
        if (!FEN_TAIL.matcher(tail).matches()) {
            return false;
        }
        String[] ranks = s.substring(0, space).split("/", -1);
        if (ranks.length != 8) {
            return false;
        }
        for (String rank : ranks) {
            int squares = 0;
            for (char c : rank.toCharArray()) {
                if (c >= '1' && c <= '8') {
                    squares += c - '0';
                } else if ("pnbrqkPNBRQK".indexOf(c) >= 0) {
                    squares++;
                } else {
                    return false;
                }
            }
            if (squares != 8) {
                return false;
            }
        }
        return true;
    }
}
