package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.compat.CompatibilityRegistry;
import com.cappleapple.astralrepository.network.NetworkManager;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;

public final class ManifestItem extends Item {
    static final String SITE="ManifestSite";
    public ManifestItem(Item.Properties properties){super(properties.stacksTo(1));}
    @Override public InteractionResult useOn(UseOnContext context){
        if (!context.isSecondaryUseActive()) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer player) {
            var pos = context.getClickedPos();
            var site = GlobalPos.of(context.getLevel().dimension(),pos.immutable());
            var manager = NetworkManager.get(player.level().getServer());
            var owner = manager.owner(site);
            var net = owner == null ? null : manager.networkAt(owner.address());
            if (net == null || !net.allows(player.getUUID(),"manage") || !player.mayBuild()
                    || !player.level().mayInteract(player,pos) || player.level().getBlockEntity(pos)==null
                    || ContainerRuneRules.blocked(player.level(),pos)
                    || CompatibilityRegistry.discoverStorage(player.level(),pos,null).isEmpty()) {
                player.sendSystemMessage(Component.literal("Choose accessible storage inside network coverage."),true);
            } else {
                PhysicalProgramming.bind(context.getItemInHand(),SITE,site);
                player.sendSystemMessage(Component.literal("Manifest bound at "+pos.toShortString()+". Open Logistics at a Storage Nexus."),true);
            }
        }
        return com.cappleapple.astralrepository.port.Interactions.sidedSuccess(context.getLevel().isClientSide());
    }
    static GlobalPos site(ItemStack book){return PhysicalProgramming.readBinding(book,SITE);}
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> lines, TooltipFlag flag) {
        var site=site(stack);
        var content=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        if (site!=null) lines.accept(Component.literal(site.dimension().identifier()+"  "+site.pos().toShortString()));
        lines.accept(Component.literal("Shift-use on storage to set the destination."));
        lines.accept(Component.literal("Edit in Nexus logistics • "+content.getListOrEmpty("ManifestLines").size()+" entries"));
    }
}
