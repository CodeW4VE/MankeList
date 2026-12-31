package xyz.w4ve.mankelist;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Who farms how much of a material. Several players can share one material
 * ("I do 5 shulkers of buttons"), each with their own progress.
 *
 * In the state file it is a "claims" array: [{who, amount, have}]. The old
 * "claim" (a name) and "gathered" (a number) fields are still written next to
 * it, as the joined names and the total, so whatever reads the file from
 * outside (the Discord bot) keeps working; a list that only has the old
 * fields reads as one player on the whole amount.
 */
public final class Claims {

	/** One player's share: {@code amount} promised, {@code have} already farmed. */
	public record Part(String who, int amount, int have) {}

	private Claims() {}

	public static List<Part> read(JsonObject entry) {
		List<Part> out = new ArrayList<>();
		String claim = str(entry, "claim");
		if (claim.isEmpty()) {
			return out; // cleared from outside: the array is stale
		}
		int count = num(entry, "count");
		if (entry.has("claims") && entry.get("claims").isJsonArray()) {
			for (JsonElement el : entry.getAsJsonArray("claims")) {
				if (!el.isJsonObject()) {
					continue;
				}
				JsonObject o = el.getAsJsonObject();
				String who = str(o, "who");
				if (!who.isEmpty()) {
					out.add(new Part(who, Math.max(0, num(o, "amount")), Math.max(0, num(o, "have"))));
				}
			}
			if (names(out).equals(claim)) {
				return out;
			}
			out.clear(); // "claim" was rewritten by something older than us
		}
		out.add(new Part(claim, count, num(entry, "gathered")));
		return out;
	}

	public static void write(JsonObject entry, List<Part> parts) {
		if (parts.isEmpty()) {
			clear(entry);
			return;
		}
		JsonArray arr = new JsonArray();
		long have = 0;
		for (Part p : parts) {
			JsonObject o = new JsonObject();
			o.add("who", new JsonPrimitive(p.who()));
			o.add("amount", new JsonPrimitive(p.amount()));
			if (p.have() > 0) {
				o.add("have", new JsonPrimitive(p.have()));
			}
			arr.add(o);
			have += p.have();
		}
		entry.add("claims", arr);
		entry.add("claim", new JsonPrimitive(names(parts)));
		if (have > 0) {
			entry.add("gathered", new JsonPrimitive((int) Math.min(Integer.MAX_VALUE, have)));
		} else {
			entry.remove("gathered");
		}
	}

	public static void clear(JsonObject entry) {
		entry.remove("claims");
		entry.remove("claim");
		entry.remove("gathered");
	}

	public static String names(List<Part> parts) {
		return String.join(", ", parts.stream().map(Part::who).toList());
	}

	public static Part of(List<Part> parts, String who) {
		for (Part p : parts) {
			if (p.who().equalsIgnoreCase(who)) {
				return p;
			}
		}
		return null;
	}

	/** The list with {@code who}'s share replaced (amount 0 = removed). Keeps the order. */
	public static List<Part> with(List<Part> parts, Part mine) {
		List<Part> out = new ArrayList<>();
		boolean put = false;
		for (Part p : parts) {
			if (p.who().equalsIgnoreCase(mine.who())) {
				put = true;
				if (mine.amount() > 0) {
					out.add(mine);
				}
			} else {
				out.add(p);
			}
		}
		if (!put && mine.amount() > 0) {
			out.add(mine);
		}
		return out;
	}

	/** How much of {@code count} nobody has taken yet, leaving {@code except} (may be null) out. */
	public static int free(int count, List<Part> parts, String except) {
		long taken = 0;
		for (Part p : parts) {
			if (except == null || !p.who().equalsIgnoreCase(except)) {
				taken += p.amount();
			}
		}
		return (int) Math.max(0, count - taken);
	}

	/**
	 * "320", "5sb" (shulker boxes), "10st" (stacks), "all". -1 = all,
	 * -2 = not understood. Decimals are fine: "1.5sb".
	 */
	public static int parseAmount(String raw) {
		String s = raw.trim().toLowerCase(Locale.ROOT).replace(",", "");
		if (s.equals("all") || s.equals("rest")) {
			return -1;
		}
		int unit = 1;
		if (s.endsWith("sb")) {
			unit = 1728;
			s = s.substring(0, s.length() - 2);
		} else if (s.endsWith("st")) {
			unit = 64;
			s = s.substring(0, s.length() - 2);
		} else if (s.endsWith("k")) {
			unit = 1000;
			s = s.substring(0, s.length() - 1);
		}
		if (!s.matches("\\d{1,9}(\\.\\d{1,3})?")) {
			return -2;
		}
		double n = Double.parseDouble(s) * unit;
		return n > Integer.MAX_VALUE ? -2 : (int) Math.round(n);
	}

	private static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
	}

	private static int num(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e != null && e.isJsonPrimitive() ? e.getAsInt() : 0;
	}
}
