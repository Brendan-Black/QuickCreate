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
 */
record Plan(int ahead, int centreX, int centreZ, List<Step> steps) {
	/** One step of a plan: a command to run, or ticks to wait. */
	sealed interface Step {}

	record Run(String command) implements Step {}

	record Wait(int ticks) implements Step {}

	private static final Pattern AHEAD = Pattern.compile("#\\s*ahead\\s+(\\d+)\\s*");
	private static final Pattern CENTRE = Pattern.compile("#\\s*centre\\s+(-?\\d+)\\s+(-?\\d+)\\s*");
	private static final Pattern WAIT = Pattern.compile("#\\s*wait\\s+(\\d+)\\s*");
	private static final String COMMENT = "#";

	Plan {
		steps = List.copyOf(steps);
	}

	/** Reads a blueprint; {@code name} is only for the error if the header is incomplete. */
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
				steps.add(new Run(line));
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
