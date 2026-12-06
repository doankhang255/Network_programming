package hust.chess.server.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.ProtocolException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The outbox of a client that reads slowly: old ONLINE_LIST dropped, other messages kept, cap on bytes. */
class OutboxTest {

    private ServerSocket listener;
    private Socket client;
    private ClientConnection connection;
    private final CountDownLatch lost = new CountDownLatch(1);

    @BeforeEach
    void open() throws IOException {
        listener = new ServerSocket(0);
        client = new Socket("localhost", listener.getLocalPort());
        client.setReceiveBufferSize(4096);
        Socket accepted = listener.accept();
        accepted.setSendBufferSize(4096);
        connection = new ClientConnection(accepted, new ConnectionListener() {
            @Override
            public void onConnected(MessageSink c) {
            }

            @Override
            public void onMessage(MessageSink c, Message m) {
            }

            @Override
            public void onProtocolError(MessageSink c, ProtocolException e) {
            }

            @Override
            public void onDisconnected(MessageSink c) {
                lost.countDown();
            }
        }, MessageLog.none());
        connection.start();
    }

    @AfterEach
    void close() throws IOException {
        client.close();
        listener.close();
    }

    private static String list(int n, int version) {
        StringBuilder line = new StringBuilder("ONLINE_LIST|").append(n);
        for (int i = 0; i < n; i++) {
            line.append('|').append(String.format("%04d", i)).append(":p").append(String.format("%04d", i))
                    .append(':').append(1000 + version).append(":IDLE:N");
        }
        return line.toString();
    }

    @Test
    void onlyTheNewestWaitingOnlineListIsSentAndOtherMessagesAreKept() throws Exception {
        for (int v = 0; v < 300; v++) { // the client reads nothing yet: the socket buffers fill up
            connection.sendOnlineList(list(100, v));
            if (v % 50 == 0) {
                connection.send(Messages.cancelMatchOk());
            }
        }
        assertTrue(connection.droppedOnlineLists() > 100, "dropped " + connection.droppedOnlineLists());
        BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), Protocol.CHARSET));
        client.setSoTimeout(2000);
        List<String> lines = new ArrayList<>();
        try {
            String l;
            while ((l = in.readLine()) != null) {
                lines.add(l);
            }
        } catch (java.net.SocketTimeoutException done) {
            // everything queued has been read
        }
        assertEquals(6, lines.stream().filter(l -> l.equals("CANCEL_MATCH_OK")).count(), "nothing else is dropped");
        assertEquals(list(100, 299), lines.get(lines.size() - 1), "the newest list arrives last");
        assertTrue(lines.size() < 300, lines.size() + " lines");
    }

    @Test
    void aClientThatReadsNothingIsDisconnectedPastTheByteLimit() throws Exception {
        String big = "ERROR|BAD_FORMAT|" + "X".repeat(30); // other lines are never dropped
        int lines = (int) (ClientConnection.MAX_QUEUED_BYTES / big.length()) + 10_000;
        for (int i = 0; i < lines; i++) {
            connection.send(Messages.error(hust.chess.common.protocol.ErrorCode.BAD_FORMAT, "X".repeat(30)));
        }
        assertTrue(lost.await(5, TimeUnit.SECONDS), "reported as a lost connection");
    }
}
