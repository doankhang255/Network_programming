package hust.chess.client;

import hust.chess.client.ui.ChessClientApp;
import hust.chess.common.protocol.Protocol;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;

/**
 * Entry point of chess-client.jar.
 * <pre>
 * java -jar chess-client.jar [host] [port]             Swing client (default)
 * java -jar chess-client.jar --console [host] [port]   text client: type protocol lines (for testing the server)
 * </pre>
 * Both print every message sent and received (SEND / RECV) on the console.
 */
public final class ClientMain {

    private ClientMain() {
    }

    public static void main(String[] args) throws Exception {
        boolean console = false;
        List<String> rest = new ArrayList<>();
        for (String arg : args) {
            if (arg.equals("--console")) {
                console = true;
            } else {
                rest.add(arg);
            }
        }
        String host = rest.size() > 0 ? rest.get(0) : "localhost";
        int port = rest.size() > 1 ? Integer.parseInt(rest.get(1)) : Protocol.DEFAULT_PORT;
        if (console || GraphicsEnvironment.isHeadless()) {
            ConsoleClient.run(host, port);
        } else {
            ChessClientApp.launch(host, port);
        }
    }
}
