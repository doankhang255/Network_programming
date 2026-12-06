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
     * One line per message: {@code 19:12:03.123 RECV from [client-3] LOGIN|alice|secret1}
     * ("SEND to [x]" = this side sends to x, "RECV from [x]" = this side received from x).
     * The message is printed exactly as on the wire, after a fixed prefix.
     */
    static MessageLog to(PrintStream out) {
        return new MessageLog() {
            @Override
            public void sent(String peer, String line) {
                out.println(LocalTime.now().format(TIME) + " SEND to   [" + peer + "] " + line);
            }

            @Override
            public void received(String peer, String line) {
                out.println(LocalTime.now().format(TIME) + " RECV from [" + peer + "] " + line);
            }
        };
    }

    static MessageLog console() {
        return to(System.out);
    }

    /** Prints to both logs, e.g. the console and the client's log panel. */
    static MessageLog tee(MessageLog first, MessageLog second) {
        return new MessageLog() {
            @Override
            public void sent(String peer, String line) {
                first.sent(peer, line);
                second.sent(peer, line);
            }

            @Override
            public void received(String peer, String line) {
                first.received(peer, line);
                second.received(peer, line);
            }
        };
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
