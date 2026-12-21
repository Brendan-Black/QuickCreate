package black.quickcreate;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Works out, apart from Minecraft, how high the land should be under and around a village: flat under each house, easing
 * back to the land as it is over a few blocks around it, and along the streets no step up too high to walk. A column is
 * an x and z packed into a long ({@link #column}); its height is the first free y above its ground.
 */
final class Grading {
	/** How far around a house the land is eased. */
	static final int EASED = 4;
	/** The most a street is dug into the land to make its steps walkable. */
	static final int STREET_CUT = 4;

	private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	/** What a house stands on: its columns, and the height they should all be. */
	record Footprint(Set<Long> columns, int floor) {}

	/** The land as it is. */
	@FunctionalInterface
	interface Ground {
		/** The height of a column's ground; empty if it's to be left as it is: something is built there, say. */
		OptionalInt at(long column);
	}

	private record Eased(int distance, int floor) {}

	private Grading() {}

	static long column(int x, int z) {
		return (long) x << 32 | z & 0xffffffffL;
	}

	static int x(long column) {
		return (int) (column >> 32);
	}

	static int z(long column) {
		return (int) column;
	}

	/**
	 * The heights of the columns under the houses and the streets, and of those around the houses that should change.
	 *
	 * @param streets the streets' columns
	 * @param most    how far a column beside a house may be raised or lowered; one that's further off, on a cliff, is left
	 */
	static Map<Long, Integer> heights(Ground land, List<Footprint> houses, Set<Long> streets, int most) {
		Map<Long, Integer> heights = new HashMap<>();
		for (Footprint house : houses) {
			house.columns().forEach(c -> heights.put(c, house.floor()));
		}
		Set<Long> flat = Set.copyOf(heights.keySet());
		around(houses, flat).forEach((column, eased) -> land.at(column).ifPresent(ground -> {
			int slope = eased.distance() - 1;
			int height = Math.clamp(ground, eased.floor() - slope, eased.floor() + slope);
			if (height != ground && Math.abs(height - ground) <= most) {
				heights.put(column, height);
			}
		}));
		smooth(land, streets, flat, heights);
		return heights;
	}

	/** For each column near a house, how near, and that house's floor: the nearest house's, where there are two. */
	private static Map<Long, Eased> around(List<Footprint> houses, Set<Long> flat) {
		Map<Long, Eased> around = new HashMap<>();
		for (Footprint house : houses) {
			for (long c : house.columns()) {
				for (int dx = -EASED; dx <= EASED; dx++) {
					for (int dz = -EASED; dz <= EASED; dz++) {
						long near = column(x(c) + dx, z(c) + dz);
						if (!flat.contains(near)) {
							Eased eased = new Eased(Math.max(Math.abs(dx), Math.abs(dz)), house.floor());
							around.merge(near, eased, (a, b) -> b.distance() < a.distance() ? b : a);
						}
					}
				}
			}
		}
		return around;
	}

	/** Digs into the streets, lowest first, so each column is at most a block above the lowest beside it. */
	private static void smooth(Ground land, Set<Long> streets, Set<Long> flat, Map<Long, Integer> heights) {
		record Reached(long column, int height) {}
		PriorityQueue<Reached> lowest = new PriorityQueue<>(Comparator.comparingInt(Reached::height));
		Map<Long, Integer> floor = new HashMap<>();
		for (long c : streets) {
			land.at(c).ifPresent(ground -> {
				if (!flat.contains(c)) {
					floor.put(c, ground - STREET_CUT);
					heights.putIfAbsent(c, ground);
					lowest.add(new Reached(c, heights.get(c)));
				}
			});
		}
		while (!lowest.isEmpty()) {
			Reached from = lowest.poll();
			if (heights.getOrDefault(from.column(), from.height()) < from.height()) {
				continue;
			}
			for (int[] side : SIDES) {
				long next = column(x(from.column()) + side[0], z(from.column()) + side[1]);
				Integer least = floor.get(next);
				if (least == null) {
					continue;
				}
				int height = Math.max(least, from.height() + 1);
				if (height < heights.getOrDefault(next, Integer.MAX_VALUE)) {
					heights.put(next, height);
					lowest.add(new Reached(next, height));
				}
			}
		}
	}
}
