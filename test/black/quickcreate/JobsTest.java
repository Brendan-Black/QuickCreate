package black.quickcreate;

import static black.quickcreate.Check.eq;
import static black.quickcreate.Check.ok;

import java.util.ArrayList;
import java.util.List;

/** Jobs that throw are stopped and reported once, and the rest carry on; guards report a failure once a streak. */
final class JobsTest {
	private JobsTest() {}

	/** A job that counts its steps, finishes after {@code steps} of them, and throws on step {@code throwsOn} (0: never). */
	private static final class Counter {
		final String name;
		final int steps, throwsOn;
		int done;

		Counter(String name, int steps, int throwsOn) {
			this.name = name;
			this.steps = steps;
			this.throwsOn = throwsOn;
		}

		boolean step() {
			done++;
			if (done == throwsOn) {
				throw new IllegalStateException(name + " broke");
			}
			return done >= steps;
		}
	}

	static void run() {
		List<String> reported = new ArrayList<>();
		List<String> dropped = new ArrayList<>();
		Jobs<Counter> jobs = new Jobs<>(c -> "the " + c.name, (what, e) -> reported.add(what + ": " + e.getMessage()), (c, _) -> dropped.add(c.name));
		Counter first = new Counter("first", 3, 0), bad = new Counter("bad", 5, 2), last = new Counter("last", 4, 0);
		jobs.add(first);
		jobs.add(bad);
		jobs.add(last);
		for (int tick = 0; tick < 10; tick++) {
			jobs.tick(Counter::step);
		}
		eq(List.of("the bad: bad broke"), reported, "the job that threw is reported once, by name");
		eq(List.of("bad"), dropped, "and handed on to be tidied up");
		eq(2, bad.done, "it ran no more after it threw");
		eq(3, first.done, "the job before it finished");
		eq(4, last.done, "the job after it finished");
		eq(0, jobs.size(), "no jobs are left");

		// Taking turns: only the oldest runs, and the next starts when it's done or has thrown.
		Jobs<Counter> turns = new Jobs<>(c -> c.name, (_, _) -> {});
		Counter a = new Counter("a", 2, 0), b = new Counter("b", 3, 1), c = new Counter("c", 1, 0);
		turns.add(a);
		turns.add(b);
		turns.add(c);
		turns.tickOldest(Counter::step);
		ok(a.done == 1 && b.done == 0 && c.done == 0, "only the oldest runs");
		turns.tickOldest(Counter::step);
		turns.tickOldest(Counter::step);
		turns.tickOldest(Counter::step);
		ok(a.done == 2 && b.done == 1 && c.done == 1, "each in turn, past one that threw (" + a.done + ", " + b.done + ", " + c.done + ")");
		eq(0, turns.size(), "every turn taken");

		// A job can be stopped from outside, and a job stopped by another this tick doesn't run.
		Jobs<Counter> stopping = new Jobs<>(j -> j.name, (_, _) -> {});
		Counter stopper = new Counter("stopper", 1, 0), stopped = new Counter("stopped", 9, 0);
		stopping.add(stopper);
		stopping.add(stopped);
		stopping.tick(j -> {
			if (j == stopper) {
				stopping.remove(o -> o == stopped);
			}
			return j.step();
		});
		eq(0, stopped.done, "a job stopped earlier in the tick doesn't run");
		eq(0, stopping.size(), "both gone");

		// A guard reports the first failure, stays quiet while it keeps failing, and reports again after it has worked.
		List<String> failures = new ArrayList<>();
		Guard guard = new Guard("ticking", (what, _) -> failures.add(what));
		Runnable fails = () -> {
			throw new IllegalStateException("no");
		};
		guard.run(fails);
		guard.run(fails);
		guard.run(fails);
		eq(1, failures.size(), "a failure on every tick is reported once");
		guard.run(() -> {});
		guard.run(fails);
		eq(2, failures.size(), "a new failure after it worked is reported");
		eq("ticking", failures.get(0), "by what it was doing");
	}
}
