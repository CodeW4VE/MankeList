package xyz.w4ve.mankelist;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java .litematic parser (using Minecraft's own NBT classes), so
 * /ml import needs no external scripts. Counts block states from
 * Regions → BlockStatePalette + BlockStates, turns each one into the ITEM a
 * player needs to place it (and how many), and builds a schemlist-format
 * list object {name, source, blocks:[{id, display, count, done}]}.
 *
 * Block → item: redstone_wire is redstone, wall_torch is torch, piston_head
 * and other item-less blocks are dropped; the upper half of doors and tall
 * plants and the head of beds are not counted again; double slabs count 2;
 * candles, sea pickles, turtle eggs, snow layers and petals count their amount.
 *
 * Format gotcha: Litematica's BlockStates is a TIGHTLY packed bit array where
 * an index may SPAN from one long into the next (like vanilla pre-1.16), NOT
 * the padded packing of the modern PackedBitStorage.
 */
public final class LitematicImporter {

	/** No air, no technical blocks, no fluids. */
	private static final Set<String> EXCLUDE = Set.of(
			"minecraft:air", "minecraft:cave_air", "minecraft:void_air",
			"minecraft:structure_void", "minecraft:barrier", "minecraft:light",
			"minecraft:moving_piston", "minecraft:water", "minecraft:lava");

	private LitematicImporter() {}

	static boolean isExcluded(String blockId) {
		return EXCLUDE.contains(blockId);
	}

	/** The tightly packed palette indices of a region (see the format gotcha above). */
	static final class PackedStates {
		private final long[] data;
		private final int bits;
		private final long mask;

		PackedStates(long[] data, int paletteSize) {
			this.data = data;
			this.bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
			this.mask = (1L << this.bits) - 1L;
		}

		int get(long index) {
			long bitOffset = index * this.bits;
			int startLong = (int) (bitOffset >> 6);
			int startBit = (int) (bitOffset & 63);
			long v = this.data[startLong] >>> startBit;
			if (startBit + this.bits > 64) {
				v |= this.data[startLong + 1] << (64 - startBit);
			}
			return (int) (v & this.mask);
		}
	}

	/** Reads the litematic and returns the schemlist list-object, blocks sorted by count desc. */
	public static JsonObject parse(Path file, String listName) throws Exception {
		CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
		CompoundTag regions = root.getCompound("Regions");
		if (regions.isEmpty()) {
			throw new IllegalArgumentException("no Regions in " + file.getFileName());
		}

		Map<String, Long> countById = new HashMap<>();
		for (String regionName : regions.getAllKeys()) {
			CompoundTag region = regions.getCompound(regionName);
			ListTag palette = region.getList("BlockStatePalette", Tag.TAG_COMPOUND);
			long[] states = region.getLongArray("BlockStates");
			CompoundTag size = region.getCompound("Size");
			long volume = Math.abs((long) size.getInt("x"))
					* Math.abs((long) size.getInt("y"))
					* Math.abs((long) size.getInt("z"));
			if (palette.isEmpty() || states.length == 0 || volume == 0) {
				continue;
			}
			PackedStates packed = new PackedStates(states, palette.size());
			long[] perIndex = new long[palette.size()];
			for (long i = 0; i < volume; i++) {
				int idx = packed.get(i);
				if (idx < perIndex.length) {
					perIndex[idx]++;
				}
			}
			for (int p = 0; p < palette.size(); p++) {
				if (perIndex[p] == 0) {
					continue;
				}
				CompoundTag entry = palette.getCompound(p);
				String id = entry.getString("Name");
				if (EXCLUDE.contains(id)) {
					continue;
				}
				CompoundTag props = entry.getCompound("Properties");
				int per = itemsPerBlock(props);
				if (per == 0) {
					continue;
				}
				String itemId = itemFor(id);
				if (itemId != null) {
					countById.merge(itemId, perIndex[p] * per, Long::sum);
				}
			}
		}

		JsonArray blocks = new JsonArray();
		countById.entrySet().stream()
				.sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
				.forEach(en -> {
					JsonObject b = new JsonObject();
					b.add("id", new JsonPrimitive(en.getKey()));
					b.add("display", new JsonPrimitive(displayName(en.getKey())));
					b.add("count", new JsonPrimitive(en.getValue()));
					b.add("done", new JsonPrimitive(false));
					blocks.add(b);
				});

		JsonObject listObj = new JsonObject();
		listObj.add("name", new JsonPrimitive(listName));
		listObj.add("source", new JsonPrimitive(file.getFileName().toString()));
		listObj.add("blocks", blocks);
		return listObj;
	}

	/**
	 * Item id needed to place this block, or null when there is none
	 * (piston_head, fire...). Unknown ids (other mods, newer versions) are kept
	 * as they are so nothing is silently lost.
	 */
	private static String itemFor(String blockId) {
		try {
			Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(blockId));
			if (block == Blocks.AIR) {
				return blockId;
			}
			Item item = block.asItem();
			if (item == Items.AIR) {
				return null;
			}
			return BuiltInRegistries.ITEM.getKey(item).toString();
		} catch (Exception e) {
			return blockId;
		}
	}

	/** How many items one block in this state takes (0 = already counted elsewhere). */
	private static int itemsPerBlock(CompoundTag props) {
		if (props.isEmpty()) {
			return 1;
		}
		if ("upper".equals(props.getString("half")) || "head".equals(props.getString("part"))) {
			return 0;
		}
		if ("double".equals(props.getString("type"))) {
			return 2;
		}
		for (String amount : new String[] {"candles", "pickles", "eggs", "layers", "flower_amount", "segment_amount"}) {
			String v = props.getString(amount);
			if (!v.isEmpty()) {
				try {
					return Math.max(1, Integer.parseInt(v));
				} catch (NumberFormatException ignored) {
					return 1;
				}
			}
		}
		return 1;
	}

	/** Readable name: the item's (or block's) name, or the prettified id. */
	static String displayName(String id) {
		try {
			Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
			if (item != Items.AIR) {
				return new ItemStack(item).getHoverName().getString();
			}
			Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
			if (block != Blocks.AIR) {
				return block.getName().getString();
			}
		} catch (Exception ignored) {
		}
		String shortId = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		String[] words = shortId.split("_");
		StringBuilder sb = new StringBuilder();
		for (String w : words) {
			if (!w.isEmpty()) {
				if (sb.length() > 0) {
					sb.append(' ');
				}
				sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
			}
		}
		return sb.toString();
	}
}
