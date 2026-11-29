package hust.chess.common.protocol;

/**
 * A line that cannot be accepted. Carries what goes into {@code ERROR|code|type}
 * plus a description for logs and tests (the description is never sent).
 */
public class ProtocolException extends Exception {

    private final ErrorCode code;
    private final String type;

    /**
     * @param type the type of the bad message as echoed in ERROR (see {@link MessageCodec#typeOf}), maybe empty
     */
    public ProtocolException(ErrorCode code, String type, String description) {
        super(description);
        this.code = code;
        this.type = type == null ? "" : type;
    }

    public static ProtocolException badFormat(String type, String description) {
        return new ProtocolException(ErrorCode.BAD_FORMAT, type, description);
    }

    public ErrorCode code() {
        return code;
    }

    public String type() {
        return type;
    }

    /** The {@code ERROR|code|type} message for whoever sent the bad line. */
    public Message toErrorMessage() {
        return Messages.error(code, type);
    }
}
