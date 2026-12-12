package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.compat.CompatibilityRegistry;
import com.cappleapple.astralrepository.network.NetworkManager;
import java.util.List;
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
    public ManifestItem(){super(new Item.Properties().stacksTo(1));}
    @Override public InteractionResult useOn(UseOnContext context){
        if (!context.isSecondaryUseActive()) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer player) {
            var pos = context.getClickedPos();
            var site = GlobalPos.of(context.getLevel().dimension(),pos.immutable());
            var manager = NetworkManager.get(player.server);
            var owner = manager.owner(site);
            var net = owner == null ? null : manager.networkAt(owner.address());
            if (net == null || !net.allows(player.getUUID(),"manage") || !player.mayBuild()
                    || !player.serverLevel().mayInteract(player,pos) || player.serverLevel().getBlockEntity(pos)==null
                    || ContainerRuneRules.blocked(player.serverLevel(),pos)
                    || CompatibilityRegistry.discoverStorage(player.serverLevel(),pos,null).isEmpty()) {
                player.displayClientMessage(Component.literal("Choose accessible storage inside network coverage."),true);
            } else {
                PhysicalProgramming.bind(context.getItemInHand(),SITE,site);
                player.displayClientMessage(Component.literal("Manifest bound at "+pos.toShortString()+". Open Logistics at a Storage Nexus."),true);
            }
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
    static GlobalPos site(ItemStack book){return PhysicalProgramming.readBinding(book,SITE);}
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var site=site(stack);
        var content=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        if (site!=null) lines.add(Component.literal(site.dimension().location()+"  "+site.pos().toShortString()));
        lines.add(Component.literal("Shift-use on storage to set the destination."));
        lines.add(Component.literal("Edit in Nexus logistics • "+content.getList("ManifestLines",10).size()+" entries"));
    }
}
