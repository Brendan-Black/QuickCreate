package black.quickcreate;

import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/**
 * /qc undo: remembers the last {@link #REMEMBERED} trees, builds and villages, server-wide and in memory only, and puts back what
 * one replaced. An undo stops the build if it's still going, force-loads the chunks it changed, waits for their mobs to
 * load (at most {@link #LOAD_WAIT} ticks), removes the mobs it brought, then puts the blocks back, {@link #PER_TICK} a
 * tick. Undos take turns, oldest first, so undoing two overlapping builds leaves what was there before both.
 */
final class Undo {
	/** How many trees, builds and villages can be undone. */
	static final int REMEMBERED = 5;
	/** Blocks put back per tick. */
	static final int PER_TICK = 20_000;
	/** The longest an undo waits for the mobs in its chunks to load, in ticks. */
	static final int LOAD_WAIT = 100;

	private static final class Job {
		final Change change;
		final CommandSourceStack requester;
		int waited, missing;
		boolean mobsGone;

		Job(Change change, CommandSourceStack requester) {
			this.change = change;
			this.requester = requester;
		}
	}

	private static final History<Change> history = new History<>(REMEMBERED);
	private static final Jobs<Job> jobs = new Jobs<>(j -> "undoing " + j.change.what(), Log::dropped, Undo::dropped);

	private Undo() {}

	/** Remembers a tree, build or village that has just started, as the newest to undo. */
	static void remember(Change change) {
		history.add(change);
	}

	/** Takes the newest tree, build or village to undo out of the history; empty if there's none. */
	static Optional<Change> takeNewest() {
		return history.takeNewest();
	}

	/**
	 * Undoes {@code change}: stops it if it's still being built, then puts back what it replaced. {@code requester} is
	 * told "Undid the palace at x, y, z." when it's done.
	 *
	 * @return true if it's still going: waiting for its chunks to load, or for an earlier undo
	 */
	static boolean start(Change change, CommandSourceStack requester) {
		Builder.stop(change);
		PlanRunner.stop(change);
		Villages.stop(change);
		Job job = new Job(change, requester);
		ForceLoads.hold(job, change.level, change.chunks());
		jobs.add(job);
		if (jobs.size() == 1) {
			jobs.tickOldest(Undo::step);
		}
		return jobs.contains(job);
	}

	/** Runs the oldest undo a step. */
	static void tick(MinecraftServer server) {
		jobs.tickOldest(j -> j.change.level.getServer() != server || step(j));
	}

	private static boolean step(Job j) {
		Change c = j.change;
		if (!j.mobsGone) {
			if (j.waited < LOAD_WAIT && !c.mobsLoaded()) {
				j.waited++;
				return false;
			}
			j.missing = c.removeMobs();
			j.mobsGone = true;
		}
		if (!c.restore(PER_TICK)) {
			return false;
		}
		ForceLoads.release(j, c.level.getServer());
		String missing = j.missing == 0 ? "" : " (" + j.missing + " of its mobs had wandered off where they couldn't be found, and stay)";
		j.requester.sendSuccess(() -> Component.literal("Undid " + c.what() + missing + "."), true);
		return true;
	}

	private static void dropped(Job j, RuntimeException e) {
		ForceLoads.release(j, j.change.level.getServer());
		j.requester.sendFailure(Component.literal("Undoing " + j.change.what() + " failed partway, and stopped; the server's log says why"));
	}

	/** Whether {@code change} is being undone, for the game tests. */
	static boolean undoing(Change change) {
		return jobs.any(j -> j.change == change);
	}

	/** Forgets every tree, build and village, and stops every undo, when the server stops. */
	static void clear() {
		jobs.clear();
		history.clear();
	}
}
