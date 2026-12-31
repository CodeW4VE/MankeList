package xyz.w4ve.mankelist;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C, right after the lists themselves: what the menu needs and the older
 * packets have no room for. Who has which share of each material, how the
 * build is going, where to drop things off and whether Manke nudges you.
 * A separate packet, so 1.0 clients keep reading the lists as always.
 */
public record ListInfoPayload(boolean following, List<Info> lists) implements CustomPacketPayload {

	/** The shares of one material; materials nobody took are not sent. */
	public record Shares(String id, List<Claims.Part> parts) {}

	public record Info(String listName, List<Shares> shares, List<BuildProgress.Zone> zones, List<String> dropOff) {}

	public static final CustomPacketPayload.Type<ListInfoPayload> TYPE =
			new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(MankeList.MOD_ID, "list_info"));

	public static final StreamCodec<FriendlyByteBuf, ListInfoPayload> CODEC =
			CustomPacketPayload.codec(ListInfoPayload::write, ListInfoPayload::read);

	private static ListInfoPayload read(FriendlyByteBuf buf) {
		boolean following = buf.readBoolean();
		int n = buf.readVarInt();
		List<Info> lists = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			String name = buf.readUtf();
			List<Shares> shares = new ArrayList<>();
			for (int j = buf.readVarInt(); j > 0; j--) {
				String id = buf.readUtf();
				List<Claims.Part> parts = new ArrayList<>();
				for (int k = buf.readVarInt(); k > 0; k--) {
					parts.add(new Claims.Part(buf.readUtf(), buf.readVarInt(), buf.readVarInt()));
				}
				shares.add(new Shares(id, parts));
			}
			List<BuildProgress.Zone> zones = new ArrayList<>();
			for (int j = buf.readVarInt(); j > 0; j--) {
				zones.add(new BuildProgress.Zone(buf.readUtf(), buf.readVarInt(), buf.readVarInt()));
			}
			List<String> dropOff = new ArrayList<>();
			for (int j = buf.readVarInt(); j > 0; j--) {
				dropOff.add(buf.readUtf());
			}
			lists.add(new Info(name, shares, zones, dropOff));
		}
		return new ListInfoPayload(following, lists);
	}

	private void write(FriendlyByteBuf buf) {
		buf.writeBoolean(this.following);
		buf.writeVarInt(this.lists.size());
		for (Info info : this.lists) {
			buf.writeUtf(info.listName());
			buf.writeVarInt(info.shares().size());
			for (Shares s : info.shares()) {
				buf.writeUtf(s.id());
				buf.writeVarInt(s.parts().size());
				for (Claims.Part p : s.parts()) {
					buf.writeUtf(p.who());
					buf.writeVarInt(p.amount());
					buf.writeVarInt(p.have());
				}
			}
			buf.writeVarInt(info.zones().size());
			for (BuildProgress.Zone z : info.zones()) {
				buf.writeUtf(z.name());
				buf.writeVarInt(z.built());
				buf.writeVarInt(z.total());
			}
			buf.writeVarInt(info.dropOff().size());
			for (String d : info.dropOff()) {
				buf.writeUtf(d);
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
