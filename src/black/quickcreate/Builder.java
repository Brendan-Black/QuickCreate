package black.quickcreate;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Builds {@link Tree}s a slice at a time, {@link #PER_TICK} blocks a tick, so even the monstrous tree goes up in a few
 * seconds without stalling the server. What each block replaces is noted in the tree's {@link Change} as it's placed.
 */
final class Builder {
	/** Blocks placed per tick for each build. */
	static final int PER_TICK = 4000;

	private static final class Build {
		final ServerLevel level;
		final BlockPos origin;
		final List<Tree.Placement> placements;
		final Change change;
		int next;

		Build(ServerLevel level, BlockPos origin, List<Tree.Placement> placements, Change change) {
			this.level = level;
			this.origin = origin;
			this.placements = placements;
			this.change = change;
		}
	}

	private static final Jobs<Build> builds = new Jobs<>(b -> "growing " + b.change.what(), Log::dropped);

	private Builder() {}

	/** Starts building {@code placements} with their (0, 0, 0) at {@code origin}, noting what they replace in {@code change}. */
	static void start(ServerLevel level, BlockPos origin, List<Tree.Placement> placements, Change change) {
		builds.add(new Build(level, origin, placements, change));
	}

	/** Places the next slice of every build. */
	static void tick(MinecraftServer server) {
		builds.tick(b -> {
			if (b.level.getServer() != server) {
				return true;
			}
			int end = Math.min(b.next + PER_TICK, b.placements.size());
			for (; b.next < end; b.next++) {
				place(b, b.placements.get(b.next));
			}
			return b.next >= b.placements.size();
		});
	}

	private static void place(Build b, Tree.Placement p) {
		BlockPos pos = b.origin.offset(p.x(), p.y(), p.z());
		BlockState there = b.level.getBlockState(pos);
		switch (p.part()) {
			case WOOD -> set(b, pos, Blocks.DARK_OAK_WOOD.defaultBlockState());
			case DARK_OAK_LEAVES, AZALEA_LEAVES, FLOWERING_AZALEA_LEAVES, CHERRY_LEAVES -> {
				if (there.isAir() || there.canBeReplaced()) {
					set(b, pos, leaves(p.part()).defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
				}
			}
			case SHROOMLIGHT -> set(b, pos, Blocks.SHROOMLIGHT.defaultBlockState());
			case SPORE_BLOSSOM -> {
				if (there.isAir() && b.level.getBlockState(pos.above()).getBlock() instanceof LeavesBlock) {
					set(b, pos, Blocks.SPORE_BLOSSOM.defaultBlockState());
				}
			}
			case HOLLOW -> set(b, pos, Blocks.AIR.defaultBlockState());
			case MOSS -> set(b, pos, Blocks.MOSS_CARPET.defaultBlockState());
			case HANGING_LANTERN -> set(b, pos, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
			case GROUND_LANTERN -> set(b, b.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos), Blocks.LANTERN.defaultBlockState());
		}
	}

	/**
	 * Puts {@code state} at {@code pos}, noting what was there first. Like /fill, it sends the change to players without
	 * waking neighbours (no leaf decay checks, no physics, far less lag), and a chest in the way doesn't spill.
	 */
	private static void set(Build b, BlockPos pos, BlockState state) {
		if (b.level.getBlockState(pos) == state) {
			return;
		}
		b.change.before(pos);
		b.level.setBlock(pos, state, Change.FLAGS);
	}

	private static Block leaves(Tree.Part part) {
		return switch (part) {
			case DARK_OAK_LEAVES -> Blocks.DARK_OAK_LEAVES;
			case AZALEA_LEAVES -> Blocks.AZALEA_LEAVES;
			case FLOWERING_AZALEA_LEAVES -> Blocks.FLOWERING_AZALEA_LEAVES;
			case CHERRY_LEAVES -> Blocks.CHERRY_LEAVES;
			default -> throw new IllegalArgumentException(part + " isn't leaves");
		};
	}

	/** Stops building {@code change}, to undo it. */
	static void stop(Change change) {
		builds.remove(b -> b.change == change);
	}

	/** Whether {@code change} is still being built, for the game tests. */
	static boolean building(Change change) {
		return builds.any(b -> b.change == change);
	}

	/** Stops every build, when the server stops. */
	static void clear() {
		builds.clear();
	}

	/** How many builds are under way. */
	static int running() {
		return builds.size();
	}
}
