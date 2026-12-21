package black.quickcreate;

import black.graft.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.FeaturePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * Where everything in a village goes. Minecraft lays the village out, as it does when it generates one, but for the land
 * as it generated it; this fits that layout to the land as it is now. Each house is moved to its ground's height, and is
 * left out where it would stand on something built, in deep water, or on too steep a slope. {@link #find} tries several
 * layouts and keeps the best. Nothing in the world is changed: {@link Villages} builds the plan.
 */
final class VillagePlan {
	/** Why a house can't stand where the layout has it, with what to tell whoever asked for the village. */
	enum Obstacle {
		WATER("there's too much water here for a village; try on dry land"),
		STEEP("the land here is too steep for a village; try somewhere flatter"),
		BUILT("there's no room for a village here without knocking down what's built; try further away"),
		UNLOADED("the land around here hasn't loaded yet; wait a moment and try again");

		final String why;

		Obstacle(String why) {
			this.why = why;
		}
	}

	/** What a piece of the layout is. */
	enum Role {
		/** Stands on ground of its own, levelled for it: the bell's square, houses, farms, pens. */
		HOUSE,
		/** Belongs to the piece before it that it's joined to, and moves with it: villagers, animals, a well's bottom. */
		INSIDE,
		/** Follows the land. */
		STREET,
		/** A lamp, a tree, a pile of hay: stands on the ground as it is. */
		DECORATION
	}

	/** A piece of the village, already moved to where it goes. */
	record Part(PoolElementStructurePiece piece, Role role) {}

	/** How much a layout may ask of the land. */
	private record Limits(int fill, int cut, double wet) {}

	/** Tried on every layout first; the second only when none has room with the first. */
	private static final List<Limits> LIMITS = List.of(new Limits(4, 5, 0.25), new Limits(9, 11, 0.5));
	/** How many layouts are laid out, and the longest that may take, in nanoseconds, once there's one that will do. */
	private static final int LAYOUTS = 10;
	private static final long LONG_ENOUGH = 400_000_000L, TOO_LONG = 1_500_000_000L;
	/** The fewest beds and houses that make a village, and how many are plenty, so no more layouts are tried. */
	static final int FEWEST_BEDS = 4, FEWEST_HOUSES = 3;
	private static final int PLENTY_OF_BEDS = 10, PLENTY_OF_HOUSES = 9;
	/** The fewest columns a piece stands on for its ground to be levelled. */
	private static final int LEVELLED = 9;
	/** How near something built a house may be. */
	private static final int CLEAR_OF_BUILT = 2;
	/** How far a house may be above or below the street at its door. */
	private static final int OFF_STREET = 2;
	/** How far from the place asked for a village's middle may be, in chunks, and what each chunk counts for against its land. */
	private static final int MIDDLE_REACH = 3;
	private static final double MIDDLE_FAR = 0.04;
	/** The land looked at to choose a middle: how far around it, and every how many blocks. */
	private static final int LOOKED_AT = 24, LOOKED_AT_EVERY = 4;
	/** How far off the middle height land may be before it counts against a middle, in blocks. */
	private static final int EVEN = 5;
	/** How many layouts are tried on each middle before the next best. */
	private static final int LAYOUTS_EACH = 2;
	/** The most columns in a street that only ends one, and the most it may climb. */
	private static final int STREET_END = 64, STREET_CLIMB = 5;

	final VillageKind kind;
	final List<Part> parts;
	/** The height of every column to be levelled, cleared or paved. */
	final Map<Long, Integer> heights;
	/** The columns under the houses. */
	final Set<Long> underHouses;
	final Land land;
	final long seed;
	final int houses, beds, villagers;

	private VillagePlan(VillageKind kind, List<Part> parts, Map<Long, Integer> heights, Set<Long> underHouses, Land land, long seed, int houses, int beds,
		int villagers) {
		this.kind = kind;
		this.parts = List.copyOf(parts);
		this.heights = heights;
		this.underHouses = underHouses;
		this.land = land;
		this.seed = seed;
		this.houses = houses;
		this.beds = beds;
		this.villagers = villagers;
	}

	private boolean enough() {
		return beds >= FEWEST_BEDS && houses >= FEWEST_HOUSES && villagers > 0;
	}

	private boolean plenty() {
		return beds >= PLENTY_OF_BEDS && houses >= PLENTY_OF_HOUSES && villagers > 0;
	}

	private int worth() {
		return beds + 2 * houses;
	}

	/** The box around everything it changes, a little more. */
	BoundingBox bounds() {
		return BoundingBox.encapsulatingBoxes(parts.stream().map(p -> p.piece().getBoundingBox()).toList()).orElseThrow().inflatedBy(16);
	}

	/** "12 houses and farms, 14 beds and 11 villagers" */
	String holds() {
		return houses + " houses and farms, " + beds + " beds and " + villagers + " villagers";
	}

	/** The middle of its square, where its bell is. */
	BlockPos square() {
		return parts.getFirst().piece().getBoundingBox().getCenter();
	}

	/** The kind of village that suits the biome on the ground at {@code at}: the plains' where none does. */
	static VillageKind suiting(ServerLevel level, BlockPos at) {
		BlockPos pos = Land.loaded(level, at.getX(), at.getZ()) ? level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, at) : at;
		Holder<Biome> biome = level.getBiome(pos);
		if (biome.is(BiomeTags.HAS_VILLAGE_DESERT)) {
			return VillageKind.DESERT;
		} else if (biome.is(BiomeTags.HAS_VILLAGE_SAVANNA)) {
			return VillageKind.SAVANNA;
		} else if (biome.is(BiomeTags.HAS_VILLAGE_TAIGA)) {
			return VillageKind.TAIGA;
		} else if (biome.is(BiomeTags.HAS_VILLAGE_SNOWY) || biome.value().coldEnoughToSnow(pos, level.getSeaLevel())) {
			return VillageKind.SNOWY;
		}
		return VillageKind.PLAINS;
	}

	private static ResourceKey<Structure> structure(VillageKind kind) {
		return switch (kind) {
			case PLAINS -> BuiltinStructures.VILLAGE_PLAINS;
			case DESERT -> BuiltinStructures.VILLAGE_DESERT;
			case SAVANNA -> BuiltinStructures.VILLAGE_SAVANNA;
			case SNOWY -> BuiltinStructures.VILLAGE_SNOWY;
			case TAIGA -> BuiltinStructures.VILLAGE_TAIGA;
		};
	}

	/**
	 * The best village there's room for around {@code middle}.
	 *
	 * @throws NoRoom if there's none, saying why
	 */
	static VillagePlan find(ServerLevel level, BlockPos middle, VillageKind kind, RandomSource random) throws NoRoom {
		if (level.dimensionType().hasCeiling()) {
			throw new NoRoom("a village needs open sky, and there's none in this dimension");
		}
		Holder<Structure> structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(structure(kind))
			.orElseThrow(() -> new NoRoom("this world has no " + kind.word() + " villages"));
		if (!Land.loaded(level, middle.getX(), middle.getZ())) {
			throw new NoRoom(Obstacle.UNLOADED.why);
		}
		Land land = new Land(level);
		Map<Obstacle, Integer> obstacles = new EnumMap<>(Obstacle.class);
		List<Layout> layouts = new ArrayList<>();
		List<ChunkPos> middles = middles(land, middle);
		long began = System.nanoTime();
		VillagePlan best = null;
		for (Limits limits : LIMITS) {
			for (int i = 0; i < LAYOUTS; i++) {
				if (i == layouts.size()) {
					// Laying one out takes a tenth of a second or so; fitting one already laid out takes next to nothing.
					if (System.nanoTime() - began > (best == null ? TOO_LONG : LONG_ENOUGH)) {
						break;
					}
					layouts.add(Layout.of(level, structure, middles.get(i / LAYOUTS_EACH), random.nextLong()));
				}
				VillagePlan plan = layouts.get(i).fit(kind, land, limits, obstacles);
				if (plan != null && plan.enough() && (best == null || plan.worth() > best.worth())) {
					best = plan;
				}
				if (best != null && best.plenty()) {
					break;
				}
			}
			if (best != null) {
				return best.moved();
			}
		}
		throw new NoRoom(obstacles.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey().why)
			.orElse("Minecraft couldn't lay out a village here; try again, or somewhere else"));
	}

	/** The chunks a village's middle could be in, best first: those with the most dry, even, empty land around them, and nearest. */
	private static List<ChunkPos> middles(Land land, BlockPos asked) {
		Map<ChunkPos, Double> against = new HashMap<>();
		for (int dx = -MIDDLE_REACH; dx <= MIDDLE_REACH; dx++) {
			for (int dz = -MIDDLE_REACH; dz <= MIDDLE_REACH; dz++) {
				ChunkPos chunk = new ChunkPos((asked.getX() >> 4) + dx, (asked.getZ() >> 4) + dz);
				against.put(chunk, unfit(land, chunk) + MIDDLE_FAR * Math.hypot(dx, dz));
			}
		}
		return against.entrySet().stream().sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).toList();
	}

	/** How much of the land around the middle of {@code chunk} a village couldn't use, from 0 to 1. */
	private static double unfit(Land land, ChunkPos chunk) {
		List<Land.Column> around = new ArrayList<>();
		for (int x = -LOOKED_AT; x <= LOOKED_AT; x += LOOKED_AT_EVERY) {
			for (int z = -LOOKED_AT; z <= LOOKED_AT; z += LOOKED_AT_EVERY) {
				around.add(land.at(Grading.column((chunk.x() << 4) + x, (chunk.z() << 4) + z)));
			}
		}
		int[] heights = around.stream().filter(Land.Column::free).mapToInt(Land.Column::surface).sorted().toArray();
		int median = heights.length == 0 ? 0 : heights[heights.length / 2];
		return around.stream().filter(c -> !c.free() || c.wet() || Math.abs(c.surface() - median) > EVEN).count() / (double) around.size();
	}

	/** Why there's no village, in one line for whoever asked. */
	static final class NoRoom extends Exception {
		private static final long serialVersionUID = 1L;

		NoRoom(String why) {
			super(why);
		}

		String why() {
			return String.valueOf(getMessage());
		}
	}

	/** This plan with its pieces moved to where they go; the lifts are worked out first, as a layout is tried twice. */
	private VillagePlan moved() {
		parts.forEach(p -> {
			Integer lift = lifts.get(p.piece());
			if (lift != null) {
				p.piece().move(0, lift, 0);
			}
		});
		return this;
	}

	private Map<PoolElementStructurePiece, Integer> lifts = Map.of();

	/** What one piece would write, found by letting Minecraft place it on nothing. */
	private static final class Drawn implements LevelView {
		private final Map<BlockPos, BlockState> blocks = new HashMap<>();
		private int villagers;

		@Override
		public BlockState block(BlockPos pos) {
			return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
		}

		@Override
		public boolean put(BlockPos pos, BlockState state) {
			blocks.put(pos, state);
			return true;
		}

		@Override
		public @Nullable BlockEntity blockEntity(BlockPos pos) {
			return null;
		}

		@Override
		public int height(int x, int z) {
			return 0;
		}

		@Override
		public void add(Entity entity) {
			if (entity instanceof Villager) {
				villagers++;
			}
		}

		/** The columns with a block no higher than {@code highest}. */
		Set<Long> columns(int highest) {
			Set<Long> columns = new HashSet<>();
			blocks.forEach((p, state) -> {
				if (p.getY() <= highest && !state.isAir() && !state.is(Blocks.STRUCTURE_VOID)) {
					columns.add(Grading.column(p.getX(), p.getZ()));
				}
			});
			return columns;
		}

		int beds() {
			return (int) blocks.values().stream().filter(s -> s.is(BlockTags.BEDS)).count() / 2;
		}
	}

	/**
	 * A piece as Minecraft laid it out.
	 *
	 * @param parent  the piece it's inside or beside, by index; -1 for the first
	 * @param door    the column of the street or square it's joined to, and the height Minecraft took it to have
	 * @param columns the columns it stands on
	 */
	private record Laid(PoolElementStructurePiece piece, Role role, int parent, long door, int doorHeight, Set<Long> columns, int beds, int villagers) {
		/** The first free height over its bottom layer, which replaces the ground's top. */
		int floor() {
			return piece.getBoundingBox().minY() + piece.getGroundLevelDelta();
		}
	}

	/** A village as Minecraft laid it out, for the land as it generated it. */
	private record Layout(List<Laid> pieces, long seed) {
		static Layout of(ServerLevel level, Holder<Structure> structure, ChunkPos middle, long seed) {
			var source = level.getChunkSource();
			var generator = source.getGenerator();
			StructureStart start = structure.value().generate(structure, level.dimension(), level.registryAccess(), generator, generator.getBiomeSource(),
				source.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED), source.randomState(), level.getStructureTemplateManager(), seed,
				middle, 0, level, _ -> true);
			List<Laid> laid = new ArrayList<>();
			RandomSource random = RandomSource.create(seed);
			for (StructurePiece piece : start.isValid() ? start.getPieces() : List.<StructurePiece>of()) {
				if (!(piece instanceof PoolElementStructurePiece p)) {
					continue;
				}
				if (laid.isEmpty() && abandoned(p)) {
					break;
				}
				boolean street = p.getElement().getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING;
				JigsawJunction door = p.getJunctions().isEmpty() ? null : p.getJunctions().getFirst();
				BlockPos at = door == null || laid.isEmpty() ? p.getBoundingBox().getCenter() : new BlockPos(door.getSourceX(), 0, door.getSourceZ());
				int parent = parent(laid, at);
				Drawn drawn = new Drawn();
				if (!(p.getElement() instanceof FeaturePoolElement)) {
					WorldGenLevel nothing = LevelView.of(level, drawn);
					p.place(nothing, level.structureManager(), generator, random, BoundingBox.infinite(), at, false);
				}
				Set<Long> columns = drawn.columns(street ? Integer.MAX_VALUE : p.getBoundingBox().minY() + 2);
				Role role = role(p, street, parent < 0 ? null : laid.get(parent), door, columns);
				int doorHeight = generator.getFirstFreeHeight(at.getX(), at.getZ(), Heightmap.Types.WORLD_SURFACE_WG, level, source.randomState());
				laid.add(new Laid(p, role, parent, Grading.column(at.getX(), at.getZ()), doorHeight, columns, drawn.beds(), drawn.villagers));
			}
			return new Layout(laid, seed);
		}

		/** Whether it's the square of an abandoned village, whose villagers are zombies. */
		private static boolean abandoned(PoolElementStructurePiece square) {
			return square.getElement() instanceof SinglePoolElement e && e.getTemplateLocation().getPath().contains("/zombie/");
		}

		private static Role role(PoolElementStructurePiece p, boolean street, @Nullable Laid parent, @Nullable JigsawJunction door, Set<Long> columns) {
			if (street) {
				return Role.STREET;
			} else if (parent != null && door != null && door.getDestProjection() == StructureTemplatePool.Projection.RIGID) {
				return Role.INSIDE;
			}
			return parent == null || columns.size() >= LEVELLED && !(p.getElement() instanceof FeaturePoolElement) ? Role.HOUSE : Role.DECORATION;
		}

		/** The newest piece laid so far that {@code at} is in; -1 if there's none. */
		private static int parent(List<Laid> laid, BlockPos at) {
			for (int i = laid.size() - 1; i >= 0; i--) {
				BoundingBox box = laid.get(i).piece().getBoundingBox();
				if (at.getX() >= box.minX() && at.getX() <= box.maxX() && at.getZ() >= box.minZ() && at.getZ() <= box.maxZ()) {
					return i;
				}
			}
			return laid.isEmpty() ? -1 : 0;
		}

		/** This layout on the land as it is; null if its square has no room. Counts what kept houses out in {@code obstacles}. */
		@Nullable
		VillagePlan fit(VillageKind kind, Land land, Limits limits, Map<Obstacle, Integer> obstacles) {
			Map<Integer, Integer> lifts = new HashMap<>();
			List<Grading.Footprint> footprints = new ArrayList<>();
			Set<Long> flat = new HashSet<>();
			int houses = 0;
			for (int i = 0; i < pieces.size(); i++) {
				Laid house = pieces.get(i);
				if (house.role() != Role.HOUSE) {
					continue;
				}
				int floor = floor(house, i == 0, land);
				Obstacle obstacle = obstacle(house, floor, land, limits);
				if (obstacle != null) {
					obstacles.merge(obstacle, 1, Integer::sum);
					if (i == 0) {
						return null;
					}
				} else if (house.columns().stream().noneMatch(flat::contains)) {
					lifts.put(i, floor - house.floor());
					footprints.add(new Grading.Footprint(house.columns(), floor));
					flat.addAll(house.columns());
					houses += i == 0 ? 0 : 1;
				}
			}
			Set<Integer> streets = streets(land, lifts.keySet());
			Set<Long> paved = new HashSet<>();
			for (int i : streets) {
				pieces.get(i).columns().stream().filter(c -> !flat.contains(c) && land.at(c).free() && !land.at(c).wet() && !land.builtNear(c, 1))
					.forEach(paved::add);
			}
			Map<Long, Integer> heights = Grading.heights(c -> {
				Land.Column at = land.at(c);
				return at.free() && !land.builtNear(c, 1) ? OptionalInt.of(at.ground()) : OptionalInt.empty();
			}, footprints, paved, limits.fill() + 2);
			List<Part> parts = new ArrayList<>();
			Map<PoolElementStructurePiece, Integer> moves = new HashMap<>();
			int beds = 0, villagers = 0;
			for (int i = 0; i < pieces.size(); i++) {
				Laid p = pieces.get(i);
				switch (p.role()) {
					case HOUSE -> {}
					case STREET -> {
						if (streets.contains(i)) {
							lifts.put(i, 0);
						}
					}
					case INSIDE -> {
						Integer lift = lifts.get(p.parent());
						if (lift != null) {
							lifts.put(i, lift);
						}
					}
					case DECORATION -> {
						BlockPos centre = p.piece().getBoundingBox().getCenter();
						long c = Grading.column(centre.getX(), centre.getZ());
						Land.Column at = land.at(c);
						if (lifts.containsKey(p.parent()) && at.free() && !at.wet() && !flat.contains(c) && !land.builtNear(c, 1)) {
							lifts.put(i, heights.getOrDefault(c, at.ground()) - p.doorHeight());
						}
					}
				}
				Integer lift = lifts.get(i);
				if (lift != null) {
					parts.add(new Part(p.piece(), p.role()));
					moves.put(p.piece(), lift);
					beds += p.beds();
					villagers += p.villagers();
				}
			}
			VillagePlan plan = new VillagePlan(kind, parts, heights, Set.copyOf(flat), land, seed, houses, beds, villagers);
			plan.lifts = moves;
			return plan;
		}

		/** The height a house's ground should have: the middle height of the land under it, near that of the street at its door. */
		private static int floor(Laid house, boolean square, Land land) {
			int[] ground = house.columns().stream().map(land::at).filter(Land.Column::loaded).mapToInt(Land.Column::surface).sorted().toArray();
			if (ground.length == 0) {
				return house.floor();
			}
			int median = ground[ground.length / 2];
			Land.Column door = land.at(house.door());
			if (square || !door.loaded()) {
				return median;
			}
			int level = door.surface() + house.floor() - house.doorHeight();
			return Math.clamp(median, level - OFF_STREET, level + OFF_STREET);
		}

		/** What keeps a house from standing with its floor at {@code floor}; null if nothing does. */
		private static @Nullable Obstacle obstacle(Laid house, int floor, Land land, Limits limits) {
			Collection<Long> columns = house.columns();
			if (!columns.stream().allMatch(c -> land.at(c).loaded())) {
				return Obstacle.UNLOADED;
			}
			for (long c : columns) {
				int ground = land.at(c).ground();
				if (land.builtNear(c, CLEAR_OF_BUILT) || ground > floor && land.builtBetween(c, floor - 1, ground)) {
					return Obstacle.BUILT;
				}
			}
			int wet = 0;
			boolean steep = false;
			for (long c : columns) {
				Land.Column at = land.at(c);
				wet += at.wet() ? 1 : 0;
				steep |= floor - at.ground() > limits.fill() || at.ground() - floor > limits.cut();
			}
			return wet > columns.size() * limits.wet() ? Obstacle.WATER : steep ? Obstacle.STEEP : null;
		}

		/** The streets to lay: those on the way to a house, and the short ends beside them that aren't in water or up a cliff. */
		private Set<Integer> streets(Land land, Set<Integer> houses) {
			Set<Integer> needed = new HashSet<>();
			for (int house : houses) {
				for (int i = pieces.get(house).parent(); i > 0 && needed.add(i); i = pieces.get(i).parent()) {}
			}
			Set<Integer> streets = new HashSet<>();
			for (int i = 1; i < pieces.size(); i++) {
				Laid p = pieces.get(i);
				if (p.role() == Role.STREET && (needed.contains(i) || needed.contains(p.parent()) && p.columns().size() <= STREET_END && !bad(p, land))) {
					streets.add(i);
				}
			}
			return streets;
		}

		private static boolean bad(Laid street, Land land) {
			List<Land.Column> free = street.columns().stream().map(land::at).filter(Land.Column::free).toList();
			long wet = free.stream().filter(Land.Column::wet).count();
			int low = free.stream().mapToInt(Land.Column::surface).min().orElse(0), high = free.stream().mapToInt(Land.Column::surface).max().orElse(0);
			return free.size() < street.columns().size() / 2 || wet * 2 >= free.size() || high - low > STREET_CLIMB;
		}
	}
}
