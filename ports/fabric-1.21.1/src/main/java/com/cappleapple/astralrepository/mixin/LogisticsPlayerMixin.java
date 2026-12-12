package com.cappleapple.astralrepository.mixin;

import com.cappleapple.astralrepository.logistics.DropProvenance;
import com.cappleapple.astralrepository.platform.WorkshopData;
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
abstract class LogisticsPlayerMixin implements WorkshopData {
    @Unique private CompoundTag astral$workshop=new CompoundTag();

    @Override public CompoundTag astral$workshop(){return astral$workshop;}

    @Inject(method="readAdditionalSaveData",at=@At("TAIL"))
    private void astral$readWorkshop(CompoundTag tag,CallbackInfo ci){
        astral$workshop=tag.getCompound("AstralRepositoryWorkshop").copy();
    }

    @Inject(method="addAdditionalSaveData",at=@At("TAIL"))
    private void astral$saveWorkshop(CompoundTag tag,CallbackInfo ci){
        if(!astral$workshop.isEmpty())tag.put("AstralRepositoryWorkshop",astral$workshop.copy());
    }

    @Inject(method="drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",at=@At("RETURN"))
    private void astral$protectDrop(ItemStack stack,boolean scatter,boolean trace,CallbackInfoReturnable<ItemEntity> result){
        ItemEntity item=result.getReturnValue();
        if(item!=null && !item.level().isClientSide)DropProvenance.mark(item);
    }
}
