package black.quickcreate;

/** Runs every test group; exits non-zero if any check failed. The game tests run separately, with `gradle gameTest`. */
public final class AllTests {
	private AllTests() {}

	public static void main(String[] args) {
		Check.group("layout (crowd places, fountain throws, limits)", LayoutTest::run);
		Check.group("tree (shape, size, order)", TreeTest::run);
		Check.group("blueprints (headers, relative coordinates, undoable commands)", PlanTest::run);
		Check.group("reach (what a blueprint's command can change)", ReachTest::run);
		Check.group("jobs (one that throws is stopped, the rest carry on)", JobsTest::run);
		Check.group("chunk ledger (QuickCreate's force-loaded chunks, and its file)", ChunkLedgerTest::run);
		Check.group("undo (what each place held, the last few builds)", UndoTest::run);
		Check.group("grading (the land under a village, its kinds)", GradingTest::run);
		Check.group("access (operators, and a single-player world's owner)", AccessTest::run);
		System.exit(Check.summary());
	}
}
