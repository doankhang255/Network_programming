package hust.chess.server.session;

/**
 * States of one player's connection (short message list, "Trạng thái").
 * CONNECTED → IDLE → SEARCHING → PLAYING; DISCONNECTED is internal: the connection is gone.
 */
public enum SessionState {
    /** Connected, not logged in. */
    CONNECTED,
    /** Logged in, free. */
    IDLE,
    /** Waiting in a matchmaking queue. */
    SEARCHING,
    /** In a game. */
    PLAYING,
    /** Connection closed; nothing is accepted any more. */
    DISCONNECTED
}
