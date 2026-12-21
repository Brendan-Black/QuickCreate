package black.quickcreate;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The /qc commands, for operators and a single-player world's owner ({@link Access}):
 *
 * <pre>
 * /qc spawn &lt;mob&gt; [count] [players]               a crowd around each player
 * /qc fountain &lt;mob&gt; [count] [players]            one a tick, thrown up from above each player
 * /qc pets cats|dogs [count] [players] [babies]   tamed to each player, immortal, every coat
 * /qc immortal [players]
 * /qc heal [players]
 * /qc tree [pos]                                  the monstrous tree, ahead of you or at pos
 * /qc build palace|cherry_house|mansion [pos]     a blueprint, ahead of you or centred on pos
 * /qc village [plains|desert|savanna|snowy|taiga]   a village around you, of the kind that suits the biome by default
 * /qc undo                                        takes back the newest of the last 5 trees, builds and villages
 * </pre>
 *
 * Players default to whoever runs the command.
 */
final class QcCommands {
	private static final String MOB = "mob", COUNT = "count", KIND = "kind", POS = "pos", BABIES = "babies", BLUEPRINT = "blueprint";
	/** How far ahead of a player /qc tree plants the tree: clear of the trunk and the roots. */
	static final int TREE_AHEAD = 24;

	/** The commands under /qc, by the word a player types. */
	enum Subcommand {
		SPAWN, FOUNTAIN, PETS, IMMORTAL, HEAL, TREE, BUILD, VILLAGE, UNDO;

		String word() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private QcCommands() {}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context, Access access) {
		dispatcher.register(Commands.literal(CommandInstall.ROOT)
			.requires(access::allows)
			.then(Commands.literal(Subcommand.SPAWN.word()).then(mobCount(context, QcCommands::spawn)))
			.then(Commands.literal(Subcommand.FOUNTAIN.word()).then(mobCount(context, QcCommands::fountain)))
			.then(Commands.literal(Subcommand.PETS.word()).then(Commands.argument(KIND, StringArgumentType.word())
				.suggests((_, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Pets.Kind.values()).map(Pets.Kind::word).toList(), b))
				.executes(c -> pets(c, 10, self(c), false))
				.then(Commands.argument(COUNT, IntegerArgumentType.integer(1, Layout.MAX_COUNT))
					.executes(c -> pets(c, count(c), self(c), false))
					.then(Commands.literal(BABIES).executes(c -> pets(c, count(c), self(c), true)))
					.then(playersThenBabies()))))
			.then(playersOnly(Subcommand.IMMORTAL, Buffs::immortal, "immortal for good (the void and /kill still kill)"))
			.then(playersOnly(Subcommand.HEAL, Buffs::heal, "healed and fed"))
			.then(Commands.literal(Subcommand.TREE.word())
				.executes(QcCommands::treeAhead)
				.then(Commands.argument(POS, BlockPosArgument.blockPos())
					.executes(c -> tree(c, c.getSource().getLevel(), BlockPosArgument.getLoadedBlockPos(c, POS)))))
			.then(Commands.literal(Subcommand.BUILD.word()).then(Commands.argument(BLUEPRINT, StringArgumentType.word())
				.suggests((_, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Blueprint.values()).map(Blueprint::word).toList(), b))
				.executes(QcCommands::buildAhead)
				.then(Commands.argument(POS, BlockPosArgument.blockPos())
					.executes(c -> build(c, c.getSource().getLevel(), BlockPosArgument.getBlockPos(c, POS), blueprint(c))))))
			.then(Commands.literal(Subcommand.VILLAGE.word())
				.executes(c -> village(c, VillagePlan.suiting(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()))))
				.then(Commands.argument(KIND, StringArgumentType.word())
					.suggests((_, b) -> SharedSuggestionProvider.suggest(VillageKind.words(), b))
					.executes(c -> village(c, villageKind(c)))))
			.then(Commands.literal(Subcommand.UNDO.word()).executes(QcCommands::undo)));
	}

	private static Blueprint blueprint(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		String typed = StringArgumentType.getString(c, BLUEPRINT);
		return Blueprint.named(typed).orElseThrow(() -> refuse("there's no blueprint called " + typed));
	}

	/** A blueprint built ahead of whoever runs the command, its middle on the ground there. */
	private static int buildAhead(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		Blueprint b = blueprint(c);
		Plan plan = b.plan();
		ServerPlayer p = c.getSource().getPlayerOrException();
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
		ServerLevel level = p.level();
		BlockPos middle = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
			BlockPos.containing(p.getX() + look.x * plan.ahead(), p.getY(), p.getZ() + look.z * plan.ahead()));
		return start(c, level, middle.offset(-plan.centreX(), 0, -plan.centreZ()), b, plan);
	}

	/** A blueprint with its middle at {@code middle}. */
	private static int build(CommandContext<CommandSourceStack> c, ServerLevel level, BlockPos middle, Blueprint b) {
		Plan plan = b.plan();
		return start(c, level, middle.offset(-plan.centreX(), 0, -plan.centreZ()), b, plan);
	}

	private static int start(CommandContext<CommandSourceStack> c, ServerLevel level, BlockPos corner, Blueprint b, Plan plan) {
		String name = b.word().replace('_', ' ');
		Change change = new Change(name, level, corner);
		PlanRunner.start(name, plan, level, corner, c.getSource(), change);
		Undo.remember(change);
		long seconds = Math.round(plan.commands() / (double) PlanRunner.PER_TICK / 20 + 2);
		c.getSource().sendSuccess(() -> Component.literal("Building the " + name + " at " + corner.toShortString() + ", about " + seconds + " seconds"), true);
		return 1;
	}

	/** The monstrous tree on the ground {@link #TREE_AHEAD} blocks in front of whoever runs the command. */
	private static int treeAhead(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
		BlockPos ahead = BlockPos.containing(p.getX() + look.x * TREE_AHEAD, p.getY(), p.getZ() + look.z * TREE_AHEAD);
		ServerLevel level = p.level();
		return tree(c, level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ahead));
	}

	private static int tree(CommandContext<CommandSourceStack> c, ServerLevel level, BlockPos foot) {
		List<Tree.Placement> placements = Tree.grow(level.getRandom().nextLong());
		Change change = new Change("monstrous tree", level, foot);
		Builder.start(level, foot, placements, change);
		Undo.remember(change);
		c.getSource().sendSuccess(() -> Component.literal("A monstrous tree is growing at " + foot.toShortString() + " (" + placements.size() + " blocks)"),
			true);
		return 1;
	}

	private static VillageKind villageKind(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		String typed = StringArgumentType.getString(c, KIND);
		return VillageKind.named(typed).orElseThrow(() -> refuse("villages are " + String.join(", ", VillageKind.words()) + ", not " + typed));
	}

	/** A village around where the command is run, on the land as it is; refused, saying why, if there's no room for one. */
	private static int village(CommandContext<CommandSourceStack> c, VillageKind kind) throws CommandSyntaxException {
		ServerLevel level = c.getSource().getLevel();
		BlockPos middle = BlockPos.containing(c.getSource().getPosition());
		try {
			Villages.Begun village = Villages.begin(level, middle, kind, c.getSource());
			Undo.remember(village.change());
			c.getSource().sendSuccess(() -> Component.literal("Building " + village.change().what() + ", with " + village.plan().holds()), true);
		} catch (VillagePlan.NoRoom e) {
			throw refuse(e.why());
		}
		return 1;
	}

	/**
	 * Takes back the newest tree or build QuickCreate remembers, stopping it first if it's still going. Done at once when
	 * its chunks are loaded and it's small enough; else the player hears when it's done.
	 */
	private static int undo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		Change change = Undo.takeNewest().orElseThrow(() -> refuse("there's nothing to undo: QuickCreate remembers the last " + Undo.REMEMBERED
			+ " trees, builds and villages, until the server restarts"));
		if (Undo.start(change, c.getSource())) {
			c.getSource().sendSuccess(() -> Component.literal("Undoing " + change.what() + " (" + change.blocks() + " blocks to put back)"), true);
		}
		return 1;
	}

	/** Whose the pets are, and "babies" after them. */
	private static PlayersArgument playersThenBabies() {
		PlayersArgument players = new PlayersArgument(c -> pets(c, count(c), PlayersArgument.of(c), false));
		players.addChild(Commands.literal(BABIES).executes(c -> pets(c, count(c), PlayersArgument.of(c), true)).build());
		return players;
	}

	/** What a mob command does with its mob, count and players. */
	@FunctionalInterface
	private interface MobAction {
		int run(CommandContext<CommandSourceStack> c, EntityType<?> type, int count, Collection<ServerPlayer> players) throws CommandSyntaxException;
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> mobCount(CommandBuildContext context, MobAction action) {
		return Commands.argument(MOB, ResourceArgument.resource(context, Registries.ENTITY_TYPE))
			.executes(c -> action.run(c, mob(c), 1, self(c)))
			.then(Commands.argument(COUNT, IntegerArgumentType.integer(1, Layout.MAX_COUNT))
				.executes(c -> action.run(c, mob(c), count(c), self(c)))
				.then(new PlayersArgument(c -> action.run(c, mob(c), count(c), PlayersArgument.of(c)))));
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> playersOnly(Subcommand name, Consumer<ServerPlayer> buff,
		String done) {
		return Commands.literal(name.word())
			.executes(c -> buff(c, self(c), buff, done))
			.then(new PlayersArgument(c -> buff(c, PlayersArgument.of(c), buff, done)));
	}

	private static int spawn(CommandContext<CommandSourceStack> c, EntityType<?> type, int count, Collection<ServerPlayer> players)
		throws CommandSyntaxException {
		allowed(count, players.size());
		int made = 0;
		for (ServerPlayer p : players) {
			made += Spawner.crowd(p.level(), type, p.position(), count);
		}
		int total = made;
		c.getSource().sendSuccess(() -> Component.literal("Spawned " + total + " " + name(type) + " around " + who(players)), true);
		return total;
	}

	private static int fountain(CommandContext<CommandSourceStack> c, EntityType<?> type, int count, Collection<ServerPlayer> players)
		throws CommandSyntaxException {
		allowed(count, players.size());
		for (ServerPlayer p : players) {
			ServerLevel level = p.level();
			Spawner.fountain(level, p, _ -> Spawner.one(level, type, p.blockPosition()), count);
		}
		c.getSource().sendSuccess(() -> Component.literal("A fountain of " + count + " " + name(type) + " over " + who(players)), true);
		return count * players.size();
	}

	private static int pets(CommandContext<CommandSourceStack> c, int count, Collection<ServerPlayer> players, boolean babies) throws CommandSyntaxException {
		String typed = StringArgumentType.getString(c, KIND);
		Pets.Kind kind = Pets.Kind.named(typed).orElseThrow(() -> refuse("pets are cats or dogs, not " + typed));
		allowed(count, players.size());
		for (ServerPlayer p : players) {
			ServerLevel level = p.level();
			Spawner.fountain(level, p, n -> Pets.make(level, kind, p, babies, n, level.getRandom()), count);
		}
		String what = count + " " + (babies ? kind.babies() : kind.word());
		c.getSource().sendSuccess(() -> Component.literal("A fountain of " + what + ", tamed and immortal, for " + who(players)), true);
		return count * players.size();
	}

	private static int buff(CommandContext<CommandSourceStack> c, Collection<ServerPlayer> players, Consumer<ServerPlayer> buff, String done) {
		players.forEach(buff);
		c.getSource().sendSuccess(() -> Component.literal(who(players) + ": " + done), true);
		return players.size();
	}

	private static EntityType<?> mob(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		return ResourceArgument.getSummonableEntityType(c, MOB).value();
	}

	private static int count(CommandContext<CommandSourceStack> c) {
		return IntegerArgumentType.getInteger(c, COUNT);
	}

	private static Collection<ServerPlayer> self(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		return List.of(c.getSource().getPlayerOrException());
	}

	private static void allowed(int count, int players) throws CommandSyntaxException {
		var refusal = Layout.refusal(count, players);
		if (refusal.isPresent()) {
			throw refuse(refusal.get());
		}
	}

	private static CommandSyntaxException refuse(String why) {
		return new SimpleCommandExceptionType(Component.literal(why)).create();
	}

	private static String name(EntityType<?> type) {
		return type.getDescription().getString();
	}

	private static String who(Collection<ServerPlayer> players) {
		return players.size() == 1 ? players.iterator().next().getName().getString() : players.size() + " players";
	}
}
