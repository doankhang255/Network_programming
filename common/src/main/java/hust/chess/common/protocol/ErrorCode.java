package hust.chess.common.protocol;

/** Codes of {@code ERROR|code|type} (G1). There are only two. */
public enum ErrorCode {
    /** The line cannot be read: unknown type, wrong field count, a field that breaks its rule, line too long. */
    BAD_FORMAT,
    /** The message is fine but not allowed now: wrong state, wrong room, or the invitation / draw offer is gone. */
    INVALID_STATE
}
