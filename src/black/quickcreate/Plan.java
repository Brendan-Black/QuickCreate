package black.quickcreate;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A blueprint read from its function file: vanilla commands with relative (~) coordinates, so they build wherever they're
 * run from, and a header that vanilla takes for comments:
 *
 * <pre>
 * # ahead 52        how far in front of a player to build it
 * # centre 22 14    where its middle is, from its corner (the ~0 ~0 ~0 the commands are relative to)
 * # wait 40         (anywhere) let 40 ticks pass first, as for chunks just force-loaded to arrive
 * </pre>
 *
 * Its commands are only those QuickCreate knows how to undo: fill, setblock, place feature, summon and forceload (see
 * {@link Reach}).
 */
record Plan(int ahead, int centreX, int centreZ, List<Step> steps) {
	/** One step of a plan: a command to run, or ticks to wait. */
	sealed interface Step {}

	/** A command, and what it can change. */
	record Run(String command, Reach reach) implements Step {
		/** @throws IllegalArgumentException if it isn't a command a blueprint may use */
		Run(String command) {
			this(command, Reach.of(command));
		}
	}

	record Wait(int ticks) implements Step {}

	private static final Pattern AHEAD = Pattern.compile("#\\s*ahead\\s+(\\d+)\\s*");
	private static final Pattern CENTRE = Pattern.compile("#\\s*centre\\s+(-?\\d+)\\s+(-?\\d+)\\s*");
	private static final Pattern WAIT = Pattern.compile("#\\s*wait\\s+(\\d+)\\s*");
	private static final String COMMENT = "#";

	Plan {
		steps = List.copyOf(steps);
	}

	/**
	 * Reads a blueprint; {@code name} is only for the error.
	 *
	 * @throws IllegalArgumentException if the header is incomplete, or a command isn't one a blueprint may use
	 */
	static Plan parse(String name, String text) {
		int ahead = -1, cx = 0, cz = 0;
		boolean centred = false;
		List<Step> steps = new ArrayList<>();
		for (String raw : text.split("\n")) {
			String line = raw.strip();
			Matcher m;
			if (line.isEmpty()) {
				continue;
			} else if ((m = AHEAD.matcher(line)).matches()) {
				ahead = Integer.parseInt(m.group(1));
			} else if ((m = CENTRE.matcher(line)).matches()) {
				cx = Integer.parseInt(m.group(1));
				cz = Integer.parseInt(m.group(2));
				centred = true;
			} else if ((m = WAIT.matcher(line)).matches()) {
				steps.add(new Wait(Integer.parseInt(m.group(1))));
			} else if (!line.startsWith(COMMENT)) {
				try {
					steps.add(new Run(line));
				} catch (IllegalArgumentException e) {
					throw new IllegalArgumentException("blueprint " + name + " can't be undone: " + e.getMessage(), e);
				}
			}
		}
		if (ahead < 0 || !centred) {
			throw new IllegalArgumentException("blueprint " + name + " needs '# ahead' and '# centre' lines");
		}
		return new Plan(ahead, cx, cz, steps);
	}

	/** How many commands it runs. */
	long commands() {
		return steps.stream().filter(s -> s instanceof Run).count();
	}
}
