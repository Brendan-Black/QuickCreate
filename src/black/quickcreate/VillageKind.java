package black.quickcreate;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The kinds of village Minecraft has, each with houses, streets and villagers' clothes of its own. */
enum VillageKind {
	PLAINS, DESERT, SAVANNA, SNOWY, TAIGA;

	/** The word a player types. */
	String word() {
		return name().toLowerCase(Locale.ROOT);
	}

	static List<String> words() {
		return Arrays.stream(values()).map(VillageKind::word).toList();
	}

	static Optional<VillageKind> named(String word) {
		return Arrays.stream(values()).filter(k -> k.word().equals(word)).findFirst();
	}
}
