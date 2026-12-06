package black.quickcreate;

import java.lang.System.Logger.Level;

/** Where QuickCreate says what went wrong: the server's log, under the mod's name once Graft has given it a logger. */
final class Log {
	private static System.Logger logger = System.getLogger("quickcreate");

	private Log() {}

	/** Logs under {@code to} from now on: the logger Graft gives the mod. */
	static void use(System.Logger to) {
		logger = to;
	}

	/** A job threw and was stopped: {@code job} is what it was doing, such as "building the palace at 10, 64, -3". */
	static void dropped(String job, RuntimeException e) {
		logger.log(Level.ERROR, "Stopped " + job + ", which failed; the server carries on", e);
	}

	/** Something QuickCreate does every tick, or as the server starts or stops, failed. */
	static void failed(String what, RuntimeException e) {
		logger.log(Level.ERROR, "Failed " + what + "; the server carries on", e);
	}

	static void warn(String message, Exception e) {
		logger.log(Level.WARNING, message, e);
	}

	static void info(String message) {
		logger.log(Level.INFO, message);
	}
}
