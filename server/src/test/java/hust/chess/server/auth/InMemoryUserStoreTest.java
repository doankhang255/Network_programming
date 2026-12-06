package hust.chess.server.auth;

class InMemoryUserStoreTest extends UserStoreContract {

    @Override
    protected UserStore emptyStore(IdGenerator ids) {
        return new InMemoryUserStore(ids);
    }

    @Override
    protected void add(UserStore store, String username, String password, String id, int rating) {
        ((InMemoryUserStore) store).add(username, password, id, rating);
    }
}
