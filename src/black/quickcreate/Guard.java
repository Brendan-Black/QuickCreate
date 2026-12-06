package black.quickcreate;

/**
 * Runs something QuickCreate does every tick, or when the server starts or stops, without letting it crash the server.
 * A failure is reported the first time, and again only if it fails anew after working in between, so one that fails on
 * every tick doesn't fill the log.
 */
final class Guard {
	private final String what;
	private final Jobs.Report report;
	private boolean failing;

	/**
	 * @param what   what it does, for the report: "putting /qc into the server's commands"
	 * @param report where a failure is reported
	 */
	Guard(String what, Jobs.Report report) {
		this.what = what;
		this.report = report;
	}

	void run(Runnable action) {
		try {
			action.run();
			failing = false;
		} catch (RuntimeException e) {
			if (!failing) {
				report.failed(what, e);
			}
			failing = true;
		}
	}
}
