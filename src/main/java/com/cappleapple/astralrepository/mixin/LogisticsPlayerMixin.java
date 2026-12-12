package com.cappleapple.astralrepository.mixin;

import com.cappleapple.astralrepository.logistics.DropProvenance;
import com.cappleapple.astralrepository.logistics.PlayerPreferences;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class LogisticsPlayerMixin implements PlayerPreferences {
    @Unique private CompoundTag astral$settings = new CompoundTag();

    @Override public CompoundTag astral$preferences() {
        return astral$settings;
    }

    @Inject(method="addAdditionalSaveData",at=@At("TAIL"))
    private void astral$saveSettings(CompoundTag tag, CallbackInfo info) {
        if (!astral$settings.isEmpty()) tag.put("AstralRepositoryPreferences", astral$settings.copy());
    }

    @Inject(method="readAdditionalSaveData",at=@At("TAIL"))
    private void astral$loadSettings(CompoundTag tag, CallbackInfo info) {
        astral$settings = tag.getCompound("AstralRepositoryPreferences").copy();
    }

    // Both thrown items and inventory drops on death pass through this overload.
    @Inject(method="drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",at=@At("RETURN"))
    private void astral$protectDrop(ItemStack stack, boolean random, boolean trace, CallbackInfoReturnable<ItemEntity> result) {
        var drop = result.getReturnValue();
        if (drop != null && !drop.level().isClientSide) DropProvenance.mark(drop);
    }
}
