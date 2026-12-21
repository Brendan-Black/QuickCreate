package black.quickcreate;

import static black.quickcreate.Check.eq;
import static black.quickcreate.Check.ok;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/** The heights of the land under and around a village, and the kinds of village. */
final class GradingTest {
	private GradingTest() {}

	static void run() {
		for (int[] c : new int[][] {{0, 0}, {5, -7}, {-30_000_000, 29_999_999}, {-1, -1}}) {
			long column = Grading.column(c[0], c[1]);
			ok(Grading.x(column) == c[0] && Grading.z(column) == c[1], "a column keeps its x and z: " + c[0] + ", " + c[1]);
		}

		// A hillside a block higher every block east, with a 5 x 5 house on it.
		Grading.Ground hill = c -> OptionalInt.of(60 + Grading.x(c));
		Grading.Footprint house = new Grading.Footprint(square(0, 0, 5), 62);
		Map<Long, Integer> heights = Grading.heights(hill, List.of(house), Set.of(), 8);
		ok(house.columns().stream().allMatch(c -> heights.getOrDefault(c, 0) == 62), "the ground under a house is level");
		eq(62, heights.get(Grading.column(5, 2)), "and level beside it");
		eq(63, heights.get(Grading.column(6, 2)), "then a block up at a time");
		eq(65, heights.get(Grading.column(8, 2)), "as far as it's eased");
		eq(null, heights.get(Grading.column(9, 2)), "and the hill beyond is left");
		eq(62, heights.get(Grading.column(-1, 2)), "raised on the low side too");

		// Something's built beside it, and there's a cliff.
		Grading.Ground builtOn = c -> Grading.x(c) == 5 ? OptionalInt.empty() : OptionalInt.of(Grading.x(c) < 0 ? 20 : 62);
		Map<Long, Integer> spared = Grading.heights(builtOn, List.of(house), Set.of(), 8);
		eq(null, spared.get(Grading.column(5, 2)), "land that isn't to be changed isn't");
		eq(null, spared.get(Grading.column(-1, 2)), "nor is a cliff filled");

		// Two houses close together: each keeps its own floor, and the land between goes by the nearer.
		Grading.Footprint higher = new Grading.Footprint(square(8, 0, 5), 64);
		Map<Long, Integer> two = Grading.heights(_ -> OptionalInt.of(63), List.of(house, higher), Set.of(), 8);
		eq(62, two.get(Grading.column(4, 0)), "the first house's floor");
		eq(64, two.get(Grading.column(8, 0)), "the second's");
		eq(62, two.get(Grading.column(5, 0)), "beside the first");
		eq(64, two.get(Grading.column(7, 0)), "beside the second");

		// A street over a step 3 high: dug down so each block is a step.
		Set<Long> street = new HashSet<>();
		for (int x = 20; x < 30; x++) {
			street.add(Grading.column(x, 0));
		}
		Map<Long, Integer> stepped = Grading.heights(c -> OptionalInt.of(Grading.x(c) < 25 ? 60 : 63), List.of(), street, 8);
		eq(60, stepped.get(Grading.column(24, 0)), "the street below the step");
		eq(61, stepped.get(Grading.column(25, 0)), "one up");
		eq(62, stepped.get(Grading.column(26, 0)), "two up");
		eq(63, stepped.get(Grading.column(27, 0)), "and at the top");
		Map<Long, Integer> cliff = Grading.heights(c -> OptionalInt.of(Grading.x(c) < 25 ? 60 : 90), List.of(), street, 8);
		eq(90 - Grading.STREET_CUT, cliff.get(Grading.column(25, 0)), "a cliff is dug into only so far");

		eq(List.of("plains", "desert", "savanna", "snowy", "taiga"), VillageKind.words(), "the kinds of village");
		eq(Optional.of(VillageKind.SNOWY), VillageKind.named("snowy"), "a kind by its word");
		eq(Optional.empty(), VillageKind.named("swamp"), "there are no swamp villages");
	}

	private static Set<Long> square(int x, int z, int size) {
		Set<Long> columns = new HashSet<>();
		for (int dx = 0; dx < size; dx++) {
			for (int dz = 0; dz < size; dz++) {
				columns.add(Grading.column(x + dx, z + dz));
			}
		}
		return columns;
	}
}
