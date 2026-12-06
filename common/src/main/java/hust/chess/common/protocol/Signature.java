package hust.chess.common.protocol;

import java.util.List;

/**
 * The fields of a message in one direction.
 *
 * <p>Most messages have a fixed list of fields. A list message ({@code ONLINE_LIST}, {@code LEADERBOARD})
 * has fixed fields, one of which is a count, followed by exactly that many elements of one kind:
 * {@code ONLINE_LIST|count|player|player|...}.
 *
 * @param fields      the fixed fields, in order
 * @param element     kind of each list element, or null if the message has no list
 * @param countIndex  index (in {@code fields}) of the field giving the number of elements, or -1
 */
public record Signature(List<FieldKind> fields, FieldKind element, int countIndex) {

    public Signature {
        fields = List.copyOf(fields);
        if ((element == null) != (countIndex < 0)) {
            throw new IllegalArgumentException("a list needs both an element kind and a count field");
        }
        if (element != null && fields.get(countIndex) != FieldKind.NUMBER) {
            throw new IllegalArgumentException("the count field must be a NUMBER");
        }
    }

    public static Signature of(FieldKind... fields) {
        return new Signature(List.of(fields), null, -1);
    }

    public static Signature list(FieldKind element, int countIndex, FieldKind... fields) {
        return new Signature(List.of(fields), element, countIndex);
    }

    public boolean hasList() {
        return element != null;
    }

    /** Number of fields of a message without a list, or the number of fixed fields of a list message. */
    public int fixedCount() {
        return fields.size();
    }
}
