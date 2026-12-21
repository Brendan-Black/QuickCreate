package black.quickcreate;

import static black.quickcreate.Check.ok;

/** Who may use the commands: operators anywhere, and the owner of a single-player world. */
final class AccessTest {
	private AccessTest() {}

	static void run() {
		ok(Access.Rule.allows(true, true, false), "an operator on a dedicated server");
		ok(Access.Rule.allows(true, false, false), "an operator who's a guest in someone's world");
		ok(Access.Rule.allows(false, false, true), "the owner of a single-player world, cheats off");
		ok(!Access.Rule.allows(false, false, false), "a guest who isn't an operator");
		ok(!Access.Rule.allows(false, true, false), "a player on a dedicated server who isn't an operator");
		ok(!Access.Rule.allows(false, true, true), "nobody owns a dedicated server");
	}
}
