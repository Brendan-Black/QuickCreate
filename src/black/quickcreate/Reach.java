package black.quickcreate;

/**
 * What one of a blueprint's commands can change, relative to the blueprint's corner, read from the command itself: the
 * blocks a fill or setblock writes, the room a placed feature may grow into, where a summoned mob appears, the chunks a
 * forceload names. These are the only commands a blueprint may use, with relative (~) coordinates, so that everything
 * it does can be undone.
 *
 * @param kind what the command does
 * @param box  where, relative to the corner; for a forceload only its x and z matter
 */
record Reach(Kind kind, Box box) {
	/** What a command does. */
	enum Kind {
		/** fill, setblock: writes the blocks in its box. */
		BLOCKS,
		/** place feature: may write blocks anywhere in its box, and bring mobs (bees, with a nest). */
		GROWTH,
		/** summon: a mob, in its box. */
		MOBS,
		/** forceload add: force-loads the chunks under its box. */
		FORCELOAD_ADD,
		/** forceload remove: the build is done with its chunks. */
		FORCELOAD_REMOVE;

		boolean blocks() {
			return this == BLOCKS || this == GROWTH;
		}

		boolean mobs() {
			return this == MOBS || this == GROWTH;
		}
	}

	/** A box of blocks, corners included. */
	record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		static Box between(int[] a, int[] b) {
			return new Box(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2]));
		}

		/** The box around {@code p}: {@code sideways} each way in x and z, {@code down} below and {@code up} above. */
		static Box around(int[] p, int sideways, int down, int up) {
			return new Box(p[0] - sideways, p[1] - down, p[2] - sideways, p[0] + sideways, p[1] + up, p[2] + sideways);
		}

		/** Whether {@code other} stands within this box's columns, whatever its height. */
		boolean holdsColumns(Box other) {
			return minX <= other.minX && other.maxX <= maxX && minZ <= other.minZ && other.maxZ <= maxZ;
		}
	}

	/** The room a placed feature, a cherry tree say, may grow into: this far each way, and below and above. */
	static final int GROWTH_SIDEWAYS = 12, GROWTH_DOWN = 4, GROWTH_UP = 24;
	/** How far from where it's summoned a new mob is looked for. */
	static final int MOB_ROOM = 2;

	private static final int[] HERE = {0, 0, 0};
	private static final String ADD = "add", REMOVE = "remove";

	/**
	 * What {@code command} can change.
	 *
	 * @throws IllegalArgumentException saying why, if it isn't one of the commands a blueprint may use, or a coordinate
	 *                                  isn't relative
	 */
	static Reach of(String command) {
		try {
			return read(command.strip().split("\\s+"));
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("'" + command + "': " + e.getMessage(), e);
		}
	}

	private static Reach read(String[] w) {
		return switch (w[0]) {
			case "fill" -> new Reach(Kind.BLOCKS, Box.between(point(w, 1), point(w, 4)));
			case "setblock" -> {
				int[] p = point(w, 1);
				yield new Reach(Kind.BLOCKS, Box.between(p, p));
			}
			case "place" -> {
				if (w.length < 3 || !w[1].equals("feature")) {
					throw new IllegalArgumentException("of the place commands, a blueprint may use place feature");
				}
				yield new Reach(Kind.GROWTH, Box.around(w.length > 3 ? point(w, 3) : HERE, GROWTH_SIDEWAYS, GROWTH_DOWN, GROWTH_UP));
			}
			case "summon" -> new Reach(Kind.MOBS, Box.around(w.length > 2 ? point(w, 2) : HERE, MOB_ROOM, MOB_ROOM, MOB_ROOM));
			case "forceload" -> forceload(w);
			default -> throw new IllegalArgumentException("a blueprint's commands are fill, setblock, place feature, summon and forceload");
		};
	}

	private static Reach forceload(String[] w) {
		if (w.length < 2 || !(w[1].equals(ADD) || w[1].equals(REMOVE))) {
			throw new IllegalArgumentException("a blueprint may use forceload add and forceload remove");
		}
		Kind kind = w[1].equals(ADD) ? Kind.FORCELOAD_ADD : Kind.FORCELOAD_REMOVE;
		if (kind == Kind.FORCELOAD_REMOVE && w.length == 3 && w[2].equals("all")) {
			return new Reach(kind, new Box(0, 0, 0, 0, 0, 0));
		}
		int[] from = column(w, 2);
		return new Reach(kind, Box.between(from, w.length > 4 ? column(w, 4) : from));
	}

	/** Three relative coordinates, from word {@code at}. */
	private static int[] point(String[] w, int at) {
		if (w.length < at + 3) {
			throw new IllegalArgumentException("it needs x y z after '" + w[at - 1] + "'");
		}
		return new int[] {coordinate(w[at]), coordinate(w[at + 1]), coordinate(w[at + 2])};
	}

	/** Two relative coordinates, x and z, from word {@code at}, as a point at height 0. */
	private static int[] column(String[] w, int at) {
		if (w.length < at + 2) {
			throw new IllegalArgumentException("it needs x z after '" + w[at - 1] + "'");
		}
		return new int[] {coordinate(w[at]), 0, coordinate(w[at + 1])};
	}

	/** {@code ~} or {@code ~n}: the block n from the corner, rounded down. */
	private static int coordinate(String word) {
		if (!word.startsWith("~")) {
			throw new IllegalArgumentException(word + " isn't relative; a blueprint's coordinates start with ~");
		}
		if (word.length() == 1) {
			return 0;
		}
		try {
			return (int) Math.floor(Double.parseDouble(word.substring(1)));
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException(word + " isn't a coordinate", e);
		}
	}
}
