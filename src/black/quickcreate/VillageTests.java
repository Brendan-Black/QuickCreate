package black.quickcreate;

import black.graft.ContentName;
import black.graft.Nullable;
import black.graft.Setup;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The game tests of /qc village. Each has land of its own, far from the other tests and from each other's, loaded for the
 * test; test instances are in {@code data/quickcreate/test_instance/}.
 */
final class VillageTests {
	/** How far from its middle a test's land goes, in blocks, and how high above its ground. */
	private static final int REACH = 128, HIGH = 48;
	/** How far apart the tests' lands are, and how far the first is from the other tests. */
	private static final int APART = 1024;

	private VillageTests() {}

	static void declare(Setup setup) {
		// The command, as another mod runs it: a village with its bell, beds and villagers, and /qc undo leaves no trace.
		setup.gameTest(new ContentName("village_command_undo"), helper -> {
			Ground g = new Ground(helper, 1);
			BlockState[][] before = new BlockState[1][];
			helper.startSequence()
				.thenWaitUntil(g::assertLoaded)
				.thenExecute(g.checked(() -> {
					before[0] = g.picture();
					helper.assertTrue(g.run("qc village"), "/qc village succeeds");
				}))
				.thenWaitUntil(g.unlessFailed(() -> helper.assertFalse(Villages.building(g.newest()), "the village still building")))
				.thenExecute(g.checked(() -> {
					g.assertVillage();
					helper.assertTrue(g.run("qc undo"), "/qc undo succeeds");
				}))
				.thenWaitUntil(g.unlessFailed(() -> helper.assertFalse(Undo.undoing(g.newest()), "still undoing")))
				.thenExecute(g.checked(() -> {
					g.assertSame(before[0], g.picture(), "the land after the undo");
					helper.assertValueEqual(0, g.brought().size(), "the village's mobs after the undo");
					g.letGo();
				}))
				.thenSucceed();
		});

		// Every kind builds on a wooded slope with steps, on ground that Minecraft's generator knows nothing of: no house
		// floats, and a hut in the middle of it all, with its chest, is left as it was.
		int place = 2;
		for (VillageKind kind : VillageKind.values()) {
			int n = place++;
			setup.gameTest(new ContentName("village_" + kind.word() + "_on_slope"), helper -> {
				Ground g = new Ground(helper, n);
				BlockPos[] hut = new BlockPos[1];
				Villages.Begun[] village = new Villages.Begun[1];
				BlockState[][] before = new BlockState[2][];
				helper.startSequence()
					.thenWaitUntil(g::assertLoaded)
					.thenExecute(g.checked(() -> {
						g.slope(kind == VillageKind.DESERT ? Blocks.SAND : Blocks.GRASS_BLOCK);
						hut[0] = g.hut(30, 8);
						before[0] = g.picture();
						before[1] = g.picture(hut[0], 2);
						village[0] = g.begin(kind);
					}))
					.thenWaitUntil(g.unlessFailed(() -> helper.assertFalse(Villages.building(village[0].change()), "the village still building")))
					.thenExecute(g.checked(() -> {
						g.assertVillage();
						g.assertFounded(village[0].plan());
						g.assertSame(before[1], g.picture(hut[0], 2), "the hut");
						Undo.start(village[0].change(), g.source());
					}))
					.thenWaitUntil(g.unlessFailed(() -> helper.assertFalse(Undo.undoing(village[0].change()), "still undoing")))
					.thenExecute(g.checked(() -> {
						g.assertSame(before[0], g.picture(), "the land after the undo");
						helper.assertValueEqual(0, g.brought().size(), "the village's mobs after the undo");
						g.letGo();
					}))
					.thenSucceed();
			});
		}

		// A kind there isn't, land that isn't loaded, and a lake: each fails, and nothing is built.
		int lake = place;
		setup.gameTest(new ContentName("village_refused"), helper -> {
			Ground g = new Ground(helper, lake);
			BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(0, 0, APART * 4);
			helper.assertValueEqual(VillagePlan.Obstacle.UNLOADED.why, g.refusal(VillageKind.PLAINS, far), "why there's none on land that isn't loaded");
			helper.startSequence()
				.thenWaitUntil(g::assertLoaded)
				.thenExecute(g.checked(() -> {
					helper.assertFalse(g.run("qc village swamp"), "a village of a kind there isn't");
					g.lake();
					BlockState[] before = g.picture();
					helper.assertFalse(g.run("qc village plains"), "a village on a lake");
					helper.assertValueEqual(VillagePlan.Obstacle.WATER.why, g.refusal(VillageKind.PLAINS, g.middle), "why there's none on a lake");
					g.assertSame(before, g.picture(), "the lake");
					g.letGo();
				}))
				.thenSucceed();
		});
	}

	/** A test's own land. */
	private static final class Ground {
		private final GameTestHelper helper;
		private final ServerLevel level;
		private BlockPos middle;
		private @Nullable Change newest;
		private @Nullable GameTestAssertException failure;

		Ground(GameTestHelper helper, int n) {
			this.helper = helper;
			this.level = helper.getLevel();
			this.middle = helper.absolutePos(BlockPos.ZERO).offset(APART * n, 0, APART);
			chunks((x, z) -> level.setChunkForced(x, z, true));
		}

		/** A step of a test that, once one has failed, fails again as that did, as the game reports the last failure. */
		Runnable checked(Runnable step) {
			return () -> {
				try {
					if (failure == null) {
						step.run();
					}
				} catch (GameTestAssertException e) {
					failure = e;
				}
				if (failure != null) {
					throw failure;
				}
			};
		}

		/** A wait of a test, which fails as an earlier step did if one has. */
		Runnable unlessFailed(Runnable wait) {
			return () -> {
				if (failure != null) {
					throw failure;
				}
				wait.run();
			};
		}

		private interface ChunkUse {
			void at(int x, int z);
		}

		private void chunks(ChunkUse use) {
			for (int x = middle.getX() - REACH >> 4; x <= middle.getX() + REACH >> 4; x++) {
				for (int z = middle.getZ() - REACH >> 4; z <= middle.getZ() + REACH >> 4; z++) {
					use.at(x, z);
				}
			}
		}

		void assertLoaded() {
			chunks((x, z) -> helper.assertTrue(Land.loaded(level, x << 4, z << 4), "the test's land is loaded"));
			middle = level.getHeightmapPos(Heightmap.Types.OCEAN_FLOOR, middle);
		}

		void letGo() {
			chunks((x, z) -> level.setChunkForced(x, z, false));
		}

		CommandSourceStack source() {
			return level.getServer().createCommandSourceStack().withLevel(level).withPosition(Vec3.atBottomCenterOf(middle)).withSuppressedOutput();
		}

		/** Runs a command from the middle of the land, and returns whether it succeeded. */
		boolean run(String command) {
			boolean[] succeeded = new boolean[1];
			level.getServer().getCommands().performPrefixedCommand(source().withCallback((success, _) -> succeeded[0] = success), command);
			return succeeded[0];
		}

		/** The village this test's command started: only one test uses the command, so it's the newest there is. */
		Change newest() {
			if (newest == null) {
				newest = Undo.takeNewest().orElseThrow();
				Undo.remember(newest);
			}
			return newest;
		}

		Villages.Begun begin(VillageKind kind) {
			try {
				return Villages.begin(level, middle, kind, source());
			} catch (VillagePlan.NoRoom e) {
				throw helper.assertionException("there's room for a village, not: " + e.why());
			}
		}

		String refusal(VillageKind kind, BlockPos where) {
			try {
				return "none: " + Villages.begin(level, where, kind, source()).change().what();
			} catch (VillagePlan.NoRoom e) {
				return e.why();
			}
		}

		private void columns(Consumer<BlockPos> use) {
			BlockPos.betweenClosed(middle.offset(-REACH, 0, -REACH), middle.offset(REACH, 0, REACH)).forEach(use);
		}

		/** A slope that climbs 12 blocks across the land, stepped by twos in places, with an oak on it here and there. */
		void slope(Block top) {
			columns(at -> {
				int x = at.getX() - middle.getX() + REACH, z = at.getZ() - middle.getZ() + REACH;
				int height = x / 24 + z / 80 * 2;
				for (int y = 0; y < height; y++) {
					set(at.above(y), y == height - 1 ? top : Blocks.STONE);
				}
				if (x % 19 == 0 && z % 17 == 0) {
					for (BlockPos leaf : BlockPos.betweenClosed(at.offset(-2, height + 3, -2), at.offset(2, height + 5, 2))) {
						int away = Math.abs(leaf.getX() - at.getX()) + Math.abs(leaf.getZ() - at.getZ()) + Math.max(0, leaf.getY() - at.getY() - height - 4);
						set(leaf, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, Math.clamp(away, 1, LeavesBlock.DECAY_DISTANCE)));
					}
					set(at.above(height - 1), Blocks.DIRT);
					for (int y = 0; y < 5; y++) {
						set(at.above(height + y), Blocks.OAK_LOG);
					}
				}
			});
		}

		/** The land as a lake three deep. */
		void lake() {
			columns(at -> {
				for (int y = 1; y <= 3; y++) {
					set(at.below(y), Blocks.WATER);
				}
			});
		}

		private void set(BlockPos pos, Block block) {
			set(pos, block.defaultBlockState());
		}

		private void set(BlockPos pos, BlockState state) {
			level.setBlock(pos, state, Change.FLAGS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_ON_PLACE);
		}

		/** A little hut of planks with a chest of diamonds in it. */
		BlockPos hut(int dx, int dz) {
			BlockPos foot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.offset(dx, 0, dz));
			for (BlockPos p : BlockPos.betweenClosed(foot.offset(-2, -1, -2), foot.offset(2, 3, 2))) {
				boolean inside =
					Math.abs(p.getX() - foot.getX()) < 2 && Math.abs(p.getZ() - foot.getZ()) < 2 && p.getY() >= foot.getY() && p.getY() < foot.getY() + 3;
				set(p, inside ? Blocks.AIR : Blocks.OAK_PLANKS);
			}
			set(foot, Blocks.CHEST);
			if (level.getBlockEntity(foot) instanceof ChestBlockEntity chest) {
				chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
			}
			return foot;
		}

		/** Every block of the land. */
		BlockState[] picture() {
			return picture(middle.offset(-REACH, -4, -REACH), middle.offset(REACH, HIGH, REACH));
		}

		BlockState[] picture(BlockPos centre, int around) {
			return picture(centre.offset(-around, -around, -around), centre.offset(around, around, around));
		}

		private BlockState[] picture(BlockPos from, BlockPos to) {
			List<BlockState> states = new ArrayList<>();
			BlockPos.betweenClosed(from, to).forEach(p -> states.add(level.getBlockState(p)));
			return states.toArray(BlockState[]::new);
		}

		void assertSame(BlockState[] before, BlockState[] after, String what) {
			List<String> changed = new ArrayList<>();
			for (int i = 0; i < before.length; i++) {
				if (before[i] != after[i]) {
					changed.add(before[i] + " became " + after[i]);
				}
			}
			helper.assertTrue(changed.isEmpty(), what + " is as it was, but for " + changed.size() + ": " + changed.stream().limit(5).toList());
		}

		List<Entity> brought() {
			return level.getEntities((Entity) null, new AABB(middle).inflate(REACH, HIGH, REACH), e -> e.entityTags().contains(Change.TAG));
		}

		void assertVillage() {
			int beds = 0, bells = 0;
			for (BlockPos p : BlockPos.betweenClosed(middle.offset(-REACH, -4, -REACH), middle.offset(REACH, HIGH, REACH))) {
				BlockState state = level.getBlockState(p);
				beds += state.is(BlockTags.BEDS) ? 1 : 0;
				bells += state.is(Blocks.BELL) ? 1 : 0;
			}
			helper.assertTrue(beds >= 2 * VillagePlan.FEWEST_BEDS, "beds, not " + beds + " halves");
			helper.assertTrue(bells >= 1, "a bell");
			helper.assertTrue(brought().stream().filter(e -> e instanceof Villager).count() >= 2, "villagers");
		}

		/** Checks that no house hangs over a gap or is in a hillside, and that its doors can be walked through. */
		void assertFounded(VillagePlan plan) {
			Fit fit = Fit.of(level, plan);
			helper.assertTrue(fit.hanging().isEmpty(), "houses over a gap: " + fit.hanging());
			helper.assertTrue(fit.buried().isEmpty(), "houses with land in them: " + fit.buried());
			helper.assertTrue(fit.shut().size() <= fit.doors() / 5, fit.doors() + " doors, but shut in: " + fit.shut());
		}
	}

	/**
	 * How a village fits its land.
	 *
	 * @param hanging places with nothing under a house
	 * @param buried  places in a house with the hill still in them
	 * @param doors   how many doors to the outside there are
	 * @param shut    those that nobody can step out of
	 */
	record Fit(List<BlockPos> hanging, List<BlockPos> buried, int doors, List<BlockPos> shut) {
		static Fit of(ServerLevel level, VillagePlan plan) {
			List<BlockPos> hanging = new ArrayList<>(), buried = new ArrayList<>(), shut = new ArrayList<>();
			int doors = 0;
			for (long c : plan.underHouses) {
				int floor = plan.heights.getOrDefault(c, 0);
				BlockPos at = new BlockPos(Grading.x(c), floor, Grading.z(c));
				BlockState under = level.getBlockState(at.below(2));
				if (under.isAir()) {
					hanging.add(at.below(2));
				}
				if (level.getBlockState(at.above()) == plan.land.at(c).top() && plan.land.at(c).ground() > floor + 1) {
					buried.add(at.above());
				}
				for (int y = -1; y <= 2; y++) {
					BlockState door = level.getBlockState(at.above(y));
					if (door.is(BlockTags.DOORS) && door.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
						doors++;
						if (!open(level, at.above(y).relative(door.getValue(DoorBlock.FACING)))
							|| !open(level, at.above(y).relative(door.getValue(DoorBlock.FACING).getOpposite()))) {
							shut.add(at.above(y));
						}
					}
				}
			}
			return new Fit(hanging, buried, doors, shut);
		}

		/** Whether somebody in a doorway can step to {@code beside}: level, or a block up or down. */
		private static boolean open(ServerLevel level, BlockPos beside) {
			for (int y = -1; y <= 1; y++) {
				BlockPos feet = beside.above(y);
				if (free(level, feet) && free(level, feet.above()) && !free(level, feet.below())) {
					return true;
				}
			}
			return false;
		}

		private static boolean free(ServerLevel level, BlockPos pos) {
			return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
		}
	}
}
