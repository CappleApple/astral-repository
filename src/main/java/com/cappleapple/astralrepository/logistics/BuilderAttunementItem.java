package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.content.AstralContent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.util.List;

public final class BuilderAttunementItem extends Item {
    public BuilderAttunementItem(){super(new Item.Properties());}
    static boolean installed(ItemStack orb){
        return orb.is(AstralContent.ASTRAL_NEXUS.get()) && com.cappleapple.astralrepository.platform.Backport.customData(orb).getBoolean("BuilderAttunement");
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack upgrade = player.getItemInHand(hand);
        ItemStack orb = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!orb.is(AstralContent.ASTRAL_NEXUS.get())) return InteractionResultHolder.pass(upgrade);
        if (!level.isClientSide && !installed(orb)) {
            orb.getOrCreateTag().putBoolean("BuilderAttunement",true);
            if (!player.isCreative()) upgrade.shrink(1);
            player.displayClientMessage(Component.literal("Builder's Attunement applied. Choose hotbar slots in Nexus logistics."),true);
        }
        return InteractionResultHolder.sidedSuccess(upgrade,level.isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Use in your main hand with an Astral Nexus offhand."));
        lines.add(Component.literal("Maintains selected hotbar slots while connected."));
    }
}
