package xyz.w4ve.mankelist;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Syncmatica stores every shared schematic as {@code syncmatics/<hash>.litematic}.
 * The readable name only lives in {@code <world>/syncmatica/placements.json}
 * ({@code file_name}, sometimes a full Windows path, or {@code display_name}).
 * This maps those names to their files so /ml import can offer
 * "LaCiudadela_Deco" instead of a hash.
 */
final class SyncmaticaNames {

	private SyncmaticaNames() {}

	/** Where a shared schematic stands. */
	record Placement(String hash, String dimension, int x, int y, int z, String rotation, String mirror) {
		/** Changes when the schematic is moved, so old progress is not reused. */
		String signature() {
			return String.join("|", this.hash, this.dimension, this.x + "," + this.y + "," + this.z, this.rotation, this.mirror);
		}
	}

	/** hash → placement (the first one when the same file is placed twice). */
	static Map<String, Placement> placements(MinecraftServer server) {
		Map<String, Placement> out = new LinkedHashMap<>();
		for (JsonObject p : entries(server)) {
			try {
				JsonObject origin = p.getAsJsonObject("origin");
				com.google.gson.JsonArray pos = origin.getAsJsonArray("position");
				String hash = str(p, "hash").toLowerCase(Locale.ROOT);
				out.putIfAbsent(hash, new Placement(hash, str(origin, "dimension"),
						pos.get(0).getAsInt(), pos.get(1).getAsInt(), pos.get(2).getAsInt(),
						str(p, "rotation"), str(p, "mirror")));
			} catch (Exception e) {
				MankeList.LOGGER.debug("[MankeList] placement skipped: {}", e.toString());
			}
		}
		return out;
	}

	/** Readable name → litematic file name in the import dir; empty if Syncmatica is absent. */
	static Map<String, String> read(MinecraftServer server) {
		Map<String, String> out = new LinkedHashMap<>();
		for (JsonObject p : entries(server)) {
			String hash = str(p, "hash");
			String name = cleanName(str(p, "file_name"));
			if (name.isEmpty()) {
				name = cleanName(str(p, "display_name"));
			}
			if (hash.isEmpty() || name.isEmpty()) {
				continue;
			}
			// Two placements with the same name: the first one keeps it
			out.putIfAbsent(name, hash + ".litematic");
		}
		return out;
	}

	private static java.util.List<JsonObject> entries(MinecraftServer server) {
		java.util.List<JsonObject> out = new java.util.ArrayList<>();
		if (server == null) {
			return out;
		}
		Path file = server.getWorldPath(LevelResource.ROOT).resolve("syncmatica").resolve("placements.json");
		if (!Files.isRegularFile(file)) {
			return out;
		}
		try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			JsonElement root = JsonParser.parseReader(r);
			if (root.isJsonObject() && root.getAsJsonObject().has("placements")) {
				for (JsonElement el : root.getAsJsonObject().getAsJsonArray("placements")) {
					if (el.isJsonObject()) {
						out.add(el.getAsJsonObject());
					}
				}
			}
		} catch (Exception e) {
			MankeList.LOGGER.warn("[MankeList] could not read {}: {}", file, e.toString());
		}
		return out;
	}

	/** The file for a readable name (case-insensitive, with or without .litematic), or null. */
	static String fileFor(MinecraftServer server, String name) {
		String wanted = cleanName(name).toLowerCase(Locale.ROOT);
		for (Map.Entry<String, String> en : read(server).entrySet()) {
			if (en.getKey().toLowerCase(Locale.ROOT).equals(wanted)) {
				return en.getValue();
			}
		}
		return null;
	}

	/** The readable name of a shared schematic by its hash, or null when Syncmatica does not know it. */
	static String nameForHash(MinecraftServer server, String hash) {
		String wanted = hash.toLowerCase(Locale.ROOT) + ".litematic";
		for (Map.Entry<String, String> en : read(server).entrySet()) {
			if (en.getValue().toLowerCase(Locale.ROOT).equals(wanted)) {
				return en.getKey();
			}
		}
		return null;
	}

	/** "C:\\...\\schematics\\Foo.litematic" → "Foo". */
	static String cleanName(String raw) {
		String s = raw == null ? "" : raw.trim();
		int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
		if (slash >= 0) {
			s = s.substring(slash + 1);
		}
		if (s.toLowerCase(Locale.ROOT).endsWith(".litematic")) {
			s = s.substring(0, s.length() - ".litematic".length());
		}
		return s.trim();
	}

	private static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
	}
}
