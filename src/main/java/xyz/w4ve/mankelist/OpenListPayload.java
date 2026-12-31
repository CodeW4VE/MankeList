package xyz.w4ve.mankelist;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * S2C: "open the checklist on this list". The answer to /ml open, so the
 * Materials button of WaveMatica (or anyone running the command) lands on the
 * right list without WaveMatica depending on MankeList. Sent right after the
 * lists themselves, on the same connection, so the list is already there.
 */
public record OpenListPayload(String listName) implements CustomPacketPayload {

	public static final CustomPacketPayload.Type<OpenListPayload> TYPE =
			new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(MankeList.MOD_ID, "open_list"));

	public static final StreamCodec<FriendlyByteBuf, OpenListPayload> CODEC =
			CustomPacketPayload.codec(OpenListPayload::write, OpenListPayload::new);

	private OpenListPayload(FriendlyByteBuf buf) {
		this(buf.readUtf());
	}

	private void write(FriendlyByteBuf buf) {
		buf.writeUtf(this.listName);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
