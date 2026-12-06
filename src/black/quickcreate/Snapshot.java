package black.quickcreate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What a tree or build replaced, noted as it went: each place it changed, with what was there, in the order it changed
 * them. A place changed twice is in it twice; putting things back newest first leaves every place as it was before the
 * first change. Places are packed into longs ({@code BlockPos.asLong} in the game), so even a palace stays small.
 *
 * @param <T> what was at a place: a block state, in the game
 */
final class Snapshot<T> {
	private long[] places = new long[256];
	private final List<T> things = new ArrayList<>();

	/** Notes that {@code thing} was at {@code place}, and returns its index. */
	int add(long place, T thing) {
		int i = things.size();
		if (i == places.length) {
			places = Arrays.copyOf(places, i * 2);
		}
		places[i] = place;
		things.add(thing);
		return i;
	}

	int size() {
		return things.size();
	}

	long place(int i) {
		return places[i];
	}

	T thing(int i) {
		return things.get(i);
	}
}
