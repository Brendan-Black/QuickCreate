package black.quickcreate;

import static black.quickcreate.Check.eq;
import static black.quickcreate.Check.fails;
import static black.quickcreate.Check.ok;

import java.util.List;
import java.util.Set;

/** Which chunks are QuickCreate's to let go of, for whom, and the file that remembers them across a crash. */
final class ChunkLedgerTest {
	private static final String OVERWORLD = "minecraft:overworld";

	private ChunkLedgerTest() {}

	static void run() {
		ChunkLedger ledger = new ChunkLedger();
		Object palace = new Object(), tree = new Object();
		ChunkLedger.Chunk a = new ChunkLedger.Chunk(OVERWORLD, 0, 0), b = new ChunkLedger.Chunk(OVERWORLD, 1, 0);
		ChunkLedger.Chunk players = new ChunkLedger.Chunk(OVERWORLD, 5, 5);

		ok(ledger.hold(palace, a, false), "a chunk nobody forced is forced");
		ok(ledger.hold(palace, b, false), "and another");
		ok(!ledger.hold(tree, b, true), "a chunk QuickCreate already forced isn't forced again");
		ok(!ledger.hold(palace, players, true), "a chunk a player forced isn't QuickCreate's");
		ok(!ledger.holds(players), "and isn't noted");

		eq(List.of(a), ledger.release(palace), "letting the palace go frees only the chunk nothing else holds");
		ok(ledger.holds(b), "the chunk the tree still holds stays forced");
		eq(List.of(), ledger.release(palace), "letting go twice frees nothing");
		eq(List.of(b), ledger.release(tree), "then the tree's");
		ok(ledger.chunks().isEmpty(), "nothing is left forced");

		ledger.hold(palace, a, false);
		ledger.hold(tree, b, false);
		eq(List.of(a, b), ledger.releaseAll(), "the server stopping frees everything");
		ok(ledger.chunks().isEmpty(), "and forgets it");

		// The file: written, read back the same; players' chunks are never in it.
		ChunkLedger.Chunk nether = new ChunkLedger.Chunk("minecraft:the_nether", -3, 12);
		String text = ChunkLedger.write(List.of(a, nether));
		ok(text.startsWith("#"), "the file says what it is");
		eq(Set.of(a, nether), ChunkLedger.read(text), "read back as written");
		eq(Set.of(), ChunkLedger.read(""), "an empty file");
		eq(Set.of(b), ChunkLedger.read("\n# a comment\n  minecraft:overworld 1 0  \n\n"), "blank lines and comments are skipped");
		fails(IllegalArgumentException.class, () -> ChunkLedger.read("minecraft:overworld 1\n"), "a line short of a chunk");
		fails(IllegalArgumentException.class, () -> ChunkLedger.read("minecraft:overworld one 2\n"), "a line that isn't numbers");
	}
}
