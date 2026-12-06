package hust.chess.server.auth;

import java.util.List;

/** The test accounts listed in README.md and in the demo guide; used by both stores. */
public final class TestAccounts {

    public record Account(String username, String password, String id, int rating) {
    }

    public static final List<Account> ALL = List.of(
            new Account("khang", "123456", "1001", 1500),
            new Account("minh", "123456", "1002", 1450),
            new Account("lan", "123456", "1003", 1200),
            new Account("anh", "123456", "1004", 1320),
            new Account("binh", "123456", "1005", 1610));

    private TestAccounts() {
    }
}
