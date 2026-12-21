package black.quickcreate;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The land as it is now, a column at a time: where its ground is under the trees, grass and water, and whether anything
 * is built on it. Only chunks that are loaded are looked at; it never loads one. A column is read once and remembered.
 */
final class Land {
	/** How far under the ground a column is checked for something built: a path, a field, a cellar's roof. */
	private static final int CHECKED_BELOW = 3;

	/** Ground, plants and stone that Minecraft makes on its own, besides those the block tags name. */
	private static final Set<Block> NATURAL = Set.of(Blocks.GRAVEL, Blocks.CLAY, Blocks.SANDSTONE, Blocks.RED_SANDSTONE, Blocks.SUSPICIOUS_GRAVEL,
		Blocks.CALCITE, Blocks.DRIPSTONE_BLOCK, Blocks.POINTED_DRIPSTONE, Blocks.SMOOTH_BASALT, Blocks.MAGMA_BLOCK, Blocks.INFESTED_STONE,
		Blocks.INFESTED_DEEPSLATE, Blocks.SULFUR, Blocks.CINNABAR, Blocks.END_STONE, Blocks.CACTUS, Blocks.CACTUS_FLOWER, Blocks.SUGAR_CANE, Blocks.BAMBOO,
		Blocks.BAMBOO_SAPLING, Blocks.KELP, Blocks.KELP_PLANT, Blocks.SEA_PICKLE, Blocks.LILY_PAD, Blocks.PUMPKIN, Blocks.MELON, Blocks.COCOA, Blocks.BEE_NEST,
		Blocks.MANGROVE_ROOTS, Blocks.MOSS_CARPET, Blocks.PALE_MOSS_CARPET, Blocks.PALE_HANGING_MOSS, Blocks.BIG_DRIPLEAF, Blocks.BIG_DRIPLEAF_STEM,
		Blocks.SMALL_DRIPLEAF, Blocks.SHELF_MUSHROOM, Blocks.CREAKING_HEART);
	private static final Set<Block> GIANT_MUSHROOM = Set.of(Blocks.MUSHROOM_STEM, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM_BLOCK);
	/** Natural blocks that stand on the ground rather than being it. */
	private static final Set<Block> STANDING = Set.of(Blocks.CACTUS, Blocks.BAMBOO, Blocks.PUMPKIN, Blocks.MELON, Blocks.BEE_NEST, Blocks.MANGROVE_ROOTS,
		Blocks.POINTED_DRIPSTONE, Blocks.BIG_DRIPLEAF, Blocks.CREAKING_HEART, Blocks.COCOA, Blocks.SHELF_MUSHROOM, Blocks.CACTUS_FLOWER, Blocks.SUGAR_CANE,
		Blocks.BAMBOO_SAPLING, Blocks.LILY_PAD, Blocks.MOSS_CARPET, Blocks.PALE_MOSS_CARPET, Blocks.PALE_HANGING_MOSS, Blocks.BIG_DRIPLEAF_STEM,
		Blocks.SMALL_DRIPLEAF);

	/**
	 * One column.
	 *
	 * @param loaded  false if its chunk isn't loaded; the rest then says nothing
	 * @param ground  the first free height above solid ground, under any water
	 * @param surface the first free height above the ground or the water on it
	 * @param built   whether something that isn't natural stands on it, or lies just under it
	 * @param wooded  whether a tree's trunk stands on it, or its branches are over it
	 * @param snowy   whether a layer of snow lies on it
	 * @param top     the ground's top block
	 */
	record Column(boolean loaded, int ground, int surface, boolean built, boolean wooded, boolean snowy, BlockState top) {
		boolean wet() {
			return surface > ground;
		}

		/** Whether a village may reshape it. */
		boolean free() {
			return loaded && !built;
		}
	}

	private final ServerLevel level;
	private final Map<Long, Column> columns = new HashMap<>();

	Land(ServerLevel level) {
		this.level = level;
	}

	static boolean loaded(ServerLevel level, int x, int z) {
		return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
	}

	/** Whether {@code state} is something Minecraft makes on its own, and not something a player built or planted. */
	static boolean natural(BlockState state) {
		if (state.getBlock() instanceof LeavesBlock) {
			return !state.getValue(LeavesBlock.PERSISTENT);
		}
		if (state.getBlock() instanceof CropBlock || state.getBlock() instanceof StemBlock) {
			return false;
		}
		return state.isAir() || state.canBeReplaced() || wood(state) || !state.getFluidState().isEmpty() && state.is(Blocks.BUBBLE_COLUMN)
			|| state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.SAND) || state.is(BlockTags.SNOW)
			|| state.is(BlockTags.ICE) || state.is(BlockTags.BADLANDS_TERRACOTTA) || state.is(BlockTags.ORES) || state.is(BlockTags.FLOWERS)
			|| state.is(BlockTags.CORALS) || state.is(BlockTags.WALL_CORALS) || state.is(BlockTags.CORAL_BLOCKS) || state.is(BlockTags.CAVE_VINES)
			|| state.getBlock() instanceof VegetationBlock || NATURAL.contains(state.getBlock());
	}

	/** A tree's trunk or branch, or a giant mushroom. */
	static boolean wood(BlockState state) {
		return state.is(BlockTags.OVERWORLD_NATURAL_LOGS) || GIANT_MUSHROOM.contains(state.getBlock());
	}

	/** Whether {@code state} is natural but isn't ground: a plant, a tree, a layer of snow, air. */
	static boolean clutter(BlockState state) {
		return natural(state) && state.getFluidState().isEmpty() && (state.isAir() || state.canBeReplaced() || state.getBlock() instanceof LeavesBlock
			|| wood(state) || state.getBlock() instanceof VegetationBlock || STANDING.contains(state.getBlock()) || state.is(BlockTags.FLOWERS)
			|| state.is(BlockTags.CAVE_VINES));
	}

	Column at(long column) {
		return columns.computeIfAbsent(column, c -> read(Grading.x(c), Grading.z(c)));
	}

	/** Whether something is built on the column, or on one within {@code around} of it. */
	boolean builtNear(long column, int around) {
		for (int dx = -around; dx <= around; dx++) {
			for (int dz = -around; dz <= around; dz++) {
				if (at(Grading.column(Grading.x(column) + dx, Grading.z(column) + dz)).built()) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether anything built is in the column from {@code low} up to {@code high}. */
	boolean builtBetween(long column, int low, int high) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Grading.x(column), low, Grading.z(column));
		for (; p.getY() <= high; p.move(0, 1, 0)) {
			if (!natural(level.getBlockState(p))) {
				return true;
			}
		}
		return false;
	}

	private Column read(int x, int z) {
		if (!loaded(level, x, z)) {
			return new Column(false, 0, 0, false, false, false, Blocks.AIR.defaultBlockState());
		}
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
		boolean built = false, wooded = false, snowy = false;
		int water = Integer.MIN_VALUE;
		BlockState below = level.getBlockState(p.move(0, -1, 0));
		for (; p.getY() >= level.getMinY(); below = level.getBlockState(p.move(0, -1, 0))) {
			boolean fluid = !below.getFluidState().isEmpty() || below.is(BlockTags.ICE) && !below.is(Blocks.PACKED_ICE) && !below.is(Blocks.BLUE_ICE);
			if (!natural(below)) {
				built = true;
				break;
			} else if (fluid) {
				water = Math.max(water, p.getY() + 1);
			} else if (!clutter(below)) {
				break;
			}
			wooded |= wood(below) || below.getBlock() instanceof LeavesBlock;
			snowy |= below.is(Blocks.SNOW);
		}
		int ground = p.getY() + 1;
		BlockState top = below;
		for (int down = 0; down < CHECKED_BELOW && !built; down++) {
			built = !natural(level.getBlockState(p.move(0, -1, 0)));
		}
		return new Column(true, ground, Math.max(ground, water), built, wooded, snowy, top);
	}
}
