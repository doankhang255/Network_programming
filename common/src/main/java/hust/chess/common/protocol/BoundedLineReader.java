package hust.chess.common.protocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;

/**
 * Reads one message per line from a TCP stream.
 * Unlike {@link BufferedReader#readLine()} it never keeps more than {@code maxLength}
 * characters, so a client cannot exhaust server memory with an endless line.
 * Accepts both "\n" and "\r\n" line endings (nc sends "\n", telnet sends "\r\n").
 */
public final class BoundedLineReader {

    private final Reader in;
    private final int maxLength;

    public BoundedLineReader(InputStream in, int maxLength) {
        this(new InputStreamReader(in, Protocol.CHARSET), maxLength);
    }

    public BoundedLineReader(Reader in, int maxLength) {
        this.in = in instanceof BufferedReader ? in : new BufferedReader(in);
        this.maxLength = maxLength;
    }

    /**
     * @return the next line without its line ending, or {@code null} at end of stream
     * @throws LineTooLongException if the line is too long (it is skipped; reading can continue)
     */
    public String readLine() throws IOException {
        StringBuilder line = new StringBuilder();
        long length = 0;
        boolean readAnything = false;
        boolean lastWasCr = false;
        int c;
        while ((c = in.read()) != -1) {
            readAnything = true;
            if (c == '\n') {
                break;
            }
            length++;
            lastWasCr = c == '\r';
            if (line.length() < maxLength + 1) { // +1 leaves room for a trailing '\r'
                line.append((char) c);
            }
        }
        if (!readAnything) {
            return null;
        }
        if (lastWasCr) {
            length--;
            if (line.length() > 0 && line.charAt(line.length() - 1) == '\r') {
                line.setLength(line.length() - 1);
            }
        }
        if (length > maxLength) {
            line.setLength(Math.min(line.length(), maxLength));
            throw new LineTooLongException(maxLength, line.toString(), length);
        }
        return line.toString();
    }
}
