package hust.chess.server.friend;

class InMemoryFriendStoreTest extends FriendStoreContract {

    @Override
    protected FriendStore emptyStore(String... playerIds) {
        return new InMemoryFriendStore();
    }
}
