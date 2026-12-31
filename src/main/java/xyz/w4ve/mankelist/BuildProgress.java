package xyz.w4ve.mankelist;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * How much of a shared schematic is already standing, by zone. A material
 * list says what was gathered; this says what was built.
 *
 * It never loads a chunk: it looks at the ones that are loaded anyway, a
 * little every tick, and remembers what it saw in the others
 * (config/mankelist-build.json). Whoever is building keeps their chunks
 * loaded, so the numbers follow the work.
 */
public final class BuildProgress {
	private static final Gson GSON = new Gson();
	/** Time this may take out of one tick. */
	private static final long BUDGET_NANOS = 1_000_000L;

	public record Zone(String name, int built, int total) {}

	private static final class Tracked {
		String hash;
		String signature;
		Blueprint blueprint; // null while it is being read
		final Long2ObjectOpenHashMap<int[]> seen = new Long2ObjectOpenHashMap<>();
		long[] order = new long[0];
		int next = 0;
	}

	private final Path file;
	private final long passTicks;
	private final Map<String, Tracked> tracked = new HashMap<>();
	private final JsonObject saved;
	private long tick = 0;
	private long nextPass = 0;
	private boolean dirty = false;

	public BuildProgress(Path file, int seconds) {
		this.file = file;
		this.passTicks = Math.max(5, seconds) * 20L;
		this.saved = load();
	}

	/** The zones of a list, or empty when its schematic is not placed anywhere (or still being read). */
	public List<Zone> zones(String list) {
		Tracked t = this.tracked.get(list);
		if (t == null || t.blueprint == null) {
			return List.of();
		}
		int[] built = new int[t.blueprint.zones.size()];
		for (int[] chunk : t.seen.values()) {
			for (int i = 0; i < built.length && i < chunk.length; i++) {
				built[i] += chunk[i];
			}
		}
		List<Zone> out = new ArrayList<>();
		for (int i = 0; i < built.length; i++) {
			if (t.blueprint.totals[i] > 0) {
				out.add(new Zone(t.blueprint.zones.get(i), built[i], t.blueprint.totals[i]));
			}
		}
		return out;
	}

	/**
	 * Called every tick with the active lists that come from a shared
	 * schematic (name → hash). True when a number changed and the players
	 * should hear about it (at most once per pass).
	 */
	public boolean tick(MinecraftServer server, Map<String, String> hashes) {
		this.tick++;
		if (this.tick >= this.nextPass) {
			this.nextPass = this.tick + this.passTicks;
			boolean changed = this.dirty;
			this.dirty = false;
			if (changed) {
				save();
			}
			refreshPlacements(server, hashes);
			for (Tracked t : this.tracked.values()) {
				t.next = 0;
			}
			return changed;
		}
		long stop = System.nanoTime() + BUDGET_NANOS;
		for (Tracked t : this.tracked.values()) {
			if (t.blueprint == null) {
				continue;
			}
			ServerLevel level = StockAreas.findLevel(server, t.blueprint.dimension);
			while (level != null && t.next < t.order.length) {
				scan(level, t, t.order[t.next++]);
				if (System.nanoTime() > stop) {
					return false;
				}
			}
		}
		return false;
	}

	private void scan(ServerLevel level, Tracked t, long key) {
		int cx = ChunkPos.getX(key);
		int cz = ChunkPos.getZ(key);
		if (!level.hasChunk(cx, cz)) {
			return; // keep what was seen last time
		}
		LevelChunk chunk = level.getChunk(cx, cz);
		int[] built = new int[t.blueprint.zones.size()];
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (long b : t.blueprint.chunks.get(key)) {
			pos.set((cx << 4) + Blueprint.x(b), Blueprint.y(b), (cz << 4) + Blueprint.z(b));
			if (chunk.getBlockState(pos).is(t.blueprint.block(b))) {
				built[Blueprint.zone(b)]++;
			}
		}
		int[] before = t.seen.put(key, built);
		if (before == null || !java.util.Arrays.equals(before, built)) {
			this.dirty = true;
		}
	}

	/** Starts, restarts or forgets schematics as lists and placements change. */
	private void refreshPlacements(MinecraftServer server, Map<String, String> hashes) {
		Set<String> gone = new HashSet<>(this.tracked.keySet());
		gone.removeAll(hashes.keySet());
		gone.forEach(this.tracked::remove);
		if (hashes.isEmpty()) {
			return;
		}
		Map<String, SyncmaticaNames.Placement> placed = SyncmaticaNames.placements(server);
		for (Map.Entry<String, String> en : hashes.entrySet()) {
			String list = en.getKey();
			SyncmaticaNames.Placement at = placed.get(en.getValue());
			Tracked t = this.tracked.get(list);
			if (at == null) {
				this.tracked.remove(list); // not shared any more
				continue;
			}
			if (t != null && t.signature.equals(at.signature())) {
				continue;
			}
			Path litematic = MankeList.syncmaticFile(en.getValue());
			if (litematic == null) {
				continue;
			}
			Tracked fresh = new Tracked();
			fresh.hash = en.getValue();
			fresh.signature = at.signature();
			this.tracked.put(list, fresh);
			CompletableFuture.supplyAsync(() -> {
				try {
					return Blueprint.read(litematic, at);
				} catch (Throwable e) {
					MankeList.LOGGER.warn("[MankeList] cannot follow the build of '{}': {}", list, e.toString());
					return null;
				}
			}).thenAccept(bp -> server.execute(() -> {
				if (bp == null || this.tracked.get(list) != fresh) {
					return;
				}
				fresh.blueprint = bp;
				fresh.order = bp.chunks.keySet().toLongArray();
				restore(fresh);
				this.dirty = true;
				this.nextPass = Math.min(this.nextPass, this.tick + 100);
				MankeList.LOGGER.info("[MankeList] following the build of '{}': {} blocks in {} chunks, zones {}",
						list, bp.total(), fresh.order.length, bp.zones);
			}));
		}
	}

	private void restore(Tracked t) {
		if (!this.saved.has(t.signature)) {
			return;
		}
		JsonObject chunks = this.saved.getAsJsonObject(t.signature);
		for (String key : chunks.keySet()) {
			long k = Long.parseLong(key);
			JsonArray arr = chunks.getAsJsonArray(key);
			if (!t.blueprint.chunks.containsKey(k) || arr.size() != t.blueprint.zones.size()) {
				continue;
			}
			int[] v = new int[arr.size()];
			for (int i = 0; i < v.length; i++) {
				v[i] = arr.get(i).getAsInt();
			}
			t.seen.put(k, v);
		}
	}

	private JsonObject load() {
		if (Files.isRegularFile(this.file)) {
			try (Reader r = Files.newBufferedReader(this.file, StandardCharsets.UTF_8)) {
				JsonObject o = GSON.fromJson(r, JsonObject.class);
				if (o != null) {
					return o;
				}
			} catch (Exception e) {
				MankeList.LOGGER.warn("[MankeList] could not read {}: {}", this.file.getFileName(), e.toString());
			}
		}
		return new JsonObject();
	}

	public void save() {
		for (Tracked t : this.tracked.values()) {
			if (t.blueprint == null) {
				continue;
			}
			JsonObject chunks = new JsonObject();
			t.seen.long2ObjectEntrySet().forEach(e -> {
				JsonArray arr = new JsonArray();
				for (int n : e.getValue()) {
					arr.add(n);
				}
				chunks.add(Long.toString(e.getLongKey()), arr);
			});
			this.saved.add(t.signature, chunks);
		}
		try {
			Files.createDirectories(this.file.getParent());
			try (Writer w = Files.newBufferedWriter(this.file, StandardCharsets.UTF_8)) {
				GSON.toJson(this.saved, w);
			}
		} catch (Exception e) {
			MankeList.LOGGER.warn("[MankeList] could not save {}", this.file.getFileName(), e);
		}
	}
}
