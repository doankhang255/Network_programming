package hust.chess.server.auth;

/** A player account as stored. {@code id} is the 4-character player id (upper case). */
public record UserAccount(String id, String username, int rating) {
}
