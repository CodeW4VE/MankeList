package xyz.w4ve.mankelist.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import xyz.w4ve.mankelist.MaterialListPayload;
import xyz.w4ve.mankelist.RawMaterials;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What is left to farm, as raw materials: logs instead of stairs, sand instead of glass. */
public class RawScreen extends Screen {
	private static final int ROW_H = 18;
	private static final int TOP = 44;
	private static final int GRAY = 0xFFAAAAAA;

	private final Screen parent;
	private List<RawMaterials.Raw> raws = List.of();
	private int page = 0;
	private int seenVersion = -1;

	public RawScreen(Screen parent) {
		super(Component.translatable("screen.mankelist.raw"));
		this.parent = parent;
	}

	private int perPage() {
		return Math.max(1, (this.height - TOP - 34) / ROW_H);
	}

	private int pages() {
		return Math.max(1, (this.raws.size() + perPage() - 1) / perPage());
	}

	@Override
	protected void init() {
		this.seenVersion = ClientListState.version();
		MaterialListPayload list = ClientListState.getList();
		this.raws = list == null ? List.of() : RawMaterials.ofList(list.entries());
		this.page = Math.min(this.page, pages() - 1);
		int x = (this.width - 280) / 2;
		addRenderableWidget(Button.builder(Component.literal("◀"), b -> turn(-1)).bounds(x, this.height - 28, 20, 20).build()).active = this.page > 0;
		addRenderableWidget(Button.builder(Component.literal("▶"), b -> turn(1)).bounds(x + 24, this.height - 28, 20, 20).build()).active = this.page < pages() - 1;
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(this.width / 2 - 60, this.height - 28, 120, 20).build());
	}

	private void turn(int by) {
		int next = Math.max(0, Math.min(pages() - 1, this.page + by));
		if (next != this.page) {
			this.page = next;
			rebuildWidgets();
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		turn(scrollY < 0 ? 1 : -1);
		return true;
	}

	@Override
	public void tick() {
		super.tick();
		if (ClientListState.version() != this.seenVersion) {
			rebuildWidgets();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		MaterialListPayload list = ClientListState.getList();
		g.centeredText(this.font, "§l" + this.title.getString() + (list == null ? "" : "§r  " + list.listName()), this.width / 2, 10, 0xFFFFFFFF);
		g.centeredText(this.font, Component.translatable("raw.mankelist.subtitle"), this.width / 2, 24, GRAY);
		int x = (this.width - 280) / 2;
		int per = perPage();
		for (int i = 0; i < per && this.page * per + i < this.raws.size(); i++) {
			RawMaterials.Raw r = this.raws.get(this.page * per + i);
			int y = TOP + i * ROW_H;
			if (i % 2 == 0) {
				g.fill(x, y - 1, x + 280, y + ROW_H - 1, 0x18FFFFFF);
			}
			var icon = ClientListState.iconFor(r.id());
			g.item(icon, x + 2, y);
			g.text(this.font, this.font.plainSubstrByWidth(icon.getHoverName().getString(), 130), x + 24, y + 4, 0xFFFFFFFF, false);
			String n = ChecklistScreen.stacks((int) Math.min(Integer.MAX_VALUE, r.amount()));
			g.text(this.font, n, x + 278 - this.font.width(n), y + 4, 0xFFFFFF55, false);
		}
		g.text(this.font, (this.page + 1) + "/" + pages(), x + 50, this.height - 22, GRAY, false);
	}

	/** "Needs silk touch", "Wax it with honeycomb"...: what is special about getting this block. */
	static List<Component> how(String id) {
		List<Component> out = new ArrayList<>();
		for (RawMaterials.How h : RawMaterials.how(id)) {
			out.add(Component.translatable("how.mankelist." + h.name().toLowerCase(java.util.Locale.ROOT)));
		}
		return out;
	}

	/** "Made from 12 SB of Stone", or null when the block is already a raw material. */
	static Component madeOf(String id, int count) {
		Map<String, Double> raw = RawMaterials.of(id, count);
		if (raw.size() == 1 && raw.containsKey(id)) {
			return null;
		}
		List<String> parts = new ArrayList<>();
		raw.forEach((k, n) -> parts.add(ChecklistScreen.stacks((int) Math.ceil(n - 1e-6)) + " " + ClientListState.iconFor(k).getHoverName().getString()));
		return Component.translatable("how.mankelist.made_of", String.join(", ", parts));
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.setScreenAndShow(this.parent);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
