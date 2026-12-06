package hust.chess.server.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * JDBC connections with a small fixed pool. Callers never hold a {@link Connection}: they pass the
 * work as a lambda and the connection goes back to the pool afterwards, so it can never leak.
 * <ul>
 *   <li>At most {@code poolSize} connections exist; a caller waits up to {@link #DEFAULT_BORROW_TIMEOUT}
 *       for a free one, then gets a {@link StoreException}.</li>
 *   <li>A connection is checked with {@code isValid} before use; a dead one (MySQL restarted,
 *       wait_timeout) is closed and replaced, so one lost connection does not break the server.</li>
 *   <li>{@code poolSize = 0}: no pool, a new connection for every call (only to compare in the benchmark).</li>
 * </ul>
 * Thread-safe.
 */
public final class Database implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Database.class.getName());
    public static final Duration DEFAULT_BORROW_TIMEOUT = Duration.ofSeconds(5);
    private static final int VALID_CHECK_SECONDS = 2;

    /** Work done with one connection. */
    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private final DbConfig config;
    private final Duration borrowTimeout;
    private final BlockingQueue<Connection> idle;
    private final Semaphore permits;
    private final AtomicInteger opened = new AtomicInteger();
    private volatile boolean closed;

    private Database(DbConfig config, Duration borrowTimeout) {
        this.config = config;
        this.borrowTimeout = borrowTimeout;
        int size = Math.max(config.poolSize(), 1);
        this.idle = new ArrayBlockingQueue<>(size);
        this.permits = new Semaphore(size, true);
    }

    /** Opens the pool and checks once that the database answers (fails fast at server start). */
    public static Database open(DbConfig config) {
        return open(config, DEFAULT_BORROW_TIMEOUT);
    }

    /** Like {@link #open(DbConfig)} with another wait for a free connection (tests). */
    public static Database open(DbConfig config, Duration borrowTimeout) {
        Database db = new Database(config, borrowTimeout);
        db.withConnection(c -> c.isValid(VALID_CHECK_SECONDS));
        return db;
    }

    public DbConfig config() {
        return config;
    }

    /** Runs {@code work} with a connection in auto-commit mode. */
    public <T> T withConnection(SqlWork<T> work) {
        return use(work, false);
    }

    /** Runs {@code work} in one transaction: commit if it returns, rollback if it throws. */
    public <T> T inTransaction(SqlWork<T> work) {
        return use(work, true);
    }

    /** How many connections were opened since the start (tests: shows reuse and replacement). */
    public int connectionsOpened() {
        return opened.get();
    }

    private <T> T use(SqlWork<T> work, boolean transaction) {
        if (closed) {
            throw new StoreException("database is closed");
        }
        Connection c = borrow();
        boolean broken = false;
        try {
            if (!transaction) {
                return work.run(c);
            }
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(c);
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        } catch (SQLException e) {
            broken = !isValidQuietly(c);
            throw new StoreException("SQL error " + e.getErrorCode() + " (" + e.getSQLState() + "): "
                    + e.getMessage(), e);
        } finally {
            giveBack(c, broken);
        }
    }

    private Connection borrow() {
        try {
            if (!permits.tryAcquire(borrowTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new StoreException("no free database connection after " + borrowTimeout.toMillis() + " ms");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StoreException("interrupted while waiting for a database connection", e);
        }
        try {
            Connection c;
            while ((c = idle.poll()) != null) {
                if (isValidQuietly(c)) {
                    return c;
                }
                LOG.warning("dropping a dead database connection");
                closeQuietly(c);
            }
            return openConnection();
        } catch (RuntimeException e) {
            permits.release();
            throw e;
        }
    }

    private void giveBack(Connection c, boolean broken) {
        try {
            if (broken || closed || config.poolSize() == 0 || !idle.offer(c)) {
                closeQuietly(c);
            }
        } finally {
            permits.release();
        }
    }

    private Connection openConnection() {
        try {
            Connection c = DriverManager.getConnection(config.url(), config.user(), config.password());
            opened.incrementAndGet();
            return c;
        } catch (SQLException e) {
            throw new StoreException("cannot connect to " + config.url() + ": " + e.getMessage(), e);
        }
    }

    @Override
    public void close() {
        closed = true;
        Connection c;
        while ((c = idle.poll()) != null) {
            closeQuietly(c);
        }
    }

    private static boolean isValidQuietly(Connection c) {
        try {
            return c.isValid(VALID_CHECK_SECONDS);
        } catch (SQLException e) {
            return false;
        }
    }

    private static void rollbackQuietly(Connection c) {
        try {
            c.rollback();
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "rollback failed", e);
        }
    }

    private static void closeQuietly(Connection c) {
        try {
            c.close();
        } catch (SQLException ignored) {
            // already unusable
        }
    }
}
