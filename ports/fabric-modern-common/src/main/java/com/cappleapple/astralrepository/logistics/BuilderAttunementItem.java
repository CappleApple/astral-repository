package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.content.AstralContent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

public final class BuilderAttunementItem extends Item {
    public BuilderAttunementItem(Item.Properties properties){super(properties);}
    static boolean installed(ItemStack orb){
        return orb.is(AstralContent.ASTRAL_NEXUS.get()) && orb.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr("BuilderAttunement",false);
    }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack upgrade = player.getItemInHand(hand);
        ItemStack orb = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!orb.is(AstralContent.ASTRAL_NEXUS.get())) return InteractionResult.PASS;
        if (!level.isClientSide() && !installed(orb)) {
            CustomData.update(DataComponents.CUSTOM_DATA,orb,t->t.putBoolean("BuilderAttunement",true));
            if (!player.isCreative()) upgrade.shrink(1);
            player.sendOverlayMessage(Component.literal("Builder's Attunement applied. Choose hotbar slots in Nexus logistics."));
        }
        return com.cappleapple.astralrepository.port.Interactions.sidedSuccess(upgrade,level.isClientSide());
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(Component.literal("Use in your main hand with an Astral Nexus offhand."));
        lines.accept(Component.literal("Maintains selected hotbar slots while connected."));
    }
}
