package xyz.w4ve.mankelist;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Native /ml command (Brigadier): real autocomplete, no red "Unknown command".
 * check/uncheck/follow/claim/unclaim are for everyone (it is a collaborative
 * list), and so is open (a schematic already shared through Syncmatica,
 * unless the server turns that off); load/unload/switch/reset/import/stockarea require permission level 2
 * (OP). Since 0.5 SEVERAL lists can be active at once: material arguments
 * accept a bare "material" when unambiguous or "list/material" to
 * disambiguate ("/" never appears in an id).
 */
public final class MlCommand {

	private MlCommand() {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("ml")
				.executes(MlCommand::menu)
				.then(Commands.literal("menu").executes(MlCommand::menu))
				.then(Commands.literal("raw").executes(MlCommand::raw))
				.then(Commands.literal("mine").executes(MlCommand::mine))
				.then(Commands.literal("progress").executes(MlCommand::progress))
				.then(Commands.literal("take")
						.then(Commands.argument("amount", StringArgumentType.word())
								.suggests((ctx, b) -> SharedSuggestionProvider.suggest(List.of("1sb", "5sb", "10st", "all"), b))
								.then(Commands.argument("material", StringArgumentType.greedyString())
										.suggests((ctx, b) -> suggestMaterials(b, e -> !e.done()))
										.executes(MlCommand::take))))
				.then(Commands.literal("status").executes(MlCommand::status))
				.then(Commands.literal("lists").executes(MlCommand::lists))
				.then(Commands.literal("follow").executes(ctx -> setFollow(ctx, true)))
				.then(Commands.literal("unfollow").executes(ctx -> setFollow(ctx, false)))
				.then(Commands.literal("check")
						.then(Commands.argument("material", StringArgumentType.greedyString())
								.suggests((ctx, b) -> suggestMaterials(b, e -> !e.done()))
								.executes(ctx -> setDone(ctx, true))))
				.then(Commands.literal("uncheck")
						.then(Commands.argument("material", StringArgumentType.greedyString())
								.suggests((ctx, b) -> suggestMaterials(b, MaterialListPayload.Entry::done))
								.executes(ctx -> setDone(ctx, false))))
				.then(Commands.literal("have")
						.then(Commands.argument("amount", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
								.then(Commands.argument("material", StringArgumentType.greedyString())
										.suggests((ctx, b) -> suggestMaterials(b, e -> !e.done()))
										.executes(MlCommand::have))))
				.then(Commands.literal("claim")
						.then(Commands.argument("material", StringArgumentType.greedyString())
								.suggests((ctx, b) -> suggestMaterials(b, e -> e.free() > 0))
								.executes(MlCommand::claim)))
				.then(Commands.literal("unclaim")
						.then(Commands.argument("material", StringArgumentType.greedyString())
								.suggests((ctx, b) -> suggestMaterials(b, e -> !e.claim().isEmpty()))
								.executes(MlCommand::unclaim)))
				.then(Commands.literal("load")
						.requires(src -> src.hasPermission(2))
						.then(Commands.argument("list", StringArgumentType.word())
								.suggests((ctx, b) -> suggestListFiles(b))
								.executes(MlCommand::load)))
				.then(Commands.literal("open")
						.then(Commands.argument("placement", StringArgumentType.greedyString())
								.suggests((ctx, b) -> SharedSuggestionProvider.suggest(
										SyncmaticaNames.read(ctx.getSource().getServer()).keySet().stream(), b))
								.executes(MlCommand::openShared)))
				.then(Commands.literal("import")
						.requires(src -> src.hasPermission(2))
						.then(Commands.argument("file", StringArgumentType.greedyString())
								.suggests((ctx, b) -> suggestLitematics(ctx, b))
								.executes(MlCommand::importLitematic)))
				.then(Commands.literal("unload")
						.requires(src -> src.hasPermission(2))
						.then(Commands.argument("list", StringArgumentType.word())
								.suggests((ctx, b) -> suggestNames(b, true))
								.executes(MlCommand::unload)))
				.then(Commands.literal("switch")
						.requires(src -> src.hasPermission(2))
						.then(Commands.argument("list", StringArgumentType.word())
								.suggests((ctx, b) -> suggestNames(b, false))
								.executes(MlCommand::switchTo)))
				.then(Commands.literal("stock").executes(MlCommand::stock))
				.then(Commands.literal("stockarea")
						.requires(src -> src.hasPermission(2))
						.then(Commands.literal("add")
								.then(Commands.argument("from", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
										.then(Commands.argument("to", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
												.executes(ctx -> stockAreaAdd(ctx, ""))
												.then(Commands.argument("list", StringArgumentType.word())
														.suggests((ctx, b) -> suggestNames(b, true))
														.executes(ctx -> stockAreaAdd(ctx, StringArgumentType.getString(ctx, "list")))))))
						.then(Commands.literal("remove")
								.then(Commands.argument("number", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
										.executes(MlCommand::stockAreaRemove)))
						.then(Commands.literal("list").executes(MlCommand::stockAreaList))
						.then(Commands.literal("clear").executes(MlCommand::stockAreaClear)))
				.then(Commands.literal("reset")
						.requires(src -> src.hasPermission(2))
						.executes(ctx -> reset(ctx, null))
						.then(Commands.argument("list", StringArgumentType.word())
								.suggests((ctx, b) -> suggestNames(b, true))
								.executes(ctx -> reset(ctx, StringArgumentType.getString(ctx, "list"))))));
	}

	// --- subcommands ---

	private static int status(CommandContext<CommandSourceStack> ctx) {
		List<MaterialListPayload> lists = MankeList.INSTANCE.currentLists();
		if (lists.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No material list active. Use /ml load <list>"));
			return 0;
		}
		for (MaterialListPayload list : lists) {
			long done = list.entries().stream().filter(MaterialListPayload.Entry::done).count();
			int total = list.entries().size();
			int pct = total == 0 ? 0 : (int) (done * 100 / total);
			ctx.getSource().sendSuccess(() -> Component.literal("=== " + list.listName() + ": " + done + "/" + total + " (" + pct + "%) ===")
					.withStyle(ChatFormatting.GOLD), false);
			for (MaterialListPayload.Entry e : list.entries()) {
				// Pending: @X is farming it (maybe with partial progress); done: @X got it
				String farmed = e.gathered() > 0 && !e.done()
						? " (" + String.format(Locale.US, "%,d", Math.min(e.gathered(), e.count())) + " farmed)" : "";
				String claim = (e.claim().isEmpty() ? "" : "  @" + e.claim()) + farmed;
				String stocked = e.stocked() > 0 && !e.done()
						? " (stocked " + String.format(Locale.US, "%,d", Math.min(e.stocked(), e.count())) + ")" : "";
				Component line = e.done()
						? Component.literal("  ✓ " + e.display() + claim).withStyle(ChatFormatting.GREEN)
						: Component.literal("  ✘ " + e.display() + ": " + String.format(Locale.US, "%,d", e.count()) + stocked + claim)
								.withStyle(ChatFormatting.WHITE);
				ctx.getSource().sendSuccess(() -> line, false);
			}
		}
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player != null) {
			boolean following = MankeList.INSTANCE.isFollowing(player.getUUID());
			Component tail = Component.literal(following
					? "Manke prompts: ON (/ml unfollow to stop)"
					: "Manke prompts: OFF (/ml follow to get nudged when you carry enough)")
					.withStyle(ChatFormatting.GRAY);
			ctx.getSource().sendSuccess(() -> tail, false);
		}
		return 1;
	}

	private static int setFollow(CommandContext<CommandSourceStack> ctx, boolean follow) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.literal("Only players can " + (follow ? "follow" : "unfollow") + " the list"));
			return 0;
		}
		if (!MankeList.INSTANCE.setFollowing(player, follow)) {
			ctx.getSource().sendFailure(Component.literal(follow
					? "You are already following the material list"
					: "You were not following the material list"));
			return 0;
		}
		Component msg = follow
				? Component.literal("[ML] Following! Manke will nudge you when you carry enough of a pending material. /ml unfollow to stop.")
						.withStyle(ChatFormatting.GREEN)
				: Component.literal("[ML] Unfollowed, Manke will leave you alone. /ml follow to opt back in.")
						.withStyle(ChatFormatting.YELLOW);
		ctx.getSource().sendSuccess(() -> msg, false);
		return 1;
	}

	private static int lists(CommandContext<CommandSourceStack> ctx) {
		JsonObject root = StateStore.readRoot(MankeList.INSTANCE.statePath());
		List<String> active = StateStore.activeNames(root);
		List<String> saved = new ArrayList<>();
		JsonObject listsObj = root.getAsJsonObject("lists");
		if (listsObj != null) {
			for (String name : listsObj.keySet()) {
				if (!active.contains(name)) {
					saved.add(name);
				}
			}
		}
		List<String> files = availableListFiles();
		if (active.isEmpty() && saved.isEmpty() && files.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No list files found in " + MankeList.INSTANCE.statePath().getParent()));
			return 0;
		}
		if (!active.isEmpty()) {
			ctx.getSource().sendSuccess(() -> Component.literal("Active: " + String.join(", ", active))
					.withStyle(ChatFormatting.GOLD), false);
		}
		if (!saved.isEmpty()) {
			ctx.getSource().sendSuccess(() -> Component.literal("Saved (progress kept, /ml switch to activate): " + String.join(", ", saved))
					.withStyle(ChatFormatting.YELLOW), false);
		}
		if (!files.isEmpty()) {
			ctx.getSource().sendSuccess(() -> Component.literal("Files (/ml load starts fresh): " + String.join(", ", files))
					.withStyle(ChatFormatting.GRAY), false);
		}
		return 1;
	}

	/** Result of resolving a "material" or "list/material" argument in the state. */
	private record Found(JsonObject root, String list, JsonObject entry) {}

	/**
	 * Resolves the material argument against the active lists, with the
	 * "list/material" disambiguation. Sends the failure and returns null when
	 * there is no active list, the material does not exist, or it appears in
	 * several lists without disambiguation.
	 */
	private static Found resolve(CommandContext<CommandSourceStack> ctx, String verb) {
		String raw = StringArgumentType.getString(ctx, "material").trim().toLowerCase(Locale.ROOT);
		String wantedList = null;
		if (raw.contains("/")) {
			wantedList = raw.substring(0, raw.indexOf('/'));
			raw = raw.substring(raw.indexOf('/') + 1);
		}
		JsonObject root = StateStore.readRoot(MankeList.INSTANCE.statePath());
		Map<String, JsonObject> active = activeLists(root);
		if (active.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No material list active. Use /ml load <list>"));
			return null;
		}
		if (wantedList != null && !active.containsKey(wantedList)) {
			ctx.getSource().sendFailure(Component.literal("No active list named '" + wantedList + "' (see /ml lists)"));
			return null;
		}

		// Look the material up in the active lists (or only the requested one)
		List<String> foundIn = new ArrayList<>();
		JsonObject match = null;
		String matchList = null;
		for (Map.Entry<String, JsonObject> en : active.entrySet()) {
			if (wantedList != null && !en.getKey().equals(wantedList)) {
				continue;
			}
			for (JsonElement el : en.getValue().getAsJsonArray("blocks")) {
				JsonObject b = el.getAsJsonObject();
				if (matches(raw, b)) {
					foundIn.add(en.getKey());
					match = b;
					matchList = en.getKey();
					break;
				}
			}
		}
		if (match == null) {
			ctx.getSource().sendFailure(Component.literal("No material named '" + raw + "' in the active list(s)"));
			return null;
		}
		if (foundIn.size() > 1) {
			ctx.getSource().sendFailure(Component.literal("'" + raw + "' is in several lists: "
					+ String.join(", ", foundIn) + ". Use /ml " + verb + " "
					+ foundIn.get(0) + "/" + raw + " (list/material)"));
			return null;
		}
		return new Found(root, matchList, match);
	}

	/** Saves the root and rebroadcasts; false (failure already sent) when it could not. */
	private static boolean saveAndBroadcast(CommandContext<CommandSourceStack> ctx, JsonObject root, String what) {
		try {
			StateStore.writeRoot(MankeList.INSTANCE.statePath(), root);
		} catch (Exception e) {
			MankeList.LOGGER.error("[MankeList] {} failed", what, e);
			ctx.getSource().sendFailure(Component.literal("Could not save the list, check server log"));
			return false;
		}
		MankeList.INSTANCE.refreshAndBroadcast(ctx.getSource().getServer());
		return true;
	}

	private static int setDone(CommandContext<CommandSourceStack> ctx, boolean done) {
		Found f = resolve(ctx, done ? "check" : "uncheck");
		if (f == null) {
			return 0;
		}
		JsonObject match = f.entry();
		if (match.has("done") && match.get("done").getAsBoolean() == done) {
			String d = match.get("display").getAsString();
			ctx.getSource().sendFailure(Component.literal(d + " is already " + (done ? "checked" : "unchecked")));
			return 0;
		}
		match.add("done", new JsonPrimitive(done));
		if (done) {
			// The claim flips from "who farms it" to "who got it": a player
			// checker takes the credit, unless several people shared the work,
			// then it is theirs; console/RCON never overwrite it
			ServerPlayer checker = ctx.getSource().getPlayer();
			List<Claims.Part> parts = Claims.read(match);
			String who = checker != null && parts.size() < 2
					? checker.getGameProfile().getName() : Claims.names(parts);
			Claims.clear(match);
			if (!who.isEmpty()) {
				match.add("claim", new JsonPrimitive(who));
			}
		} else {
			// Back to pending, unowned
			Claims.clear(match);
		}
		// Either way the partial report is stale now
		match.remove("gathered");
		if (!saveAndBroadcast(ctx, f.root(), "/ml check")) {
			return 0;
		}
		if (!done) {
			// Unchecked: the prompt may ask again without waiting out the cooldown
			MankeList.INSTANCE.clearPromptCooldown(match.get("id").getAsString());
		}

		// Announce to the whole server (and to any chat bridge that relays it)
		MaterialListPayload list = findList(f.list());
		long doneCount = list == null ? 0 : list.entries().stream().filter(MaterialListPayload.Entry::done).count();
		int totalCount = list == null ? 0 : list.entries().size();
		String where = MankeList.INSTANCE.currentLists().size() > 1 ? f.list() + " " : "";
		String display = match.get("display").getAsString();
		String who = ctx.getSource().getTextName();
		Component msg = done
				? Component.literal("[ML] " + who + " checked off " + display + " ✓ (" + where + doneCount + "/" + totalCount + " done)")
						.withStyle(ChatFormatting.GREEN)
				: Component.literal("[ML] " + who + " unchecked " + display + " (" + where + doneCount + "/" + totalCount + " done)")
						.withStyle(ChatFormatting.YELLOW);
		ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(msg, false);
		return 1;
	}

	/**
	 * /ml have <material> <amount>: report partial farming progress ("I only
	 * have 5,000 of the 20,000 azaleas so far"). Claims the material for you
	 * when it was unclaimed; counts as fine progress everywhere. Cleared on
	 * check/uncheck. Amount 0 clears the report.
	 */
	private static int have(CommandContext<CommandSourceStack> ctx) {
		int amount = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "amount");
		Found f = resolve(ctx, "have");
		if (f == null) {
			return 0;
		}
		JsonObject match = f.entry();
		String display = match.get("display").getAsString();
		if (match.has("done") && match.get("done").getAsBoolean()) {
			ctx.getSource().sendFailure(Component.literal(display + " is already checked off"));
			return 0;
		}
		List<Claims.Part> parts = Claims.read(match);
		int count = match.get("count").getAsInt();
		ServerPlayer player = ctx.getSource().getPlayer();
		String me = player != null ? player.getGameProfile().getName() : null;
		Claims.Part mine = me == null ? null : Claims.of(parts, me);
		if (mine == null && me != null && Claims.free(count, parts, null) > 0) {
			// Reporting progress implies you are farming it
			mine = new Claims.Part(me, Claims.free(count, parts, null), 0);
		}
		if (mine == null && parts.size() == 1 && ctx.getSource().hasPermission(2)) {
			mine = parts.get(0); // an op or the console reporting for the farmer
		}
		if (mine != null) {
			Claims.write(match, Claims.with(parts, new Claims.Part(mine.who(), mine.amount(), amount)));
		} else if (me == null && parts.isEmpty()) {
			if (amount > 0) {
				match.add("gathered", new JsonPrimitive(amount));
			} else {
				match.remove("gathered");
			}
		} else {
			ctx.getSource().sendFailure(Component.literal(display + " is claimed by " + Claims.names(parts)
					+ ", their progress is theirs to report"));
			return 0;
		}
		if (!saveAndBroadcast(ctx, f.root(), "/ml have")) {
			return 0;
		}
		String who = ctx.getSource().getTextName();
		int need = match.get("count").getAsInt();
		if (amount > 0) {
			ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(
					Component.literal("[ML] " + who + " has " + String.format(Locale.US, "%,d", amount)
							+ " / " + String.format(Locale.US, "%,d", need) + " " + display + " so far ⛏")
							.withStyle(ChatFormatting.AQUA), false);
		} else {
			ctx.getSource().sendSuccess(() -> Component.literal("[ML] Progress report for " + display + " cleared")
					.withStyle(ChatFormatting.YELLOW), false);
		}
		return 1;
	}

	/** /ml claim <material>: everything nobody has taken yet. */
	private static int claim(CommandContext<CommandSourceStack> ctx) {
		return takeShare(ctx, -1, "claim");
	}

	/** /ml take <amount> <material>: a share of it, "5sb", "10st", "320" or "all". Again = changes your share. */
	private static int take(CommandContext<CommandSourceStack> ctx) {
		int amount = Claims.parseAmount(StringArgumentType.getString(ctx, "amount"));
		if (amount == -2 || amount == 0) {
			ctx.getSource().sendFailure(Component.literal("How much? A number, or shulkers (5sb), stacks (10st) or all"));
			return 0;
		}
		return takeShare(ctx, amount, "take <amount>");
	}

	private static int takeShare(CommandContext<CommandSourceStack> ctx, int amount, String verb) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.literal("Only players can claim a material"));
			return 0;
		}
		Found f = resolve(ctx, verb);
		if (f == null) {
			return 0;
		}
		JsonObject match = f.entry();
		String display = match.get("display").getAsString();
		if (match.has("done") && match.get("done").getAsBoolean()) {
			ctx.getSource().sendFailure(Component.literal(display + " is already checked off"));
			return 0;
		}
		String me = player.getGameProfile().getName();
		int count = match.get("count").getAsInt();
		List<Claims.Part> parts = Claims.read(match);
		Claims.Part mine = Claims.of(parts, me);
		int free = Claims.free(count, parts, me);
		if (free == 0) {
			ctx.getSource().sendFailure(Component.literal(display + " is already claimed by " + Claims.names(parts)
					+ " (ask them, or an op can /ml unclaim it)"));
			return 0;
		}
		int share = amount < 0 ? free : Math.min(amount, free);
		if (mine != null && mine.amount() == share) {
			ctx.getSource().sendFailure(Component.literal("You already have " + (share == count ? "" : amountText(share) + " of ") + display));
			return 0;
		}
		Claims.write(match, Claims.with(parts, new Claims.Part(me, share, mine == null ? 0 : mine.have())));
		if (!saveAndBroadcast(ctx, f.root(), "/ml claim")) {
			return 0;
		}
		String where = MankeList.INSTANCE.currentLists().size() > 1 ? " (" + f.list() + ")" : "";
		int left = free - share;
		String what = share == count ? display : amountText(share) + " of " + display;
		ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(
				Component.literal("[ML] " + me + " is farming " + what + where + " ⛏"
						+ (left > 0 ? " · " + amountText(left) + " still free" : "")).withStyle(ChatFormatting.AQUA), false);
		return 1;
	}

	/** 8640 → "5 SB", 130 → "2×64 + 2". */
	static String amountText(int n) {
		if (n < 64) {
			return String.valueOf(n);
		}
		int sb = n / 1728;
		int st = n % 1728 / 64;
		int it = n % 64;
		List<String> parts = new ArrayList<>();
		if (sb > 0) {
			parts.add(sb + " SB");
		}
		if (st > 0) {
			parts.add(st + "×64");
		}
		if (it > 0) {
			parts.add(String.valueOf(it));
		}
		return String.join(" + ", parts);
	}

	private static int unclaim(CommandContext<CommandSourceStack> ctx) {
		Found f = resolve(ctx, "unclaim");
		if (f == null) {
			return 0;
		}
		JsonObject match = f.entry();
		String display = match.get("display").getAsString();
		List<Claims.Part> parts = Claims.read(match);
		if (parts.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal(display + " is not claimed by anyone"));
			return 0;
		}
		ServerPlayer player = ctx.getSource().getPlayer();
		String me = player != null ? player.getGameProfile().getName() : ctx.getSource().getTextName();
		Claims.Part mine = Claims.of(parts, me);
		if (mine == null && !ctx.getSource().hasPermission(2)) {
			ctx.getSource().sendFailure(Component.literal(display + " is claimed by " + Claims.names(parts)
					+ ", only they (or an op) can unclaim it"));
			return 0;
		}
		// Your own share leaves with its progress; an op with none clears them all
		Claims.write(match, mine == null ? List.of() : Claims.with(parts, new Claims.Part(mine.who(), 0, 0)));
		if (!saveAndBroadcast(ctx, f.root(), "/ml unclaim")) {
			return 0;
		}
		String byWhom = mine != null ? mine.who() + " unclaimed it" : me + " unclaimed it from " + Claims.names(parts);
		String what = mine != null && parts.size() > 1 ? amountText(mine.amount()) + " of " + display + " are" : display + " is";
		ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(
				Component.literal("[ML] " + what + " up for grabs again (" + byWhom + ")").withStyle(ChatFormatting.YELLOW), false);
		return 1;
	}

	// --- menu and reports ---

	/** /ml: the menu on a client with the mod; the same thing as clickable chat without it. */
	private static int menu(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			return status(ctx);
		}
		if (MankeList.INSTANCE.openChecklistFor(player, "")) {
			return 1;
		}
		List<MaterialListPayload> lists = MankeList.INSTANCE.currentLists();
		CommandSourceStack src = ctx.getSource();
		if (lists.isEmpty()) {
			src.sendFailure(Component.literal("There is no material list right now"));
			return 0;
		}
		say(src, "=== What we are building ===", ChatFormatting.GOLD);
		for (MaterialListPayload list : lists) {
			long total = 0;
			long got = 0;
			for (MaterialListPayload.Entry e : list.entries()) {
				total += e.count();
				got += e.done() ? e.count() : Math.min((long) e.stocked() + e.gathered(), e.count());
			}
			say(src, "  " + list.listName() + ": " + (total == 0 ? 0 : got * 100 / total) + "% gathered", ChatFormatting.WHITE);
			list.entries().stream().filter(e -> e.free() > 0)
					.sorted(java.util.Comparator.comparingInt(MaterialListPayload.Entry::free).reversed()).limit(3)
					.forEach(e -> {
						String id = shortId(e.id());
						String arg = lists.size() > 1 ? list.listName() + "/" + id : id;
						src.sendSuccess(() -> Component.literal("    " + e.display() + ": " + amountText(e.free()) + " free  ")
								.withStyle(ChatFormatting.GRAY)
								.append(button("[Take some]", "/ml take 1sb " + arg, true)), false);
					});
		}
		src.sendSuccess(() -> Component.literal("  ")
				.append(button("[My materials]", "/ml mine", false)).append(" ")
				.append(button("[Raw materials]", "/ml raw", false)).append(" ")
				.append(button("[Chests]", "/ml stock", false)).append(" ")
				.append(button("[Build]", "/ml progress", false)).append(" ")
				.append(MankeList.INSTANCE.isFollowing(player.getUUID())
						? button("[Stop the nudges]", "/ml unfollow", false)
						: button("[Nudge me]", "/ml follow", false)), false);
		return 1;
	}

	private static void say(CommandSourceStack src, String text, ChatFormatting color) {
		src.sendSuccess(() -> Component.literal(text).withStyle(color), false);
	}

	/** Clickable text; {@code edit} leaves the command in the chat box instead of running it. */
	private static Component button(String label, String command, boolean edit) {
		return Component.literal(label).withStyle(st -> st.withColor(ChatFormatting.GREEN)
				.withClickEvent(new net.minecraft.network.chat.ClickEvent(edit
						? net.minecraft.network.chat.ClickEvent.Action.SUGGEST_COMMAND
						: net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, command))
				.withHoverEvent(new net.minecraft.network.chat.HoverEvent(
						net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
	}

	private static String shortId(String id) {
		return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
	}

	/** /ml mine: your shares and how far you are. */
	private static int mine(CommandContext<CommandSourceStack> ctx) {
		ServerPlayer player = ctx.getSource().getPlayer();
		if (player == null) {
			ctx.getSource().sendFailure(Component.literal("Only players have materials of their own"));
			return 0;
		}
		String me = player.getGameProfile().getName();
		int n = 0;
		for (MaterialListPayload list : MankeList.INSTANCE.currentLists()) {
			for (MaterialListPayload.Entry e : list.entries()) {
				Claims.Part p = e.done() ? null : Claims.of(e.parts(), me);
				if (p != null) {
					n++;
					say(ctx.getSource(), "  " + e.display() + ": " + amountText(p.have()) + " of " + amountText(p.amount())
							+ " (" + list.listName() + ")", p.have() >= p.amount() ? ChatFormatting.GREEN : ChatFormatting.WHITE);
				}
			}
		}
		if (n == 0) {
			say(ctx.getSource(), "You have not taken anything yet. /ml take 1sb <material>", ChatFormatting.YELLOW);
		}
		return 1;
	}

	/** /ml raw: what is left, as the things you actually farm. */
	private static int raw(CommandContext<CommandSourceStack> ctx) {
		List<MaterialListPayload> lists = MankeList.INSTANCE.currentLists();
		if (lists.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("There is no material list right now"));
			return 0;
		}
		for (MaterialListPayload list : lists) {
			say(ctx.getSource(), "=== Left to farm for '" + list.listName() + "' ===", ChatFormatting.GOLD);
			List<RawMaterials.Raw> raws = RawMaterials.ofList(list.entries());
			for (RawMaterials.Raw r : raws.subList(0, Math.min(15, raws.size()))) {
				say(ctx.getSource(), "  " + LitematicImporter.displayName(r.id()) + ": "
						+ amountText((int) Math.min(Integer.MAX_VALUE, r.amount())), ChatFormatting.WHITE);
			}
			if (raws.size() > 15) {
				say(ctx.getSource(), "  +" + (raws.size() - 15) + " more, smaller", ChatFormatting.GRAY);
			}
		}
		return 1;
	}

	/** /ml progress: how much of it is standing, by zone. */
	private static int progress(CommandContext<CommandSourceStack> ctx) {
		boolean any = false;
		for (MaterialListPayload list : MankeList.INSTANCE.currentLists()) {
			List<BuildProgress.Zone> zones = MankeList.INSTANCE.build().zones(list.listName());
			if (zones.isEmpty()) {
				continue;
			}
			any = true;
			say(ctx.getSource(), "=== Built: " + list.listName() + " ===", ChatFormatting.GOLD);
			for (BuildProgress.Zone z : zones) {
				say(ctx.getSource(), String.format(Locale.US, "  %s: %,d / %,d (%.1f%%)", z.name(), z.built(), z.total(),
						100.0 * z.built() / z.total()), z.built() >= z.total() ? ChatFormatting.GREEN : ChatFormatting.WHITE);
			}
		}
		if (!any) {
			say(ctx.getSource(), "Nothing to compare with: the list has to come from a schematic that is shared in the world",
					ChatFormatting.YELLOW);
		}
		return 1;
	}

	private static int load(CommandContext<CommandSourceStack> ctx) {
		String name = StringArgumentType.getString(ctx, "list");
		Path statePath = MankeList.INSTANCE.statePath();
		Path listFile = statePath.getParent().resolve(name + ".json");
		if (!Files.isRegularFile(listFile)) {
			ctx.getSource().sendFailure(Component.literal("No list file " + listFile.getFileName() + " (see /ml lists)"));
			return 0;
		}
		try {
			// A list file is a flat {name, source, blocks} object (schemlist
			// format). load ALWAYS re-reads the file (resets the checks); to
			// reactivate a saved list with its progress there is /ml switch.
			JsonObject listObj = com.google.gson.JsonParser.parseString(Files.readString(listFile)).getAsJsonObject();
			if (!listObj.has("blocks")) {
				ctx.getSource().sendFailure(Component.literal(listFile.getFileName() + " has no 'blocks' array"));
				return 0;
			}
			JsonObject root = StateStore.readRoot(statePath);
			root.getAsJsonObject("lists").add(name, listObj);
			List<String> active = StateStore.activeNames(root);
			if (!active.contains(name)) {
				active.add(name);
			}
			StateStore.setActiveNames(root, active);
			StateStore.writeRoot(statePath, root);
		} catch (Exception e) {
			MankeList.LOGGER.error("[MankeList] /ml load failed", e);
			ctx.getSource().sendFailure(Component.literal("Could not load the list, check server log"));
			return 0;
		}
		MankeList.INSTANCE.refreshAndBroadcast(ctx.getSource().getServer());
		MaterialListPayload loaded = findList(name);
		int total = loaded == null ? 0 : loaded.entries().size();
		int nActive = MankeList.INSTANCE.currentLists().size();
		String tail = nActive > 1 ? " (" + nActive + " lists active)" : "";
		ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(
				Component.literal("[ML] Material list '" + name + "' loaded (" + total + " materials)" + tail
						+ " · /ml follow for pickup prompts").withStyle(ChatFormatting.GOLD), false);
		return 1;
	}

	/**
	 * /ml import <file.litematic>: parses the NBT in Java, writes <name>.json
	 * (schemlist format, reusable by /ml load) and activates it.
	 */
	private static int importLitematic(CommandContext<CommandSourceStack> ctx) {
		String typed = StringArgumentType.getString(ctx, "file").trim();
		String raw = typed;
		if (!raw.toLowerCase(Locale.ROOT).endsWith(".litematic")) {
			raw = raw + ".litematic";
		}
		Path dir = MankeList.INSTANCE.importDir().toAbsolutePath().normalize();
		Path file = dir.resolve(raw).toAbsolutePath().normalize();
		// Name of the list: the file name, or the Syncmatica name when the
		// file on disk is just a hash
		String baseName = file.getFileName().toString();
		if (!file.startsWith(dir) || !Files.isRegularFile(file)) {
			String synced = SyncmaticaNames.fileFor(ctx.getSource().getServer(), typed);
			Path syncedFile = synced == null ? null : dir.resolve(synced).toAbsolutePath().normalize();
			if (syncedFile == null || !syncedFile.startsWith(dir) || !Files.isRegularFile(syncedFile)) {
				ctx.getSource().sendFailure(Component.literal("No litematic '" + typed + "' in " + dir
						+ " (share it with Syncmatica first, or copy the file into that folder)"));
				return 0;
			}
			file = syncedFile;
			baseName = SyncmaticaNames.cleanName(typed) + ".litematic";
		}
		String name = listNameFrom(baseName.substring(0, baseName.length() - ".litematic".length()));
		String hash = HASH_FILE.matcher(file.getFileName().toString()).matches()
				? file.getFileName().toString().substring(0, 36).toLowerCase(Locale.ROOT) : null;

		// Importing over an existing list would wipe who checked/claimed what
		JsonObject existing = StateStore.readRoot(MankeList.INSTANCE.statePath()).getAsJsonObject("lists");
		if (existing != null && existing.has(name)) {
			ctx.getSource().sendFailure(Component.literal("There is already a list called '" + name
					+ "'. Use /ml switch " + name + " to bring it back, or rename the file."));
			return 0;
		}
		return importFile(ctx.getSource(), file, name, hash, false, null) ? 1 : 0;
	}

	/**
	 * Parses {@code file}, writes {@code <name>.json} next to the state (so
	 * /ml load can re-read it) and activates the list. {@code hash} is the
	 * Syncmatica hash when the file is a shared schematic: stored as
	 * "syncHash" so /ml open finds the list again whatever it is called.
	 * The file is read off the server thread, so the world keeps running; false
	 * only when it could not even start. {@code then} runs once the list exists.
	 */
	private static boolean importFile(CommandSourceStack src, Path file, String name, String hash, boolean viaOpen,
			Runnable then) {
		if (!importing.compareAndSet(false, true)) {
			src.sendFailure(Component.literal("Another schematic is being read, try again in a moment"));
			return false;
		}
		CompletableFuture.supplyAsync(() -> {
			try {
				return LitematicImporter.parse(file, name);
			} catch (Throwable e) {
				throw new java.util.concurrent.CompletionException(e);
			}
		}).whenComplete((listObj, error) -> src.getServer().execute(() -> {
			importing.set(false);
			if (error != null) {
				Throwable why = error.getCause() != null ? error.getCause() : error;
				MankeList.LOGGER.error("[MankeList] could not parse {}", file, why);
				src.sendFailure(Component.literal("Could not parse " + file.getFileName() + ": " + why.getMessage()));
				return;
			}
			if (finishImport(src, file, name, hash, viaOpen, listObj) && then != null) {
				then.run();
			}
		}));
		return true;
	}

	/** One at a time: a big schematic takes memory while it is read. */
	private static final java.util.concurrent.atomic.AtomicBoolean importing = new java.util.concurrent.atomic.AtomicBoolean();

	private static boolean finishImport(CommandSourceStack src, Path file, String name, String hash, boolean viaOpen,
			JsonObject listObj) {
		if (listObj.getAsJsonArray("blocks").isEmpty()) {
			src.sendFailure(Component.literal(file.getFileName() + " has no countable blocks"));
			return false;
		}
		if (hash != null) {
			listObj.add("syncHash", new JsonPrimitive(hash));
		}

		Path statePath = MankeList.INSTANCE.statePath();
		try {
			Files.createDirectories(statePath.getParent());
			try (java.io.Writer w = Files.newBufferedWriter(statePath.getParent().resolve(name + ".json"),
					java.nio.charset.StandardCharsets.UTF_8)) {
				new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(listObj, w);
			}
			JsonObject root = StateStore.readRoot(statePath);
			root.getAsJsonObject("lists").add(name, listObj);
			List<String> active = StateStore.activeNames(root);
			if (!active.contains(name)) {
				active.add(name);
			}
			StateStore.setActiveNames(root, active);
			StateStore.writeRoot(statePath, root);
		} catch (Exception e) {
			MankeList.LOGGER.error("[MankeList] import of {} failed", file, e);
			src.sendFailure(Component.literal("Could not save the imported list, check server log"));
			return false;
		}
		MankeList.INSTANCE.refreshAndBroadcast(src.getServer());
		int materials = listObj.getAsJsonArray("blocks").size();
		long blocks = 0;
		for (JsonElement el : listObj.getAsJsonArray("blocks")) {
			blocks += el.getAsJsonObject().get("count").getAsLong();
		}
		// The /ml import wording stays as it was: the Discord bot relays it
		String msg = (viaOpen
				? "[ML] " + src.getTextName() + " opened the material list of '" + name + "' ("
				: "[ML] Imported '" + name + "' from " + file.getFileName() + " (")
				+ materials + " materials, " + String.format(Locale.US, "%,d", blocks)
				+ " blocks) · /ml follow for pickup prompts";
		src.getServer().getPlayerList().broadcastSystemMessage(
				Component.literal(msg).withStyle(ChatFormatting.GOLD), false);
		return true;
	}

	// Last list creation by /ml open per player, so mashing the button does not
	// keep the server reading files
	private static final Map<java.util.UUID, Long> lastOpenImport = new java.util.HashMap<>();
	private static final long OPEN_IMPORT_COOLDOWN_MS = 30_000;

	/**
	 * /ml open <placement>: the Materials button. Takes a schematic that is
	 * already shared through Syncmatica (by hash, which is what WaveMatica
	 * sends, or by its readable name) and opens its list: the one that exists
	 * (brought back if it was saved), or a fresh import. Then tells the
	 * player's client to open the checklist on it.
	 */
	private static int openShared(CommandContext<CommandSourceStack> ctx) {
		CommandSourceStack src = ctx.getSource();
		String typed = StringArgumentType.getString(ctx, "placement").trim();
		String hash;
		String readable;
		if (HASH.matcher(typed).matches()) {
			hash = typed.toLowerCase(Locale.ROOT);
			readable = SyncmaticaNames.nameForHash(src.getServer(), hash);
		} else {
			String synced = SyncmaticaNames.fileFor(src.getServer(), typed);
			if (synced == null) {
				src.sendFailure(Component.literal("No shared schematic called '" + typed + "' (share it with Syncmatica first)"));
				return 0;
			}
			hash = synced.substring(0, synced.length() - ".litematic".length()).toLowerCase(Locale.ROOT);
			readable = SyncmaticaNames.cleanName(typed);
		}
		// Syncmatica always keeps its files in <server>/syncmatics/, whatever importDir says
		Path dir = MankeList.INSTANCE.importDir().toAbsolutePath().normalize();
		Path file = dir.resolve(hash + ".litematic").normalize();
		if (!Files.isRegularFile(file)) {
			dir = Path.of("syncmatics").toAbsolutePath().normalize();
			file = dir.resolve(hash + ".litematic").normalize();
		}
		String name = readable != null ? listNameFrom(readable) : "shared_" + hash.substring(0, 8);
		if (name.isEmpty()) {
			name = "shared_" + hash.substring(0, 8);
		}

		// Already a list for this schematic? Same hash first, then same name
		Path statePath = MankeList.INSTANCE.statePath();
		JsonObject root = StateStore.readRoot(statePath);
		JsonObject listsObj = root.getAsJsonObject("lists");
		String existing = null;
		if (listsObj != null) {
			for (String key : listsObj.keySet()) {
				JsonElement h = listsObj.getAsJsonObject(key).get("syncHash");
				if (h != null && h.isJsonPrimitive() && h.getAsString().equalsIgnoreCase(hash)) {
					existing = key;
					break;
				}
			}
			if (existing == null && listsObj.has(name)) {
				existing = name;
			}
		}
		boolean allowed = MankeList.INSTANCE.anyoneCanOpenShared() || ctx.getSource().hasPermission(2);

		if (existing != null) {
			List<String> active = StateStore.activeNames(root);
			if (!active.contains(existing)) {
				if (!allowed) {
					src.sendFailure(Component.literal("The list '" + existing + "' is saved but not active, ask an op to /ml switch " + existing));
					return 0;
				}
				active.add(existing);
				StateStore.setActiveNames(root, active);
				try {
					StateStore.writeRoot(statePath, root);
				} catch (Exception e) {
					MankeList.LOGGER.error("[MankeList] /ml open failed", e);
					src.sendFailure(Component.literal("Could not save the list, check server log"));
					return 0;
				}
				MankeList.INSTANCE.refreshAndBroadcast(src.getServer());
				MaterialListPayload list = findList(existing);
				long done = list == null ? 0 : list.entries().stream().filter(MaterialListPayload.Entry::done).count();
				int total = list == null ? 0 : list.entries().size();
				src.getServer().getPlayerList().broadcastSystemMessage(
						Component.literal("[ML] Material list '" + existing + "' is active again (" + done + "/" + total + " done)")
								.withStyle(ChatFormatting.GOLD), false);
			}
			return openFor(src, existing);
		}

		if (!allowed) {
			src.sendFailure(Component.literal("This schematic has no material list yet, ask an op to /ml open it"));
			return 0;
		}
		if (!file.startsWith(dir) || !Files.isRegularFile(file)) {
			src.sendFailure(Component.literal("The server does not have the file of that schematic (" + hash + ")"));
			return 0;
		}
		ServerPlayer player = src.getPlayer();
		if (player != null && !ctx.getSource().hasPermission(2)) {
			long now = System.currentTimeMillis();
			Long last = lastOpenImport.get(player.getUUID());
			if (last != null && now - last < OPEN_IMPORT_COOLDOWN_MS) {
				src.sendFailure(Component.literal("You just made a list, wait " + ((OPEN_IMPORT_COOLDOWN_MS - (now - last)) / 1000 + 1) + "s"));
				return 0;
			}
			lastOpenImport.put(player.getUUID(), now);
		}
		String finalName = name;
		return importFile(src, file, name, hash, true, () -> openFor(src, finalName)) ? 1 : 0;
	}

	/** Opens the checklist on the player's client, or points to /ml status without the mod. */
	private static int openFor(CommandSourceStack src, String listName) {
		ServerPlayer player = src.getPlayer();
		if (player == null || !MankeList.INSTANCE.openChecklistFor(player, listName)) {
			MaterialListPayload list = findList(listName);
			long done = list == null ? 0 : list.entries().stream().filter(MaterialListPayload.Entry::done).count();
			int total = list == null ? 0 : list.entries().size();
			src.sendSuccess(() -> Component.literal("[ML] '" + listName + "': " + done + "/" + total
					+ " done · /ml status to see it (the checklist screen needs MankeList on your client)")
					.withStyle(ChatFormatting.GOLD), false);
		}
		return 1;
	}

	/** "LaCiudadela_Deco" → "laciudadela_deco" (the key of the list in the state). */
	private static String listNameFrom(String raw) {
		String name = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
		return name.isEmpty() ? "imported" : name;
	}

	private static int unload(CommandContext<CommandSourceStack> ctx) {
		String name = StringArgumentType.getString(ctx, "list");
		Path statePath = MankeList.INSTANCE.statePath();
		JsonObject root = StateStore.readRoot(statePath);
		List<String> active = StateStore.activeNames(root);
		if (!active.remove(name)) {
			ctx.getSource().sendFailure(Component.literal("'" + name + "' is not an active list (see /ml lists)"));
			return 0;
		}
		StateStore.setActiveNames(root, active);
		try {
			StateStore.writeRoot(statePath, root);
		} catch (Exception e) {
			MankeList.LOGGER.error("[MankeList] /ml unload failed", e);
			ctx.getSource().sendFailure(Component.literal("Could not save the list, check server log"));
			return 0;
		}
		MankeList.INSTANCE.refreshAndBroadcast(ctx.getSource().getServer());
		ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(
				Component.literal("[ML] Material list '" + name + "' unloaded (progress kept, /ml switch " + name + " brings it back)")
						.withStyle(ChatFormatting.GOLD), false);
		return 1;
	}

	private static int switchTo(CommandContext<CommandSourceStack> ctx) {
		String name = StringArgumentType.getString(ctx, "list");
		Path statePath = MankeList.INSTANCE.statePath();
		JsonObject root = StateStore.readRoot(statePath);
		JsonObject listsObj = root.getAsJsonObject("lists");
		if (listsObj == null || !listsObj.has(name)) {
			ctx.getSource().sendFailure(Component.literal("No saved list '" + name + "' in the state (see /ml lists; /ml load reads a file)"));
			return 0;
		}
		List<String> active = StateStore.activeNames(root);
		if (active.contains(name)) {
			ctx.getSource().sendFailure(Component.literal("'" + name + "' is already active"));
			return 0;
		}
		active.add(name);
		StateStore.setActiveNames(root, active);
		try {
			StateStore.writeRoot(statePath, root);
		} catch (Exception e) {
			MankeList.LOGGER.error("[MankeList] /ml switch failed", e);
			ctx.getSource().sendFailure(Component.literal("Could not save the list, check server log"));
			return 0;
		}
		MankeList.INSTANCE.refreshAndBroadcast(ctx.getSource().getServer());
		MaterialListPayload list = findList(name);
		long done = list == null ? 0 : list.entries().stream().filter(MaterialListPayload.Entry::done).count();
		int total = list == null ? 0 : list.entries().size();
		ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(
				Component.literal("[ML] Material list '" + name + "' is active again (" + done + "/" + total + " done)")
						.withStyle(ChatFormatting.GOLD), false);
		return 1;
	}

	/**
	 * /ml stock: compact stock report — only pending materials that have
	 * something in the stocking areas, so a 293-material list does not flood
	 * the chat like /ml status does.
	 */
	private static int stock(CommandContext<CommandSourceStack> ctx) {
		if (MankeList.INSTANCE.stockAreas().list().isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No stocking areas set. An op can add one: /ml stockarea add <x1 y1 z1> <x2 y2 z2>"));
			return 0;
		}
		List<MaterialListPayload> lists = MankeList.INSTANCE.currentLists();
		if (lists.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No material list active. Use /ml load <list>"));
			return 0;
		}
		boolean any = false;
		for (MaterialListPayload list : lists) {
			List<Component> lines = new ArrayList<>();
			for (MaterialListPayload.Entry e : list.entries()) {
				if (e.done() || e.stocked() <= 0) {
					continue;
				}
				boolean covered = e.stocked() >= e.count();
				String counts = String.format(Locale.US, "%,d / %,d", Math.min(e.stocked(), e.count()), e.count());
				lines.add(Component.literal("  " + (covered ? "✓ " : "▪ ") + e.display() + ": " + counts
								+ (covered ? " (covered!)" : ""))
						.withStyle(covered ? ChatFormatting.GREEN : ChatFormatting.WHITE));
			}
			if (lines.isEmpty()) {
				continue;
			}
			any = true;
			ctx.getSource().sendSuccess(() -> Component.literal("=== Stocked for '" + list.listName() + "' ===")
					.withStyle(ChatFormatting.GOLD), false);
			for (Component line : lines) {
				ctx.getSource().sendSuccess(() -> line, false);
			}
		}
		if (!any) {
			ctx.getSource().sendSuccess(() -> Component.literal("Nothing stocked yet: drop materials in the stocking area chests")
					.withStyle(ChatFormatting.YELLOW), false);
		}
		return 1;
	}

	private static int stockAreaAdd(CommandContext<CommandSourceStack> ctx, String list) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		net.minecraft.core.BlockPos from = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "from");
		net.minecraft.core.BlockPos to = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(ctx, "to");
		String dimension = ctx.getSource().getLevel().dimension().location().toString();
		StockAreas.Area area = StockAreas.Area.of(dimension, from, to, list);
		MankeList.INSTANCE.stockAreas().add(area);
		ctx.getSource().getServer().getPlayerList().broadcastSystemMessage(
				Component.literal("[ML] Stocking area added: " + area.describe()
						+ ": containers there now count as 'stocked'").withStyle(ChatFormatting.GOLD), false);
		return 1;
	}

	private static int stockAreaList(CommandContext<CommandSourceStack> ctx) {
		List<StockAreas.Area> areas = MankeList.INSTANCE.stockAreas().list();
		if (areas.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No stocking areas set. /ml stockarea add <x1 y1 z1> <x2 y2 z2>"));
			return 0;
		}
		ctx.getSource().sendSuccess(() -> Component.literal("Stocking areas (" + areas.size() + "):").withStyle(ChatFormatting.GOLD), false);
		for (int i = 0; i < areas.size(); i++) {
			String line = "  " + (i + 1) + ". " + areas.get(i).describe();
			ctx.getSource().sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.WHITE), false);
		}
		return 1;
	}

	private static int stockAreaRemove(CommandContext<CommandSourceStack> ctx) {
		int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "number");
		StockAreas.Area gone = MankeList.INSTANCE.stockAreas().remove(n);
		if (gone == null) {
			ctx.getSource().sendFailure(Component.literal("There is no stocking area " + n + " (see /ml stockarea list)"));
			return 0;
		}
		ctx.getSource().sendSuccess(() -> Component.literal("[ML] Stocking area removed: " + gone.describe()).withStyle(ChatFormatting.YELLOW), true);
		return 1;
	}

	private static int stockAreaClear(CommandContext<CommandSourceStack> ctx) {
		int n = MankeList.INSTANCE.stockAreas().clear();
		ctx.getSource().sendSuccess(() -> Component.literal("[ML] " + n + " stocking area(s) removed").withStyle(ChatFormatting.YELLOW), true);
		return 1;
	}

	private static int reset(CommandContext<CommandSourceStack> ctx, String name) {
		Path statePath = MankeList.INSTANCE.statePath();
		JsonObject root = StateStore.readRoot(statePath);
		Map<String, JsonObject> active = activeLists(root);
		if (active.isEmpty()) {
			ctx.getSource().sendFailure(Component.literal("No material list active"));
			return 0;
		}
		if (name == null) {
			if (active.size() > 1) {
				ctx.getSource().sendFailure(Component.literal("Several lists active, say which one: /ml reset <list>"));
				return 0;
			}
			name = active.keySet().iterator().next();
		}
		JsonObject listObj = active.get(name);
		if (listObj == null) {
			ctx.getSource().sendFailure(Component.literal("'" + name + "' is not an active list (see /ml lists)"));
			return 0;
		}
		for (JsonElement el : listObj.getAsJsonArray("blocks")) {
			JsonObject b = el.getAsJsonObject();
			b.add("done", new JsonPrimitive(false));
			Claims.clear(b);
		}
		try {
			StateStore.writeRoot(statePath, root);
		} catch (Exception e) {
			MankeList.LOGGER.error("[MankeList] /ml reset failed", e);
			ctx.getSource().sendFailure(Component.literal("Could not save the list, check server log"));
			return 0;
		}
		MankeList.INSTANCE.refreshAndBroadcast(ctx.getSource().getServer());
		String finalName = name;
		ctx.getSource().sendSuccess(() -> Component.literal("[ML] All checks of '" + finalName + "' reset").withStyle(ChatFormatting.YELLOW), true);
		return 1;
	}

	// --- helpers ---

	/** The root's active lists (name → object), in order. */
	private static Map<String, JsonObject> activeLists(JsonObject root) {
		Map<String, JsonObject> out = new LinkedHashMap<>();
		JsonObject lists = root.getAsJsonObject("lists");
		if (lists == null) {
			return out;
		}
		for (String name : StateStore.activeNames(root)) {
			if (lists.has(name)) {
				JsonObject listObj = lists.getAsJsonObject(name);
				if (listObj.has("blocks") && listObj.get("blocks").isJsonArray()) {
					out.put(name, listObj);
				}
			}
		}
		return out;
	}

	/** The active list {@code name} in the server's in-memory snapshot, or null. */
	private static MaterialListPayload findList(String name) {
		for (MaterialListPayload list : MankeList.INSTANCE.currentLists()) {
			if (list.listName().equals(name)) {
				return list;
			}
		}
		return null;
	}

	/** Matches by short id ("emerald_block"), full id, or display name. */
	private static boolean matches(String raw, JsonObject block) {
		String id = block.get("id").getAsString().toLowerCase(Locale.ROOT);
		String shortId = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		String display = block.has("display") ? block.get("display").getAsString().toLowerCase(Locale.ROOT) : "";
		return raw.equals(id) || raw.equals(shortId) || raw.equals(display);
	}

	/**
	 * Suggestions for check/uncheck/claim/unclaim: a bare short id when it is
	 * unambiguous across the active lists, "list/id" for the repeated ones.
	 */
	private static CompletableFuture<Suggestions> suggestMaterials(SuggestionsBuilder builder,
			java.util.function.Predicate<MaterialListPayload.Entry> filter) {
		Map<String, List<String>> byId = new LinkedHashMap<>();
		for (MaterialListPayload list : MankeList.INSTANCE.currentLists()) {
			for (MaterialListPayload.Entry e : list.entries()) {
				if (!filter.test(e)) {
					continue;
				}
				String id = e.id();
				String shortId = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
				byId.computeIfAbsent(shortId, k -> new ArrayList<>()).add(list.listName());
			}
		}
		List<String> out = new ArrayList<>();
		for (Map.Entry<String, List<String>> en : byId.entrySet()) {
			if (en.getValue().size() == 1) {
				out.add(en.getKey());
			} else {
				for (String listName : en.getValue()) {
					out.add(listName + "/" + en.getKey());
				}
			}
		}
		return SharedSuggestionProvider.suggest(out.stream(), builder);
	}

	/** List names: active (unload/reset) or saved-but-inactive (switch). */
	private static CompletableFuture<Suggestions> suggestNames(SuggestionsBuilder builder, boolean activeOnes) {
		JsonObject root = StateStore.readRoot(MankeList.INSTANCE.statePath());
		List<String> active = StateStore.activeNames(root);
		Stream<String> names;
		if (activeOnes) {
			names = active.stream();
		} else {
			JsonObject lists = root.getAsJsonObject("lists");
			names = lists == null ? Stream.of() : lists.keySet().stream().filter(n -> !active.contains(n));
		}
		return SharedSuggestionProvider.suggest(names, builder);
	}

	/**
	 * Readable names first (Syncmatica placements, then files that are not a
	 * bare hash); hash-named files only when nothing readable matches.
	 */
	private static CompletableFuture<Suggestions> suggestLitematics(CommandContext<CommandSourceStack> ctx,
			SuggestionsBuilder builder) {
		List<String> names = new ArrayList<>(SyncmaticaNames.read(ctx.getSource().getServer()).keySet());
		List<String> hashed = new ArrayList<>();
		try (Stream<Path> files = Files.list(MankeList.INSTANCE.importDir())) {
			files.map(p -> p.getFileName().toString())
					.filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".litematic"))
					.forEach(n -> (HASH_FILE.matcher(n).matches() ? hashed : names).add(n));
		} catch (Exception ignored) {
		}
		String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
		boolean anyReadable = names.stream().anyMatch(n -> n.toLowerCase(Locale.ROOT).startsWith(typed));
		if (!anyReadable) {
			names.addAll(hashed);
		}
		return SharedSuggestionProvider.suggest(names.stream(), builder);
	}

	private static final java.util.regex.Pattern HASH =
			java.util.regex.Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

	private static final java.util.regex.Pattern HASH_FILE =
			java.util.regex.Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.litematic");

	private static CompletableFuture<Suggestions> suggestListFiles(SuggestionsBuilder builder) {
		return SharedSuggestionProvider.suggest(availableListFiles().stream(), builder);
	}

	private static List<String> availableListFiles() {
		List<String> names = new ArrayList<>();
		try (Stream<Path> files = Files.list(MankeList.INSTANCE.statePath().getParent())) {
			files.filter(p -> p.getFileName().toString().endsWith(".json"))
					.filter(p -> !p.getFileName().toString().equals("state.json"))
					.forEach(p -> {
						String n = p.getFileName().toString();
						names.add(n.substring(0, n.length() - ".json".length()));
					});
		} catch (Exception ignored) {
		}
		return names;
	}
}
