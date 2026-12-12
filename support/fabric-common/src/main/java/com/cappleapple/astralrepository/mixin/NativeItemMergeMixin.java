package com.cappleapple.astralrepository.mixin;

import com.cappleapple.astralrepository.crafting.NativeWorldOutputs;
import com.cappleapple.astralrepository.logistics.DropProvenance;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemEntity.class)
abstract class NativeItemMergeMixin implements DropProvenance {
    @Shadow private java.util.UUID target;
    @Shadow private net.minecraft.world.entity.EntityReference<net.minecraft.world.entity.Entity> thrower;
    @org.spongepowered.asm.mixin.Unique private boolean astral$playerDrop;
    @Override public boolean astral$isPlayerDrop(){return thrower!=null||target!=null||astral$playerDrop;}
    @Override public void astral$protectDrop(){astral$playerDrop=true;}
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void astral$saveDrop(net.minecraft.world.level.storage.ValueOutput output, CallbackInfo info) {
        if(astral$playerDrop)output.putBoolean("AstralPlayerDrop",true);
    }
    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void astral$loadDrop(net.minecraft.world.level.storage.ValueInput input, CallbackInfo info) {
        astral$playerDrop=input.getBooleanOr("AstralPlayerDrop",false);
    }

    @Inject(method = "merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"))
    private static void astral$keepDropProtection(ItemEntity destination,ItemStack target,ItemEntity source,ItemStack stack,CallbackInfo info) {
        if(!source.level().isClientSide() && DropProvenance.protectedDrop(source))DropProvenance.mark(destination);
    }

    @Inject(method = "isMergable", at = @At("HEAD"), cancellable = true)
    private void astral$preserveNativeOwnership(CallbackInfoReturnable<Boolean> result) {
        if (NativeWorldOutputs.exclusivelyOwned((ItemEntity)(Object)this)) result.setReturnValue(false);
    }
}
