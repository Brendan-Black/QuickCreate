package black.quickcreate;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Runs blueprints a slice at a time: {@link #PER_TICK} commands a tick from each, positioned at the blueprint's corner so
 * its relative coordinates land there. When one finishes it tells whoever asked for it, with how many commands failed.
 */
final class PlanRunner {
	/** Commands run per tick for each build. A blueprint's fills are kept small enough that this many don't stall. */
	static final int PER_TICK = 25;

	private static final class Job {
		final String name;
		final Plan plan;
		final CommandSourceStack source;
		final CommandSourceStack requester;
		int next, waiting, failed;

		Job(String name, Plan plan, CommandSourceStack source, CommandSourceStack requester) {
			this.name = name;
			this.plan = plan;
			this.source = source;
			this.requester = requester;
		}
	}

	private static final List<Job> jobs = new ArrayList<>();

	private PlanRunner() {}

	/** Starts building {@code plan} with its corner at {@code corner}; {@code requester} hears when it's done. */
	static void start(String name, Plan plan, ServerLevel level, BlockPos corner, CommandSourceStack requester) {
		Job[] job = new Job[1];
		CommandSourceStack source = level.getServer().createCommandSourceStack()
			.withLevel(level)
			.withPosition(Vec3.atLowerCornerOf(corner))
			.withSuppressedOutput()
			.withCallback((success, _) -> {
				if (!success && job[0] != null) {
					job[0].failed++;
				}
			});
		job[0] = new Job(name, plan, source, requester);
		jobs.add(job[0]);
	}

	/** Runs the next slice of every build. */
	static void tick(MinecraftServer server) {
		jobs.removeIf(j -> {
			if (j.source.getServer() != server) {
				return true;
			}
			if (j.waiting > 0) {
				j.waiting--;
				return false;
			}
			for (int ran = 0; ran < PER_TICK && j.next < j.plan.steps().size();) {
				Plan.Step step = j.plan.steps().get(j.next++);
				if (step instanceof Plan.Wait w) {
					j.waiting = w.ticks();
					return false;
				}
				server.getCommands().performPrefixedCommand(j.source, ((Plan.Run) step).command());
				ran++;
			}
			if (j.next < j.plan.steps().size()) {
				return false;
			}
			// A tile laid only over plain floor, say, changes nothing where something else stands; that's expected.
			String failures = j.failed == 0 ? "" : " (" + j.failed + " of its " + j.plan.commands() + " commands changed nothing)";
			j.requester.sendSuccess(() -> Component.literal("Finished building the " + j.name + failures), true);
			return true;
		});
	}

	/** Stops every build, when the server stops. */
	static void clear() {
		jobs.clear();
	}

	/** How many builds are under way. */
	static int running() {
		return jobs.size();
	}
}
