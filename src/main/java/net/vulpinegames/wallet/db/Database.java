package net.vulpinegames.wallet.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import net.vulpinegames.wallet.Wallet;
import net.vulpinegames.wallet.config.WalletConfig;
import net.vulpinegames.wallet.world.Positions;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Hikari-pooled MySQL access. Queries run synchronously on the server thread
 * (matching the script's semantics), so the timeouts here are load-bearing:
 * a dead DB must fail a trade in ~3s, not stall the tick into the watchdog.
 */
public final class Database implements AutoCloseable {
	private HikariDataSource pool;
	private volatile boolean available = false;
	private boolean mysql = false;

	/** DAOs branch on this for the few dialect-specific statements (upserts). */
	public boolean isMysql() {
		return mysql;
	}

	public boolean isAvailable() {
		return available;
	}

	private volatile boolean opening = false;

	/**
	 * Fail INSTANTLY while the economy is offline - without this guard every
	 * query on a dead DB blocks the server thread for the full 3s
	 * connectionTimeout, which reads as multi-second command lag in game.
	 */
	public Connection getConnection() throws SQLException {
		if (!available && !opening) throw new SQLException("Wallet economy is offline");
		try {
			return pool.getConnection();
		} catch (SQLException e) {
			// The pool could not hand one out - go offline so the next call
			// fails instantly instead of blocking the tick for the timeout,
			// and so reload() actually re-inits.
			if (!opening) available = false;
			throw e;
		}
	}

	public void init(WalletConfig cfg, Path sqliteFile) {
		if (pool != null) {
			pool.close();
			pool = null;
		}
		mysql = cfg.isMysql();
		HikariConfig hc = new HikariConfig();
		String where;
		if (mysql) {
			hc.setJdbcUrl("jdbc:mariadb://" + cfg.host + ":" + cfg.port + "/" + cfg.database);
			hc.setUsername(cfg.user);
			hc.setPassword(cfg.password);
			hc.setMaximumPoolSize(4);
			where = cfg.host + ":" + cfg.port + "/" + cfg.database;
		} else {
			// WAL + busy_timeout: concurrent-read friendly, and a locked write
			// waits instead of failing. One connection - SQLite is single-writer.
			hc.setJdbcUrl("jdbc:sqlite:" + sqliteFile + "?journal_mode=WAL&busy_timeout=3000");
			hc.setMaximumPoolSize(1);
			where = sqliteFile.toString();
		}
		hc.setMinimumIdle(1);
		hc.setConnectionTimeout(3000);
		hc.setValidationTimeout(2000);
		hc.setInitializationFailTimeout(-1); // pool constructs even with DB down; economy-offline mode
		hc.setPoolName("Wallet");
		opening = true;
		try {
			pool = new HikariDataSource(hc);
			migrate();
			available = true;
			Wallet.LOGGER.info("[Wallet] Database ready ({}) at {}", mysql ? "mysql" : "sqlite", where);
		} catch (RuntimeException | SQLException e) {
			available = false;
			Wallet.LOGGER.error("[Wallet] ========================================");
			Wallet.LOGGER.error("[Wallet] FAILED TO CONNECT TO DATABASE!");
			Wallet.LOGGER.error("[Wallet] Error: {}", e.toString());
			Wallet.LOGGER.error("[Wallet] Backend: {} at {}", mysql ? "mysql" : "sqlite", where);
			Wallet.LOGGER.error("[Wallet] Economy features will be DISABLED");
			Wallet.LOGGER.error("[Wallet] ========================================");
		} finally {
			opening = false;
		}
	}

	/**
	 * Versioned migration runner. wallet_schema holds applied versions; each
	 * pending step runs once, in order, inside a transaction, and any failure
	 * is LOUD (economy goes offline) instead of half-applied and silent.
	 * Caveats: MySQL auto-commits DDL, so DDL steps must be written re-runnable
	 * (IF NOT EXISTS / guarded ALTER) - a crash between DDL and the version
	 * stamp re-runs them next boot. SQLite DDL is fully transactional.
	 * Legacy script DBs have no version table and read as version 0; migration
	 * 1 is the idempotent bootstrap, so adopting them is the same path as a
	 * fresh database.
	 */
	private static final int SCHEMA_VERSION = 3;

	private interface MigrationStep {
		void run(Connection conn) throws SQLException;
	}

	private void migrate() throws SQLException {
		try (Connection conn = getConnection()) {
			try (Statement stmt = conn.createStatement()) {
				stmt.executeUpdate("CREATE TABLE IF NOT EXISTS wallet_schema (version INT NOT NULL)");
			}
			int v = readVersion(conn);
			if (v > SCHEMA_VERSION) {
				throw new SQLException("Database schema is version " + v + " but this mod only knows "
					+ SCHEMA_VERSION + " - update the Wallet mod instead of downgrading it");
			}
			if (v < 1) applyMigration(conn, 1, this::migration1);
			if (v < 2) applyMigration(conn, 2, this::migration2);
			if (v < 3) applyMigration(conn, 3, this::migration3);
		}
	}

	private int readVersion(Connection conn) throws SQLException {
		try (Statement stmt = conn.createStatement();
		     ResultSet rs = stmt.executeQuery("SELECT MAX(version) AS v FROM wallet_schema")) {
			return rs.next() ? rs.getInt("v") : 0;
		}
	}

	private void applyMigration(Connection conn, int version, MigrationStep step) throws SQLException {
		Wallet.LOGGER.info("[Wallet] Applying schema migration {}", version);
		boolean auto = conn.getAutoCommit();
		conn.setAutoCommit(false);
		try {
			step.run(conn);
			try (PreparedStatement stmt = conn.prepareStatement("INSERT INTO wallet_schema (version) VALUES (?)")) {
				stmt.setInt(1, version);
				stmt.executeUpdate();
			}
			conn.commit();
		} catch (SQLException | RuntimeException e) {
			try {
				conn.rollback();
			} catch (SQLException ignored) {
			}
			throw new SQLException("Schema migration " + version + " failed", e);
		} finally {
			conn.setAutoCommit(auto);
		}
	}

	/**
	 * Migration 1: the bootstrap, idempotent (IF NOT EXISTS + guarded ALTERs).
	 * Migrating a KubeJS-script-era database (kubeshop_* tables) is a one-off
	 * operational step, NOT the mod's job: run
	 * scripts/migrate-kubeshop-to-wallet.sql against the DB BEFORE the mod's
	 * first boot - afterwards this bootstrap sees the renamed tables and only
	 * fills in what is missing. Booting first instead creates empty wallet_*
	 * tables and the rename script then refuses to clobber them.
	 */
	private void migration1(Connection conn) throws SQLException {
		try (Statement stmt = conn.createStatement()) {
			stmt.executeUpdate(mysql
				? "CREATE TABLE IF NOT EXISTS wallet_balances (" +
				  "  uuid VARCHAR(36) PRIMARY KEY," +
				  "  balance INT NOT NULL DEFAULT 0," +
				  "  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP" +
				  ")"
				: "CREATE TABLE IF NOT EXISTS wallet_balances (" +
				  "  uuid VARCHAR(36) PRIMARY KEY," +
				  "  balance INT NOT NULL DEFAULT 0," +
				  "  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
				  ")");
			stmt.executeUpdate(
				"CREATE TABLE IF NOT EXISTS wallet_shops (" +
				"  sign_key VARCHAR(128) PRIMARY KEY," +
				"  owner_uuid VARCHAR(36) NOT NULL," +
				"  chest_pos VARCHAR(128) NOT NULL," +
				"  shop_type VARCHAR(4) NOT NULL," +
				"  price INT NOT NULL," +
				"  item_template TEXT NOT NULL," +
				"  is_server TINYINT(1) NOT NULL DEFAULT 0," +
				"  is_infinite TINYINT(1) NOT NULL DEFAULT 0," +
				"  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
				")");
			addColumnQuietly(stmt, "ALTER TABLE wallet_shops ADD COLUMN is_server TINYINT(1) NOT NULL DEFAULT 0");
			addColumnQuietly(stmt, "ALTER TABLE wallet_shops ADD COLUMN is_infinite TINYINT(1) NOT NULL DEFAULT 0");
			// Plots (wallet_plots) belong to the WalletPlots addon, which owns
			// their table and migrations - core never touches them.

			if (mysql) {
				stmt.executeUpdate(
					"CREATE TABLE IF NOT EXISTS wallet_history (" +
					"  id INT AUTO_INCREMENT PRIMARY KEY," +
					"  player_uuid VARCHAR(36) NOT NULL," +
					"  type VARCHAR(20) NOT NULL," +
					"  amount INT NOT NULL," +
					"  other_player VARCHAR(64)," +
					"  description TEXT," +
					"  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
					"  INDEX idx_player_uuid (player_uuid)," +
					"  INDEX idx_created_at (created_at)" +
					")");
			} else {
				// datetime('now','localtime'): SQLite's CURRENT_TIMESTAMP is UTC but
				// getTimestamp parses the text in the JVM zone - store local instead.
				stmt.executeUpdate(
					"CREATE TABLE IF NOT EXISTS wallet_history (" +
					"  id INTEGER PRIMARY KEY AUTOINCREMENT," +
					"  player_uuid VARCHAR(36) NOT NULL," +
					"  type VARCHAR(20) NOT NULL," +
					"  amount INT NOT NULL," +
					"  other_player VARCHAR(64)," +
					"  description TEXT," +
					"  created_at TIMESTAMP DEFAULT (datetime('now','localtime'))" +
					")");
				stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_player_uuid ON wallet_history (player_uuid)");
				stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_created_at ON wallet_history (created_at)");
			}
		}
	}

	/**
	 * Migration 2: shop keys back to the raw dimension ID. Wallet 0.1.0-alpha.1
	 * on 1.21 keyed new shops as {@code x_y_z_ResourceKey[minecraft:dimension / <id>]}
	 * while every script-era row is {@code x_y_z_<id>}, so the mod never saw the
	 * script-era shops: dead on click, unprotected, and invisible to the
	 * "chest already belongs to another player's shop" check. Rewrites sign_key
	 * and chest_pos of every ResourceKey-form row. When the raw sign_key already
	 * exists, someone re-registered a script-era shop sign the mod could not see;
	 * the script-era row is kept and the ResourceKey row is dropped and logged.
	 * A no-op on databases that never ran alpha.1 on 1.21 (DeceasedCraft).
	 */
	private void migration2(Connection conn) throws SQLException {
		List<String[]> rows = new ArrayList<>();
		try (Statement stmt = conn.createStatement();
		     ResultSet rs = stmt.executeQuery(
			     "SELECT sign_key, chest_pos, owner_uuid FROM wallet_shops " +
			     "WHERE sign_key LIKE '%ResourceKey[%' OR chest_pos LIKE '%ResourceKey[%'")) {
			while (rs.next()) {
				rows.add(new String[]{rs.getString("sign_key"), rs.getString("chest_pos"), rs.getString("owner_uuid")});
			}
		}

		int rewritten = 0;
		int dropped = 0;
		for (String[] row : rows) {
			String oldSign = row[0];
			String newSign = Positions.normalizeKey(oldSign);
			String newChest = Positions.normalizeKey(row[1]);

			boolean clash = false;
			if (!newSign.equals(oldSign)) {
				try (PreparedStatement stmt = conn.prepareStatement(
					"SELECT owner_uuid FROM wallet_shops WHERE sign_key = ?")) {
					stmt.setString(1, newSign);
					try (ResultSet rs = stmt.executeQuery()) {
						if (rs.next()) {
							clash = true;
							Wallet.LOGGER.warn("[Wallet] Migration 2: dropping shop {} (owner {}) - the script-era shop "
								+ "on that sign (owner {}) is kept", oldSign, row[2], rs.getString("owner_uuid"));
						}
					}
				}
			}

			if (clash) {
				try (PreparedStatement stmt = conn.prepareStatement("DELETE FROM wallet_shops WHERE sign_key = ?")) {
					stmt.setString(1, oldSign);
					stmt.executeUpdate();
				}
				dropped++;
			} else {
				try (PreparedStatement stmt = conn.prepareStatement(
					"UPDATE wallet_shops SET sign_key = ?, chest_pos = ? WHERE sign_key = ?")) {
					stmt.setString(1, newSign);
					stmt.setString(2, newChest);
					stmt.setString(3, oldSign);
					stmt.executeUpdate();
				}
				rewritten++;
			}
		}
		Wallet.LOGGER.info("[Wallet] Migration 2: {} shop keys moved to raw dimension ids, {} clashing shops dropped",
			rewritten, dropped);
	}

	/**
	 * Migration 3: wallet_shop_trades, one row per completed shop trade, keyed by
	 * the shop's sign. wallet_history cannot serve per-shop history: it records no
	 * shop and keeps only each player's last 50 rows. This table is append-only and
	 * uncapped (a few hundred trades a month). Re-runnable: IF NOT EXISTS throughout.
	 */
	private void migration3(Connection conn) throws SQLException {
		try (Statement stmt = conn.createStatement()) {
			if (mysql) {
				stmt.executeUpdate(
					"CREATE TABLE IF NOT EXISTS wallet_shop_trades (" +
					"  id BIGINT AUTO_INCREMENT PRIMARY KEY," +
					"  sign_key VARCHAR(128) NOT NULL," +
					"  owner_uuid VARCHAR(36) NOT NULL," +
					"  owner_name VARCHAR(64)," +
					"  customer_uuid VARCHAR(36) NOT NULL," +
					"  customer_name VARCHAR(64)," +
					"  shop_type VARCHAR(4) NOT NULL," +
					"  price INT NOT NULL," +
					"  items TEXT," +
					"  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
					"  INDEX idx_shop_trades_sign (sign_key, id)" +
					")");
			} else {
				stmt.executeUpdate(
					"CREATE TABLE IF NOT EXISTS wallet_shop_trades (" +
					"  id INTEGER PRIMARY KEY AUTOINCREMENT," +
					"  sign_key VARCHAR(128) NOT NULL," +
					"  owner_uuid VARCHAR(36) NOT NULL," +
					"  owner_name VARCHAR(64)," +
					"  customer_uuid VARCHAR(36) NOT NULL," +
					"  customer_name VARCHAR(64)," +
					"  shop_type VARCHAR(4) NOT NULL," +
					"  price INT NOT NULL," +
					"  items TEXT," +
					"  created_at TIMESTAMP DEFAULT (datetime('now','localtime'))" +
					")");
				stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_shop_trades_sign ON wallet_shop_trades (sign_key, id)");
			}
		}
	}

	private static void addColumnQuietly(Statement stmt, String sql) {
		try {
			stmt.executeUpdate(sql);
		} catch (SQLException ignored) {
			// column already exists
		}
	}

	@Override
	public void close() {
		available = false;
		if (pool != null) pool.close();
	}
}
