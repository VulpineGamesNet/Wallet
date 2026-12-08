package net.vulpinegames.wallet.platform.neoforge;

//? neoforge {

import net.neoforged.bus.api.IEventBus;
import net.vulpinegames.wallet.Wallet;
import net.neoforged.fml.common.Mod;

@Mod(Wallet.MOD_ID)
public class NeoforgeEntrypoint {

	public NeoforgeEntrypoint(IEventBus modBus) {
		// Chest coin loot (wallet:coin_chest); inert until coinLoot is configured.
		NeoforgeCoinChestModifier.SERIALIZERS.register(modBus);
		Wallet.onInitialize();
	}
}
//?}
