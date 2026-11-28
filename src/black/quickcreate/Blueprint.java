package black.quickcreate;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The builds /qc build makes. Each is a function file in this mod's data pack, data/quickcreate/function/build/, so it
 * can also be run by hand: {@code execute positioned <corner> run function quickcreate:build/palace}.
 */
enum Blueprint {
	/** 45 x 29, three storeys of white quartz and pink glass under a pink dome, four spired towers, mosaic floors, gardens. */
	PALACE,
	/** Cherry walls, a spiky roof of cherry blossom, a chimney, a library, a pink bed and an axolotl of every colour. */
	CHERRY_HOUSE,
	/** Quartz and gold, two storeys, a library, a treasure gallery, a pool and a rooftop hot tub. */
	MANSION;

	private static final String FOLDER = "/data/quickcreate/function/build/", EXTENSION = ".mcfunction";

	/** The word a player types, which is also the function's name. */
	String word() {
		return name().toLowerCase(Locale.ROOT);
	}

	static Optional<Blueprint> named(String word) {
		return Arrays.stream(values()).filter(b -> b.word().equals(word)).findFirst();
	}

	/** Its plan, read from the mod's jar. */
	Plan plan() {
		String path = FOLDER + word() + EXTENSION;
		try (InputStream in = Blueprint.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("the blueprint " + path + " is missing from QuickCreate's jar");
			}
			return Plan.parse(word(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new UncheckedIOException("couldn't read the blueprint " + path, e);
		}
	}
}
