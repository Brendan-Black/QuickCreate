package black.quickcreate;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * The last few things that can be undone, newest first. When there are more than it keeps, the oldest is forgotten.
 *
 * @param <T> a thing that can be undone
 */
final class History<T> {
	private final Deque<T> items = new ArrayDeque<>();
	private final int keeps;

	/** @param keeps how many it remembers, at least 1 */
	History(int keeps) {
		if (keeps < 1) {
			throw new IllegalArgumentException("a history keeps at least one thing, not " + keeps);
		}
		this.keeps = keeps;
	}

	/** Remembers {@code item} as the newest, forgetting the oldest if there's no room. */
	void add(T item) {
		items.addFirst(item);
		while (items.size() > keeps) {
			items.removeLast();
		}
	}

	/** Takes the newest out, to undo it; empty when there's nothing left. */
	Optional<T> takeNewest() {
		return Optional.ofNullable(items.pollFirst());
	}

	int size() {
		return items.size();
	}

	void clear() {
		items.clear();
	}
}
