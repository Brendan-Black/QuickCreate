package black.quickcreate;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;

/**
 * The players argument of the /qc commands: Minecraft's own, to the players' games too, but anyone who may use /qc may
 * write {@code @a} or {@code @s} in it. Minecraft would ask for an operator, which a single-player world's owner needn't be.
 */
final class PlayersArgument extends ArgumentCommandNode<CommandSourceStack, EntitySelector> {
	private static final String NAME = "players";

	/** @param command what the players are for, when they're the last thing typed */
	PlayersArgument(Command<CommandSourceStack> command) {
		super(NAME, EntityArgument.players(), command, _ -> true, null, null, false, null);
	}

	@Override
	public void parse(StringReader reader, CommandContextBuilder<CommandSourceStack> context) throws CommandSyntaxException {
		int start = reader.getCursor();
		// Read without saying who's asking, so without asking whether they're an operator.
		EntitySelector players = getType().parse(reader);
		ParsedArgument<CommandSourceStack, EntitySelector> read = new ParsedArgument<>(start, reader.getCursor(), players);
		context.withArgument(NAME, read);
		context.withNode(this, read.getRange());
	}

	/** The players {@code c}'s argument names. */
	static Collection<ServerPlayer> of(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		Collection<ServerPlayer> players = c.getArgument(NAME, EntitySelector.class)
			.findPlayers(c.getSource().withPermission(LevelBasedPermissionSet.GAMEMASTER));
		if (players.isEmpty()) {
			throw EntityArgument.NO_PLAYERS_FOUND.create();
		}
		return players;
	}
}
