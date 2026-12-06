package black.quickcreate;

import black.graft.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Runs blueprints a slice at a time: {@link #PER_TICK} commands a tick from each, positioned at the blueprint's corner so
 * its relative coordinates land there. Before each command it looks at what the command can change ({@link Reach}), so
 * the build's {@link Change} notes what was replaced and which mobs came; its forceloads go through {@link ForceLoads},
 * which lets the chunks go however the build ends. When one finishes it tells whoever asked for it, with how many
 * commands failed.
 */
final class PlanRunner {
	/** Commands run per tick for each build. A blueprint's fills are kept small enough that this many don't stall. */
	static final int PER_TICK = 25;

	private static final class Job {
		final String name;
		final Plan plan;
		final ServerLevel level;
		final BlockPos corner;
		final CommandSourceStack source;
		final CommandSourceStack requester;
		final Change change;
		int next, waiting, failed;

		Job(String name, Plan plan, ServerLevel level, BlockPos corner, CommandSourceStack source, CommandSourceStack requester, Change change) {
			this.name = name;
			this.plan = plan;
			this.level = level;
			this.corner = corner;
			this.source = source;
			this.requester = requester;
			this.change = change;
		}
	}

	private static final Jobs<Job> jobs = new Jobs<>(j -> "building " + j.change.what(), Log::dropped, PlanRunner::dropped);

	private PlanRunner() {}

	/**
	 * Starts building {@code plan} with its corner at {@code corner}, noting what it replaces in {@code change};
	 * {@code requester} hears when it's done.
	 */
	static void start(String name, Plan plan, ServerLevel level, BlockPos corner, CommandSourceStack requester, Change change) {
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
		job[0] = new Job(name, plan, level, corner, source, requester, change);
		jobs.add(job[0]);
	}

	/** Runs the next slice of every build. */
	static void tick(MinecraftServer server) {
		jobs.tick(j -> step(j, server));
	}

	private static boolean step(Job j, MinecraftServer server) {
		if (j.level.getServer() != server) {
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
			run(j, server, (Plan.Run) step);
			ran++;
		}
		if (j.next < j.plan.steps().size()) {
			return false;
		}
		ForceLoads.release(j, server);
		// A tile laid only over plain floor, say, changes nothing where something else stands; that's expected.
		String failures = j.failed == 0 ? "" : " (" + j.failed + " of its " + j.plan.commands() + " commands changed nothing)";
		j.requester.sendSuccess(() -> Component.literal("Finished building the " + j.name + failures), true);
		return true;
	}

	/** Runs one of the blueprint's commands, noting what it replaces and which mobs it brings. */
	private static void run(Job j, MinecraftServer server, Plan.Run run) {
		Reach.Box box = run.reach().box();
		BlockPos from = j.corner.offset(box.minX(), box.minY(), box.minZ()), to = j.corner.offset(box.maxX(), box.maxY(), box.maxZ());
		switch (run.reach().kind()) {
			case FORCELOAD_ADD -> ForceLoads.hold(j, j.level, from.getX(), from.getZ(), to.getX(), to.getZ());
			case FORCELOAD_REMOVE -> ForceLoads.release(j, server);
			case BLOCKS, GROWTH, MOBS -> {
				Reach.Kind kind = run.reach().kind();
				Change.@Nullable Look before = kind.blocks() ? j.change.look(from, to) : null;
				AABB room = AABB.encapsulatingFullBlocks(from, to);
				Set<UUID> there = kind.mobs() ? uuids(j.level.getEntities((Entity) null, room, _ -> true)) : Set.of();
				server.getCommands().performPrefixedCommand(j.source, run.command());
				if (before != null) {
					before.keepChanged();
				}
				if (kind.mobs()) {
					for (Entity e : j.level.getEntities((Entity) null, room, m -> !there.contains(m.getUUID()))) {
						j.change.made(e);
					}
				}
			}
		}
	}

	private static Set<UUID> uuids(List<Entity> entities) {
		Set<UUID> ids = new HashSet<>();
		for (Entity e : entities) {
			ids.add(e.getUUID());
		}
		return ids;
	}

	private static void dropped(Job j, RuntimeException e) {
		ForceLoads.release(j, j.level.getServer());
		j.requester.sendFailure(
			Component.literal("Building the " + j.name + " failed partway, and stopped; the server's log says why. /qc undo takes back what was built"));
	}

	/** Stops building {@code change}, to undo it, and lets its chunks go. */
	static void stop(Change change) {
		for (Job j : jobs.remove(j -> j.change == change)) {
			ForceLoads.release(j, j.level.getServer());
		}
	}

	/** Whether {@code change} is still being built, for the game tests. */
	static boolean building(Change change) {
		return jobs.any(j -> j.change == change);
	}

	/** Stops every build, when the server stops; {@link ForceLoads#releaseAll} lets their chunks go. */
	static void clear() {
		jobs.clear();
	}

	/** How many builds are under way. */
	static int running() {
		return jobs.size();
	}
}
