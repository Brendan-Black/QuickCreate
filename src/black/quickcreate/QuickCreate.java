package black.quickcreate;

import black.graft.Mod;
import black.graft.Setup;
import black.graft.event.ServerStarting;
import black.graft.event.ServerStopping;
import black.graft.event.ServerTick;
import net.minecraft.server.MinecraftServer;

/**
 * QuickCreate: the /qc commands, on the server only. Players' games don't need it, since everything it makes is
 * vanilla.
 *
 * <p>Nothing it does on a tick, or as the server starts or stops, can crash the server: Graft lets an exception from a
 * listener do that, so each part runs under a {@link Guard}, and each fountain, tree, build, village and undo is a job that's
 * stopped on its own if it fails ({@link Jobs}).
 */
public final class QuickCreate implements Mod {
	private final Guard install = new Guard("putting /qc into the server's commands", Log::failed);
	private final Guard leftovers = new Guard("letting go of the chunks QuickCreate left force-loaded", Log::failed);
	private final Guard fountains = new Guard("running the fountains", Log::failed);
	private final Guard trees = new Guard("growing the trees", Log::failed);
	private final Guard builds = new Guard("running the builds", Log::failed);
	private final Guard villages = new Guard("building the villages", Log::failed);
	private final Guard undos = new Guard("running the undos", Log::failed);
	private final Guard stop = new Guard("stopping QuickCreate's jobs", Log::failed);
	private final Guard release = new Guard("letting go of the chunks QuickCreate force-loaded", Log::failed);

	@Override
	public void initialize(Setup setup) {
		Log.use(setup.logger());
		setup.events().listen(ServerStarting.class, e -> install.run(() -> CommandInstall.ensure(e.server())));
		setup.events().listen(ServerTick.class, e -> tick(e.server()));
		setup.events().listen(ServerStopping.class, e -> {
			stop.run(() -> {
				Spawner.clear();
				Builder.clear();
				PlanRunner.clear();
				Villages.clear();
				Undo.clear();
			});
			// Before the worlds are saved for the last time, so no chunk is saved forced.
			release.run(() -> ForceLoads.releaseAll(e.server()));
		});
		QuickCreateTests.declare(setup);
		VillageTests.declare(setup);
	}

	private void tick(MinecraftServer server) {
		// After /reload the server's commands are rebuilt without /qc; the next tick puts it back.
		install.run(() -> CommandInstall.ensure(server));
		// The worlds are loaded by the first tick; does nothing after it.
		leftovers.run(() -> ForceLoads.clearLeftovers(server));
		fountains.run(() -> Spawner.tick(server));
		trees.run(() -> Builder.tick(server));
		builds.run(() -> PlanRunner.tick(server));
		villages.run(() -> Villages.tick(server));
		undos.run(() -> Undo.tick(server));
	}
}
