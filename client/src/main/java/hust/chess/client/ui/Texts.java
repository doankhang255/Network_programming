package hust.chess.client.ui;

import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.common.protocol.Values.PlayerStatus;

/** Vietnamese texts shown to the player for the codes of the protocol. */
final class Texts {

    private Texts() {
    }

    static String registerFail(String reason) {
        return switch (reason) {
            case "USERNAME_TAKEN" -> "Tên đăng nhập đã có người dùng (không phân biệt hoa thường).";
            case "INVALID_USERNAME" -> "Tên đăng nhập phải 3–16 ký tự, chỉ gồm chữ, số và _.";
            case "INVALID_PASSWORD" -> "Mật khẩu phải 4–32 ký tự và không chứa dấu |.";
            default -> "Đăng ký thất bại: " + reason;
        };
    }

    static String loginFail(String reason) {
        return switch (reason) {
            case "WRONG_CREDENTIALS" -> "Sai tên đăng nhập hoặc mật khẩu.";
            case "ALREADY_ONLINE" -> "Tài khoản này đang đăng nhập ở nơi khác.";
            default -> "Đăng nhập thất bại: " + reason;
        };
    }

    static String addFriendFail(String reason) {
        return switch (reason) {
            case "USER_NOT_FOUND" -> "Không có người chơi nào có id này.";
            case "SELF_TARGET" -> "Không thể tự thêm mình làm bạn.";
            case "ALREADY_FRIEND" -> "Người này đã là bạn của bạn.";
            default -> "Thêm bạn thất bại: " + reason;
        };
    }

    static String inviteFail(String reason) {
        return switch (reason) {
            case "USER_NOT_FOUND" -> "Không có người chơi nào có id này.";
            case "SELF_TARGET" -> "Không thể tự mời mình.";
            case "NOT_FRIEND" -> "Chỉ mời được người bạn đã thêm làm bạn. Hãy bấm Kết bạn trước.";
            case "OFFLINE" -> "Người này đang offline.";
            case "INVITE_PENDING" -> "Bạn đang có một lời mời chờ trả lời. Hủy lời mời đó trước.";
            case "BUSY" -> "Người này đang bận (đang tìm trận hoặc đang chơi).";
            default -> "Mời thất bại: " + reason;
        };
    }

    /**
     * D4 INVITE_EXPIRED|otherId|reason. {@code received} = it was an invitation {@code name} sent to me;
     * otherwise it was mine, sent to {@code name}.
     */
    static String inviteExpired(String name, String reason, boolean received) {
        String which = received ? "Lời mời của " + name : "Lời mời tới " + name;
        return switch (reason) {
            case "TIMEOUT" -> which + " đã hết 30 giây.";
            case "ACCEPTED_OTHER" -> which + " đã kết thúc: " + name + " đã vào ván khác.";
            case "CANCELLED" -> name + " đã hủy lời mời.";
            case "SEARCHING" -> which + " đã kết thúc: " + name + " đang tìm trận.";
            case "LEFT" -> which + " đã kết thúc: " + name + " đã rời đi.";
            default -> which + " đã kết thúc (" + reason + ").";
        };
    }

    static String moveRejected(String reason) {
        return switch (reason) {
            case "NOT_YOUR_TURN" -> "Chưa đến lượt bạn.";
            case "ILLEGAL_MOVE" -> "Nước đi không hợp lệ.";
            default -> "Nước đi bị từ chối: " + reason;
        };
    }

    static String status(PlayerStatus status) {
        return switch (status) {
            case IDLE -> "Rảnh";
            case SEARCHING -> "Đang tìm trận";
            case PLAYING -> "Đang chơi";
        };
    }

    static String mode(GameMode mode) {
        return switch (mode) {
            case RANKED -> "Xếp hạng (tính Elo)";
            case RANDOM -> "Ngẫu nhiên";
            case INVITE -> "Mời bạn";
        };
    }

    static String colour(Colour colour) {
        return colour == Colour.WHITE ? "Trắng" : "Đen";
    }

    static String reason(EndReason reason) {
        return switch (reason) {
            case CHECKMATE -> "chiếu hết";
            case RESIGN -> "xin thua";
            case DISCONNECT -> "mất kết nối";
            case TIMEOUT -> "hết giờ";
            case STALEMATE -> "hết nước đi (stalemate)";
            case AGREED -> "hai bên đồng ý hòa";
            case DRAW_RULE -> "luật hòa (lặp thế cờ 3 lần, không đủ quân hoặc 50 nước)";
            case NO_FIRST_MOVE -> "trắng không đi nước đầu trong 30 giây";
        };
    }

    /** Headline of the game result for the player who plays {@code me}. */
    static String result(GameResult result, Colour me) {
        return switch (result) {
            case DRAW -> "Hòa";
            case ABORTED -> "Ván bị hủy";
            case WHITE_WIN -> me == Colour.WHITE ? "Bạn thắng!" : "Bạn thua";
            case BLACK_WIN -> me == Colour.BLACK ? "Bạn thắng!" : "Bạn thua";
        };
    }

    /** First letter in upper case: "xin thua" → "Xin thua". */
    static String capitalize(String text) {
        return text == null || text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** {@code 9:05}, or {@code 0:09.4} under 10 seconds. */
    static String clock(long millis) {
        long ms = Math.max(0, millis);
        long minutes = ms / 60_000;
        long seconds = (ms / 1000) % 60;
        if (ms < 10_000) {
            return String.format("%d:%02d.%d", minutes, seconds, (ms % 1000) / 100);
        }
        return String.format("%d:%02d", minutes, seconds);
    }
}
