package xyz.w4ve.mankelist.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import xyz.w4ve.mankelist.Claims;
import xyz.w4ve.mankelist.MaterialListPayload;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The checklist: the whole focused list as a table (item, total, missing,
 * what you carry, who has it) with a check and a claim button per row, like
 * Litematica's material list but shared. The buttons just run the /ml
 * commands, so the server, the HUD of everyone and the Discord board update
 * the same way as typing them. Opens with Shift+K, its own key, or from
 * WaveMatica's Materials button (/ml open).
 */
public class ChecklistScreen extends Screen {
	private static final int ROW_H = 20;
	private static final int TOP = 66;
	private static final int DONE_COLOR = 0xFF55FF55;
	private static final int PARTIAL_COLOR = 0xFFFFFF55;
	private static final int MISSING_COLOR = 0xFFFF5555;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int CLAIM_COLOR = 0xFF55FFFF;

	enum Filter { ALL, PENDING, FREE, MINE }
	enum Sort { MISSING, TOTAL, NAME }

	// Kept across openings, like Litematica remembers its view
	private static Filter filter = Filter.ALL;
	private static Sort sort = Sort.MISSING;

	private final Screen parent;
	private EditBox search;
	private String query = "";
	private int page = 0;
	private int seenVersion = -1;
	private final List<Row> rows = new ArrayList<>();

	/** One drawn row: the entry and where it sits on screen. */
	private record Row(MaterialListPayload.Entry entry, int y) {}

	public ChecklistScreen(Screen parent) {
		super(Component.translatable("screen.mankelist.checklist"));
		this.parent = parent;
	}

	/** Opened from the menu, already showing what its button says. */
	ChecklistScreen(Screen parent, Filter show) {
		this(parent);
		filter = show;
	}

	/** Claimed with this screen open: they stay in the "free" view, so the next row does not slide under the cursor. */
	private final java.util.Set<String> justClaimed = new java.util.HashSet<>();

	private int panelW() {
		return Math.min(this.width - 16, 460);
	}

	private int left() {
		return this.width / 2 - panelW() / 2;
	}

	private int perPage() {
		return Math.max(1, (this.height - TOP - 36) / ROW_H);
	}

	private static String me() {
		return ClientListState.me();
	}

	private static int have(MaterialListPayload.Entry e) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? 0 : ClientListState.getCarried(mc.player, e.id());
	}

	/** What is still missing: nothing once checked, else total minus carried and stocked. */
	private static int missing(MaterialListPayload.Entry e) {
		if (e.done()) {
			return 0;
		}
		long covered = (long) have(e) + Math.min(e.stocked(), e.count());
		return (int) Math.max(0, e.count() - covered);
	}

	/** The entries of the focused list under the current filter, search and order. */
	private List<MaterialListPayload.Entry> view() {
		MaterialListPayload list = ClientListState.getList();
		if (list == null) {
			return List.of();
		}
		String q = query.toLowerCase(Locale.ROOT).trim();
		String me = me();
		List<MaterialListPayload.Entry> out = new ArrayList<>();
		for (MaterialListPayload.Entry e : list.entries()) {
			if (filter == Filter.PENDING && e.done()) {
				continue;
			}
			if (filter == Filter.MINE && Claims.of(e.parts(), me) == null) {
				continue;
			}
			if (filter == Filter.FREE && e.free() == 0
					&& !(this.justClaimed.contains(list.listName() + "/" + e.id()) && Claims.of(e.parts(), me) != null)) {
				continue;
			}
			if (!q.isEmpty() && !e.id().toLowerCase(Locale.ROOT).contains(q)
					&& !HudRenderer.name(e).toLowerCase(Locale.ROOT).contains(q)) {
				continue;
			}
			out.add(e);
		}
		Comparator<MaterialListPayload.Entry> order = switch (sort) {
			case MISSING -> Comparator.comparing(MaterialListPayload.Entry::done)
					.thenComparing(Comparator.comparingInt(ChecklistScreen::missing).reversed())
					.thenComparing(Comparator.comparingInt(MaterialListPayload.Entry::count).reversed());
			case TOTAL -> Comparator.comparingInt(MaterialListPayload.Entry::count).reversed();
			case NAME -> Comparator.comparing(e -> HudRenderer.name(e).toLowerCase(Locale.ROOT));
		};
		out.sort(order);
		return out;
	}

	@Override
	protected void init() {
		this.seenVersion = ClientListState.version();
		this.rows.clear();
		int x = left();
		int w = panelW();

		// List switcher (several active lists)
		if (ClientListState.listCount() > 1) {
			addRenderableWidget(Button.builder(Component.literal("◀"), b -> {
				ClientListState.cycleFocusBack();
				this.page = 0;
				rebuildWidgets();
			}).bounds(x, 6, 20, 20).build());
			addRenderableWidget(Button.builder(Component.literal("▶"), b -> {
				ClientListState.cycleFocus();
				this.page = 0;
				rebuildWidgets();
			}).bounds(x + w - 20, 6, 20, 20).build());
		}

		// Filter, order and search
		addRenderableWidget(Button.builder(Component.translatable("gui.mankelist.filter."
						+ filter.name().toLowerCase(Locale.ROOT)), b -> {
					filter = Filter.values()[(filter.ordinal() + 1) % Filter.values().length];
					this.justClaimed.clear();
					this.page = 0;
					rebuildWidgets();
				}).bounds(x, 34, 96, 20)
				.tooltip(Tooltip.create(Component.translatable("gui.mankelist.filter.tip"))).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.mankelist.sort."
						+ sort.name().toLowerCase(Locale.ROOT)), b -> {
					sort = Sort.values()[(sort.ordinal() + 1) % Sort.values().length];
					rebuildWidgets();
				}).bounds(x + 100, 34, 110, 20)
				.tooltip(Tooltip.create(Component.translatable("gui.mankelist.sort.tip"))).build());
		if (this.search == null) {
			this.search = new EditBox(this.font, x + 214, 35, w - 214, 18, Component.translatable("gui.mankelist.search"));
			this.search.setHint(Component.translatable("gui.mankelist.search"));
			this.search.setResponder(t -> {
				this.query = t;
				this.page = 0;
				rebuildWidgets();
			});
		}
		this.search.setX(x + 214);
		this.search.setY(35);
		this.search.setWidth(w - 214);
		addRenderableWidget(this.search);

		List<MaterialListPayload.Entry> view = view();
		int per = perPage();
		int pages = Math.max(1, (view.size() + per - 1) / per);
		this.page = Math.max(0, Math.min(this.page, pages - 1));
		String me = me();
		boolean several = ClientListState.listCount() > 1;
		MaterialListPayload list = ClientListState.getList();

		for (int r = 0; r < per; r++) {
			int idx = this.page * per + r;
			if (idx >= view.size()) {
				break;
			}
			MaterialListPayload.Entry e = view.get(idx);
			int y = TOP + r * ROW_H;
			this.rows.add(new Row(e, y));
			String arg = materialArg(list, e, several);

			// ✔ / ↺: check or uncheck
			Button check = Button.builder(Component.literal(e.done() ? "↺" : "✔"),
							b -> run((e.done() ? "ml uncheck " : "ml check ") + arg))
					.bounds(x + w - 70, y, 20, 18)
					.tooltip(Tooltip.create(Component.translatable(e.done()
							? "gui.mankelist.uncheck.tip" : "gui.mankelist.check.tip"))).build();
			addRenderableWidget(check);

			// Claim / Drop in one click (only while pending); the small button next to it is for taking just a part
			if (!e.done()) {
				boolean mine = Claims.of(e.parts(), me) != null;
				boolean taken = !mine && Claims.free(e.count(), e.parts(), null) == 0;
				boolean shares = ClientListState.serverHasShares();
				Button claim = Button.builder(Component.translatable(mine ? "gui.mankelist.drop" : "gui.mankelist.claim"),
								b -> {
									if (!mine) {
										this.justClaimed.add(list.listName() + "/" + e.id());
									}
									run((mine ? "ml unclaim " : "ml claim ") + arg);
								})
						.bounds(x + w - 48, y, shares ? 35 : 48, 18)
						.tooltip(Tooltip.create(taken
								? Component.translatable("gui.mankelist.claimed_by", e.claim())
								: Component.translatable(mine ? "gui.mankelist.drop.tip" : "gui.mankelist.claim.tip")))
						.build();
				claim.active = !taken;
				addRenderableWidget(claim);
				if (shares) {
					Button part = Button.builder(Component.literal("…"), b -> {
								if (this.minecraft != null) {
									this.minecraft.setScreenAndShow(new TakeScreen(this, list.listName(), e.id(), arg));
								}
							})
							.bounds(x + w - 12, y, 12, 18)
							.tooltip(Tooltip.create(Component.translatable(mine ? "gui.mankelist.edit.tip" : "gui.mankelist.part.tip")))
							.build();
					part.active = !taken;
					addRenderableWidget(part);
				}
			}
		}

		if (pages > 1) {
			int navY = this.height - 28;
			addRenderableWidget(Button.builder(Component.literal("◀"), b -> {
				this.page--;
				rebuildWidgets();
			}).bounds(x, navY, 20, 20).build()).active = this.page > 0;
			addRenderableWidget(Button.builder(Component.literal("▶"), b -> {
				this.page++;
				rebuildWidgets();
			}).bounds(x + 24, navY, 20, 20).build()).active = this.page < pages - 1;
		}
		if (!(this.parent instanceof MenuScreen)) {
			addRenderableWidget(Button.builder(Component.translatable("gui.mankelist.menu"), b -> {
				if (this.minecraft != null) {
					this.minecraft.setScreenAndShow(new MenuScreen(this.parent));
				}
			}).bounds(x + w - 70, this.height - 28, 70, 20).build());
		}
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(this.width / 2 - 60, this.height - 28, 120, 20).build());
	}

	/**
	 * The material as /ml takes it: the short id, or "list/id" when several
	 * lists are active (the same id can be in two of them).
	 */
	private static String materialArg(MaterialListPayload list, MaterialListPayload.Entry e, boolean several) {
		String id = e.id().startsWith("minecraft:") ? e.id().substring("minecraft:".length()) : e.id();
		return several && list != null ? list.listName() + "/" + id : id;
	}

	private void run(String command) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.connection.sendCommand(command);
		}
	}

	@Override
	public void tick() {
		super.tick();
		// The server answered (or someone else checked something): redraw
		if (ClientListState.version() != this.seenVersion) {
			rebuildWidgets();
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int pages = Math.max(1, (view().size() + perPage() - 1) / perPage());
		int next = Math.max(0, Math.min(pages - 1, this.page + (scrollY < 0 ? 1 : -1)));
		if (next != this.page) {
			this.page = next;
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		int x = left();
		int w = panelW();
		MaterialListPayload list = ClientListState.getList();
		if (list == null) {
			g.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
			g.centeredText(this.font, Component.translatable("msg.mankelist.no_list"), this.width / 2, TOP + 10, GRAY);
			return;
		}

		// Title + progress weighted by blocks (same math as the HUD)
		long total = 0;
		long done = 0;
		int doneCount = 0;
		for (MaterialListPayload.Entry e : list.entries()) {
			total += e.count();
			done += e.done() ? e.count() : Math.min(e.stocked() + e.gathered(), e.count());
			if (e.done()) {
				doneCount++;
			}
		}
		int pct = total == 0 ? 0 : (int) (done * 100 / total);
		String multi = ClientListState.listCount() > 1
				? "  §7" + (ClientListState.focusIndex() + 1) + "/" + ClientListState.listCount() : "";
		g.centeredText(this.font, "§l" + list.listName() + "§r  " + doneCount + "/" + list.entries().size()
				+ " (" + pct + "%)" + multi, this.width / 2, 8, 0xFFFFFFFF);
		int barX = x + 24;
		int barW = w - 48;
		g.fill(barX, 20, barX + barW, 24, 0xFF333333);
		g.fill(barX, 20, barX + (int) ((long) barW * pct / 100), 24, DONE_COLOR);

		// Header
		int colTotal = x + w - 250;
		int colMissing = x + w - 194;
		int colHave = x + w - 140;
		int colWho = x + w - 134;
		g.text(this.font, Component.translatable("gui.mankelist.col.item"), x + 22, TOP - 10, GRAY, false);
		rightText(g, Component.translatable("gui.mankelist.col.total").getString(), colTotal, TOP - 10, GRAY);
		rightText(g, Component.translatable("gui.mankelist.col.missing").getString(), colMissing, TOP - 10, GRAY);
		rightText(g, Component.translatable("gui.mankelist.col.have").getString(), colHave, TOP - 10, GRAY);
		g.fill(x, TOP - 1, x + w, TOP - 0, 0x40FFFFFF);

		if (this.rows.isEmpty()) {
			g.centeredText(this.font, Component.translatable("msg.mankelist.nothing_here"), this.width / 2, TOP + 10, GRAY);
		}
		Row hovered = null;
		for (Row row : this.rows) {
			MaterialListPayload.Entry e = row.entry();
			int y = row.y();
			if (row.y() % 40 == TOP % 40) {
				g.fill(x, y - 1, x + w - 72, y + ROW_H - 1, 0x18FFFFFF);
			}
			g.item(ClientListState.iconFor(e.id()), x + 2, y + 1);
			int nameMax = colTotal - 50 - (x + 22);
			String name = HudRenderer.name(e);
			if (this.font.width(name) > nameMax) {
				name = this.font.plainSubstrByWidth(name, nameMax - this.font.width("…")) + "…";
			}
			int textY = y + 5;
			g.text(this.font, name, x + 22, textY, e.done() ? GRAY : 0xFFFFFFFF, false);
			rightText(g, fmt(e.count()), colTotal, textY, 0xFFFFFFFF);
			int miss = missing(e);
			rightText(g, e.done() ? "✔" : fmt(miss), colMissing, textY,
					e.done() || miss == 0 ? DONE_COLOR : (miss < e.count() ? PARTIAL_COLOR : MISSING_COLOR));
			int carried = have(e);
			rightText(g, fmt(carried), colHave, textY, carried >= e.count() ? DONE_COLOR : (carried > 0 ? PARTIAL_COLOR : GRAY));
			if (!e.claim().isEmpty()) {
				String who = "@" + e.claim();
				int whoMax = (x + w - 72) - colWho;
				if (this.font.width(who) > whoMax) {
					who = this.font.plainSubstrByWidth(who, whoMax);
				}
				g.text(this.font, who, colWho, textY, e.done() ? DONE_COLOR : CLAIM_COLOR, false);
			}
			if (mouseX >= x && mouseX < x + w - 72 && mouseY >= y && mouseY < y + ROW_H) {
				hovered = row;
			}
		}

		int per = perPage();
		int size = view().size();
		int pages = Math.max(1, (size + per - 1) / per);
		if (pages > 1) {
			g.text(this.font, (this.page + 1) + "/" + pages, x + 50, this.height - 22, GRAY, false);
		}
		if (hovered != null) {
			g.setComponentTooltipForNextFrame(this.font, tooltip(hovered.entry()), mouseX, mouseY);
		}
	}

	/** Name, id, the total in shulkers and stacks, and what the server knows about it. */
	private List<Component> tooltip(MaterialListPayload.Entry e) {
		List<Component> out = new ArrayList<>();
		out.add(Component.literal(HudRenderer.name(e)));
		out.add(Component.literal("§8" + e.id()));
		out.add(e.count() < 64
				? Component.translatable("gui.mankelist.tip.total_small", fmt(e.count()))
				: Component.translatable("gui.mankelist.tip.total", fmt(e.count()), stacks(e.count())));
		if (e.stocked() > 0) {
			out.add(Component.translatable("gui.mankelist.tip.stocked", fmt(Math.min(e.stocked(), e.count()))));
		}
		if (e.gathered() > 0 && !e.done() && e.parts().isEmpty()) {
			out.add(Component.translatable("gui.mankelist.tip.gathered", e.claim(), fmt(Math.min(e.gathered(), e.count()))));
		}
		if (e.done()) {
			out.add(Component.translatable(e.claim().isEmpty() ? "gui.mankelist.tip.done" : "gui.mankelist.tip.done_by", e.claim()));
		} else {
			for (Claims.Part p : e.parts()) {
				out.add(Component.translatable("gui.mankelist.tip.share", p.who(), stacks(p.have()), stacks(p.amount())));
			}
			if (!e.parts().isEmpty() && e.free() > 0) {
				out.add(Component.translatable("gui.mankelist.tip.free", stacks(e.free())));
			}
			Component made = RawScreen.madeOf(e.id(), e.count());
			if (made != null) {
				out.add(made);
			}
			out.addAll(RawScreen.how(e.id()));
		}
		return out;
	}

	/** 1,728 → "1 SB" style breakdown: shulker boxes (27×64) + stacks + items. */
	static String stacks(int n) {
		int sb = n / (27 * 64);
		int rest = n % (27 * 64);
		int st = rest / 64;
		int it = rest % 64;
		List<String> parts = new ArrayList<>();
		if (sb > 0) {
			parts.add(sb + " SB");
		}
		if (st > 0) {
			parts.add(st + "×64");
		}
		if (it > 0 || parts.isEmpty()) {
			parts.add(String.valueOf(it));
		}
		return String.join(" + ", parts);
	}

	private void rightText(GuiGraphicsExtractor g, String s, int right, int y, int color) {
		g.text(this.font, s, right - this.font.width(s), y, color, false);
	}

	private static String fmt(int n) {
		return String.format(Locale.US, "%,d", n);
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
