package black.quickcreate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The chunks QuickCreate force-loaded, and which of its jobs need each, worked out apart from Minecraft. Only a chunk
 * that nobody had forced is QuickCreate's: one a player forced with /forceload is never noted, so never let go. A chunk
 * stays forced while any job holds it, so two builds side by side don't pull it from under each other.
 *
 * <p>Its chunks are kept in a small file in the world ({@link #write}, {@link #read}), so a server that stopped without
 * letting them go (a crash, a kill) can let them go when it starts again, and they aren't kept loaded for good.
 */
final class ChunkLedger {
	/** A chunk, by chunk coordinates, of a dimension such as minecraft:overworld. */
	record Chunk(String dimension, int x, int z) {}

	private static final String HEADER = "# Chunks QuickCreate force-loaded for a build or an undo; it lets them go when the server starts.\n";

	private final Map<Chunk, Set<Object>> holders = new LinkedHashMap<>();

	/**
	 * Notes that {@code holder} needs {@code chunk}.
	 *
	 * @param forced whether the chunk is force-loaded now, by anyone
	 * @return true if the caller is to force it now: nobody had
	 */
	boolean hold(Object holder, Chunk chunk, boolean forced) {
		Set<Object> h = holders.get(chunk);
		if (h != null) {
			h.add(holder);
			return false;
		}
		if (forced) {
			// A player's /forceload, or another mod's: not QuickCreate's to let go.
			return false;
		}
		Set<Object> only = Collections.newSetFromMap(new IdentityHashMap<>());
		only.add(holder);
		holders.put(chunk, only);
		return true;
	}

	/** Lets go of whatever {@code holder} held, and returns the chunks nobody holds now, for the caller to stop forcing. */
	List<Chunk> release(Object holder) {
		List<Chunk> free = new ArrayList<>();
		for (Iterator<Map.Entry<Chunk, Set<Object>>> it = holders.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Chunk, Set<Object>> e = it.next();
			if (e.getValue().remove(holder) && e.getValue().isEmpty()) {
				it.remove();
				free.add(e.getKey());
			}
		}
		return free;
	}

	/** Lets go of everything, and returns every chunk QuickCreate had forced. */
	List<Chunk> releaseAll() {
		List<Chunk> all = List.copyOf(holders.keySet());
		holders.clear();
		return all;
	}

	boolean holds(Chunk chunk) {
		return holders.containsKey(chunk);
	}

	/** The chunks QuickCreate has forced, in the order it forced them. */
	Set<Chunk> chunks() {
		return Collections.unmodifiableSet(holders.keySet());
	}

	/** The file's text: a comment, then a line for each chunk, "dimension x z". */
	static String write(Collection<Chunk> chunks) {
		StringBuilder out = new StringBuilder(HEADER);
		for (Chunk c : chunks) {
			out.append(c.dimension()).append(' ').append(c.x()).append(' ').append(c.z()).append('\n');
		}
		return out.toString();
	}

	/**
	 * Reads what {@link #write} wrote. Blank lines and lines starting with # are skipped.
	 *
	 * @throws IllegalArgumentException naming the line, if one isn't "dimension x z"
	 */
	static Set<Chunk> read(String text) {
		Set<Chunk> chunks = new LinkedHashSet<>();
		for (String raw : text.split("\n")) {
			String line = raw.strip();
			if (line.isEmpty() || line.startsWith("#")) {
				continue;
			}
			String[] w = line.split("\\s+");
			if (w.length != 3) {
				throw new IllegalArgumentException("not a chunk, 'dimension x z': " + line);
			}
			try {
				chunks.add(new Chunk(w[0], Integer.parseInt(w[1]), Integer.parseInt(w[2])));
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException("not a chunk, 'dimension x z': " + line, e);
			}
		}
		return chunks;
	}
}
