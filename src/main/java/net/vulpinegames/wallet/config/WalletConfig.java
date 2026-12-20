package net.vulpinegames.wallet.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.vulpinegames.wallet.Wallet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loaded from config/wallet.json, falling back to the legacy
 * kubejs/config/kubeshop.json so deploy day needs no file move.
 */
public final class WalletConfig {
	/** "sqlite" (default) or "mysql". */
	public String backend = "sqlite";
	/** Optional SQLite file override; empty = the world folder's wallet.db. */
	public String sqliteFile = "";
	/** True when the config file existed but could not be parsed - fail closed. */
	public boolean loadFailed = false;

	public String host = "localhost";
	public int port = 3306;
	public String database = "minecraft";
	public String user = "root";
	public String password = "";

	public boolean isMysql() {
		return "mysql".equalsIgnoreCase(backend);
	}

	/** Component/NBT-exact stack matching (ATM10) vs id-only (DC). */
	public boolean strictItemMatch = true;
	/** Enables /wallet top. Off by default - balances stay private. */
	public boolean walletTop = false;
	/**
	 * Item names in chat as client-mod link tokens instead of plain text with a
	 * hover. Only for servers whose pack ships that client mod (ATM10);
	 * everyone else would read the raw token.
	 */
	public boolean itemChatLinks = false;
	/**
	 * Item coins from the "coins" block, largest first; empty = the built-in
	 * gold-nugget coins. Applied to CoinDenomination by {@link #load}.
	 */
	public java.util.List<net.vulpinegames.wallet.coin.CoinDenomination> coins = java.util.List.of();
	/**
	 * Right-click a coin in the air to deposit it (crouch = the stack). On by
	 * default; servers whose currency item is also spent elsewhere (a
	 * modpack's NPC shops) turn it off so deposits only happen by command.
	 */
	public boolean coinRightClickDeposit = true;
	/** Coins in loot chests and from player-killed mobs. Off unless configured. */
	public net.vulpinegames.wallet.loot.CoinLootConfig coinLoot = net.vulpinegames.wallet.loot.CoinLootConfig.disabled();

	public static WalletConfig load(Path configDir, Path gameDir) {
		Path primary = configDir.resolve("wallet.json");
		Path legacy = gameDir.resolve("kubejs/config/kubeshop.json");
		Path source = Files.exists(primary) ? primary : legacy;
		WalletConfig cfg = new WalletConfig();
		if (!Files.exists(source)) {
			// The happy zero-config path: SQLite in the world folder.
			Wallet.LOGGER.info("[Wallet] No config at {} - using SQLite defaults", primary);
			return cfg;
		}
		try {
			JsonObject json = new Gson().fromJson(Files.readString(source), JsonObject.class);
			if (json.has("backend")) {
				cfg.backend = json.get("backend").getAsString();
			} else if (json.has("host") || json.has("database") || json.has("user")) {
				// Legacy config from the scripts: MySQL fields, no backend key.
				// Defaulting those to sqlite would silently start an empty economy.
				cfg.backend = "mysql";
			}
			if (json.has("sqliteFile")) cfg.sqliteFile = json.get("sqliteFile").getAsString();
			if (json.has("host")) cfg.host = json.get("host").getAsString();
			if (json.has("port")) cfg.port = json.get("port").getAsInt();
			if (json.has("database")) cfg.database = json.get("database").getAsString();
			if (json.has("user")) cfg.user = json.get("user").getAsString();
			if (json.has("password")) cfg.password = json.get("password").getAsString();
			if (json.has("strictItemMatch")) cfg.strictItemMatch = json.get("strictItemMatch").getAsBoolean();
			if (json.has("walletTop")) cfg.walletTop = json.get("walletTop").getAsBoolean();
			if (json.has("itemChatLinks")) cfg.itemChatLinks = json.get("itemChatLinks").getAsBoolean();
			if (json.has("coinRightClickDeposit")) cfg.coinRightClickDeposit = json.get("coinRightClickDeposit").getAsBoolean();
			// Before coinLoot: its pools name coins by value.
			cfg.coins = parseCoins(json.get("coins"));
			// Parsed on its own terms: a bad coinLoot block only switches coin
			// loot off, it never fails the economy closed.
			cfg.coinLoot = net.vulpinegames.wallet.loot.CoinLootConfig.parse(json.get("coinLoot"));
			Wallet.LOGGER.info("[Wallet] Config loaded from {}", source);
		} catch (IOException | RuntimeException e) {
			// A file that exists but does not parse is NOT a request for
			// defaults - defaulting to sqlite would silently start an empty
			// economy while prod MySQL sits untouched. Come up offline instead.
			Wallet.LOGGER.error("[Wallet] Failed to read {}: {} - economy will stay OFFLINE until fixed", source, e.toString());
			cfg.loadFailed = true;
		}
		return cfg;
	}

	/**
	 * <pre>
	 * "coins": [
	 *   { "item": "apocalypsenow:money_block", "value": 9, "name": "Money Block" },
	 *   { "item": "apocalypsenow:money", "value": 1, "name": "Money" }
	 * ]
	 * </pre>
	 * Replaces the built-in gold-nugget coins: deposit (right-click, /wallet
	 * deposit), withdraw and coin loot all use these items, matched by item id.
	 * Applied immediately. A block that does not validate (unknown item, value
	 * below 1, duplicate item or value) is logged and the built-in coins stay -
	 * the economy itself never goes offline over it. Include a value-1 coin, or
	 * amounts that no combination makes cannot be withdrawn.
	 */
	static java.util.List<net.vulpinegames.wallet.coin.CoinDenomination> parseCoins(com.google.gson.JsonElement el) {
		java.util.List<net.vulpinegames.wallet.coin.CoinDenomination> out = new java.util.ArrayList<>();
		if (el != null && !el.isJsonNull()) {
			try {
				java.util.Set<String> items = new java.util.HashSet<>();
				java.util.Set<Integer> values = new java.util.HashSet<>();
				for (com.google.gson.JsonElement e : el.getAsJsonArray()) {
					JsonObject o = e.getAsJsonObject();
					String item = o.get("item").getAsString();
					int value = o.get("value").getAsInt();
					net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(item);
					if (rl == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(rl)) {
						throw new IllegalArgumentException("unknown item " + item);
					}
					if (value < 1) throw new IllegalArgumentException(item + ": value must be at least 1");
					if (!items.add(rl.toString())) throw new IllegalArgumentException("duplicate item " + item);
					if (!values.add(value)) throw new IllegalArgumentException("duplicate value " + value);
					String name = o.has("name") ? o.get("name").getAsString() : prettyName(rl.getPath());
					out.add(net.vulpinegames.wallet.coin.CoinDenomination.item(rl.toString(), value, name));
				}
				out.sort((a, b) -> Integer.compare(b.value(), a.value()));
				if (!out.isEmpty() && out.get(out.size() - 1).value() != 1) {
					Wallet.LOGGER.warn("[Wallet] coins: no value-1 coin - amounts no coin combination makes cannot be withdrawn");
				}
				Wallet.LOGGER.info("[Wallet] Item coins: {}", out.stream()
					.map(d -> d.itemId() + "=$" + d.value()).collect(java.util.stream.Collectors.joining(", ")));
			} catch (RuntimeException ex) {
				Wallet.LOGGER.error("[Wallet] Bad \"coins\" block ({}) - keeping the built-in coins", ex.getMessage());
				out.clear();
			}
		}
		net.vulpinegames.wallet.coin.CoinDenomination.configure(out);
		return java.util.List.copyOf(out);
	}

	/** "money_block" -> "Money Block". */
	private static String prettyName(String path) {
		StringBuilder sb = new StringBuilder();
		for (String w : path.split("_")) {
			if (w.isEmpty()) continue;
			if (sb.length() > 0) sb.append(' ');
			sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return sb.toString();
	}
}
