package hust.chess.server;

import hust.chess.server.lobby.Scheduler;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Manual clock for Lobby timers: nothing happens until {@link #advance} is called. */
public final class FakeScheduler implements Scheduler {

    private static final class Task implements Timer {
        long due;
        final long period;
        final Runnable action;
        boolean cancelled;

        Task(long due, long period, Runnable action) {
            this.due = due;
            this.period = period;
            this.action = action;
        }

        @Override
        public void cancel() {
            cancelled = true;
        }
    }

    private final List<Task> tasks = new ArrayList<>();
    private long now;

    @Override
    public long now() {
        return now;
    }

    @Override
    public Timer schedule(Duration delay, Runnable task) {
        Task t = new Task(now + delay.toMillis(), 0, task);
        tasks.add(t);
        return t;
    }

    @Override
    public Timer every(Duration period, Runnable task) {
        Task t = new Task(now + period.toMillis(), period.toMillis(), task);
        tasks.add(t);
        return t;
    }

    /** Moves the clock forward, running every timer that falls due, in time order. */
    public void advance(Duration duration) {
        long target = now + duration.toMillis();
        while (true) {
            tasks.removeIf(t -> t.cancelled);
            Task next = null;
            for (Task t : tasks) {
                if (t.due <= target && (next == null || t.due < next.due)) {
                    next = t;
                }
            }
            if (next == null) {
                break;
            }
            now = next.due;
            if (next.period > 0) {
                next.due += next.period;
            } else {
                tasks.remove(next);
            }
            next.action.run();
        }
        now = target;
    }

    public void advanceSeconds(long seconds) {
        advance(Duration.ofSeconds(seconds));
    }
}
