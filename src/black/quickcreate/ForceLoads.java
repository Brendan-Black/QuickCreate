package black.quickcreate;

import black.graft.Nullable;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Force-loads chunks for builds and undos, and lets them go: when the job is done, when it's stopped, when the server
 * stops, and, for chunks a server that died mid-build left forced, when the server starts again. Which chunks are
 * QuickCreate's is kept in {@link ChunkLedger}, and in the world's {@code quickcreate/force-loaded.txt}; chunks players
 * force-loaded themselves are never touched.
 */
final class ForceLoads {
	private static final String FOLDER = "quickcreate", FILE = "force-loaded.txt";

	private static final ChunkLedger ledger = new ChunkLedger();
	/** The server whose leftovers have been let go of. */
	private static @Nullable MinecraftServer checked;

	private ForceLoads() {}

	/** Force-loads, for {@code holder}, every chunk under the columns from block x, z to block x, z. */
	static void hold(Object holder, ServerLevel level, int minX, int minZ, int maxX, int maxZ) {
		LongSet chunks = new LongOpenHashSet();
		for (int x = Math.min(minX, maxX) >> 4; x <= Math.max(minX, maxX) >> 4; x++) {
			for (int z = Math.min(minZ, maxZ) >> 4; z <= Math.max(minZ, maxZ) >> 4; z++) {
				chunks.add(ChunkPos.pack(x, z));
			}
		}
		hold(holder, level, chunks);
	}

	/** Force-loads {@code chunks}, packed as {@link ChunkPos#pack} packs them, for {@code holder}. */
	static void hold(Object holder, ServerLevel level, LongSet chunks) {
		String dimension = level.dimension().identifier().toString();
		boolean changed = false;
		for (LongIterator it = chunks.iterator(); it.hasNext();) {
			long c = it.nextLong();
			int x = ChunkPos.getX(c), z = ChunkPos.getZ(c);
			if (ledger.hold(holder, new ChunkLedger.Chunk(dimension, x, z), level.getForceLoadedChunks().contains(c))) {
				level.setChunkForced(x, z, true);
				changed = true;
			}
		}
		if (changed) {
			save(level.getServer());
		}
	}

	/** Lets go of whatever {@code holder} held, unforcing the chunks nothing else of QuickCreate's holds. */
	static void release(Object holder, MinecraftServer server) {
		List<ChunkLedger.Chunk> free = ledger.release(holder);
		if (!free.isEmpty()) {
			unforce(server, free);
			save(server);
		}
	}

	/** Lets go of every chunk QuickCreate forced, as the server stops, so none is saved forced with the world. */
	static void releaseAll(MinecraftServer server) {
		unforce(server, ledger.releaseAll());
		save(server);
		checked = null;
	}

	/**
	 * Lets go of the chunks QuickCreate left forced last time the server ran, if it didn't stop cleanly. Does it once for
	 * each server; call it each tick, once the worlds are loaded.
	 */
	static void clearLeftovers(MinecraftServer server) {
		if (checked == server) {
			return;
		}
		checked = server;
		Path file = file(server);
		if (!Files.exists(file)) {
			return;
		}
		Set<ChunkLedger.Chunk> recorded;
		try {
			recorded = ChunkLedger.read(Files.readString(file));
		} catch (IOException e) {
			Log.warn("Couldn't read which chunks QuickCreate left force-loaded, from " + file + "; they stay as they are", e);
			return;
		}
		List<ChunkLedger.Chunk> left = recorded.stream().filter(c -> !ledger.holds(c)).toList();
		unforce(server, left);
		save(server);
		if (!left.isEmpty()) {
			Log.info("Stopped force-loading " + left.size() + " chunks a build or undo was using when the server last stopped");
		}
	}

	private static void unforce(MinecraftServer server, Collection<ChunkLedger.Chunk> chunks) {
		for (ChunkLedger.Chunk c : chunks) {
			ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(c.dimension())));
			// A dimension that's gone (a datapack's, removed) has nothing left to unforce.
			if (level != null) {
				level.setChunkForced(c.x(), c.z(), false);
			}
		}
	}

	/** Writes the ledger to the world, or removes the file when QuickCreate holds no chunks. */
	private static void save(MinecraftServer server) {
		Path file = file(server);
		try {
			if (ledger.chunks().isEmpty()) {
				Files.deleteIfExists(file);
				return;
			}
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(FILE + ".tmp");
			Files.writeString(temporary, ChunkLedger.write(ledger.chunks()));
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			// The chunks are still let go of when the server stops; only a crash before then would leave them forced.
			Log.warn("Couldn't save which chunks QuickCreate force-loaded, to " + file, e);
		}
	}

	private static Path file(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(FOLDER).resolve(FILE);
	}
}
