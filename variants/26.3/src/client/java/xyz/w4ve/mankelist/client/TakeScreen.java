package xyz.w4ve.mankelist.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import xyz.w4ve.mankelist.Claims;
import xyz.w4ve.mankelist.MaterialListPayload;

import java.util.List;

/**
 * "How much of this do you want to farm?": quick amounts, or typing one. Once
 * you have a share it is also where you say how much of it you already got.
 */
public class TakeScreen extends Screen {
	private static final int W = 250;
	private static final int GRAY = 0xFFAAAAAA;

	private final Screen parent;
	private final String listName;
	private final String id;
	private final String arg;
	private String typedAmount = "";
	private String typedHave = "";
	private int seenVersion = -1;

	/** @param arg the material as the commands take it ("oak_log" or "list/oak_log") */
	public TakeScreen(Screen parent, String listName, String id, String arg) {
		super(Component.translatable("screen.mankelist.take"));
		this.parent = parent;
		this.listName = listName;
		this.id = id;
		this.arg = arg;
	}

	/** The material as it is right now; null when it left the list. */
	private MaterialListPayload.Entry entry() {
		for (MaterialListPayload list : ClientListState.lists()) {
			if (list.listName().equals(this.listName)) {
				for (MaterialListPayload.Entry e : list.entries()) {
					if (e.id().equals(this.id)) {
						return e;
					}
				}
			}
		}
		return null;
	}

	private int top() {
		return Math.max(8, (this.height - 190) / 2);
	}

	@Override
	protected void init() {
		this.seenVersion = ClientListState.version();
		MaterialListPayload.Entry e = entry();
		if (e == null || e.done()) {
			onClose();
			return;
		}
		int x = (this.width - W) / 2;
		int y = top() + 62;
		int free = Claims.free(e.count(), e.parts(), ClientListState.me());
		int[] quick = {64, 1728, 5 * 1728};
		String[] labels = {"1×64", "1 SB", "5 SB"};
		for (int i = 0; i < quick.length; i++) {
			int n = quick[i];
			addRenderableWidget(Button.builder(Component.literal(labels[i]), b -> run("ml take " + n + " " + this.arg))
					.bounds(x + i * 50, y, 46, 20).build()).active = free >= n;
		}
		addRenderableWidget(Button.builder(Component.translatable("take.mankelist.all"), b -> run("ml take all " + this.arg))
				.bounds(x + 150, y, 100, 20).build()).active = free > 0;

		field(x, y + 26, "take.mankelist.amount_hint", this.typedAmount, t -> this.typedAmount = t);
		addRenderableWidget(Button.builder(Component.translatable("take.mankelist.take"), b -> {
			if (Claims.parseAmount(this.typedAmount) > 0) {
				run("ml take " + this.typedAmount.trim() + " " + this.arg);
				this.typedAmount = "";
			}
		}).bounds(x + 150, y + 25, 100, 20).build()).active = free > 0;

		Claims.Part mine = Claims.of(e.parts(), ClientListState.me());
		if (mine != null) {
			field(x, y + 62, "take.mankelist.have_hint", this.typedHave, t -> this.typedHave = t);
			addRenderableWidget(Button.builder(Component.translatable("take.mankelist.have"), b -> {
				int n = Claims.parseAmount(this.typedHave);
				if (n >= 0 || n == -1) {
					run("ml have " + (n == -1 ? mine.amount() : n) + " " + this.arg);
					this.typedHave = "";
				}
			}).bounds(x + 150, y + 61, 100, 20).build());
			addRenderableWidget(Button.builder(Component.translatable("take.mankelist.drop"), b -> run("ml unclaim " + this.arg))
					.bounds(x, y + 90, W / 2 - 2, 20).build());
		}
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(mine != null ? x + W / 2 + 2 : this.width / 2 - 60, y + 90, mine != null ? W / 2 - 2 : 120, 20).build());
	}

	private void field(int x, int y, String hint, String value, java.util.function.Consumer<String> onChange) {
		EditBox box = new EditBox(this.font, x, y, 146, 18, Component.translatable(hint));
		box.setHint(Component.translatable(hint));
		box.setMaxLength(12);
		box.setValue(value);
		box.setResponder(onChange);
		addRenderableWidget(box);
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
		if (ClientListState.version() != this.seenVersion) {
			rebuildWidgets();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		MaterialListPayload.Entry e = entry();
		if (e == null) {
			return;
		}
		int x = (this.width - W) / 2;
		int y = top();
		g.item(ClientListState.iconFor(e.id()), x, y);
		g.text(this.font, "§l" + HudRenderer.name(e), x + 20, y + 4, 0xFFFFFFFF, false);
		List<Component> how = RawScreen.how(e.id());
		Component made = RawScreen.madeOf(e.id(), e.count());
		Component line = made != null ? made : how.isEmpty() ? null : how.get(0);
		if (line != null) {
			g.text(this.font, this.font.plainSubstrByWidth(line.getString(), W - 20), x + 20, y + 15, 0xFFFFFF55, false);
		}
		String me = ClientListState.me();
		g.text(this.font, Component.translatable("take.mankelist.need", ChecklistScreen.stacks(e.count()),
				ChecklistScreen.stacks(Claims.free(e.count(), e.parts(), null))), x, y + 28, 0xFFFFFFFF, false);
		StringBuilder who = new StringBuilder();
		for (Claims.Part p : e.parts()) {
			who.append(who.isEmpty() ? "" : ", ").append(p.who()).append(' ').append(ChecklistScreen.stacks(p.amount()));
		}
		Component sharers = who.isEmpty() ? Component.translatable("take.mankelist.nobody") : Component.literal(who.toString());
		String cut = this.font.plainSubstrByWidth(sharers.getString(), W);
		g.text(this.font, cut, x, y + 40, 0xFF55FFFF, false);
		Claims.Part mine = Claims.of(e.parts(), me);
		if (mine != null) {
			g.text(this.font, Component.translatable("take.mankelist.progress", ChecklistScreen.stacks(mine.have()),
					ChecklistScreen.stacks(mine.amount())), x, y + 112, GRAY, false);
		}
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
