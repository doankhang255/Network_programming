package hust.chess.common.net;

import java.io.PrintStream;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Where {@link Connection} prints every line it sends and receives (demo requirement:
 * print all messages, verbatim, passwords included).
 */
public interface MessageLog {

    /** Called just before {@code line} is written to the socket. */
    void sent(String peer, String line);

    /** Called just after {@code line} was read from the socket, before anything else happens to it. */
    void received(String peer, String line);

    DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    /**
     * One line per message: {@code 19:12:03.123 [client-3] RECV LOGIN|alice|secret1}.
     * The message is printed exactly as on the wire, after a fixed prefix.
     */
    static MessageLog to(PrintStream out) {
        return new MessageLog() {
            @Override
            public void sent(String peer, String line) {
                out.println(LocalTime.now().format(TIME) + " [" + peer + "] SEND " + line);
            }

            @Override
            public void received(String peer, String line) {
                out.println(LocalTime.now().format(TIME) + " [" + peer + "] RECV " + line);
            }
        };
    }

    static MessageLog console() {
        return to(System.out);
    }

    static MessageLog none() {
        return new MessageLog() {
            @Override
            public void sent(String peer, String line) {
            }

            @Override
            public void received(String peer, String line) {
            }
        };
    }
}
