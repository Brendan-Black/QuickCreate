package black.quickcreate;

import static black.quickcreate.Check.eq;
import static black.quickcreate.Check.fails;
import static black.quickcreate.Check.ok;

import java.util.List;
import java.util.regex.Pattern;

/** Blueprint files: their headers, and that every one builds relative to wherever it's run from, and can be undone. */
final class PlanTest {
	/** A coordinate written as a plain number, which would build in one fixed place instead of where it's asked for. */
	private static final Pattern ABSOLUTE = Pattern.compile("^(fill|setblock|summon \\S+|place feature \\S+|forceload (add|remove))( -?\\d.*)$");

	private PlanTest() {}

	static void run() {
		Plan p = Plan.parse("t", "# a comment\n# ahead 10\n# centre 3 -4\nsetblock ~0 ~0 ~0 stone\n# wait 5\n\nfill ~0 ~0 ~0 ~1 ~1 ~1 air\n");
		eq(10, p.ahead(), "ahead");
		eq(3, p.centreX(), "centre x");
		eq(-4, p.centreZ(), "centre z");
		eq(List.of(new Plan.Run("setblock ~0 ~0 ~0 stone"), new Plan.Wait(5), new Plan.Run("fill ~0 ~0 ~0 ~1 ~1 ~1 air")), p.steps(), "steps in order");
		eq(2L, p.commands(), "two commands");
		eq(new Reach.Box(0, 0, 0, 1, 1, 1), ((Plan.Run) p.steps().get(2)).reach().box(), "a command knows what it can change");
		fails(IllegalArgumentException.class, () -> Plan.parse("t", "# centre 1 1\nsetblock ~0 ~0 ~0 stone\n"), "no '# ahead'");
		fails(IllegalArgumentException.class, () -> Plan.parse("t", "# ahead 1\nsetblock ~0 ~0 ~0 stone\n"), "no '# centre'");
		IllegalArgumentException clone =
			fails(IllegalArgumentException.class, () -> Plan.parse("castle", "# ahead 1\n# centre 0 0\nclone ~0 ~0 ~0 ~1 ~1 ~1 ~5 ~0 ~0\n"),
				"a command QuickCreate can't undo");
		ok(clone.getMessage().contains("castle") && clone.getMessage().contains("clone"),
			"the error names the blueprint and the command (" + clone.getMessage() + ")");

		for (Blueprint b : Blueprint.values()) {
			Plan plan = b.plan();
			ok(plan.commands() > 100, b.word() + " has its commands (" + plan.commands() + ")");
			ok(plan.ahead() > 0, b.word() + " says how far ahead to build");
			ok(plan.steps().get(1) instanceof Plan.Wait, b.word() + " waits for its ground to load");
			long absolute = plan.steps().stream().filter(s -> s instanceof Plan.Run r && ABSOLUTE.matcher(r.command()).matches()).count();
			eq(0L, absolute, b.word() + " has no fixed coordinates");

			// It force-loads its ground first, builds only on it, and lets it go at the end.
			List<Reach> reaches = plan.steps().stream().filter(s -> s instanceof Plan.Run).map(s -> ((Plan.Run) s).reach()).toList();
			eq(Reach.Kind.FORCELOAD_ADD, reaches.getFirst().kind(), b.word() + " force-loads its ground first");
			eq(Reach.Kind.FORCELOAD_REMOVE, reaches.getLast().kind(), b.word() + " lets it go at the end");
			Reach.Box ground = reaches.getFirst().box();
			long outside = reaches.stream().filter(r -> r.kind() == Reach.Kind.BLOCKS && !ground.holdsColumns(r.box())).count();
			eq(0L, outside, b.word() + " fills and sets blocks only on the ground it force-loaded");
		}
		eq(Blueprint.CHERRY_HOUSE, Blueprint.named("cherry_house").orElseThrow(), "found by name");
		ok(Blueprint.named("castle").isEmpty(), "an unknown name");
	}
}
