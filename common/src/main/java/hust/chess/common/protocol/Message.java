package hust.chess.common.protocol;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One protocol message: a type plus its fields, e.g. {@code MOVE|1001-1002|e2e4}. Immutable.
 * Build messages with {@link Messages}; turn them into lines with {@link MessageCodec}.
 */
public record Message(MessageType type, List<String> fields) {

    public Message {
        Objects.requireNonNull(type, "type");
        fields = List.copyOf(fields);
    }

    /** Builds a message; each field is converted with {@link String#valueOf(Object)}. */
    public static Message of(MessageType type, Object... fields) {
        List<String> values = new ArrayList<>(fields.length);
        for (Object field : fields) {
            values.add(String.valueOf(field));
        }
        return new Message(type, values);
    }

    public String field(int index) {
        return fields.get(index);
    }

    /** A number field; accepts a sign, so it also reads ratingChange ({@code +12}, {@code -12}). */
    public int intField(int index) {
        return Integer.parseInt(fields.get(index));
    }

    public <E extends Enum<E>> E enumField(int index, Class<E> values) {
        return Enum.valueOf(values, fields.get(index));
    }

    /**
     * The line without the newline, fields joined as they are (no checks).
     * Use {@link MessageCodec#encode} to get a checked line for the network.
     */
    public String toLine() {
        StringBuilder line = new StringBuilder(type.name());
        for (String field : fields) {
            line.append(Protocol.SEPARATOR).append(field);
        }
        return line.toString();
    }

    @Override
    public String toString() {
        return toLine();
    }
}
