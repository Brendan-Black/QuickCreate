package black.quickcreate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Work that goes on a step a tick: fountains, trees, builds and undos. A job whose step throws is taken out, reported
 * once by name, and handed to whoever tidies up after it; the other jobs carry on. Graft lets an exception from a
 * listener crash the server, so without this one bad mob or block would stop the server, and again on every tick.
 *
 * @param <J> a job
 */
final class Jobs<J> {
	/** Where a failure is reported: the server's log, in the game. */
	@FunctionalInterface
	interface Report {
		void failed(String what, RuntimeException e);
	}

	/** One tick's work on a job. */
	@FunctionalInterface
	interface Step<J> {
		/** Does this tick's work on {@code job}; true when it's finished. */
		boolean run(J job);
	}

	private final List<J> jobs = new ArrayList<>();
	private final Function<? super J, String> name;
	private final Report report;
	private final BiConsumer<? super J, RuntimeException> dropped;

	/**
	 * @param name    what a job is called in the report, such as "building the palace at 10, 64, -3"
	 * @param report  where a job that threw is reported
	 * @param dropped what to do with a job that threw, once it's out: let go of what it held, tell whoever asked for it
	 */
	Jobs(Function<? super J, String> name, Report report, BiConsumer<? super J, RuntimeException> dropped) {
		this.name = name;
		this.report = report;
		this.dropped = dropped;
	}

	/** Jobs that leave nothing to tidy up when they're dropped. */
	Jobs(Function<? super J, String> name, Report report) {
		this(name, report, (_, _) -> {});
	}

	void add(J job) {
		jobs.add(job);
	}

	/**
	 * Runs a step of every job, oldest first, and takes out the ones that finish or throw. A step may start or stop jobs;
	 * a job stopped by an earlier one this tick doesn't run.
	 */
	void tick(Step<? super J> step) {
		for (J job : List.copyOf(jobs)) {
			if (jobs.contains(job) && advance(job, step)) {
				jobs.remove(job);
			}
		}
	}

	/** Runs a step of the oldest job only, so jobs that mustn't overlap take turns. */
	void tickOldest(Step<? super J> step) {
		if (!jobs.isEmpty()) {
			J job = jobs.getFirst();
			if (advance(job, step)) {
				jobs.remove(job);
			}
		}
	}

	/** True if the step finished the job; a job that throws is out, reported and handed on, and isn't finished. */
	private boolean advance(J job, Step<? super J> step) {
		try {
			return step.run(job);
		} catch (RuntimeException e) {
			jobs.remove(job);
			report.failed(name.apply(job), e);
			dropped.accept(job, e);
			return false;
		}
	}

	/** Takes out the jobs that match, unfinished, and returns them. */
	List<J> remove(Predicate<? super J> which) {
		List<J> out = jobs.stream().filter(which).toList();
		jobs.removeAll(out);
		return out;
	}

	boolean contains(J job) {
		return jobs.contains(job);
	}

	boolean any(Predicate<? super J> which) {
		return jobs.stream().anyMatch(which);
	}

	int size() {
		return jobs.size();
	}

	void clear() {
		jobs.clear();
	}
}
