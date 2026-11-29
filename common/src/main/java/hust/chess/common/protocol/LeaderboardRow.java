package hust.chess.common.protocol;

/** One element of {@code LEADERBOARD}: {@code rank:id:name:rating}. */
public record LeaderboardRow(int rank, String id, String name, int rating) {

    public LeaderboardRow {
        id = Protocol.normalizeId(id);
    }

    public String encode() {
        return rank + String.valueOf(Protocol.ELEMENT_SEPARATOR) + id + Protocol.ELEMENT_SEPARATOR + name
                + Protocol.ELEMENT_SEPARATOR + rating;
    }

    /** @return the row, or null if the text is not {@code rank:id:name:rating} */
    public static LeaderboardRow tryParse(String text) {
        String[] parts = text.split(String.valueOf(Protocol.ELEMENT_SEPARATOR), -1);
        if (parts.length != 4
                || !FieldKind.POSITIVE.accepts(parts[0])
                || !FieldKind.ID.accepts(parts[1])
                || !FieldKind.NAME.accepts(parts[2])
                || !FieldKind.NUMBER.accepts(parts[3])) {
            return null;
        }
        return new LeaderboardRow(Integer.parseInt(parts[0]), parts[1], parts[2], Integer.parseInt(parts[3]));
    }
}
