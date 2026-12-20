package hust.chess.client.ui;

import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageCodec;
import hust.chess.common.protocol.Protocol;

/** Validate on the Swing thread before handing a request to the socket writer. */
final class ClientValidator {
    private ClientValidator() {}

    static void check(Message request, String myId, boolean searching, String activeRoom) {
        MessageCodec.encodeRequest(request);
        boolean idle = myId != null && !searching && activeRoom == null;
        boolean allowed = switch (request.type()) {
            case REGISTER, LOGIN -> myId == null && Protocol.isValidUsername(request.field(0))
                    && Protocol.isValidPassword(request.field(1));
            case FIND_MATCH, LEADERBOARD, ACCEPT_INVITE, DECLINE_INVITE, CANCEL_INVITE -> idle;
            case CREATE_ROOM, CLOSE_ROOM -> idle;
            case ACCEPT_FRIEND, DECLINE_FRIEND -> myId != null && !myId.equalsIgnoreCase(request.field(0));
            case ADD_FRIEND -> myId != null && !searching
                    && !myId.equalsIgnoreCase(request.field(0));
            case INVITE -> idle && !myId.equalsIgnoreCase(request.field(request.fields().size() - 1));
            case CANCEL_MATCH -> myId != null && searching && activeRoom == null;
            case LOGOUT -> myId != null && activeRoom == null;
            case MOVE, RESIGN, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW ->
                    myId != null && !searching && request.field(0).equals(activeRoom);
            default -> false;
        };
        if (!allowed) {
            throw new IllegalArgumentException("Yêu cầu không hợp lệ trong trạng thái hiện tại.");
        }
    }
}
