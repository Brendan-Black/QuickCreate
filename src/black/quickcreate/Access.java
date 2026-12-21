package black.quickcreate;

import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Who may use /qc: operators, and in a single-player world its owner, cheats or no cheats. A guest in a
 * world opened to LAN isn't its owner, and a dedicated server has none, so there it's operators only. The player's own
 * permission level stays as it is.
 *
 * @param dedicated whether a server is a dedicated one
 * @param owner     whether a player owns the server's single-player world
 */
record Access(Predicate<MinecraftServer> dedicated, BiPredicate<MinecraftServer, ServerPlayer> owner) {
	/** As Minecraft has it. */
	static Access vanilla() {
		return new Access(MinecraftServer::isDedicatedServer, (server, player) -> server.isSingleplayerOwner(player.nameAndId()));
	}

	/** The rule itself, apart from Minecraft. */
	static final class Rule {
		private Rule() {}

		static boolean allows(boolean operator, boolean dedicated, boolean owner) {
			return operator || owner && !dedicated;
		}
	}

	/** Whether whoever {@code source} speaks for may use it. The console and command blocks count as operators. */
	boolean allows(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		// Without a player there may be no server either: a function's commands are read before there's one.
		return player == null ? operator(source)
			: Rule.allows(operator(source), dedicated.test(source.getServer()), owner.test(source.getServer(), player));
	}

	private static boolean operator(CommandSourceStack source) {
		return Commands.<CommandSourceStack>hasPermission(Commands.LEVEL_GAMEMASTERS).test(source);
	}
}
