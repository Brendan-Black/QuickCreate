package black.quickcreate;

import black.graft.Nullable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Stands between Minecraft's structure code and a level, so what the code writes can be caught, checked or noted. The
 * code is given {@link #of a level} that asks a view for blocks, heights and entities, and the real level for the rest.
 * What would wake neighbouring blocks or make a noise does nothing.
 */
interface LevelView {
	BlockState block(BlockPos pos);

	/** Puts {@code state} at {@code pos}, if it may go there. */
	boolean put(BlockPos pos, BlockState state);

	@Nullable
	BlockEntity blockEntity(BlockPos pos);

	/** The first free height at x, z, whichever heightmap was asked for. */
	int height(int x, int z);

	/** Adds an entity, without its passengers. */
	void add(Entity entity);

	/** What the structure code asks of a level that would change more than the blocks and entities it places. */
	Set<String> IGNORED = Set.of("scheduleTick", "updateNeighborsAt", "blockUpdated", "neighborShapeChanged", "playSound", "levelEvent", "gameEvent",
		"addParticle", "setCurrentlyGenerating");

	/** A level that reads and writes through {@code view}. */
	static WorldGenLevel of(ServerLevel level, LevelView view) {
		return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class},
			(_, method, args) -> call(level, view, method, args == null ? new Object[0] : args));
	}

	private static @Nullable Object call(ServerLevel level, LevelView view, Method method, Object[] args) throws Throwable {
		String name = method.getName();
		if (args.length > 0 && args[0] instanceof BlockPos pos) {
			switch (name) {
				case "setBlock", "setBlockAndUpdate" -> {
					return view.put(pos.immutable(), (BlockState) args[1]);
				}
				case "removeBlock", "destroyBlock" -> {
					return view.put(pos.immutable(), Blocks.AIR.defaultBlockState());
				}
				case "getBlockState" -> {
					return view.block(pos);
				}
				case "getFluidState" -> {
					return view.block(pos).getFluidState();
				}
				case "isEmptyBlock" -> {
					return view.block(pos).isAir();
				}
				case "getBlockEntity" -> {
					BlockEntity be = view.blockEntity(pos);
					return args.length == 1 ? be : Optional.ofNullable(be).filter(b -> b.getType() == args[1]);
				}
				default -> {}
			}
		}
		switch (name) {
			case "addFreshEntity" -> {
				view.add((Entity) args[0]);
				return true;
			}
			case "addFreshEntityWithPassengers" -> {
				((Entity) args[0]).getSelfAndPassengers().toList().forEach(view::add);
				return null;
			}
			case "getHeight" -> {
				if (args.length == 3) {
					return view.height((Integer) args[1], (Integer) args[2]);
				} else if (args.length == 2) {
					return view.height(((BlockPos) args[1]).getX(), ((BlockPos) args[1]).getZ());
				}
				return level.getHeight();
			}
			case "getHeightmapPos" -> {
				BlockPos at = (BlockPos) args[1];
				return at.atY(view.height(at.getX(), at.getZ()));
			}
			default -> {}
		}
		if (IGNORED.contains(name)) {
			return method.getReturnType() == boolean.class ? false : null;
		}
		try {
			return method.invoke(level, args);
		} catch (InvocationTargetException e) {
			throw e.getCause() == null ? e : e.getCause();
		}
	}
}
