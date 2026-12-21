package black.quickcreate;

import black.graft.Nullable;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

/**
 * What one tree or build changed, so /qc undo can put it back: the blocks it replaced, with their block entities' saved
 * data (a chest's contents, a sign's words), and the mobs it brought. It's noted as the build goes, a block or a command
 * at a time, so it costs nothing up front; it's kept in memory only.
 */
final class Change {
	/** The tag on every mob a build brings: {@code @e[tag=quickcreate_built]}. */
	static final String TAG = "quickcreate_built";
	/** Blocks are put back as /fill puts them: players see it, neighbours aren't woken, and a container doesn't spill. */
	static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
	/** As {@link #FLAGS}, but no neighbour changes shape, falls, flows or drops either: for a build that placed its blocks so. */
	static final int STILL = FLAGS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_ON_PLACE;

	private final String name;
	final ServerLevel level;
	private final BlockPos at;
	private final int flags;
	private final Snapshot<BlockState> blocks = new Snapshot<>();
	/** The saved data of the block entities in {@link #blocks}, by index there. */
	private final Map<Integer, CompoundTag> blockEntities = new HashMap<>();
	/** The mobs it brought, and the chunk each was made in. */
	private final Map<UUID, Long> mobs = new LinkedHashMap<>();
	/** How many of {@link #blocks} are still to be put back, once an undo has started. */
	private int left = -1;

	/**
	 * @param name what it is, "palace" or "monstrous tree"
	 * @param at   where the player was told it is
	 */
	Change(String name, ServerLevel level, BlockPos at) {
		this(name, level, at, FLAGS);
	}

	/** @param flags what the build places its blocks with, {@link #FLAGS} or {@link #STILL}; they're put back with the same */
	Change(String name, ServerLevel level, BlockPos at, int flags) {
		this.name = name;
		this.level = level;
		this.at = at;
		this.flags = flags;
	}

	/** "the palace at 10, 64, -3" */
	String what() {
		return "the " + name + " at " + at.toShortString();
	}

	/** Notes what's at {@code pos}, which is about to be replaced. */
	void before(BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		note(pos.asLong(), state, state.hasBlockEntity() ? saved(pos) : null);
	}

	private void note(long pos, BlockState state, @Nullable CompoundTag blockEntity) {
		int i = blocks.add(pos, state);
		if (blockEntity != null) {
			blockEntities.put(i, blockEntity);
		}
	}

	private @Nullable CompoundTag saved(BlockPos pos) {
		BlockEntity be = level.getBlockEntity(pos);
		return be == null ? null : be.saveWithoutMetadata(level.registryAccess());
	}

	/** Notes a mob it brought, and tags it. */
	void made(Entity mob) {
		mob.addTag(TAG);
		mobs.put(mob.getUUID(), ChunkPos.pack(mob.blockPosition()));
	}

	/** How many block changes it has noted. */
	int blocks() {
		return blocks.size();
	}

	/** What's in the box {@code from}..{@code to} now, to see after a command what the command changed. */
	Look look(BlockPos from, BlockPos to) {
		return new Look(from, to);
	}

	/**
	 * What was in a box before a command. Places in chunks that aren't loaded are left out: a command can't change them.
	 */
	final class Look {
		private final long[] positions;
		private final BlockState[] states;
		private final Map<Integer, CompoundTag> saved = new HashMap<>();
		private int count;

		private Look(BlockPos from, BlockPos to) {
			int volume = Math.toIntExact((long) (to.getX() - from.getX() + 1) * (to.getY() - from.getY() + 1) * (to.getZ() - from.getZ() + 1));
			positions = new long[volume];
			states = new BlockState[volume];
			for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
				if (!level.isLoaded(pos)) {
					continue;
				}
				BlockState state = level.getBlockState(pos);
				positions[count] = pos.asLong();
				states[count] = state;
				if (state.hasBlockEntity()) {
					CompoundTag tag = saved(pos);
					if (tag != null) {
						saved.put(count, tag);
					}
				}
				count++;
			}
		}

		/** Notes, for every place the command changed, what was there before it. */
		void keepChanged() {
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int i = 0; i < count; i++) {
				pos.set(positions[i]);
				CompoundTag tag = saved.get(i);
				// A block entity may have changed inside (a chest refilled) with its block the same.
				if (tag != null || level.getBlockState(pos) != states[i]) {
					note(positions[i], states[i], tag);
				}
			}
		}
	}

	/** Every chunk it changed a block in or made a mob in, packed as {@link ChunkPos#pack} packs them. */
	LongSet chunks() {
		LongSet chunks = new LongOpenHashSet();
		for (int i = 0; i < blocks.size(); i++) {
			long p = blocks.place(i);
			chunks.add(ChunkPos.pack(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4));
		}
		chunks.addAll(mobs.values());
		return chunks;
	}

	/** Whether the mobs in the chunks its mobs were made in are loaded, so they can be found. */
	boolean mobsLoaded() {
		return mobs.values().stream().allMatch(level::areEntitiesLoaded);
	}

	/** Removes the mobs it brought, and returns how many couldn't be found: wandered off to chunks that aren't loaded. */
	int removeMobs() {
		int missing = 0;
		for (UUID id : mobs.keySet()) {
			Entity mob = level.getEntity(id);
			if (mob == null) {
				missing++;
			} else {
				mob.discard();
			}
		}
		mobs.clear();
		return missing;
	}

	/** Puts back up to {@code most} blocks, newest change first; true when every one is back. */
	boolean restore(int most) {
		if (left < 0) {
			left = blocks.size();
		}
		for (int end = Math.max(0, left - most); left > end;) {
			left--;
			putBack(left);
		}
		return left == 0;
	}

	private void putBack(int i) {
		BlockPos pos = BlockPos.of(blocks.place(i));
		BlockState state = blocks.thing(i);
		level.setBlock(pos, state, flags);
		CompoundTag tag = blockEntities.get(i);
		if (tag != null) {
			BlockEntity be = level.getBlockEntity(pos);
			if (be != null) {
				be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
				be.setChanged();
				level.getChunkSource().blockChanged(pos);
			}
		}
	}
}
