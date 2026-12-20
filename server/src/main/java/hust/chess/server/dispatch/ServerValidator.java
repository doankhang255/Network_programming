package hust.chess.server.dispatch;

import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.Values.RegisterFail;
import hust.chess.server.session.Session;
import java.util.Optional;

/** Server-side checks after MessageCodec parsing, independent of the client UI. */
public final class ServerValidator {
    private ServerValidator() {}

    public static Optional<RegisterFail> credentials(Message request) {
        if (!Protocol.isValidUsername(request.field(0))) {
            return Optional.of(RegisterFail.INVALID_USERNAME);
        }
        if (!Protocol.isValidPassword(request.field(1))) {
            return Optional.of(RegisterFail.INVALID_PASSWORD);
        }
        return Optional.empty();
    }

    public static boolean allowed(Session player, Message request) {
        return StateTable.isAllowed(player.state(), request.type());
    }

    /** Called under the room lock, including on requests from raw sockets. */
    public static boolean inRoom(Session sender, Session white, Session black, String id, Message request) {
        return (sender == white || sender == black) && id.equals(request.field(0));
    }
}
