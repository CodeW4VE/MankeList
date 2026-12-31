package xyz.w4ve.mankelist;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * From "75,000 stone buttons" to "what do I actually farm": turns building
 * blocks into the thing you gather, and says how a block is obtained in
 * survival when it is not obvious (silk touch, shears, waxing, oxidizing).
 *
 * Written as rules on the ids instead of reading the recipes of the game: the
 * recipes have loops (block to ingot and back) and several ways to the same
 * item, and here the cheap one is wanted (stonecutter for stone).
 */
public final class RawMaterials {

	/** One raw material and how many blocks of the list it covers. */
	public record Raw(String id, long amount) {}

	/** How a block is obtained when just crafting or mining it is not enough. */
	public enum How { SILK_TOUCH, SHEARS, WAX, OXIDIZE, FROG, SMELT }

	private static final String MC = "minecraft:";
	private static final Set<String> WOODS = Set.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak",
			"mangrove", "cherry", "pale_oak", "crimson", "warped");
	private static final Set<String> COLORS = Set.of("white", "orange", "magenta", "light_blue", "yellow", "lime",
			"pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

	/** Shapes cut from a block: item → full block, 1 to 1 in a stonecutter unless listed. */
	private static final Map<String, String> CUT = new HashMap<>();
	static {
		CUT.put("stone_brick", "stone_bricks");
		CUT.put("mossy_stone_brick", "mossy_stone_bricks");
		CUT.put("brick", "bricks");
		CUT.put("mud_brick", "mud_bricks");
		CUT.put("nether_brick", "nether_bricks");
		CUT.put("red_nether_brick", "red_nether_bricks");
		CUT.put("end_stone_brick", "end_stone_bricks");
		CUT.put("deepslate_brick", "deepslate_bricks");
		CUT.put("deepslate_tile", "deepslate_tiles");
		CUT.put("polished_blackstone_brick", "polished_blackstone_bricks");
		CUT.put("prismarine_brick", "prismarine_bricks");
		CUT.put("tuff_brick", "tuff_bricks");
		CUT.put("purpur", "purpur_block");
		CUT.put("quartz", "quartz_block");
		CUT.put("smooth_quartz", "smooth_quartz");
	}

	/** Blocks that are one step from something simpler: id → {raw, how many raw per block}. */
	private static final Map<String, Object[]> STEP = new HashMap<>();
	private static void step(String id, String raw, double per) {
		STEP.put(id, new Object[]{raw, per});
	}
	static {
		step("stone_bricks", "stone", 1);
		step("chiseled_stone_bricks", "stone", 1);
		step("polished_andesite", "andesite", 1);
		step("polished_diorite", "diorite", 1);
		step("polished_granite", "granite", 1);
		step("polished_tuff", "tuff", 1);
		step("tuff_bricks", "tuff", 1);
		step("polished_deepslate", "cobbled_deepslate", 1);
		step("deepslate_bricks", "cobbled_deepslate", 1);
		step("deepslate_tiles", "cobbled_deepslate", 1);
		step("chiseled_deepslate", "cobbled_deepslate", 1);
		step("polished_blackstone", "blackstone", 1);
		step("polished_blackstone_bricks", "blackstone", 1);
		step("chiseled_polished_blackstone", "blackstone", 1);
		step("polished_basalt", "basalt", 1);
		step("smooth_basalt", "basalt", 1);
		step("end_stone_bricks", "end_stone", 1);
		step("purpur_block", "popped_chorus_fruit", 1);
		step("purpur_pillar", "popped_chorus_fruit", 1);
		step("smooth_quartz", "quartz", 4);
		step("quartz_block", "quartz", 4);
		step("quartz_pillar", "quartz", 4);
		step("quartz_bricks", "quartz", 4);
		step("chiseled_quartz_block", "quartz", 4);
		step("smooth_stone", "stone", 1);
		step("mud_bricks", "packed_mud", 1);
		step("glowstone", "glowstone_dust", 4);
		step("coal_block", "coal", 9);
		step("lapis_block", "lapis_lazuli", 9);
		step("redstone_block", "redstone", 9);
		step("diamond_block", "diamond", 9);
		step("emerald_block", "emerald", 9);
		step("gold_block", "gold_ingot", 9);
		step("iron_block", "iron_ingot", 9);
		step("copper_block", "copper_ingot", 9);
		step("netherite_block", "netherite_ingot", 9);
		step("raw_gold_block", "raw_gold", 9);
		step("raw_iron_block", "raw_iron", 9);
		step("raw_copper_block", "raw_copper", 9);
		step("light_weighted_pressure_plate", "gold_ingot", 2);
		step("heavy_weighted_pressure_plate", "iron_ingot", 2);
		step("iron_bars", "iron_ingot", 6 / 16.0);
		step("iron_trapdoor", "iron_ingot", 4);
		step("iron_door", "iron_ingot", 2);
		step("dark_prismarine", "prismarine_shard", 8);
		step("prismarine", "prismarine_shard", 4);
		step("prismarine_bricks", "prismarine_shard", 9);
		step("moss_carpet", "moss_block", 2 / 3.0);
	}

	private RawMaterials() {}

	/** What to gather for {@code amount} of {@code id}: raw id → exact amount (itself when it is already raw). */
	public static Map<String, Double> of(String id, double amount) {
		Map<String, Double> out = new LinkedHashMap<>();
		add(id, amount, out, 0);
		return out;
	}

	private static void add(String full, double n, Map<String, Double> out, int depth) {
		String id = full.startsWith(MC) ? full.substring(MC.length()) : full;
		if (!full.startsWith(MC) || depth > 8) {
			out.merge(full, n, Double::sum);
			return;
		}
		// Waxed and aged copper: the plain block plus a honeycomb
		if (id.startsWith("waxed_")) {
			put("honeycomb", n, out);
			add(MC + id.substring("waxed_".length()), n, out, depth + 1);
			return;
		}
		for (String age : new String[]{"exposed_", "weathered_", "oxidized_"}) {
			if (id.startsWith(age)) {
				String rest = id.substring(age.length());
				add(MC + (rest.equals("copper") ? "copper_block" : rest), n, out, depth + 1);
				return;
			}
		}
		// Copper: one block cuts into 4 cut copper, 8 slabs of it, 4 stairs
		switch (id) {
			case "cut_copper", "cut_copper_stairs", "chiseled_copper", "copper_grate" -> {
				add(MC + "copper_block", n / 4, out, depth + 1);
				return;
			}
			case "cut_copper_slab" -> {
				add(MC + "copper_block", n / 8, out, depth + 1);
				return;
			}
			case "chain" -> { // 1 ingot + 2 nuggets
				put("iron_ingot", n * 11 / 9, out);
				return;
			}
			case "lantern" -> {
				put("iron_ingot", n * 8 / 9, out);
				add(MC + "torch", n, out, depth + 1);
				return;
			}
			case "soul_lantern" -> {
				put("iron_ingot", n * 8 / 9, out);
				add(MC + "soul_torch", n, out, depth + 1);
				return;
			}
			case "torch" -> { // 4 from a coal and a stick
				put("coal", n / 4, out);
				put("oak_log", n / 32, out);
				return;
			}
			case "soul_torch" -> {
				put("coal", n / 4, out);
				put("oak_log", n / 32, out);
				put("soul_sand", n / 4, out);
				return;
			}
			case "tinted_glass" -> {
				put("sand", n / 2, out);
				put("amethyst_shard", n * 2, out);
				return;
			}
			case "glass" -> {
				put("sand", n, out);
				return;
			}
			case "glass_pane" -> {
				put("sand", n * 6 / 16, out);
				return;
			}
			case "packed_mud" -> {
				put("mud", n, out);
				put("wheat", n, out);
				return;
			}
			case "barrel" -> { // 6 planks + 2 slabs, any wood
				put("oak_log", n * 7 / 4, out);
				return;
			}
			case "rail" -> {
				put("iron_ingot", n * 6 / 16, out);
				return;
			}
			default -> { }
		}
		// Colored things: color + base
		for (String c : COLORS) {
			if (!id.startsWith(c + "_")) {
				continue;
			}
			String kind = id.substring(c.length() + 1);
			switch (kind) {
				case "carpet" -> {
					put(c + "_wool", n * 2 / 3, out);
					return;
				}
				case "stained_glass" -> {
					put("sand", n, out);
					put(c + "_dye", n / 8, out);
					return;
				}
				case "stained_glass_pane" -> {
					put("sand", n * 6 / 16, out);
					put(c + "_dye", n * 6 / 128, out);
					return;
				}
				case "concrete", "concrete_powder" -> {
					put("sand", n / 2, out);
					put("gravel", n / 2, out);
					put(c + "_dye", n / 8, out);
					return;
				}
				case "terracotta" -> {
					put("terracotta", n, out);
					put(c + "_dye", n / 8, out);
					return;
				}
				default -> { }
			}
		}
		// Wood: everything ends up in logs (4 planks each)
		for (String w : WOODS) {
			if (id.equals(w + "_planks")) {
				put(log(w), n / 4, out);
				return;
			}
			if (id.equals("stripped_" + log(w))) {
				put(log(w), n, out);
				return;
			}
			if (id.equals(w + (nether(w) ? "_hyphae" : "_wood")) || id.equals("stripped_" + w + (nether(w) ? "_hyphae" : "_wood"))) {
				put(log(w), n * 4 / 3, out);
				return;
			}
			if (id.startsWith(w + "_")) {
				double planks = switch (id.substring(w.length() + 1)) {
					case "slab" -> 0.5;
					case "stairs" -> 1.5;
					case "button" -> 1;
					case "pressure_plate", "door" -> 2;
					case "trapdoor" -> 3;
					case "fence" -> 5 / 3.0;
					case "fence_gate" -> 4;
					case "sign" -> 13 / 6.0;
					default -> -1;
				};
				if (planks > 0) {
					put(log(w), n * planks / 4, out);
					return;
				}
			}
		}
		// Cut shapes of stone-like blocks
		String[][] shapes = {{"_slab", "0.5"}, {"_stairs", "1"}, {"_wall", "1"}, {"_button", "1"}, {"_pressure_plate", "2"}};
		for (String[] s : shapes) {
			if (id.endsWith(s[0]) && !STEP.containsKey(id)) {
				String base = id.substring(0, id.length() - s[0].length());
				base = CUT.getOrDefault(base, base);
				add(MC + base, n * Double.parseDouble(s[1]), out, depth + 1);
				return;
			}
		}
		Object[] st = STEP.get(id);
		if (st != null) {
			add(MC + st[0], n * (Double) st[1], out, depth + 1);
			return;
		}
		put(id, n, out);
	}

	private static boolean nether(String wood) {
		return wood.equals("crimson") || wood.equals("warped");
	}

	private static String log(String wood) {
		return wood + (nether(wood) ? "_stem" : "_log");
	}

	private static void put(String id, double n, Map<String, Double> out) {
		out.merge(MC + id, n, Double::sum);
	}

	/**
	 * The whole list as raw materials, biggest first. What is checked off or
	 * already stocked/farmed is left out: this answers "what is left to farm".
	 */
	public static List<Raw> ofList(List<MaterialListPayload.Entry> entries) {
		Map<String, Double> sum = new HashMap<>();
		for (MaterialListPayload.Entry e : entries) {
			long left = e.done() ? 0 : (long) e.count() - e.stocked() - e.gathered();
			if (left > 0) {
				of(e.id(), left).forEach((k, v) -> sum.merge(k, v, Double::sum));
			}
		}
		List<Raw> out = new ArrayList<>();
		sum.forEach((k, v) -> out.add(new Raw(k, (long) Math.ceil(v - 1e-6))));
		out.sort(Comparator.comparingLong(Raw::amount).reversed().thenComparing(Raw::id));
		return out;
	}

	/** What it takes to get this block in survival, beyond mining or crafting it; empty = nothing special. */
	public static List<How> how(String full) {
		String id = full.startsWith(MC) ? full.substring(MC.length()) : full;
		List<How> out = new ArrayList<>();
		if (id.contains("exposed_") || id.contains("weathered_") || id.contains("oxidized_")) {
			out.add(How.OXIDIZE);
		}
		if (id.startsWith("waxed_")) {
			out.add(How.WAX);
		}
		if (id.endsWith("_ore") || id.endsWith("amethyst_cluster") || id.endsWith("amethyst_bud")
				|| id.endsWith("_nylium") || id.equals("bookshelf")) {
			out.add(How.SILK_TOUCH);
		}
		if (id.equals("glow_lichen") || id.endsWith("_vines") || id.equals("vine") || id.equals("nether_sprouts")
				|| id.endsWith("_leaves") || id.equals("cobweb") || id.equals("short_grass") || id.equals("fern")) {
			out.add(How.SHEARS);
		}
		if (id.endsWith("_froglight")) {
			out.add(How.FROG);
		}
		if (id.equals("stone") || id.equals("deepslate") || id.startsWith("stone_") && !id.startsWith("stone_brick")) {
			out.add(How.SMELT);
		}
		return out;
	}
}
