package black.quickcreate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The monstrous tree, worked out apart from Minecraft: every block it places, relative to the foot of its trunk, in the
 * order to place them. A dark oak trunk about 13 across at the base and {@link #TOP} tall, eight roots arching into the
 * ground, two tiers of branches, and a canopy of mixed leaves round the end of every branch and over the crown, lit from
 * inside by shroomlights, with spore blossoms hanging underneath and a hollow at the trunk's foot.
 */
final class Tree {
	/** What goes at a place. */
	enum Part {
		WOOD,
		DARK_OAK_LEAVES,
		AZALEA_LEAVES,
		FLOWERING_AZALEA_LEAVES,
		CHERRY_LEAVES,
		SHROOMLIGHT,
		/** Only into air under leaves. */
		SPORE_BLOSSOM,
		/** Cut out of the trunk: the hollow at its foot. */
		HOLLOW,
		MOSS,
		HANGING_LANTERN,
		/** On the ground: {@link Placement#y} is ignored, and the lantern goes on whatever is highest there. */
		GROUND_LANTERN;

		boolean leaves() {
			return this == DARK_OAK_LEAVES || this == AZALEA_LEAVES || this == FLOWERING_AZALEA_LEAVES || this == CHERRY_LEAVES;
		}
	}

	record Placement(int x, int y, int z, Part part) {}

	/** The trunk's height above its foot. */
	static final int TOP = 45;
	private static final Part[] LEAVES = {Part.DARK_OAK_LEAVES, Part.FLOWERING_AZALEA_LEAVES, Part.AZALEA_LEAVES, Part.CHERRY_LEAVES};

	private final List<Placement> out = new ArrayList<>();
	private final Random random;

	private Tree(long seed) {
		random = new Random(seed);
	}

	/** Every placement for a tree grown from {@code seed}; the same seed always grows the same tree. */
	static List<Placement> grow(long seed) {
		Tree t = new Tree(seed);
		t.build();
		return List.copyOf(t.out);
	}

	private void build() {
		// The trunk: thick at the base, flaring over the first few blocks, narrowing to the crown.
		for (int y = 0; y <= TOP; y++) {
			double u = (double) y / TOP;
			double flare = y < 4 ? (4 - y) * 0.6 : 0;
			disc(0, y, 0, 3.2 + 3.0 * Math.pow(1 - u, 2.2) + flare, Part.WOOD);
		}
		// Roots: eight, arching out and down into the ground.
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4 + 0.2;
			int mx = (int) (8 * Math.cos(a)), mz = (int) (8 * Math.sin(a));
			limb((int) (4 * Math.cos(a)), 4, (int) (4 * Math.sin(a)), mx, 2, mz, 2);
			limb(mx, 2, mz, (int) (15 * Math.cos(a)), -1, (int) (15 * Math.sin(a)), 2);
		}
		// Branches: seven spreading from partway up, five from the crown, each ending in a canopy.
		List<int[]> ends = new ArrayList<>();
		for (int i = 0; i < 7; i++) {
			double a = i * 2 * Math.PI / 7 + random.nextDouble() * 0.4;
			int y0 = 21 + (i % 3) * 5, length = 15 + random.nextInt(5);
			int ex = (int) (length * Math.cos(a)), ez = (int) (length * Math.sin(a)), ey = y0 + 9 + random.nextInt(5);
			limb(0, y0, 0, ex, ey, ez, 3);
			ends.add(new int[] {ex, ey + 3, ez, 9 + random.nextInt(3)});
		}
		for (int i = 0; i < 5; i++) {
			double a = i * 2 * Math.PI / 5 + 0.6;
			int ex = (int) (9 * Math.cos(a)), ez = (int) (9 * Math.sin(a));
			limb(0, TOP - 6, 0, ex, TOP + 6, ez, 2);
			ends.add(new int[] {ex, TOP + 8, ez, 8});
		}
		for (int[] e : ends) {
			canopy(e[0], e[1], e[2], e[3]);
		}
		canopy(0, TOP + 10, 0, 13);
		// A hollow at the foot of the trunk, on its south side, with moss and a lantern inside, and lanterns round the roots.
		for (int x = -1; x <= 1; x++) {
			for (int y = 0; y <= 3; y++) {
				for (int z = 3; z <= 7; z++) {
					out.add(new Placement(x, y, z, Part.HOLLOW));
				}
			}
		}
		out.add(new Placement(0, 0, 4, Part.MOSS));
		out.add(new Placement(0, 3, 5, Part.HANGING_LANTERN));
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4 + 0.6;
			out.add(new Placement((int) (13 * Math.cos(a)), 0, (int) (13 * Math.sin(a)), Part.GROUND_LANTERN));
		}
	}

	/** A level disc of {@code part}. */
	private void disc(int cx, int y, int cz, double r, Part part) {
		int ri = (int) Math.floor(r);
		for (int dz = -ri; dz <= ri; dz++) {
			int half = (int) Math.floor(Math.sqrt(Math.max(0, r * r - dz * dz)));
			for (int dx = -half; dx <= half; dx++) {
				out.add(new Placement(cx + dx, y, cz + dz, part));
			}
		}
	}

	/** A squashed ball of leaves, a different kind in each layer, with shroomlights inside and spore blossoms beneath. */
	private void canopy(int cx, int cy, int cz, double radius) {
		double squash = 0.65;
		int h = (int) Math.ceil(radius * squash);
		for (int dy = -h; dy <= h; dy++) {
			double r = radius * Math.sqrt(Math.max(0, 1 - Math.pow(dy / (radius * squash), 2)));
			if (r >= 1) {
				disc(cx, cy + dy, cz, r, LEAVES[random.nextInt(LEAVES.length)]);
			}
		}
		for (int k = 0; k < (int) (radius * 1.2); k++) {
			double a = random.nextDouble() * 2 * Math.PI, d = random.nextDouble() * radius * 0.8;
			out.add(new Placement((int) (cx + d * Math.cos(a)), cy + random.nextInt(5) - 2, (int) (cz + d * Math.sin(a)), Part.SHROOMLIGHT));
		}
		for (int k = 0; k < (int) (radius * 0.8); k++) {
			double a = random.nextDouble() * 2 * Math.PI, d = random.nextDouble() * radius * 0.85;
			int bottom = cy - (int) (h * Math.sqrt(Math.max(0, 1 - Math.pow(d / radius, 2))));
			out.add(new Placement((int) (cx + d * Math.cos(a)), bottom - 1, (int) (cz + d * Math.sin(a)), Part.SPORE_BLOSSOM));
		}
	}

	/** A straight limb of wood {@code t} blocks thick from one point to another. */
	private void limb(int x0, int y0, int z0, int x1, int y1, int z1, int t) {
		double length = Math.sqrt(Math.pow(x1 - x0, 2) + Math.pow(y1 - y0, 2) + Math.pow(z1 - z0, 2));
		Set<Long> seen = new HashSet<>();
		for (double s = 0; s <= length; s += 0.8) {
			double k = length == 0 ? 0 : s / length;
			int x = (int) Math.round(x0 + (x1 - x0) * k), y = (int) Math.round(y0 + (y1 - y0) * k), z = (int) Math.round(z0 + (z1 - z0) * k);
			if (!seen.add(((long) x << 40) ^ ((long) y << 20) ^ (z & 0xFFFFF))) {
				continue;
			}
			for (int dx = 0; dx < t; dx++) {
				for (int dy = 0; dy < t; dy++) {
					for (int dz = 0; dz < t; dz++) {
						out.add(new Placement(x + dx, y + dy, z + dz, Part.WOOD));
					}
				}
			}
		}
	}
}
