package hust.chess.common.protocol;

import hust.chess.common.protocol.Values.FriendFlag;
import hust.chess.common.protocol.Values.PlayerStatus;
import java.util.Objects;

/**
 * One element of {@code ONLINE_LIST} (B1): a player who is online, {@code id:name:rating:status:friend}.
 * {@code friend} is true (Y) if the receiver of the list added this player as a friend (B2).
 */
public record OnlinePlayer(String id, String name, int rating, PlayerStatus status, boolean friend) {

    public OnlinePlayer {
        Objects.requireNonNull(status, "status");
        id = Protocol.normalizeId(id);
    }

    public String encode() {
        char sep = Protocol.ELEMENT_SEPARATOR;
        return id + sep + name + sep + rating + sep + status + sep + (friend ? FriendFlag.Y : FriendFlag.N);
    }

    /** @return the element, or null if the text is not {@code id:name:rating:status:friend} */
    public static OnlinePlayer tryParse(String text) {
        String[] parts = text.split(String.valueOf(Protocol.ELEMENT_SEPARATOR), -1);
        if (parts.length != 5
                || !FieldKind.ID.accepts(parts[0])
                || !FieldKind.NAME.accepts(parts[1])
                || !FieldKind.NUMBER.accepts(parts[2])
                || !FieldKind.PLAYER_STATUS.accepts(parts[3])
                || !(parts[4].equals("Y") || parts[4].equals("N"))) {
            return null;
        }
        return new OnlinePlayer(parts[0], parts[1], Integer.parseInt(parts[2]),
                PlayerStatus.valueOf(parts[3]), parts[4].equals("Y"));
    }
}
