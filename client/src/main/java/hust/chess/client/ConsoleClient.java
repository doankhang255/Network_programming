package hust.chess.client;

import hust.chess.client.net.ServerConnection;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.ProtocolException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * Text client for testing the server message by message.
 * Usage: {@code java -jar chess-client.jar --console [host] [port]}, then type protocol lines,
 * e.g. {@code LOGIN|khang|123456}. Type {@code quit} to exit.
 *
 * <p>Every line sent and received is printed by the shared Connection (SEND / RECV).
 * Typed lines are sent as they are, even wrong ones, so the server's ERROR answers can be shown.
 */
public final class ConsoleClient {

    private ConsoleClient() {
    }

    public static void main(String[] args) throws IOException {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : Protocol.DEFAULT_PORT;
        run(host, port);
    }

    public static void run(String host, int port) throws IOException {

        ServerConnection connection = ServerConnection.connect(host, port, new ServerConnection.Listener() {
            @Override
            public void onMessage(Message message) {
                // already printed as RECV by the connection
            }

            @Override
            public void onInvalidLine(String line, ProtocolException error) {
                System.out.println("!! the line above does not follow the protocol: " + error.getMessage());
            }

            @Override
            public void onDisconnected() {
                System.out.println("-- disconnected from server");
                System.exit(0);
            }
        });
        System.out.println("Connected to " + host + ":" + port
                + ". Type protocol lines, e.g. LOGIN|khang|123456 ('quit' to exit)");

        BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in, Protocol.CHARSET));
        String line;
        while ((line = stdin.readLine()) != null) {
            if (line.equalsIgnoreCase("quit")) {
                break;
            }
            connection.sendRaw(line);
        }
        connection.close();
    }
}
