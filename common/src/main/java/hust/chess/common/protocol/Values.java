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

    /** {@code colour} in MATCH_FOUND. */
    public enum Colour {
        WHITE, BLACK;

        public Colour opposite() {
            return this == WHITE ? BLACK : WHITE;
        }
    }

    /** {@code status} of a player in ONLINE_LIST. */
    public enum PlayerStatus { IDLE, SEARCHING, PLAYING }

    /** {@code friend} of a player in ONLINE_LIST: Y = both players confirmed friendship (B2). */
    public enum FriendFlag { Y, N }

    /** {@code result} in GAME_OVER. ABORTED = the game was cancelled (white made no first move). */
    public enum GameResult {
        WHITE_WIN(EndReason.Kind.WIN), BLACK_WIN(EndReason.Kind.WIN), DRAW(EndReason.Kind.DRAW),
        ABORTED(EndReason.Kind.ABORT);

        private final EndReason.Kind kind;

        GameResult(EndReason.Kind kind) {
            this.kind = kind;
        }

        /** Which reasons go with this result. */
        public EndReason.Kind kind() {
            return kind;
        }
    }

    /**
     * {@code reason} in GAME_OVER. CHECKMATE, RESIGN, DISCONNECT, TIMEOUT go with a win;
     * STALEMATE, AGREED, DRAW_RULE with a draw; NO_FIRST_MOVE with ABORTED.
     */
    public enum EndReason {
        CHECKMATE(Kind.WIN), RESIGN(Kind.WIN), DISCONNECT(Kind.WIN), TIMEOUT(Kind.WIN),
        STALEMATE(Kind.DRAW), AGREED(Kind.DRAW), DRAW_RULE(Kind.DRAW),
        NO_FIRST_MOVE(Kind.ABORT);

        /** How a game can end: someone wins, a draw, or the game is cancelled. */
        public enum Kind { WIN, DRAW, ABORT }

        private final Kind kind;

        EndReason(Kind kind) {
            this.kind = kind;
        }

        public Kind kind() {
            return kind;
        }

        public boolean isDraw() {
            return kind == Kind.DRAW;
        }
    }

    /** {@code REGISTER_FAIL|reason}. */
    public enum RegisterFail { USERNAME_TAKEN, INVALID_USERNAME, INVALID_PASSWORD }

    /** {@code LOGIN_FAIL|reason}. */
    public enum LoginFail { WRONG_CREDENTIALS, ALREADY_ONLINE }

    /** {@code ADD_FRIEND_FAIL|reason}. */
    public enum AddFriendFail { USER_NOT_FOUND, SELF_TARGET, ALREADY_FRIEND }

    /**
     * {@code INVITE_FAIL|reason}, in the order the server checks them (D1). NOT_FRIEND = the inviter is not a confirmed friend of
     * the invitee (B2); INVITE_PENDING = the inviter already has an invitation out; BUSY = the invitee is SEARCHING or
     * PLAYING (a player who already has invitations can still receive more).
     */
    public enum InviteFail { USER_NOT_FOUND, SELF_TARGET, NOT_FRIEND, OFFLINE, INVITE_PENDING, BUSY }

    /**
     * {@code INVITE_EXPIRED|otherId|reason} (D4): why an invitation ended without a game between its two players.
     * TIMEOUT = 30 s without an answer (both get it); ACCEPTED_OTHER = the other player started another game
     * (accepted another invitation); CANCELLED = the inviter sent CANCEL_INVITE; SEARCHING = the other player sent
     * FIND_MATCH; LEFT = the other player logged out or lost the connection.
     */
    public enum InviteExpired { TIMEOUT, ACCEPTED_OTHER, CANCELLED, SEARCHING, LEFT }

    /** {@code MOVE_REJECTED|room|reason}. */
    public enum MoveRejected { NOT_YOUR_TURN, ILLEGAL_MOVE }
}
