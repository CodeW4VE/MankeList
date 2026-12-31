package xyz.w4ve.mankelist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Stocking areas: 3D boxes (per dimension) where the community drops off the
 * materials. The server scans the containers inside them (chests, barrels,
 * placed shulkers... any BlockEntity that is a Container, nested
 * shulker/bundle contents included) and derives how much of each material is
 * "stocked". Persisted in config/mankelist-stockareas.json.
 */
public final class StockAreas {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Normalized box (min/max per axis) in one specific dimension. */
	public record Area(String dimension, int x1, int y1, int z1, int x2, int y2, int z2, String list) {
		/** @param list the only list these chests are for, or "" for all of them */
		public static Area of(String dimension, BlockPos a, BlockPos b, String list) {
			return new Area(dimension,
					Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
					Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()), list == null ? "" : list);
		}

		public boolean contains(BlockPos pos) {
			return pos.getX() >= this.x1 && pos.getX() <= this.x2
					&& pos.getY() >= this.y1 && pos.getY() <= this.y2
					&& pos.getZ() >= this.z1 && pos.getZ() <= this.z2;
		}

		public String describe() {
			return String.format(Locale.US, "%s (%d %d %d) -> (%d %d %d)%s",
					this.dimension, this.x1, this.y1, this.z1, this.x2, this.y2, this.z2,
					this.list.isEmpty() ? "" : " for '" + this.list + "'");
		}

		/** Short form for players: the middle of the box. */
		public String where() {
			String dim = this.dimension.substring(this.dimension.indexOf(':') + 1).replace("the_", "");
			return String.format(Locale.US, "%d %d %d (%s)", (this.x1 + this.x2) / 2, this.y1, (this.z1 + this.z2) / 2, dim);
		}

		private String key(int cx, int cz) {
			return this.dimension + "|" + this.x1 + "," + this.y1 + "," + this.z1 + "," + this.x2 + "," + this.y2 + ","
					+ this.z2 + "|" + cx + "," + cz;
		}
	}

	private final Path file;
	private final Path cacheFile;
	private final List<Area> areas = new ArrayList<>();
	/** area + chunk → what was in it the last time it was loaded. */
	private Map<String, Map<String, Integer>> lastSeen = new HashMap<>();
	private boolean cacheDirty = false;

	public StockAreas(Path file) {
		this.file = file;
		this.cacheFile = file.resolveSibling("mankelist-stockcache.json");
		load();
		loadCache();
	}

	public List<Area> list() {
		return List.copyOf(this.areas);
	}

	public void add(Area area) {
		this.areas.add(area);
		save();
	}

	/** Removes area number {@code n} (1-based, as /ml stockarea list shows them); null when there is no such area. */
	public Area remove(int n) {
		if (n < 1 || n > this.areas.size()) {
			return null;
		}
		Area gone = this.areas.remove(n - 1);
		save();
		return gone;
	}

	/** The areas a list can be delivered to: its own ones, or the shared ones when it has none. */
	public List<Area> forList(String list) {
		List<Area> own = this.areas.stream().filter(a -> a.list().equals(list)).toList();
		return own.isEmpty() ? this.areas.stream().filter(a -> a.list().isEmpty()).toList() : own;
	}

	public int clear() {
		int n = this.areas.size();
		this.areas.clear();
		save();
		return n;
	}

	/**
	 * What is stored: "" → the shared areas, list name → the areas of that
	 * list. A chunk that is not loaded counts as it was when it last was, so
	 * nobody has to stand next to the chests for the numbers to stay.
	 *
	 * {@code complete} is false when some chunk was never seen loaded: then a
	 * lower number may just be ignorance and must not replace a higher one.
	 */
	public record Scan(Map<String, Map<String, Integer>> byList, boolean complete) {}

	public Scan scan(MinecraftServer server) {
		Map<String, Map<String, Integer>> out = new HashMap<>();
		boolean complete = true;
		java.util.Set<String> used = new java.util.HashSet<>();
		java.util.Set<BlockPos> counted = new java.util.HashSet<>(); // overlapping areas: a chest counts once
		for (Area area : this.areas) {
			ServerLevel level = findLevel(server, area.dimension());
			Map<String, Integer> sum = out.computeIfAbsent(area.list(), k -> new HashMap<>());
			for (int cx = area.x1() >> 4; cx <= area.x2() >> 4; cx++) {
				for (int cz = area.z1() >> 4; cz <= area.z2() >> 4; cz++) {
					String key = area.key(cx, cz);
					used.add(key);
					if (level != null && level.hasChunk(cx, cz)) {
						Map<String, Integer> now = new HashMap<>();
						for (Map.Entry<BlockPos, BlockEntity> en : level.getChunk(cx, cz).getBlockEntities().entrySet()) {
							if (!area.contains(en.getKey()) || !(en.getValue() instanceof Container container)
									|| !counted.add(en.getKey())) {
								continue;
							}
							for (int slot = 0; slot < container.getContainerSize(); slot++) {
								InventoryCounter.countStack(container.getItem(slot), now);
							}
						}
						if (!now.equals(this.lastSeen.put(key, now))) {
							this.cacheDirty = true;
						}
					}
					Map<String, Integer> known = this.lastSeen.get(key);
					if (known == null) {
						complete = false;
					} else {
						known.forEach((id, n) -> sum.merge(id, n, Integer::sum));
					}
				}
			}
		}
		if (this.lastSeen.keySet().retainAll(used)) {
			this.cacheDirty = true;
		}
		if (this.cacheDirty) {
			saveCache();
		}
		return new Scan(out, complete);
	}

	static ServerLevel findLevel(MinecraftServer server, String dimension) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.dimension().location().toString().equals(dimension)) {
				return level;
			}
		}
		return null;
	}

	// --- persistence ---

	private static class AreaJson {
		String dimension;
		int[] from;
		int[] to;
		String list;
	}

	private static class FileJson {
		List<AreaJson> areas;
	}

	private void load() {
		if (!Files.exists(this.file)) {
			return;
		}
		try (Reader r = Files.newBufferedReader(this.file, StandardCharsets.UTF_8)) {
			FileJson f = GSON.fromJson(r, FileJson.class);
			if (f != null && f.areas != null) {
				for (AreaJson a : f.areas) {
					if (a.dimension != null && a.from != null && a.to != null
							&& a.from.length == 3 && a.to.length == 3) {
						this.areas.add(Area.of(a.dimension,
								new BlockPos(a.from[0], a.from[1], a.from[2]),
								new BlockPos(a.to[0], a.to[1], a.to[2]), a.list));
					}
				}
			}
			MankeList.LOGGER.info("[MankeList] {} stocking area(s) loaded", this.areas.size());
		} catch (Exception e) {
			MankeList.LOGGER.warn("[MankeList] could not read mankelist-stockareas.json", e);
		}
	}

	private void save() {
		try {
			FileJson f = new FileJson();
			f.areas = new ArrayList<>();
			for (Area a : this.areas) {
				AreaJson j = new AreaJson();
				j.dimension = a.dimension();
				j.from = new int[]{a.x1(), a.y1(), a.z1()};
				j.to = new int[]{a.x2(), a.y2(), a.z2()};
				j.list = a.list().isEmpty() ? null : a.list();
				f.areas.add(j);
			}
			Files.createDirectories(this.file.getParent());
			try (Writer w = Files.newBufferedWriter(this.file, StandardCharsets.UTF_8)) {
				GSON.toJson(f, w);
			}
		} catch (Exception e) {
			MankeList.LOGGER.warn("[MankeList] could not save mankelist-stockareas.json", e);
		}
	}

	private void loadCache() {
		if (!Files.exists(this.cacheFile)) {
			return;
		}
		try (Reader r = Files.newBufferedReader(this.cacheFile, StandardCharsets.UTF_8)) {
			Map<String, Map<String, Integer>> raw = GSON.fromJson(r,
					new com.google.gson.reflect.TypeToken<Map<String, Map<String, Integer>>>() {}.getType());
			if (raw != null) {
				this.lastSeen = new HashMap<>(raw);
			}
		} catch (Exception e) {
			MankeList.LOGGER.warn("[MankeList] could not read mankelist-stockcache.json", e);
		}
	}

	private void saveCache() {
		this.cacheDirty = false;
		try {
			Files.createDirectories(this.cacheFile.getParent());
			try (Writer w = Files.newBufferedWriter(this.cacheFile, StandardCharsets.UTF_8)) {
				GSON.toJson(this.lastSeen, w);
			}
		} catch (Exception e) {
			MankeList.LOGGER.warn("[MankeList] could not save mankelist-stockcache.json", e);
		}
	}
}
