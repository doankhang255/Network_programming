package hust.chess.server.db;

/** The database could not do what was asked (connection lost, SQL error, pool exhausted). Unchecked. */
public final class StoreException extends RuntimeException {

    public StoreException(String message) {
        super(message);
    }

    public StoreException(String message, Throwable cause) {
        super(message, cause);
    }
}
