package com.cappleapple.astralrepository.mixin;

import com.cappleapple.astralrepository.logistics.DropProvenance;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Protect player gear even when death drops bypass ServerPlayer.drop. */
@Mixin(LivingEntity.class)
abstract class PlayerDropMixin {
    @Inject(method = "createItemStackToDrop", at = @At("RETURN"))
    private void astral$markDrop(ItemStack stack, boolean randomly, boolean thrown, CallbackInfoReturnable<ItemEntity> result) {
        if ((Object)this instanceof ServerPlayer && result.getReturnValue()!=null)
            DropProvenance.mark(result.getReturnValue());
    }
}
