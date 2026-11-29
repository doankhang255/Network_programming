package hust.chess.common.protocol;

/**
 * The fixed words that appear inside message fields.
 * Each nested enum lists exactly the values the spec allows for one field.
 */
public final class Values {

    private Values() {
    }

    /** {@code FIND_MATCH|mode}, {@code FIND_MATCH_OK|mode}, {@code MATCH_TIMEOUT|mode}. */
    public enum MatchMode { RANDOM, RANKED }

    /** Last field of {@code MATCH_FOUND}: how the game was started. Only RANKED changes ratings. */
    public enum GameMode { RANKED, RANDOM, INVITE }

    /** {@code colour} in MATCH_FOUND and {@code turn} in MOVED. */
    public enum Colour {
        WHITE, BLACK;

        public Colour opposite() {
            return this == WHITE ? BLACK : WHITE;
        }
    }

    /** {@code status} of a friend in ONLINE_LIST. */
    public enum PlayerStatus { IDLE, SEARCHING, PLAYING }

    /** {@code result} in GAME_OVER. */
    public enum GameResult { WHITE_WIN, BLACK_WIN, DRAW }

    /** {@code reason} in GAME_OVER. The first three go with a win, the last three with a draw. */
    public enum EndReason {
        CHECKMATE(false), RESIGN(false), DISCONNECT(false),
        STALEMATE(true), AGREED(true), DRAW_RULE(true);

        private final boolean draw;

        EndReason(boolean draw) {
            this.draw = draw;
        }

        public boolean isDraw() {
            return draw;
        }
    }

    /** {@code REGISTER_FAIL|reason}. */
    public enum RegisterFail { USERNAME_TAKEN, ID_TAKEN, INVALID_USERNAME, INVALID_PASSWORD, INVALID_ID }

    /** {@code LOGIN_FAIL|reason}. */
    public enum LoginFail { WRONG_CREDENTIALS, ALREADY_ONLINE }

    /** {@code ADD_FRIEND_FAIL|reason}. */
    public enum AddFriendFail { USER_NOT_FOUND, SELF_TARGET, ALREADY_FRIEND }

    /** {@code INVITE_FAIL|reason}. */
    public enum InviteFail { USER_NOT_FOUND, SELF_TARGET, NOT_FRIEND, OFFLINE, BUSY, INVITE_PENDING }

    /** {@code MOVE_REJECTED|room|reason}. */
    public enum MoveRejected { NOT_YOUR_TURN, ILLEGAL_MOVE }
}
