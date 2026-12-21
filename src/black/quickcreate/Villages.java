package black.quickcreate;

import black.graft.Nullable;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PrimitiveIterator;
import java.util.stream.IntStream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowyBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/**
 * Builds {@link VillagePlan}s, for at most {@link #PER_TICK} of each tick: first the ground, a column at a time, felling
 * the trees in the way; then the village, a piece at a time, by Minecraft's own code. What each block replaces and which
 * mobs come is noted in the village's {@link Change}. A block that a player built is never replaced.
 */
final class Villages {
	/** The time a village's building may take of each tick, in nanoseconds; a tick is 50 million. */
	private static final long PER_TICK = 12_000_000L;
	/** The most logs felled as one tree. */
	private static final int MOST_LOGS = 600;
	/** How far leaves are from the log that keeps them, at most. */
	private static final int LEAVES_REACH = 6;
	/** How deep the ground under a house is made solid. */
	private static final int CRUST = 3;
	/** How far above the ground plants and leaves are cleared from a street. */
	private static final int HEADROOM = 3;

	private static final class Job implements LevelView {
		final VillagePlan plan;
		final ServerLevel level;
		final CommandSourceStack requester;
		final Change change;
		final AABB room;
		final WorldGenLevel view;
		final RandomSource random;
		/** The columns still to be looked at: all are, before anything is built, so nothing it builds is taken for a player's. */
		final PrimitiveIterator.OfLong survey;
		final Deque<Map.Entry<Long, Integer>> ground;
		final Deque<VillagePlan.Part> parts;
		/** Where it has put something, which it may put something else. */
		final LongSet own = new LongOpenHashSet();
		VillagePlan.@Nullable Role placing;

		Job(VillagePlan plan, ServerLevel level, CommandSourceStack requester, Change change) {
			this.plan = plan;
			this.level = level;
			this.requester = requester;
			this.change = change;
			this.room = AABB.of(plan.bounds());
			this.view = LevelView.of(level, this);
			this.random = RandomSource.create(plan.seed);
			BoundingBox box = plan.bounds();
			this.survey = IntStream.rangeClosed(box.minX(), box.maxX())
				.boxed()
				.flatMapToLong(x -> IntStream.rangeClosed(box.minZ(), box.maxZ()).mapToLong(z -> Grading.column(x, z)))
				.iterator();
			this.ground = new ArrayDeque<>(plan.heights.entrySet());
			this.parts = new ArrayDeque<>(plan.parts);
		}

		boolean done() {
			return !survey.hasNext() && ground.isEmpty() && parts.isEmpty();
		}

		@Override
		public BlockState block(BlockPos pos) {
			return level.getBlockState(pos);
		}

		@Override
		public @Nullable BlockEntity blockEntity(BlockPos pos) {
			return level.getBlockEntity(pos);
		}

		/** The ground's height for the streets and trees to follow, or under a house its roof's. */
		@Override
		public int height(int x, int z) {
			long column = Grading.column(x, z);
			if (plan.underHouses.contains(column) || !plan.land.at(column).loaded()) {
				return Land.loaded(level, x, z) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) : level.getMinY();
			}
			Integer height = plan.heights.get(column);
			return height == null ? plan.land.at(column).surface() : height;
		}

		@Override
		public boolean put(BlockPos pos, BlockState state) {
			long column = Grading.column(pos.getX(), pos.getZ());
			if (plan.land.builtNear(column, 1) || placing == VillagePlan.Role.STREET && plan.underHouses.contains(column)) {
				return false;
			}
			if (placing == VillagePlan.Role.DECORATION && own.contains(pos.asLong()) && !Land.natural(level.getBlockState(pos))) {
				return false;
			}
			return replace(pos, state);
		}

		/** Puts {@code state} at {@code pos}, noting what was there, unless that's something a player built. */
		boolean replace(BlockPos pos, BlockState state) {
			if (level.isOutsideBuildHeight(pos) || !Land.loaded(level, pos.getX(), pos.getZ())) {
				return false;
			}
			BlockState there = level.getBlockState(pos);
			if (there == state) {
				return true;
			}
			if (!own.contains(pos.asLong()) && !Land.natural(there)) {
				return false;
			}
			own.add(pos.asLong());
			change.before(pos);
			if (!state.isAir() && level.getBlockState(pos.below()).hasProperty(SnowyBlock.SNOWY)) {
				// Grass with something on it turns to dirt in time; the undo makes it grass again.
				change.before(pos.below());
			}
			return level.setBlock(pos, state, Change.STILL);
		}

		@Override
		public void add(Entity entity) {
			if (level.addFreshEntity(entity)) {
				change.made(entity);
			}
		}
	}

	private static final Jobs<Job> jobs = new Jobs<>(j -> "building " + j.change.what(), Log::dropped, Villages::dropped);

	private Villages() {}

	/** A village that has started. */
	record Begun(VillagePlan plan, Change change) {}

	/**
	 * Starts building a village around {@code middle}, if there's room; {@code requester} hears when it's done.
	 *
	 * @throws VillagePlan.NoRoom if there isn't, saying why
	 */
	static Begun begin(ServerLevel level, BlockPos middle, VillageKind kind, CommandSourceStack requester) throws VillagePlan.NoRoom {
		VillagePlan plan = VillagePlan.find(level, middle, kind, level.getRandom());
		Change change = new Change(kind.word() + " village", level, plan.square(), Change.STILL);
		Job job = new Job(plan, level, requester, change);
		BoundingBox box = plan.bounds();
		ForceLoads.hold(job, level, box.minX(), box.minZ(), box.maxX(), box.maxZ());
		jobs.add(job);
		return new Begun(plan, change);
	}

	/** Builds a little more of every village. */
	static void tick(MinecraftServer server) {
		jobs.tick(j -> step(j, server));
	}

	private static boolean step(Job j, MinecraftServer server) {
		if (j.level.getServer() != server) {
			return true;
		}
		long until = System.nanoTime() + PER_TICK;
		do {
			if (j.survey.hasNext()) {
				j.plan.land.at(j.survey.nextLong());
			} else if (!j.ground.isEmpty()) {
				Map.Entry<Long, Integer> next = j.ground.removeFirst();
				grade(j, next.getKey(), next.getValue());
			} else if (!j.parts.isEmpty()) {
				place(j, j.parts.removeFirst());
			}
		} while (System.nanoTime() < until && !j.done());
		unbury(j);
		if (!j.done()) {
			return false;
		}
		ForceLoads.release(j, server);
		j.requester.sendSuccess(() -> Component.literal("Finished building " + j.change.what() + ": " + j.plan.holds()), true);
		return true;
	}

	private static void place(Job j, VillagePlan.Part part) {
		var piece = part.piece();
		j.placing = part.role();
		piece.place(j.view, j.level.structureManager(), j.level.getChunkSource().getGenerator(), j.random, BoundingBox.infinite(),
			piece.getBoundingBox().getCenter(), false);
		j.placing = null;
	}

	/** Brings a column's ground to {@code height}, and clears what stands on it. */
	private static void grade(Job j, long column, int height) {
		Land.Column was = j.plan.land.at(column);
		if (!was.free()) {
			return;
		}
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Grading.x(column), 0, Grading.z(column));
		boolean house = j.plan.underHouses.contains(column);
		int over = j.level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ());
		if (was.wooded()) {
			fell(j, p, Math.min(was.ground(), height), over);
		}
		// Under a house everything goes; beside one and on a street, the hill above the new ground and the plants on it.
		int high = house ? over : Math.min(over, Math.max(was.surface(), height) + HEADROOM);
		for (int y = high; y >= height; y--) {
			BlockState there = j.level.getBlockState(p.setY(y));
			if (house || y < was.ground() || Land.clutter(there)) {
				j.replace(p.immutable(), air());
			}
		}
		boolean earthy = !was.wet() && !(Land.wood(was.top()) || Land.clutter(was.top()));
		BlockState top = bare(earthy ? was.top() : top(j.plan.kind));
		if (height > was.ground()) {
			for (int y = was.ground() - 1; y < height; y++) {
				j.replace(p.setY(y).immutable(), y == height - 1 ? top : under(top));
			}
		} else if (height < was.ground()) {
			BlockState cut = j.level.getBlockState(p.setY(height - 1));
			if (!Land.clutter(cut) && cut.getFluidState().isEmpty()) {
				j.replace(p.immutable(), top);
			}
		}
		if (house) {
			// A cave just under a floor would leave the house on a crust of earth, or on nothing.
			for (int y = height - 1 - CRUST; y < height - 1; y++) {
				BlockState deep = j.level.getBlockState(p.setY(y));
				if (Land.clutter(deep) || !deep.getFluidState().isEmpty()) {
					j.replace(p.immutable(), under(top));
				}
			}
		}
		if (was.snowy() && !house && !was.wet() && height != was.ground()) {
			j.replace(p.setY(height).immutable(), Blocks.SNOW.defaultBlockState());
		}
	}

	private static BlockState air() {
		return Blocks.AIR.defaultBlockState();
	}

	/** Ground for where there was water. */
	private static BlockState top(VillageKind kind) {
		return (kind == VillageKind.DESERT ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState();
	}

	private static BlockState bare(BlockState top) {
		return top.hasProperty(SnowyBlock.SNOWY) ? top.setValue(SnowyBlock.SNOWY, false) : top;
	}

	private static BlockState under(BlockState top) {
		return top.hasProperty(SnowyBlock.SNOWY) ? Blocks.DIRT.defaultBlockState() : top;
	}

	/** Fells the trees whose wood is in the column between {@code low} and {@code high}, with the leaves only they keep. */
	private static void fell(Job j, BlockPos column, int low, int high) {
		for (int y = low; y < high; y++) {
			BlockPos trunk = column.atY(y);
			if (Land.wood(j.level.getBlockState(trunk))) {
				fell(j, trunk);
			}
		}
	}

	private static void fell(Job j, BlockPos trunk) {
		LongSet logs = new LongOpenHashSet();
		List<BlockPos> tree = new ArrayList<>(List.of(trunk));
		logs.add(trunk.asLong());
		for (int i = 0; i < tree.size() && tree.size() < MOST_LOGS; i++) {
			for (BlockPos near : BlockPos.betweenClosed(tree.get(i).offset(-1, -1, -1), tree.get(i).offset(1, 1, 1))) {
				if (!Land.loaded(j.level, near.getX(), near.getZ())) {
					continue;
				}
				BlockState state = j.level.getBlockState(near);
				if (Land.wood(state) && logs.add(near.asLong())) {
					tree.add(near.immutable());
				} else if (!Land.natural(state) && !j.own.contains(near.asLong())) {
					// A cabin or a treehouse: its logs stay.
					return;
				}
			}
		}
		// Leaves nearer these logs than any other's go with them.
		Map<BlockPos, Integer> toThese = new HashMap<>();
		List<BlockPos> others = new ArrayList<>();
		spread(j, tree, logs, toThese, others);
		Map<BlockPos, Integer> toOthers = new HashMap<>();
		spread(j, others, logs, toOthers, new ArrayList<>());
		List<BlockPos> gone = new ArrayList<>(tree);
		toThese.forEach((leaf, distance) -> {
			if (distance <= toOthers.getOrDefault(leaf, Integer.MAX_VALUE)) {
				gone.add(leaf);
			}
		});
		gone.forEach(p -> j.replace(p, air()));
		// Vines, snow, cocoa and nests that hung on them.
		for (BlockPos p : gone) {
			for (Direction side : Direction.values()) {
				BlockPos beside = p.relative(side);
				BlockState state = Land.loaded(j.level, beside.getX(), beside.getZ()) ? j.level.getBlockState(beside) : air();
				if (!state.isAir() && Land.clutter(state) && !Land.wood(state) && !(state.getBlock() instanceof LeavesBlock)
					&& (!state.canSurvive(j.level, beside) || state.is(Blocks.BEE_NEST))) {
					j.replace(beside, air());
				}
			}
		}
	}

	/** How far each natural leaf is from {@code logs}, through leaves; the wood met that isn't {@code felled} goes in {@code met}. */
	private static void spread(Job j, List<BlockPos> logs, LongSet felled, Map<BlockPos, Integer> distances, List<BlockPos> met) {
		LongSet seen = new LongOpenHashSet();
		List<BlockPos> edge = logs;
		for (int distance = 1; distance <= LEAVES_REACH && !edge.isEmpty(); distance++) {
			List<BlockPos> next = new ArrayList<>();
			for (BlockPos p : edge) {
				for (Direction side : Direction.values()) {
					BlockPos beside = p.relative(side);
					if (!Land.loaded(j.level, beside.getX(), beside.getZ()) || !seen.add(beside.asLong())) {
						continue;
					}
					BlockState state = j.level.getBlockState(beside);
					if (state.getBlock() instanceof LeavesBlock && Land.natural(state)) {
						distances.put(beside, distance);
						next.add(beside);
					} else if (Land.wood(state) && !felled.contains(beside.asLong())) {
						met.add(beside);
					}
				}
			}
			edge = next;
		}
	}

	/** Lifts anyone the new ground or a house has buried up to the open. */
	private static void unbury(Job j) {
		for (LivingEntity e : j.level.getEntitiesOfClass(LivingEntity.class, j.room, e -> !e.isSpectator() && e.isInWall())) {
			BlockPos up = j.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, e.blockPosition());
			e.teleportTo(e.getX(), up.getY(), e.getZ());
		}
	}

	private static void dropped(Job j, RuntimeException e) {
		ForceLoads.release(j, j.level.getServer());
		j.requester.sendFailure(Component.literal(
			"Building " + j.change.what() + " failed partway, and stopped; the server's log says why. /qc undo takes back what was built"));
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

	/** Stops every village, when the server stops; {@link ForceLoads#releaseAll} lets their chunks go. */
	static void clear() {
		jobs.clear();
	}
}
