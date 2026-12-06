package net.vulpinegames.wallet.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.regex.Pattern;

/**
 * Key formats are a compat contract with rows the KubeJS scripts already wrote:
 * {@code x_y_z_<raw dimension id>}, e.g. {@code -34_68_19_minecraft:overworld}.
 * Both the ATM10 and the DeceasedCraft scripts stored the raw ID, so every
 * version must too. Wallet 0.1.0-alpha.1 on 1.21 used ResourceKey.toString()
 * ({@code ResourceKey[minecraft:dimension / minecraft:overworld]}) instead,
 * which matched none of the script-era rows; schema migration 2 rewrites
 * the rows it wrote that way.
 */
public final class Positions {
	private Positions() {}

	private static final Pattern RESOURCE_KEY_DIM =
		Pattern.compile("ResourceKey\\[minecraft:dimension / ([^\\]]+)\\]");

	public static String dimString(Level level) {
		return level.dimension().location().toString();
	}

	/** sign_key / chest_pos format: {@code x_y_z_<dimString>}. */
	public static String blockKey(Level level, BlockPos pos) {
		return pos.getX() + "_" + pos.getY() + "_" + pos.getZ() + "_" + dimString(level);
	}

	/** True when a stored key uses the alpha.1 ResourceKey dimension form. */
	public static boolean isResourceKeyForm(String key) {
		return key != null && RESOURCE_KEY_DIM.matcher(key).find();
	}

	/** "1_2_3_ResourceKey[minecraft:dimension / minecraft:overworld]" -> "1_2_3_minecraft:overworld". */
	public static String normalizeKey(String key) {
		return key == null ? null : RESOURCE_KEY_DIM.matcher(key).replaceAll("$1");
	}

}
