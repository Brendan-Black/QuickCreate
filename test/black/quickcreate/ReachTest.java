package black.quickcreate;

import static black.quickcreate.Check.eq;
import static black.quickcreate.Check.fails;
import static black.quickcreate.Check.ok;

/** What a blueprint's commands can change, read from the commands. */
final class ReachTest {
	private ReachTest() {}

	static void run() {
		eq(new Reach(Reach.Kind.BLOCKS, new Reach.Box(-4, 0, -5, 18, 12, 15)), Reach.of("fill ~18 ~12 ~15 ~-4 ~0 ~-5 minecraft:air"),
			"a fill's box, whichever way round its corners are");
		eq(new Reach(Reach.Kind.BLOCKS, new Reach.Box(3, 1, 2, 3, 1, 2)), Reach.of("setblock ~3 ~1 ~2 minecraft:chest[facing=north]{Items:[]}"),
			"a setblock's one block");
		eq(new Reach.Box(0, 0, 0, 0, 0, 0), Reach.of("setblock ~ ~ ~ minecraft:stone").box(), "~ alone is the corner");
		eq(new Reach(Reach.Kind.GROWTH, new Reach.Box(-6 - Reach.GROWTH_SIDEWAYS, -Reach.GROWTH_DOWN, -2 - Reach.GROWTH_SIDEWAYS, -6 + Reach.GROWTH_SIDEWAYS,
			Reach.GROWTH_UP, -2 + Reach.GROWTH_SIDEWAYS)), Reach.of("place feature minecraft:cherry ~-6 ~0 ~-2"), "a placed feature's room to grow");
		eq(new Reach(Reach.Kind.MOBS, new Reach.Box(4, -1, 3, 8, 3, 7)),
			Reach.of("summon minecraft:axolotl ~6.5 ~1.1 ~5.5 {Variant:0,CustomName:\"Pinky\",Tags:[\"qc_cherry_house\"]}"),
			"a summoned mob, looked for around where it appears");
		eq(new Reach(Reach.Kind.FORCELOAD_ADD, new Reach.Box(-12, 0, -10, 56, 0, 50)), Reach.of("forceload add ~-12 ~-10 ~56 ~50"), "a forceload's columns");
		eq(new Reach(Reach.Kind.FORCELOAD_ADD, new Reach.Box(3, 0, 4, 3, 0, 4)), Reach.of("forceload add ~3 ~4"), "a forceload of one chunk");
		eq(Reach.Kind.FORCELOAD_REMOVE, Reach.of("forceload remove ~-12 ~-10 ~56 ~50").kind(), "a forceload remove");
		eq(Reach.Kind.FORCELOAD_REMOVE, Reach.of("forceload remove all").kind(), "forceload remove all");

		ok(Reach.Kind.GROWTH.blocks() && Reach.Kind.GROWTH.mobs(), "a placed feature changes blocks and may bring mobs");
		ok(Reach.Kind.BLOCKS.blocks() && !Reach.Kind.BLOCKS.mobs(), "a fill changes only blocks");
		ok(!Reach.Kind.MOBS.blocks() && Reach.Kind.MOBS.mobs(), "a summon brings only a mob");

		Reach.Box big = new Reach.Box(0, 0, 0, 10, 0, 10);
		ok(big.holdsColumns(new Reach.Box(2, -50, 3, 10, 90, 4)), "a box within the columns, whatever its height");
		ok(!big.holdsColumns(new Reach.Box(2, 0, 3, 11, 0, 4)), "a box over the edge");

		IllegalArgumentException absolute = fails(IllegalArgumentException.class, () -> Reach.of("setblock 10 64 -3 minecraft:stone"), "fixed coordinates");
		ok(absolute.getMessage().contains("setblock 10 64 -3"), "the error names the command (" + absolute.getMessage() + ")");
		fails(IllegalArgumentException.class, () -> Reach.of("setblock ^1 ^0 ^0 minecraft:stone"), "local coordinates");
		fails(IllegalArgumentException.class, () -> Reach.of("fill ~0 ~0 ~0 ~1 minecraft:stone"), "a fill short of a corner");
		fails(IllegalArgumentException.class, () -> Reach.of("setblock ~a ~0 ~0 minecraft:stone"), "a coordinate that isn't a number");
		fails(IllegalArgumentException.class, () -> Reach.of("clone ~0 ~0 ~0 ~1 ~1 ~1 ~5 ~0 ~0"), "a command QuickCreate can't undo");
		fails(IllegalArgumentException.class, () -> Reach.of("place template minecraft:village ~0 ~0 ~0"), "a placed template");
		fails(IllegalArgumentException.class, () -> Reach.of("forceload query ~0 ~0"), "a forceload query");
	}
}
