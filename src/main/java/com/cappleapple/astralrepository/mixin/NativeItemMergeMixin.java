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
    @Shadow private net.minecraft.world.entity.EntityReference<net.minecraft.world.entity.Entity> thrower;
    @Override public boolean astral$hasThrower(){return thrower!=null;}
    @Inject(method = "merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"))
    private static void astral$keepDropProtection(ItemEntity destination,ItemStack target,ItemEntity source,ItemStack stack,CallbackInfo info) {
        if(!source.level().isClientSide() && DropProvenance.protectedDrop(source))DropProvenance.mark(destination);
    }

    @Inject(method = "isMergable", at = @At("HEAD"), cancellable = true)
    private void astral$preserveNativeOwnership(CallbackInfoReturnable<Boolean> result) {
        if (NativeWorldOutputs.exclusivelyOwned((ItemEntity)(Object)this)) result.setReturnValue(false);
    }
}
