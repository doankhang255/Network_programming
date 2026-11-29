package hust.chess.common.protocol;

import java.io.IOException;

/**
 * Thrown by {@link BoundedLineReader} when a line is longer than allowed.
 * The rest of that line has already been skipped, so the caller may keep reading.
 * The start of the line is kept so the server can still say which type was too long.
 */
public class LineTooLongException extends IOException {

    private final String prefix;
    private final long length;

    public LineTooLongException(int maxLength, String prefix, long length) {
        super("line of " + length + " characters, longer than " + maxLength);
        this.prefix = prefix;
        this.length = length;
    }

    /** The first characters of the line (at most the maximum length). */
    public String prefix() {
        return prefix;
    }

    /** Full length of the line, without the newline. */
    public long length() {
        return length;
    }
}
