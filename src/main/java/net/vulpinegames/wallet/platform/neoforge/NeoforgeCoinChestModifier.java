package net.vulpinegames.wallet.platform.neoforge;

//? neoforge {

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.vulpinegames.wallet.Wallet;
import net.vulpinegames.wallet.loot.CoinLoot;

import java.util.function.Supplier;

// Coin loot for chests on NeoForge, the same as ForgeCoinChestModifier on Forge. One modifier
// (data/neoforge/loot_modifiers/global_loot_modifiers.json -> wallet:coin_chest) sees every loot
// roll; which tables pay, and how much, is the coinLoot block of config/wallet.json. Off until
// configured. Lootr fills each player's copy of a container through the loot table, so every
// player gets their own roll. The serializer registry is not synced, so clients never see it.
public class NeoforgeCoinChestModifier extends LootModifier {
	public static final MapCodec<NeoforgeCoinChestModifier> CODEC =
		RecordCodecBuilder.mapCodec(inst -> codecStart(inst).apply(inst, NeoforgeCoinChestModifier::new));

	public static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> SERIALIZERS =
		DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Wallet.MOD_ID);

	public static final Supplier<MapCodec<NeoforgeCoinChestModifier>> COIN_CHEST =
		SERIALIZERS.register("coin_chest", () -> CODEC);

	public NeoforgeCoinChestModifier(LootItemCondition[] conditions) {
		super(conditions);
	}

	@Override
	protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
		// Block breaks and entity deaths run through here too - never pay those,
		// whatever a config regex happens to match.
		if (context.hasParam(LootContextParams.DAMAGE_SOURCE) || context.hasParam(LootContextParams.BLOCK_STATE)) {
			return generatedLoot;
		}
		var tableId = context.getQueriedLootTableId();
		if (tableId == null) return generatedLoot;
		generatedLoot.addAll(CoinLoot.rollChest(tableId.toString(), context.getRandom()));
		return generatedLoot;
	}

	@Override
	public MapCodec<? extends IGlobalLootModifier> codec() {
		return CODEC;
	}
}
//?}
