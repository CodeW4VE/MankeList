package xyz.w4ve.mankelist;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/**
 * Where every block of a shared schematic goes in the world, grouped by chunk
 * so the progress of the build can be checked a chunk at a time. Only the
 * blocks to place are kept (8 bytes each), not the air around them.
 *
 * Zones come from the names of the sub-regions of the litematic: "castle
 * x3712 z512" and "castle x3840 z512" are both the zone "castle".
 */
public final class Blueprint {
	private static final int MAX_ZONES = 32;
	private static final int MAX_BLOCKS = 6_000_000;
	private static final int Y_OFFSET = 2048;

	public final String signature;
	public final String dimension;
	public final List<String> zones;
	public final int[] totals;
	/** chunk key → packed blocks: palette(16) zone(5) y(12) z(4) x(4) */
	final Long2ObjectOpenHashMap<long[]> chunks;
	private final List<Block> palette;

	private Blueprint(String signature, String dimension, List<String> zones, int[] totals,
			Long2ObjectOpenHashMap<long[]> chunks, List<Block> palette) {
		this.signature = signature;
		this.dimension = dimension;
		this.zones = zones;
		this.totals = totals;
		this.chunks = chunks;
		this.palette = palette;
	}

	Block block(long packed) {
		return this.palette.get((int) (packed >>> 25) & 0xFFFF);
	}

	static int zone(long packed) {
		return (int) (packed >>> 20) & 31;
	}

	static int y(long packed) {
		return ((int) (packed >>> 8) & 0xFFF) - Y_OFFSET;
	}

	static int z(long packed) {
		return (int) (packed >>> 4) & 15;
	}

	static int x(long packed) {
		return (int) packed & 15;
	}

	/** Reads the file for that placement. Heavy: call it off the server thread. */
	static Blueprint read(Path file, SyncmaticaNames.Placement at) throws Exception {
		CompoundTag regions = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("Regions");
		Rotation rotation = Rotation.valueOf(at.rotation());
		Mirror mirror = Mirror.valueOf(at.mirror());

		TreeSet<String> names = new TreeSet<>();
		for (String region : regions.getAllKeys()) {
			names.add(zoneOf(region));
		}
		// Unrelated region names (a schematic of many machines): one single zone
		List<String> zones = names.size() > MAX_ZONES || regions.size() == 1
				? List.of("build") : new ArrayList<>(names);
		int[] totals = new int[zones.size()];
		List<Block> palette = new ArrayList<>();
		Long2ObjectOpenHashMap<LongArrayList> found = new Long2ObjectOpenHashMap<>();
		long count = 0;

		for (String name : regions.getAllKeys()) {
			CompoundTag region = regions.getCompound(name);
			int zone = Math.max(0, zones.indexOf(zoneOf(name)));
			ListTag states = region.getList("BlockStatePalette", Tag.TAG_COMPOUND);
			long[] data = region.getLongArray("BlockStates");
			CompoundTag size = region.getCompound("Size");
			CompoundTag pos = region.getCompound("Position");
			int sx = size.getInt("x");
			int sy = size.getInt("y");
			int sz = size.getInt("z");
			int dx = Math.abs(sx);
			int dy = Math.abs(sy);
			int dz = Math.abs(sz);
			if (states.isEmpty() || data.length == 0 || dx == 0 || dy == 0 || dz == 0) {
				continue;
			}
			// A negative size grows towards the negative side of its position
			int minX = pos.getInt("x") + Math.min(0, sx + 1);
			int minY = pos.getInt("y") + Math.min(0, sy + 1);
			int minZ = pos.getInt("z") + Math.min(0, sz + 1);

			int[] ids = new int[states.size()]; // -1 = not a block anyone places
			for (int i = 0; i < ids.length; i++) {
				String id = states.getCompound(i).getString("Name");
				Block block = LitematicImporter.isExcluded(id) ? Blocks.AIR
						: BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
				if (block == Blocks.AIR) {
					ids[i] = -1;
					continue;
				}
				int at0 = palette.indexOf(block);
				if (at0 < 0) {
					at0 = palette.size();
					palette.add(block);
				}
				ids[i] = at0;
			}
			LitematicImporter.PackedStates packed = new LitematicImporter.PackedStates(data, ids.length);
			BlockPos.MutableBlockPos rel = new BlockPos.MutableBlockPos();
			long index = 0;
			for (int y = 0; y < dy; y++) {
				for (int z = 0; z < dz; z++) {
					for (int x = 0; x < dx; x++, index++) {
						int state = packed.get(index);
						if (state >= ids.length || ids[state] < 0) {
							continue;
						}
						if (++count > MAX_BLOCKS) {
							throw new IllegalArgumentException("more than " + MAX_BLOCKS + " blocks, too big to follow");
						}
						rel.set(minX + x, minY + y, minZ + z);
						BlockPos w = StructureTemplate.transform(rel, mirror, rotation, BlockPos.ZERO);
						int wx = w.getX() + at.x();
						int wy = w.getY() + at.y();
						int wz = w.getZ() + at.z();
						long value = ((long) ids[state] << 25) | ((long) zone << 20)
								| ((long) ((wy + Y_OFFSET) & 0xFFF) << 8) | ((wz & 15) << 4) | (wx & 15);
						found.computeIfAbsent(ChunkPos.asLong(wx >> 4, wz >> 4), k -> new LongArrayList()).add(value);
						totals[zone]++;
					}
				}
			}
		}
		Long2ObjectOpenHashMap<long[]> chunks = new Long2ObjectOpenHashMap<>(found.size());
		found.long2ObjectEntrySet().forEach(e -> chunks.put(e.getLongKey(), e.getValue().toLongArray()));
		return new Blueprint(at.signature(), at.dimension(), zones, totals, chunks, palette);
	}

	/** "castle x3712 z-512" → "castle". */
	static String zoneOf(String region) {
		String s = region.replaceAll("(\\s+[xyz]?-?\\d+)+$", "").trim();
		return s.isEmpty() ? region : s;
	}

	int total() {
		return Arrays.stream(this.totals).sum();
	}
}
