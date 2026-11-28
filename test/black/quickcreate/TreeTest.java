package black.quickcreate;

import static black.quickcreate.Check.eq;
import static black.quickcreate.Check.ok;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** The monstrous tree's shape. */
final class TreeTest {
	private TreeTest() {}

	static void run() {
		List<Tree.Placement> tree = Tree.grow(42);
		eq(tree, Tree.grow(42), "the same seed grows the same tree");
		ok(!tree.equals(Tree.grow(43)), "another seed grows another tree");

		Set<Tree.Part> parts = EnumSet.noneOf(Tree.Part.class);
		tree.forEach(p -> parts.add(p.part()));
		eq(EnumSet.allOf(Tree.Part.class), parts, "every part of the tree is in it");

		long wood = tree.stream().filter(p -> p.part() == Tree.Part.WOOD).count();
		long leaves = tree.stream().filter(p -> p.part().leaves()).count();
		ok(wood > 3000, "a monstrous amount of wood (" + wood + ")");
		ok(leaves > 20000, "a monstrous canopy (" + leaves + " leaves)");
		ok(tree.contains(new Tree.Placement(0, Tree.TOP, 0, Tree.Part.WOOD)), "the trunk reaches the top");
		ok(tree.contains(new Tree.Placement(6, 1, 0, Tree.Part.WOOD)), "the trunk is broad at the foot");

		int height = tree.stream().mapToInt(Tree.Placement::y).max().orElseThrow();
		int depth = tree.stream().mapToInt(Tree.Placement::y).min().orElseThrow();
		int reach = tree.stream().mapToInt(p -> Math.max(Math.abs(p.x()), Math.abs(p.z()))).max().orElseThrow();
		ok(height >= 55 && height <= 70, "about 60 tall (" + height + ")");
		eq(-1, depth, "roots reach one block into the ground");
		ok(reach <= 32, "within 32 blocks of the trunk (" + reach + ")");

		// Wood goes down before leaves, so leaves, which only fill air, never take a branch's place.
		int lastWood = 0, firstLeaves = Integer.MAX_VALUE;
		for (int i = 0; i < tree.size(); i++) {
			if (tree.get(i).part() == Tree.Part.WOOD) {
				lastWood = i;
			} else if (tree.get(i).part().leaves()) {
				firstLeaves = Math.min(firstLeaves, i);
			}
		}
		ok(lastWood < firstLeaves, "all the wood is placed before any leaves");
	}
}
