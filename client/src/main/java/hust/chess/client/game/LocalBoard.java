package hust.chess.client.game;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.PieceType;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import hust.chess.common.protocol.Values.Colour;
import java.util.ArrayList;
import java.util.List;

/**
 * The client's copy of the board, only for drawing and for helping the player click a move.
 * It is always loaded from the FEN the server sends in MOVED ({@code loadFromFen}); the server alone
 * decides whether a move is legal (MOVE_REJECTED), so this copy never changes on its own.
 *
 * <p>Squares are given as file 0–7 (a–h) and rank 0–7 (1–8).
 */
public final class LocalBoard {

    /** Starting position. */
    public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    /** What stands on a square: colour and a letter K, Q, R, B, N, P. */
    public record PieceOnSquare(Colour colour, char letter) {
    }

    private final Board board = new Board();
    private String fen = START_FEN;

    public LocalBoard() {
        board.loadFromFen(START_FEN);
    }

    public void load(String newFen) {
        board.loadFromFen(newFen);
        fen = newFen;
    }

    public String fen() {
        return fen;
    }

    public Colour sideToMove() {
        return board.getSideToMove() == Side.WHITE ? Colour.WHITE : Colour.BLACK;
    }

    /** @return the piece on a square, or null if it is empty */
    public PieceOnSquare pieceAt(int file, int rank) {
        Piece piece = board.getPiece(square(file, rank));
        if (piece == null || piece == Piece.NONE) {
            return null;
        }
        Colour colour = piece.getPieceSide() == Side.WHITE ? Colour.WHITE : Colour.BLACK;
        return new PieceOnSquare(colour, piece.getFenSymbol().toUpperCase().charAt(0));
    }

    /** Squares the piece on (file, rank) can move to now (empty if it is not the side to move). */
    public List<int[]> targetsFrom(int file, int rank) {
        Square from = square(file, rank);
        List<int[]> targets = new ArrayList<>();
        for (Move move : board.legalMoves()) {
            if (move.getFrom() == from) {
                int[] to = {move.getTo().getFile().ordinal(), move.getTo().getRank().ordinal()};
                if (targets.stream().noneMatch(t -> t[0] == to[0] && t[1] == to[1])) {
                    targets.add(to);
                }
            }
        }
        return targets;
    }

    /** True if moving from → to is a pawn reaching the last rank (the player must choose q, r, b or n). */
    public boolean isPromotion(int fromFile, int fromRank, int toFile, int toRank) {
        Square from = square(fromFile, fromRank);
        Square to = square(toFile, toRank);
        for (Move move : board.legalMoves()) {
            if (move.getFrom() == from && move.getTo() == to && move.getPromotion() != null
                    && move.getPromotion() != Piece.NONE) {
                return true;
            }
        }
        return false;
    }

    /** The square of the king of the side to move if it is in check, else null. */
    public int[] checkedKing() {
        if (!board.isKingAttacked()) {
            return null;
        }
        Square king = board.getKingSquare(board.getSideToMove());
        return new int[] {king.getFile().ordinal(), king.getRank().ordinal()};
    }

    /**
     * The move in the notation chess players read (SAN): {@code e4}, {@code Nf3}, {@code exd5}, {@code O-O},
     * {@code e8=Q}, with {@code +} for check and {@code #} for mate. Only for the move list on the screen; the
     * protocol keeps UCI. Must be called on the position <em>before</em> the move (before loading the FEN of MOVED).
     *
     * @return the SAN text, or the UCI text itself if the move is not legal here
     */
    public String san(String uci) {
        try {
            Square from = Square.valueOf(uci.substring(0, 2).toUpperCase());
            Square to = Square.valueOf(uci.substring(2, 4).toUpperCase());
            Move move = null;
            for (Move m : board.legalMoves()) {
                boolean promotes = m.getPromotion() != null && m.getPromotion() != Piece.NONE;
                if (m.getFrom() == from && m.getTo() == to && (uci.length() == 5
                        ? promotes && m.getPromotion().getFenSymbol().equalsIgnoreCase(uci.substring(4))
                        : !promotes)) {
                    move = m;
                }
            }
            if (move == null) {
                return uci;
            }
            Piece piece = board.getPiece(from);
            PieceType type = piece.getPieceType();
            int fileFrom = from.getFile().ordinal();
            int fileTo = to.getFile().ordinal();
            StringBuilder text = new StringBuilder();
            if (type == PieceType.KING && Math.abs(fileTo - fileFrom) == 2) {
                text.append(fileTo > fileFrom ? "O-O" : "O-O-O");
            } else {
                boolean capture = board.getPiece(to) != Piece.NONE || (type == PieceType.PAWN && fileFrom != fileTo);
                if (type == PieceType.PAWN) {
                    if (capture) {
                        text.append((char) ('a' + fileFrom));
                    }
                } else {
                    text.append(piece.getFenSymbol().toUpperCase());
                    boolean other = false;
                    boolean sameFile = false;
                    boolean sameRank = false;
                    for (Move m : board.legalMoves()) { // another piece of the same kind can go to the same square
                        if (m.getTo() == to && m.getFrom() != from && board.getPiece(m.getFrom()) == piece) {
                            other = true;
                            sameFile |= m.getFrom().getFile() == from.getFile();
                            sameRank |= m.getFrom().getRank() == from.getRank();
                        }
                    }
                    if (other) {
                        if (!sameFile) {
                            text.append((char) ('a' + fileFrom));
                        } else if (!sameRank) {
                            text.append((char) ('1' + from.getRank().ordinal()));
                        } else {
                            text.append(uci, 0, 2);
                        }
                    }
                }
                if (capture) {
                    text.append('x');
                }
                text.append(uci, 2, 4);
                if (uci.length() == 5) {
                    text.append('=').append(uci.substring(4).toUpperCase());
                }
            }
            board.doMove(move);
            try {
                if (board.isMated()) {
                    text.append('#');
                } else if (board.isKingAttacked()) {
                    text.append('+');
                }
            } finally {
                board.undoMove();
            }
            return text.toString();
        } catch (RuntimeException e) {
            return uci;
        }
    }

    /** UCI text of a move, e.g. {@code e2e4}, {@code e7e8q}. */
    public static String uci(int fromFile, int fromRank, int toFile, int toRank, Character promotion) {
        String text = name(fromFile, fromRank) + name(toFile, toRank);
        return promotion == null ? text : text + Character.toLowerCase(promotion);
    }

    /** Square name, e.g. (4, 1) → {@code e2}. */
    public static String name(int file, int rank) {
        return "" + (char) ('a' + file) + (char) ('1' + rank);
    }

    /** (file, rank) of a square name such as {@code e2}. */
    public static int[] parse(String name) {
        return new int[] {name.charAt(0) - 'a', name.charAt(1) - '1'};
    }

    private static Square square(int file, int rank) {
        return Square.valueOf(("" + (char) ('A' + file) + (char) ('1' + rank)));
    }
}
