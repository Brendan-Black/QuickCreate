package black.quickcreate;

import static black.quickcreate.Check.eq;
import static black.quickcreate.Check.fails;
import static black.quickcreate.Check.ok;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** What an undo remembers: what each place held before, and the last few trees and builds. */
final class UndoTest {
	private UndoTest() {}

	static void run() {
		// A little world of places, changed by two "commands" that overlap, then put back newest first.
		Map<Long, String> world = new HashMap<>();
		for (long p = 0; p < 1000; p++) {
			world.put(p, "stone " + p);
		}
		Map<Long, String> before = new HashMap<>(world);
		Snapshot<String> snapshot = new Snapshot<>();
		for (long p = 0; p < 600; p++) {
			snapshot.add(p, world.get(p));
			world.put(p, "air");
		}
		for (long p = 400; p < 1000; p++) {
			snapshot.add(p, world.get(p));
			world.put(p, "quartz");
		}
		eq(1200, snapshot.size(), "a place changed twice is noted twice");
		eq(410L, snapshot.place(410), "places are kept in order");
		eq(410L, snapshot.place(610), "a place changed again is noted again");
		eq("air", snapshot.thing(600), "with what was there when it changed");
		for (int i = snapshot.size() - 1; i >= 0; i--) {
			world.put(snapshot.place(i), snapshot.thing(i));
		}
		eq(before, world, "put back newest first, every place is as it was before the first change");

		History<String> history = new History<>(5);
		eq(Optional.empty(), history.takeNewest(), "nothing to undo at first");
		for (int n = 1; n <= 7; n++) {
			history.add("build " + n);
		}
		eq(5, history.size(), "only the last five are remembered");
		eq(Optional.of("build 7"), history.takeNewest(), "undo takes the newest");
		eq(Optional.of("build 6"), history.takeNewest(), "and again, the one before");
		history.add("build 8");
		eq(Optional.of("build 8"), history.takeNewest(), "a new build is the newest");
		eq(Optional.of("build 5"), history.takeNewest(), "then back to where it was");
		eq(Optional.of("build 4"), history.takeNewest(), "and back");
		eq(Optional.of("build 3"), history.takeNewest(), "the oldest remembered");
		eq(Optional.empty(), history.takeNewest(), "builds 1 and 2 were forgotten");
		history.add("x");
		history.clear();
		ok(history.takeNewest().isEmpty(), "a cleared history has nothing to undo");
		fails(IllegalArgumentException.class, () -> new History<String>(0), "a history that keeps nothing");
	}
}
