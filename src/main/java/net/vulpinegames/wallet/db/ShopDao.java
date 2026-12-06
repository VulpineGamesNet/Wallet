package net.vulpinegames.wallet.db;

import net.vulpinegames.wallet.Wallet;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Straight port of the script's shop persistence. */
public final class ShopDao {
	public record Shop(String owner, String chestPos, String type, int price,
	                   String itemTemplate, boolean isServer, boolean isInfinite) {
		public boolean isBuy() {
			return "BUY".equals(type);
		}
	}

	/** One completed trade at a shop sign; customer is the player who clicked. */
	public record Trade(String ownerUuid, String ownerName, String customerUuid, String customerName,
	                    String type, int price, String items, long time) {}

	private final Database db;

	public ShopDao(Database db) {
		this.db = db;
	}

	/**
	 * Deliberately leaves is_server/is_infinite alone on ON DUPLICATE KEY UPDATE,
	 * so a shop re-saved over an existing sign keeps whatever an admin set.
	 */
	public boolean saveShop(String signKey, Shop shop) {
		String sql = db.isMysql()
			? "INSERT INTO wallet_shops (sign_key, owner_uuid, chest_pos, shop_type, price, item_template) " +
			  "VALUES (?, ?, ?, ?, ?, ?) " +
			  "ON DUPLICATE KEY UPDATE owner_uuid = ?, chest_pos = ?, shop_type = ?, price = ?, item_template = ?"
			: "INSERT INTO wallet_shops (sign_key, owner_uuid, chest_pos, shop_type, price, item_template) " +
			  "VALUES (?, ?, ?, ?, ?, ?) " +
			  "ON CONFLICT(sign_key) DO UPDATE SET owner_uuid = excluded.owner_uuid, chest_pos = excluded.chest_pos, " +
			  "shop_type = excluded.shop_type, price = excluded.price, item_template = excluded.item_template";
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement(sql)) {
			stmt.setString(1, signKey);
			stmt.setString(2, shop.owner());
			stmt.setString(3, shop.chestPos());
			stmt.setString(4, shop.type());
			stmt.setInt(5, shop.price());
			stmt.setString(6, shop.itemTemplate());
			if (db.isMysql()) {
				stmt.setString(7, shop.owner());
				stmt.setString(8, shop.chestPos());
				stmt.setString(9, shop.type());
				stmt.setInt(10, shop.price());
				stmt.setString(11, shop.itemTemplate());
			}
			stmt.executeUpdate();
			return true;
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] saveShop error: {}", e.toString());
			return false;
		}
	}

	public void removeShop(String signKey) {
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement("DELETE FROM wallet_shops WHERE sign_key = ?")) {
			stmt.setString(1, signKey);
			stmt.executeUpdate();
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] removeShop error: {}", e.toString());
		}
	}

	public boolean setShopFlags(String signKey, boolean isServer, boolean isInfinite) {
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement(
			     "UPDATE wallet_shops SET is_server = ?, is_infinite = ? WHERE sign_key = ?")) {
			stmt.setInt(1, isServer ? 1 : 0);
			stmt.setInt(2, isInfinite ? 1 : 0);
			stmt.setString(3, signKey);
			return stmt.executeUpdate() > 0;
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] setShopFlags error: {}", e.toString());
			return false;
		}
	}

	/** Replaces what one trade moves; also re-stamps chest_pos from the sign. */
	public boolean setItemTemplate(String signKey, String chestPos, String itemTemplate) {
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement(
			     "UPDATE wallet_shops SET item_template = ?, chest_pos = ? WHERE sign_key = ?")) {
			stmt.setString(1, itemTemplate);
			stmt.setString(2, chestPos);
			stmt.setString(3, signKey);
			return stmt.executeUpdate() > 0;
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] setItemTemplate error: {}", e.toString());
			return false;
		}
	}

	public boolean setOwner(String signKey, String ownerUuid) {
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement("UPDATE wallet_shops SET owner_uuid = ? WHERE sign_key = ?")) {
			stmt.setString(1, ownerUuid);
			stmt.setString(2, signKey);
			return stmt.executeUpdate() > 0;
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] setOwner error: {}", e.toString());
			return false;
		}
	}

	public Shop getShop(String signKey) {
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement("SELECT * FROM wallet_shops WHERE sign_key = ?")) {
			stmt.setString(1, signKey);
			try (ResultSet rs = stmt.executeQuery()) {
				if (rs.next()) return readShop(rs);
			}
			return null;
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] getShop error: {}", e.toString());
			return null;
		}
	}

	public Map<String, Shop> getAllShops() {
		Map<String, Shop> shops = new LinkedHashMap<>();
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement("SELECT * FROM wallet_shops");
		     ResultSet rs = stmt.executeQuery()) {
			while (rs.next()) shops.put(rs.getString("sign_key"), readShop(rs));
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] getAllShops error: {}", e.toString());
		}
		return shops;
	}

	public List<String> getShopsByChestPos(String chestPos) {
		List<String> results = new ArrayList<>();
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement("SELECT sign_key FROM wallet_shops WHERE chest_pos = ?")) {
			stmt.setString(1, chestPos);
			try (ResultSet rs = stmt.executeQuery()) {
				while (rs.next()) results.add(rs.getString("sign_key"));
			}
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] getShopsByChestPos error: {}", e.toString());
		}
		return results;
	}

	public List<String> getAllSignKeys() {
		List<String> keys = new ArrayList<>();
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement("SELECT sign_key FROM wallet_shops");
		     ResultSet rs = stmt.executeQuery()) {
			while (rs.next()) keys.add(rs.getString("sign_key"));
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] getAllSignKeys error: {}", e.toString());
		}
		return keys;
	}

	/** Appends a trade to wallet_shop_trades. Logged, never thrown: the trade itself already happened. */
	public void recordTrade(String signKey, String ownerUuid, String ownerName, String customerUuid,
	                        String customerName, String type, int price, String items) {
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement(
			     "INSERT INTO wallet_shop_trades (sign_key, owner_uuid, owner_name, customer_uuid, customer_name, " +
			     "shop_type, price, items) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
			stmt.setString(1, signKey);
			stmt.setString(2, ownerUuid);
			stmt.setString(3, ownerName);
			stmt.setString(4, customerUuid);
			stmt.setString(5, customerName);
			stmt.setString(6, type);
			stmt.setInt(7, price);
			stmt.setString(8, items);
			stmt.executeUpdate();
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] recordTrade error for {}: {}", signKey, e.toString());
		}
	}

	/** Newest first; -1 from countTrades means the query failed. */
	public List<Trade> getTrades(String signKey, int limit, int offset) {
		List<Trade> trades = new ArrayList<>();
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement(
			     "SELECT * FROM wallet_shop_trades WHERE sign_key = ? ORDER BY id DESC LIMIT ? OFFSET ?")) {
			stmt.setString(1, signKey);
			stmt.setInt(2, limit);
			stmt.setInt(3, offset);
			try (ResultSet rs = stmt.executeQuery()) {
				while (rs.next()) {
					Timestamp ts = rs.getTimestamp("created_at");
					trades.add(new Trade(
						rs.getString("owner_uuid"),
						rs.getString("owner_name"),
						rs.getString("customer_uuid"),
						rs.getString("customer_name"),
						rs.getString("shop_type"),
						rs.getInt("price"),
						rs.getString("items"),
						ts != null ? ts.getTime() : 0L));
				}
			}
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] getTrades error: {}", e.toString());
		}
		return trades;
	}

	public int countTrades(String signKey) {
		try (Connection conn = db.getConnection();
		     PreparedStatement stmt = conn.prepareStatement("SELECT COUNT(*) FROM wallet_shop_trades WHERE sign_key = ?")) {
			stmt.setString(1, signKey);
			try (ResultSet rs = stmt.executeQuery()) {
				return rs.next() ? rs.getInt(1) : 0;
			}
		} catch (SQLException e) {
			Wallet.LOGGER.error("[Wallet] countTrades error: {}", e.toString());
			return -1;
		}
	}

	private static Shop readShop(ResultSet rs) throws SQLException {
		return new Shop(
			rs.getString("owner_uuid"),
			rs.getString("chest_pos"),
			rs.getString("shop_type"),
			rs.getInt("price"),
			rs.getString("item_template"),
			rs.getInt("is_server") == 1,
			rs.getInt("is_infinite") == 1);
	}
}
