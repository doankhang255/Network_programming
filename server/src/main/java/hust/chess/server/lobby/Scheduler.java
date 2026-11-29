package hust.chess.server.lobby;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Clock and timers of the Lobby. A timer never does the work itself: the Lobby gives it a task
 * that only puts a message into the Lobby queue. Tests use a fake with a manual clock.
 */
public interface Scheduler {

    /** A timer that can be stopped. Stopping a timer that already fired does nothing. */
    interface Timer {
        void cancel();
    }

    /** Current time in milliseconds. */
    long now();

    Timer schedule(Duration delay, Runnable task);

    Timer every(Duration period, Runnable task);

    /** Real clock and one timer thread. */
    static Scheduler system() {
        ScheduledExecutorService timers = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "lobby-timers");
            thread.setDaemon(true);
            return thread;
        });
        return new Scheduler() {
            @Override
            public long now() {
                return System.currentTimeMillis();
            }

            @Override
            public Timer schedule(Duration delay, Runnable task) {
                ScheduledFuture<?> future = timers.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
                return () -> future.cancel(false);
            }

            @Override
            public Timer every(Duration period, Runnable task) {
                long ms = period.toMillis();
                ScheduledFuture<?> future = timers.scheduleAtFixedRate(task, ms, ms, TimeUnit.MILLISECONDS);
                return () -> future.cancel(false);
            }
        };
    }
}
