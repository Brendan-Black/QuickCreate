package black.quickcreate;

import black.graft.ContentName;
import black.graft.Setup;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * QuickCreate's game tests, run in a real world by {@code gradle gameTest}. Each has its test instance in
 * {@code data/quickcreate/test_instance/}.
 */
final class QuickCreateTests {
	private static final BlockPos SPOT = new BlockPos(0, 1, 0);
	/** The tag on the pigs of the fountain that works, in job_that_throws_is_dropped. */
	private static final String SURVIVOR = "quickcreate_test_survivor";

	private QuickCreateTests() {}

	static void declare(Setup setup) {
		// The server starting put /qc in; putting it in again changes nothing.
		setup.gameTest(new ContentName("commands_installed"), helper -> {
			var server = helper.getLevel().getServer();
			CommandInstall.ensure(server);
			var qc = server.getCommands().getDispatcher().getRoot().getChild(CommandInstall.ROOT);
			helper.assertTrue(qc != null, "/qc is a command");
			for (QcCommands.Subcommand sub : QcCommands.Subcommand.values()) {
				helper.assertTrue(qc != null && qc.getChild(sub.word()) != null, "/qc " + sub.word() + " is a command");
			}
			// Players' games are sent the commands, and refuse to join if there's an argument type in them they don't know.
			CommandNode<CommandSourceStack> players = new PlayersArgument(_ -> 1).createBuilder().build();
			helper.assertTrue(players instanceof ArgumentCommandNode<?, ?> a && ArgumentTypeInfos.isClassRecognized(a.getType().getClass()),
				"the players argument is one that players' games know");
			helper.assertFalse(CommandInstall.ensure(server), "a second install adds nothing");
			helper.succeed();
		});

		// A single-player world's owner has /qc without being an operator, @s and all. Anyone else who isn't one doesn't, and on
		// a dedicated server not even they would.
		setup.gameTest(new ContentName("owner_needs_no_operator"), helper -> {
			MinecraftServer server = helper.getLevel().getServer();
			ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
			player.setHealth(1f);
			CommandSourceStack source = player.createCommandSourceStack().withSuppressedOutput();
			String heal = "qc heal", healSelf = "qc heal @s";
			helper.assertFalse(Commands.<CommandSourceStack>hasPermission(Commands.LEVEL_GAMEMASTERS).test(source), "the player is no operator");

			CommandDispatcher<CommandSourceStack> owned = commands(server, new Access(_ -> false, (_, p) -> p == player));
			helper.assertTrue(owned.getRoot().getChild(CommandInstall.ROOT).canUse(source), "the owner is shown /qc");
			helper.assertTrue(runs(owned, heal, source), "and it runs for them");
			helper.assertValueEqual(player.getMaxHealth(), player.getHealth(), "health after /qc heal");
			helper.assertTrue(runs(owned, healSelf, source), "and takes @s");

			for (Access refused : List.of(new Access(_ -> false, (_, _) -> false), new Access(_ -> true, (_, p) -> p == player), Access.vanilla())) {
				CommandDispatcher<CommandSourceStack> commands = commands(server, refused);
				helper.assertFalse(commands.getRoot().getChild(CommandInstall.ROOT).canUse(source),
					"a guest, or a player on a dedicated server, isn't shown it");
				helper.assertFalse(runs(commands, heal, source), "and it doesn't run");
				helper.assertTrue(runs(commands, healSelf, source.withPermission(LevelBasedPermissionSet.GAMEMASTER)), "until they're an operator");
			}
			helper.succeed();
		});

		// A crowd is exactly the count asked for, all in places of their own. A crowd's edge can be in a chunk whose mobs
		// are still loading, so the count is checked until they're all there; the other tests' pigs are tagged, and left out.
		setup.gameTest(new ContentName("crowd_count"), helper -> {
			ServerLevel level = helper.getLevel();
			Vec3 centre = Vec3.atBottomCenterOf(helper.absolutePos(SPOT));
			int made = Spawner.crowd(level, EntityTypes.PIG, centre, 12);
			helper.assertValueEqual(12, made, "pigs made");
			helper.succeedWhen(() -> {
				List<Pig> pigs = level.getEntitiesOfClass(Pig.class, new AABB(centre, centre).inflate(16), p -> p.entityTags().isEmpty());
				helper.assertValueEqual(12, pigs.size(), "pigs around the spot");
			});
		});

		// Pets: tamed to their owner, immortal, babies that stay babies, and no two of eleven cats alike.
		setup.gameTest(new ContentName("pets_tamed_varied"), helper -> {
			ServerLevel level = helper.getLevel();
			Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
			Set<String> coats = new HashSet<>();
			for (int n = 0; n < 11; n++) {
				TamableAnimal pet = Pets.make(level, Pets.Kind.CATS, owner, true, n, level.getRandom());
				helper.assertTrue(pet.isTame() && pet.isOwnedBy(owner), "a pet is tamed to its owner");
				helper.assertTrue(pet.isInvulnerable(), "a pet is immortal");
				helper.assertTrue(pet.isBaby() && pet.isAgeLocked(), "a baby stays a baby");
				coats.add(((Cat) pet).getVariant().getRegisteredName());
			}
			helper.assertValueEqual(11, coats.size(), "different coats for eleven cats");
			helper.succeed();
		});

		// A fountain makes one a tick until it has made them all, then stops.
		setup.gameTest(new ContentName("fountain_one_a_tick"), helper -> {
			ServerLevel level = helper.getLevel();
			Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
			owner.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(SPOT)));
			Spawner.fountain(level, owner, n -> Pets.make(level, Pets.Kind.DOGS, owner, false, n, level.getRandom()), 5);
			helper.succeedWhen(() -> {
				var dogs = level.getEntitiesOfClass(TamableAnimal.class, owner.getBoundingBox().inflate(32), p -> p.isOwnedBy(owner));
				helper.assertValueEqual(5, dogs.size(), "dogs from the fountain");
				helper.assertValueEqual(0, Spawner.running(), "fountains still running");
			});
		});

		// A job that throws is stopped, and logged, and the server and the other jobs carry on: a fountain whose mob can't
		// be made stops on its first, and the fountain beside it makes all three of its pigs.
		setup.gameTest(new ContentName("job_that_throws_is_dropped"), helper -> {
			ServerLevel level = helper.getLevel();
			Player owner = helper.makeMockPlayer(GameType.SURVIVAL);
			owner.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(SPOT)));
			int[] tries = new int[1];
			Spawner.fountain(level, owner, _ -> {
				tries[0]++;
				throw new IllegalStateException("a mob that can't be made, on purpose for QuickCreate's test");
			}, 5);
			Spawner.fountain(level, owner, _ -> {
				Entity pig = Spawner.one(level, EntityTypes.PIG, owner.blockPosition());
				pig.addTag(SURVIVOR);
				return pig;
			}, 3);
			helper.succeedWhen(() -> {
				var pigs = level.getEntitiesOfClass(Pig.class, owner.getBoundingBox().inflate(32), p -> p.entityTags().contains(SURVIVOR));
				helper.assertValueEqual(3, pigs.size(), "pigs from the fountain that works");
				helper.assertValueEqual(1, tries[0], "tries of the fountain that throws");
				helper.assertValueEqual(0, Spawner.running(), "fountains still running");
			});
		});

		// The builder places a tree's blocks a slice a tick and then stops. Only the heart of the trunk's foot, so the
		// test stays inside its own small patch of the test world.
		setup.gameTest(new ContentName("tree_builds"), helper -> {
			ServerLevel level = helper.getLevel();
			BlockPos foot = helper.absolutePos(SPOT);
			List<Tree.Placement> heart = Tree.grow(7).stream()
				.filter(p -> p.part() == Tree.Part.WOOD && Math.abs(p.x()) <= 1 && Math.abs(p.z()) <= 1 && p.y() >= 0 && p.y() <= 3)
				.toList();
			Change change = new Change("test tree", level, foot);
			Builder.start(level, foot, heart, change);
			helper.succeedWhen(() -> {
				helper.assertFalse(Builder.building(change), "the tree still growing");
				helper.assertBlockPresent(Blocks.DARK_OAK_WOOD, SPOT.above(2));
			});
		});

		// A blueprint's commands run at the corner it's sent to: a block from a relative setblock lands there, after the wait.
		setup.gameTest(new ContentName("blueprint_builds_there"), helper -> {
			ServerLevel level = helper.getLevel();
			String name = "test blueprint";
			Plan plan = Plan.parse(name, "# ahead 1\n# centre 0 0\n# wait 2\nsetblock ~0 ~1 ~0 minecraft:gold_block\n");
			BlockPos corner = helper.absolutePos(SPOT);
			Change change = new Change(name, level, corner);
			PlanRunner.start(name, plan, level, corner, quiet(level), change);
			helper.succeedWhen(() -> {
				helper.assertFalse(PlanRunner.building(change), "the blueprint still building");
				helper.assertBlockPresent(Blocks.GOLD_BLOCK, SPOT.above());
			});
		});

		// Undoing a tree puts back what its blocks replaced, a chest with its diamonds included, and nothing spills.
		setup.gameTest(new ContentName("undo_tree"), helper -> {
			ServerLevel level = helper.getLevel();
			BlockPos foot = helper.absolutePos(SPOT);
			helper.setBlock(SPOT, Blocks.STONE);
			chestOfDiamonds(helper, SPOT.above());
			Change change = new Change("test tree", level, foot);
			Builder.start(level, foot, List.of(new Tree.Placement(0, 0, 0, Tree.Part.WOOD), new Tree.Placement(0, 1, 0, Tree.Part.WOOD)), change);
			AABB around = new AABB(foot).inflate(4);
			helper.startSequence()
				.thenWaitUntil(() -> {
					helper.assertFalse(Builder.building(change), "the tree still growing");
					helper.assertBlockPresent(Blocks.DARK_OAK_WOOD, SPOT);
					helper.assertBlockPresent(Blocks.DARK_OAK_WOOD, SPOT.above());
					helper.assertValueEqual(0, level.getEntitiesOfClass(ItemEntity.class, around).size(), "items the tree spilled");
				})
				.thenExecute(() -> Undo.start(change, quiet(level)))
				.thenWaitUntil(() -> {
					helper.assertFalse(Undo.undoing(change), "still undoing");
					helper.assertBlockPresent(Blocks.STONE, SPOT);
					assertDiamonds(helper, SPOT.above());
					helper.assertValueEqual(0, level.getEntitiesOfClass(ItemEntity.class, around).size(), "items spilled");
				})
				.thenSucceed();
		});

		// Undoing a build puts back the blocks its commands replaced, a chest with its diamonds included, removes the mob it
		// summoned, and leaves the chunk it force-loaded as it found it, after the build and after the undo.
		setup.gameTest(new ContentName("undo_build"), helper -> {
			ServerLevel level = helper.getLevel();
			BlockPos corner = helper.absolutePos(SPOT);
			long chunk = ChunkPos.pack(corner);
			boolean forced = level.getForceLoadedChunks().contains(chunk);
			helper.setBlock(SPOT, Blocks.STONE);
			chestOfDiamonds(helper, SPOT.above());
			Plan plan = Plan.parse("test", """
				# ahead 1
				# centre 0 0
				forceload add ~0 ~0
				setblock ~0 ~0 ~0 minecraft:gold_block
				fill ~0 ~1 ~0 ~0 ~1 ~0 minecraft:glass
				summon minecraft:pig ~0.5 ~2 ~0.5 {NoAI:1b}
				forceload remove ~0 ~0
				""");
			String name = "test build";
			Change change = new Change(name, level, corner);
			PlanRunner.start(name, plan, level, corner, quiet(level), change);
			AABB around = new AABB(corner).inflate(4);
			helper.startSequence()
				.thenWaitUntil(() -> {
					helper.assertFalse(PlanRunner.building(change), "still building");
					helper.assertBlockPresent(Blocks.GOLD_BLOCK, SPOT);
					helper.assertBlockPresent(Blocks.GLASS, SPOT.above());
					helper.assertValueEqual(1, level.getEntitiesOfClass(Pig.class, around, p -> p.entityTags().contains(Change.TAG)).size(), "pigs it tagged");
					helper.assertValueEqual(forced, level.getForceLoadedChunks().contains(chunk), "the chunk forced after the build");
				})
				.thenExecute(() -> Undo.start(change, quiet(level)))
				.thenWaitUntil(() -> {
					helper.assertFalse(Undo.undoing(change), "still undoing");
					helper.assertBlockPresent(Blocks.STONE, SPOT);
					assertDiamonds(helper, SPOT.above());
					helper.assertValueEqual(0, level.getEntitiesOfClass(Pig.class, around, p -> p.entityTags().contains(Change.TAG)).size(),
						"pigs after the undo");
					helper.assertValueEqual(0, level.getEntitiesOfClass(ItemEntity.class, around).size(), "items spilled");
					helper.assertValueEqual(forced, level.getForceLoadedChunks().contains(chunk), "the chunk forced after the undo");
				})
				.thenSucceed();
		});

		// Immortal: Resistance V for good, and the rest of the set.
		setup.gameTest(new ContentName("immortal_buffs"), helper -> {
			Player player = helper.makeMockPlayer(GameType.SURVIVAL);
			Buffs.immortal(player);
			MobEffectInstance resistance = player.getEffect(MobEffects.RESISTANCE);
			helper.assertTrue(resistance != null && resistance.getAmplifier() == 4 && resistance.isInfiniteDuration(), "Resistance V, forever");
			helper.assertTrue(player.hasEffect(MobEffects.FIRE_RESISTANCE) && player.hasEffect(MobEffects.REGENERATION), "fire resistance and regeneration");
			player.setHealth(1f);
			Buffs.heal(player);
			helper.assertValueEqual(player.getMaxHealth(), player.getHealth(), "health after a heal");
			helper.succeed();
		});
	}

	/** /qc on its own, for whoever {@code access} allows. */
	private static CommandDispatcher<CommandSourceStack> commands(MinecraftServer server, Access access) {
		CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
		QcCommands.register(dispatcher, Commands.createValidationContext(server.registryAccess()), access);
		return dispatcher;
	}

	/** Whether {@code command} runs for {@code source}, rather than being refused. */
	private static boolean runs(CommandDispatcher<CommandSourceStack> dispatcher, String command, CommandSourceStack source) {
		try {
			return dispatcher.execute(command, source) > 0;
		} catch (CommandSyntaxException e) {
			return false;
		}
	}

	/** A command source that keeps quiet, for whoever asked for a test's build. */
	private static CommandSourceStack quiet(ServerLevel level) {
		return level.getServer().createCommandSourceStack().withSuppressedOutput();
	}

	private static void chestOfDiamonds(GameTestHelper helper, BlockPos pos) {
		helper.setBlock(pos, Blocks.CHEST);
		helper.getBlockEntity(pos, ChestBlockEntity.class).setItem(0, new ItemStack(Items.DIAMOND, 3));
	}

	private static void assertDiamonds(GameTestHelper helper, BlockPos pos) {
		helper.assertBlockPresent(Blocks.CHEST, pos);
		ItemStack first = helper.getBlockEntity(pos, ChestBlockEntity.class).getItem(0);
		helper.assertTrue(first.is(Items.DIAMOND) && first.getCount() == 3, "the chest's three diamonds are back, not " + first);
	}
}
