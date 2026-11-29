package hust.chess.common.protocol;

import hust.chess.common.protocol.Values.PlayerStatus;
import java.util.Objects;

/** One element of {@code ONLINE_LIST}: a friend of the receiver who is online, {@code id:name:rating:status}. */
public record OnlineFriend(String id, String name, int rating, PlayerStatus status) {

    public OnlineFriend {
        Objects.requireNonNull(status, "status");
        id = Protocol.normalizeId(id);
    }

    public String encode() {
        return id + Protocol.ELEMENT_SEPARATOR + name + Protocol.ELEMENT_SEPARATOR + rating
                + Protocol.ELEMENT_SEPARATOR + status;
    }

    /** @return the element, or null if the text is not {@code id:name:rating:status} */
    public static OnlineFriend tryParse(String text) {
        String[] parts = text.split(String.valueOf(Protocol.ELEMENT_SEPARATOR), -1);
        if (parts.length != 4
                || !FieldKind.ID.accepts(parts[0])
                || !FieldKind.NAME.accepts(parts[1])
                || !FieldKind.NUMBER.accepts(parts[2])
                || !FieldKind.PLAYER_STATUS.accepts(parts[3])) {
            return null;
        }
        return new OnlineFriend(parts[0], parts[1], Integer.parseInt(parts[2]), PlayerStatus.valueOf(parts[3]));
    }
}
