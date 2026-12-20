package net.vulpinegames.wallet.coin;

import java.util.List;

/**
 * Coin denominations, ordered largest to smallest for the greedy algorithms.
 *
 * Two kinds:
 * - the built-in Wallet coins: gold nuggets told apart by CustomModelData
 *   ({@code itemId == null}). Those values are a contract with the deployed
 *   resource pack and with every coin already sitting in a player chest -
 *   never change them.
 * - item coins from the {@code "coins"} block of config/wallet.json: any item
 *   id, worth a fixed amount, matched by item id alone (whatever its NBT), so a
 *   modpack's own money item can be the currency.
 *
 * Exactly one set is active at a time: a configured {@code "coins"} block
 * replaces the built-in coins completely.
 */
public record CoinDenomination(int value, int customModelData, String name, String lore, String color, String itemId) {
	public CoinDenomination(int value, int customModelData, String name, String lore, String color) {
		this(value, customModelData, name, lore, color, null);
	}

	/** An item coin: a plain stack of {@code itemId}, worth {@code value}; name is for chat. */
	public static CoinDenomination item(String itemId, int value, String name) {
		return new CoinDenomination(value, 0, name, null, null, itemId);
	}

	public boolean isItemCoin() {
		return itemId != null;
	}

	/** The built-in gold-nugget coins. */
	public static final List<CoinDenomination> DEFAULT = List.of(
		new CoinDenomination(10000, 710000, "Coin", "Worth $10,000", "gold"),
		new CoinDenomination(1000, 719999, "Coin", "Worth $1,000", "light_purple"),
		new CoinDenomination(100, 719100, "Coin", "Worth $100", "blue"),
		new CoinDenomination(10, 719010, "Coin", "Worth $10", "green"),
		new CoinDenomination(1, 719001, "Coin", "Worth $1", "white")
	);

	private static volatile List<CoinDenomination> active = DEFAULT;

	/** The active denominations, largest first. */
	public static List<CoinDenomination> all() {
		return active;
	}

	/** Install a validated set (largest first), or null for the built-in coins. */
	public static void configure(List<CoinDenomination> denoms) {
		active = denoms == null || denoms.isEmpty() ? DEFAULT : List.copyOf(denoms);
	}

	public static boolean usingItemCoins() {
		return active != DEFAULT;
	}

	public static CoinDenomination byCustomModelData(int cmd) {
		for (CoinDenomination d : active) {
			if (!d.isItemCoin() && d.customModelData == cmd) return d;
		}
		return null;
	}

	public static CoinDenomination byItemId(String id) {
		for (CoinDenomination d : active) {
			if (d.isItemCoin() && d.itemId.equals(id)) return d;
		}
		return null;
	}

	public static CoinDenomination byValue(int value) {
		for (CoinDenomination d : active) {
			if (d.value == value) return d;
		}
		return null;
	}

	/** "1, 10, 100" - for error messages. */
	public static String valuesList() {
		StringBuilder sb = new StringBuilder();
		List<CoinDenomination> all = active;
		for (int i = all.size() - 1; i >= 0; i--) {
			if (sb.length() > 0) sb.append(", ");
			sb.append(all.get(i).value);
		}
		return sb.toString();
	}
}
