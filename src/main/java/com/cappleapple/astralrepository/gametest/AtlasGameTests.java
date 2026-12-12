package com.cappleapple.astralrepository.gametest;

import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.AstralContent;
import com.cappleapple.astralrepository.menu.NexusMenu;
import com.cappleapple.astralrepository.network.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("astral_repository") @PrefixGameTestTemplate(false)
public final class AtlasGameTests {
    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=500)
    public static void visitorRightsAndProtectedStock(GameTestHelper h){
        var root=new BlockPos(4,2,4);var chest=new BlockPos(2,2,4);
        h.setBlock(root,AstralContent.STORAGE_NEXUS.get());
        var origin=GlobalPos.of(h.getLevel().dimension(),h.absolutePos(root));
        var guest=new FakePlayer(h.getLevel(),new GameProfile(UUID.randomUUID(),"atlas-guest"));
        guest.setPos(origin.pos().getCenter());
        var tag=h.getBlockEntity(root).getPersistentData();
        UUID owner=UUID.randomUUID();
        tag.putUUID("AstralKeeper",owner);tag.putInt("AstralVisitors",1);
        var members=new CompoundTag();members.putInt(guest.getUUID().toString(),1);
        tag.put("AstralMembers",members);tag.putInt("AstralJobs",3);
        var key=new ItemKey(new ItemStack(Items.REDSTONE));
        var reserves=new ListTag();var row=new CompoundTag();
        row.put("Item",key.sample().save(guest.registryAccess()));row.putLong("Floor",24L);reserves.add(row);tag.put("AstralReserve",reserves);
        h.setBlock(chest,Blocks.BARREL);
        var box=(Container)h.getBlockEntity(chest);
        box.setItem(0,key.sample().copyWithCount(40));
        guest.containerMenu=new NexusMenu(99,guest.getInventory(),origin,false);
        h.startSequence().thenWaitUntil(()->{
            var net=NetworkManager.get(guest.server).networkAt(origin);
            h.assertTrue(net!=null&&net.snapshot().getOrDefault(key,0L)==40L,"Index must include physical stock");
        }).thenExecute(()->{
            var net=NetworkManager.get(guest.server).networkAt(origin);
            h.assertTrue(net.allows(owner,"withdraw")&&net.allows(guest.getUUID(),"deposit"),"Place and deposit rights");
            h.assertTrue(!net.allows(guest.getUUID(),"craft")&&!net.allows(guest.getUUID(),"manage"),"Visitor cannot craft or manage");
            h.assertTrue(net.jobLimit(guest.getUUID())==3,"Per-Nexus limit");
            var menu=(NexusMenu)guest.containerMenu;
            menu.action(new NetworkPackets.Action(99,NetworkPackets.PICKUP,key.sample(),0,0,""));
            h.assertTrue(menu.getCarried().isEmpty()&&box.countItem(Items.REDSTONE)==40,"Read-only pickup refused");
            h.assertTrue(net.resourceSnapshot().getOrDefault(key,0L)==16L,"Planner sees only surplus");
            var result=net.reserve(key,40,(pos,item)->{});
            h.assertTrue(result.getCount()==16&&box.countItem(Items.REDSTONE)==24,"Commit leaves protected stock");
            h.assertTrue(net.runeItems(origin,Set.of(),null).extract(key,1,true).isEmpty(),"Rune simulation cannot spend reserve");
            members.putInt(guest.getUUID().toString(),3);
            menu.action(new NetworkPackets.Action(99,NetworkPackets.PICKUP,key.sample(),0,0,""));
            h.assertTrue(menu.getCarried().getCount()==24,"Trusted manual withdrawal");
        }).thenSucceed();
    }
}
