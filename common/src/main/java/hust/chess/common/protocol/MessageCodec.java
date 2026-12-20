package hust.chess.common.protocol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Converts between text lines and {@link Message}s.
 *
 * <p>Parsing a line checks, in this order (any failure is {@code ERROR|BAD_FORMAT|type}):
 * line not empty and at most 1024 characters; type exists and is sent in this direction;
 * right number of fields (for lists: count matches the elements); no control character in a field;
 * every field follows its {@link FieldKind}; fields agree with each other (e.g. GAME_OVER result and reason).
 * Ids and rooms come out in upper case.
 */
public final class MessageCodec {

    private static final Pattern TYPE_TOKEN = Pattern.compile("[A-Za-z0-9_]{1,32}");

    private MessageCodec() {
    }

    /** Parses a line sent by a client (used by the server). */
    public static Message parseRequest(String line) throws ProtocolException {
        return parse(line, Direction.CLIENT_TO_SERVER);
    }

    /** Parses a line sent by the server (used by the client). */
    public static Message parseServerMessage(String line) throws ProtocolException {
        return parse(line, Direction.SERVER_TO_CLIENT);
    }

    /**
     * @param line one line without its newline; a trailing {@code \r} (telnet) is ignored
     * @param from who sent the line
     */
    public static Message parse(String line, Direction from) throws ProtocolException {
        if (line == null) {
            throw ProtocolException.badFormat("", "no line");
        }
        if (line.endsWith("\r")) {
            line = line.substring(0, line.length() - 1);
        }
        String type = typeOf(line);
        if (line.isEmpty()) {
            throw ProtocolException.badFormat("", "empty line");
        }
        int max = from == Direction.CLIENT_TO_SERVER ? Protocol.MAX_LINE_LENGTH : Protocol.MAX_CLIENT_READ_LENGTH;
        if (line.length() > max) {
            throw ProtocolException.badFormat(type, "line longer than " + max + " characters");
        }
        String[] parts = line.split("\\|", -1);
        MessageType messageType = MessageType.fromName(parts[0]).orElseThrow(() ->
                ProtocolException.badFormat(type, "unknown message type"));
        Signature signature = messageType.signature(from).orElseThrow(() ->
                ProtocolException.badFormat(type, messageType + " is not sent by the "
                        + (from == Direction.CLIENT_TO_SERVER ? "client" : "server")));
        List<String> fields = Arrays.asList(parts).subList(1, parts.length);
        return new Message(messageType, check(messageType, signature, fields));
    }

    /**
     * The checked line for a message, without the newline.
     *
     * @throws IllegalArgumentException if the message breaks the protocol (a programming error)
     */
    public static String encode(Message message, Direction to) {
        Signature signature = message.type().signature(to).orElseThrow(() ->
                new IllegalArgumentException(message.type() + " is not sent in direction " + to));
        List<String> fields;
        try {
            fields = check(message.type(), signature, message.fields());
        } catch (ProtocolException e) {
            throw new IllegalArgumentException("invalid " + message.type() + ": " + e.getMessage(), e);
        }
        String line = new Message(message.type(), fields).toLine();
        if (to == Direction.CLIENT_TO_SERVER && line.length() > Protocol.MAX_LINE_LENGTH) {
            throw new IllegalArgumentException("line longer than " + Protocol.MAX_LINE_LENGTH + " characters");
        }
        return line;
    }

    public static String encodeRequest(Message message) {
        return encode(message, Direction.CLIENT_TO_SERVER);
    }

    public static String encodeServerMessage(Message message) {
        return encode(message, Direction.SERVER_TO_CLIENT);
    }

    /**
     * The {@code type} echoed in {@code ERROR|code|type}: the part before the first {@code |}.
     * Empty for an empty line, and also when that part is not a plausible type name
     * (more than 32 characters, or characters other than letters, digits and {@code _}),
     * so a garbage line is never echoed back.
     */
    public static String typeOf(String line) {
        if (line == null) {
            return "";
        }
        int bar = line.indexOf(Protocol.SEPARATOR);
        String token = bar >= 0 ? line.substring(0, bar) : line;
        if (token.endsWith("\r")) {
            token = token.substring(0, token.length() - 1);
        }
        return TYPE_TOKEN.matcher(token).matches() ? token : "";
    }

    /** Checks the fields against the signature and returns them normalized. */
    private static List<String> check(MessageType type, Signature signature, List<String> fields)
            throws ProtocolException {
        String name = type.name();
        // Room invitations prefix the classic quick-invite fields with the waiting room id.
        if (fields.size() == signature.fixedCount() + 1) {
            signature = switch (type) {
                case INVITE, ACCEPT_INVITE, DECLINE_INVITE, CANCEL_INVITE -> Signature.of(FieldKind.ROOM, FieldKind.ID);
                case INVITED -> Signature.of(FieldKind.ROOM, FieldKind.ID, FieldKind.NAME);
                default -> signature;
            };
        }
        int fixed = signature.fixedCount();
        if (!signature.hasList() && fields.size() != fixed) {
            throw ProtocolException.badFormat(name, name + " needs " + fixed + " field(s), got " + fields.size());
        }
        if (signature.hasList() && fields.size() < fixed) {
            throw ProtocolException.badFormat(name, name + " needs at least " + fixed + " fields, got " + fields.size());
        }
        for (int i = 0; i < fields.size(); i++) {
            String field = fields.get(i);
            if (field == null) {
                throw ProtocolException.badFormat(name, "field " + (i + 1) + " is missing");
            }
            for (int c = 0; c < field.length(); c++) {
                char ch = field.charAt(c);
                if (ch == Protocol.SEPARATOR || Character.isISOControl(ch)) {
                    throw ProtocolException.badFormat(name, "field " + (i + 1) + " contains '|' or a control character");
                }
            }
        }
        List<String> normalized = new ArrayList<>(fields.size());
        for (int i = 0; i < fixed; i++) {
            normalized.add(checkField(name, signature.fields().get(i), fields.get(i), i));
        }
        if (signature.hasList()) {
            int count = Integer.parseInt(normalized.get(signature.countIndex()));
            if (fields.size() != fixed + count) {
                throw ProtocolException.badFormat(name, "count says " + count + " element(s), got " + (fields.size() - fixed));
            }
            for (int i = fixed; i < fields.size(); i++) {
                normalized.add(checkField(name, signature.element(), fields.get(i), i));
            }
        }
        crossCheck(type, normalized);
        return normalized;
    }

    private static String checkField(String type, FieldKind kind, String value, int index) throws ProtocolException {
        if (!kind.accepts(value)) {
            throw ProtocolException.badFormat(type, "field " + (index + 1) + " must be " + kind.description());
        }
        return kind.normalize(value);
    }

    /** Rules that involve more than one field. */
    private static void crossCheck(MessageType type, List<String> fields) throws ProtocolException {
        switch (type) {
            case LEADERBOARD -> {
                if (fields.size() > 1 && Integer.parseInt(fields.get(1)) > Protocol.LEADERBOARD_SIZE) {
                    throw ProtocolException.badFormat(type.name(), "at most " + Protocol.LEADERBOARD_SIZE + " rows");
                }
            }
            case GAME_OVER -> {
                Values.GameResult result = Values.GameResult.valueOf(fields.get(1));
                Values.EndReason reason = Values.EndReason.valueOf(fields.get(2));
                if (result.kind() != reason.kind()) {
                    throw ProtocolException.badFormat(type.name(), "result " + fields.get(1) + " does not match reason " + fields.get(2));
                }
                if (result == Values.GameResult.ABORTED && !fields.get(3).equals("0")) {
                    throw ProtocolException.badFormat(type.name(), "an aborted game changes no rating");
                }
            }
            default -> {
                // nothing else to check
            }
        }
    }
}
