package xyz.w4ve.mankelist.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

import xyz.w4ve.mankelist.BuildProgress;
import xyz.w4ve.mankelist.Claims;
import xyz.w4ve.mankelist.ListInfoPayload;
import xyz.w4ve.mankelist.MaterialListPayload;

import java.util.List;
import java.util.Locale;

/**
 * The front door (/ml, or its key): how the project is going and one button
 * for each thing a member may want to do, in plain words. Everything here can
 * also be done with commands; nobody should need to know them.
 */
public class MenuScreen extends Screen {
	private static final int W = 316;
	private static final int GREEN = 0xFF55FF55;
	private static final int BLUE = 0xFF55AAFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int BAR_BG = 0xFF333333;

	private final Screen parent;
	private int seenVersion = -1;
	private int top;

	public MenuScreen(Screen parent) {
		super(Component.translatable("screen.mankelist.menu"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		this.seenVersion = ClientListState.version();
		MankeListConfig cfg = MankeListConfig.get();
		if (!cfg.menuSeen) {
			cfg.menuSeen = true; // the HUD stops pointing here
			cfg.save();
		}
		this.top = Math.max(6, (this.height - 226) / 2);
		int x = (this.width - W) / 2;
		boolean any = ClientListState.getList() != null;
		if (ClientListState.listCount() > 1) {
			addRenderableWidget(Button.builder(Component.literal("◀"), b -> {
				ClientListState.cycleFocusBack();
				rebuildWidgets();
			}).bounds(x, this.top, 20, 20).build());
			addRenderableWidget(Button.builder(Component.literal("▶"), b -> {
				ClientListState.cycleFocus();
				rebuildWidgets();
			}).bounds(x + W - 20, this.top, 20, 20).build());
		}
		int y = this.top + 74;
		row(x, y, "find", b -> open(new ChecklistScreen(this, ChecklistScreen.Filter.FREE)), any,
				Component.translatable("menu.mankelist.mine", mineCount()), "mine",
				b -> open(new ChecklistScreen(this, ChecklistScreen.Filter.MINE)), any);
		row(x, y + 24, "raw", b -> open(new RawScreen(this)), any,
				Component.translatable("menu.mankelist.all"), "all",
				b -> open(new ChecklistScreen(this, ChecklistScreen.Filter.ALL)), any);
		boolean following = ClientListState.following();
		addRenderableWidget(Button.builder(onOff("menu.mankelist.nudges", following), b -> {
			run(following ? "ml unfollow" : "ml follow");
		}).bounds(x, y + 48, W / 2 - 2, 20).tooltip(tip("nudges")).build());
		addRenderableWidget(Button.builder(onOff("menu.mankelist.hud", cfg.hudEnabled), b -> {
			cfg.hudEnabled = !cfg.hudEnabled;
			cfg.save();
			b.setMessage(onOff("menu.mankelist.hud", cfg.hudEnabled));
		}).bounds(x + W / 2 + 2, y + 48, W / 2 - 2, 20).tooltip(tip("hud")).build());
		row(x, y + 72, "settings", b -> open(new ConfigScreen(this)), true,
				Component.translatable("gui.done"), null, b -> onClose(), true);
	}

	private void row(int x, int y, String left, Button.OnPress onLeft, boolean leftOn,
			Component right, String rightTip, Button.OnPress onRight, boolean rightOn) {
		addRenderableWidget(Button.builder(Component.translatable("menu.mankelist." + left), onLeft)
				.bounds(x, y, W / 2 - 2, 20).tooltip(tip(left)).build()).active = leftOn;
		Button.Builder b = Button.builder(right, onRight).bounds(x + W / 2 + 2, y, W / 2 - 2, 20);
		if (rightTip != null) {
			b.tooltip(tip(rightTip));
		}
		addRenderableWidget(b.build()).active = rightOn;
	}

	private static Tooltip tip(String key) {
		return Tooltip.create(Component.translatable("menu.mankelist." + key + ".tip"));
	}

	private static MutableComponent onOff(String key, boolean on) {
		return Component.translatable(key, Component.translatable(on ? "options.on" : "options.off"));
	}

	private static int mineCount() {
		MaterialListPayload list = ClientListState.getList();
		String me = ClientListState.me();
		return list == null ? 0 : (int) list.entries().stream()
				.filter(e -> !e.done() && Claims.of(e.parts(), me) != null).count();
	}

	private void open(Screen screen) {
		Minecraft.getInstance().setScreenAndShow(screen);
	}

	private static void run(String command) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.connection.sendCommand(command);
		}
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
		int x = (this.width - W) / 2;
		int mid = this.width / 2;
		MaterialListPayload list = ClientListState.getList();
		if (list == null) {
			g.centeredText(this.font, this.title, mid, this.top + 6, 0xFFFFFFFF);
			g.centeredText(this.font, Component.translatable("msg.mankelist.no_list"), mid, this.top + 30, GRAY);
			return;
		}
		String multi = ClientListState.listCount() > 1
				? "  §7" + (ClientListState.focusIndex() + 1) + "/" + ClientListState.listCount() : "";
		g.centeredText(this.font, "§l" + list.listName() + "§r" + multi, mid, this.top + 6, 0xFFFFFFFF);

		long total = 0;
		long got = 0;
		for (MaterialListPayload.Entry e : list.entries()) {
			total += e.count();
			got += e.done() ? e.count() : Math.min((long) e.stocked() + e.gathered(), e.count());
		}
		bar(g, x, this.top + 24, Component.translatable("menu.mankelist.gathered"), got, total, GREEN);

		ListInfoPayload.Info info = ClientListState.info();
		List<BuildProgress.Zone> zones = info == null ? List.of() : info.zones();
		if (!zones.isEmpty()) {
			long built = zones.stream().mapToLong(BuildProgress.Zone::built).sum();
			long all = zones.stream().mapToLong(BuildProgress.Zone::total).sum();
			bar(g, x, this.top + 40, Component.translatable("menu.mankelist.built"), built, all, BLUE);
		} else {
			g.text(this.font, Component.translatable("menu.mankelist.not_placed"), x, this.top + 40, GRAY, false);
		}
		boolean chests = info != null && !info.dropOff().isEmpty();
		String where = chests ? info.dropOff().get(0) + (info.dropOff().size() > 1 ? " +" + (info.dropOff().size() - 1) : "") : "";
		g.text(this.font, chests ? Component.translatable("menu.mankelist.drop_off", where)
				: Component.translatable("menu.mankelist.no_chests"), x, this.top + 57, chests ? 0xFFFFFF55 : GRAY, false);

		// The whole idea in three steps, where a newcomer looks for it
		int y = this.top + 176;
		for (String step : new String[]{"menu.mankelist.step1", "menu.mankelist.step2", "menu.mankelist.step3"}) {
			for (FormattedCharSequence line : this.font.split(Component.translatable(step), W)) {
				if (y < this.height - 8) {
					g.text(this.font, line, x, y, GRAY, false);
				}
				y += 10;
			}
			y += 2;
		}

		if (zones.size() > 1 && mouseX >= x && mouseX < x + W && mouseY >= this.top + 38 && mouseY < this.top + 52) {
			g.setComponentTooltipForNextFrame(this.font, zones.stream().map(z -> (Component) Component.literal(
					z.name() + ": " + pct(z.built(), z.total()) + "  §7" + fmt(z.built()) + " / " + fmt(z.total()))).toList(), mouseX, mouseY);
		} else if (chests && info.dropOff().size() > 1 && mouseX >= x && mouseX < x + W
				&& mouseY >= this.top + 55 && mouseY < this.top + 67) {
			g.setComponentTooltipForNextFrame(this.font, info.dropOff().stream().map(d -> (Component) Component.literal(d)).toList(), mouseX, mouseY);
		}
	}

	private void bar(GuiGraphicsExtractor g, int x, int y, Component label, long n, long of, int color) {
		int from = x + 62;
		int to = x + W - 40;
		g.text(this.font, label, x, y, 0xFFFFFFFF, false);
		g.fill(from, y + 1, to, y + 7, BAR_BG);
		if (of > 0) {
			g.fill(from, y + 1, from + (int) ((to - from) * n / of), y + 7, color);
		}
		String p = pct(n, of);
		g.text(this.font, p, x + W - this.font.width(p), y, 0xFFFFFFFF, false);
	}

	private static String pct(long n, long of) {
		return String.format(Locale.US, "%.1f%%", of == 0 ? 0.0 : Math.floor(1000.0 * n / of) / 10);
	}

	private static String fmt(long n) {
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
