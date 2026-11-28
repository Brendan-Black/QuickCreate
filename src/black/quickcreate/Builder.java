package black.quickcreate;

import java.util.ArrayList;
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
 * seconds without stalling the server.
 */
final class Builder {
	/** Blocks placed per tick for each build. */
	static final int PER_TICK = 4000;
	/** Send the change to players without waking neighbours: no leaf decay checks, no physics, far less lag. */
	private static final int FLAGS = Block.UPDATE_CLIENTS;

	private static final class Build {
		final ServerLevel level;
		final BlockPos origin;
		final List<Tree.Placement> placements;
		int next;

		Build(ServerLevel level, BlockPos origin, List<Tree.Placement> placements) {
			this.level = level;
			this.origin = origin;
			this.placements = placements;
		}
	}

	private static final List<Build> builds = new ArrayList<>();

	private Builder() {}

	/** Starts building {@code placements} with their (0, 0, 0) at {@code origin}. */
	static void start(ServerLevel level, BlockPos origin, List<Tree.Placement> placements) {
		builds.add(new Build(level, origin, placements));
	}

	/** Places the next slice of every build. */
	static void tick(MinecraftServer server) {
		builds.removeIf(b -> {
			if (b.level.getServer() != server) {
				return true;
			}
			int end = Math.min(b.next + PER_TICK, b.placements.size());
			for (; b.next < end; b.next++) {
				place(b.level, b.origin, b.placements.get(b.next));
			}
			return b.next >= b.placements.size();
		});
	}

	private static void place(ServerLevel level, BlockPos origin, Tree.Placement p) {
		BlockPos pos = origin.offset(p.x(), p.y(), p.z());
		BlockState there = level.getBlockState(pos);
		switch (p.part()) {
			case WOOD -> level.setBlock(pos, Blocks.DARK_OAK_WOOD.defaultBlockState(), FLAGS);
			case DARK_OAK_LEAVES, AZALEA_LEAVES, FLOWERING_AZALEA_LEAVES, CHERRY_LEAVES -> {
				if (there.isAir() || there.canBeReplaced()) {
					level.setBlock(pos, leaves(p.part()).defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), FLAGS);
				}
			}
			case SHROOMLIGHT -> level.setBlock(pos, Blocks.SHROOMLIGHT.defaultBlockState(), FLAGS);
			case SPORE_BLOSSOM -> {
				if (there.isAir() && level.getBlockState(pos.above()).getBlock() instanceof LeavesBlock) {
					level.setBlock(pos, Blocks.SPORE_BLOSSOM.defaultBlockState(), FLAGS);
				}
			}
			case HOLLOW -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
			case MOSS -> level.setBlock(pos, Blocks.MOSS_CARPET.defaultBlockState(), FLAGS);
			case HANGING_LANTERN -> level.setBlock(pos, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), FLAGS);
			case GROUND_LANTERN -> {
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
				level.setBlock(top, Blocks.LANTERN.defaultBlockState(), FLAGS);
			}
		}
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

	/** Stops every build, when the server stops. */
	static void clear() {
		builds.clear();
	}

	/** How many builds are under way. */
	static int running() {
		return builds.size();
	}
}
