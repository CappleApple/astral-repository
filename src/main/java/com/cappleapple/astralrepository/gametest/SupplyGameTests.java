package com.cappleapple.astralrepository.gametest;

import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.logistics.Logistics;
import com.cappleapple.astralrepository.menu.NexusMenu;
import com.cappleapple.astralrepository.network.NetworkManager;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import static com.cappleapple.astralrepository.logistics.Logistics.Action.*;

@GameTestHolder("astral_repository") @PrefixGameTestTemplate(false)
public final class SupplyGameTests {
    private static final BlockPos NEXUS=new BlockPos(4,2,4),SOURCE=new BlockPos(2,2,4),SITE=new BlockPos(6,2,5);
    private static void fixture(GameTestHelper h,java.util.function.Consumer<FakePlayer> check){
        h.setBlock(NEXUS,AstralContent.STORAGE_NEXUS.get());
        h.setBlock(SOURCE,Blocks.BARREL);h.setBlock(SITE,Blocks.BARREL);
        ((Container)h.getBlockEntity(SOURCE)).setItem(0,new ItemStack(Items.IRON_INGOT,48));
        ((Container)h.getBlockEntity(SITE)).setItem(0,new ItemStack(Items.IRON_INGOT,4));
        var pos=GlobalPos.of(h.getLevel().dimension(),h.absolutePos(NEXUS));
        var player=new FakePlayer(h.getLevel(),new GameProfile(UUID.randomUUID(),"supply-test"));
        player.setPos(pos.pos().getCenter());
        player.getInventory().setItem(0,new ItemStack(Items.IRON_INGOT,2));
        player.containerMenu=new NexusMenu(84,player.getInventory(),pos,false);
        h.startSequence().thenWaitUntil(()->{
            var net=NetworkManager.get(player.server).networkAt(pos);
            h.assertTrue(net!=null&&net.snapshot().getOrDefault(new ItemKey(new ItemStack(Items.IRON_INGOT)),0L)==52,"Both barrels indexed");
            if(h.getBlockState(new BlockPos(4,2,6)).is(Blocks.CHISELED_BOOKSHELF))
                h.assertTrue(net.exposedProducts().stream().anyMatch(s->s.is(Items.IRON_INGOT)),"Wait for bookshelf discovery");
        }).thenExecute(()->check.accept(player)).thenSucceed();
    }
    private static void act(FakePlayer player,Logistics.Action action,int count,int arg){
        Logistics.handle(player,new Logistics.Command(84,action,0,1,count,1,arg,false,player.getInventory().getItem(0).copy()));
    }
    private static void dispatch(GameTestHelper h,FakePlayer p,int goal,int mode){
        var book=new ItemStack(AstralContent.ASTRAL_MANIFEST.get());
        PhysicalProgramming.bind(book,"ManifestSite",GlobalPos.of(h.getLevel().dimension(),h.absolutePos(SITE)));
        p.getInventory().setItem(1,book);
        act(p,ADD_LINE,goal,0);
        act(p,RUN,1,mode);
    }
    private static int ingots(GameTestHelper h,BlockPos pos){
        return ((Container)h.getBlockEntity(pos)).countItem(Items.IRON_INGOT);
    }

    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void manifestCountsExistingStockAndStopsAfterOneDelivery(GameTestHelper h){
        fixture(h,p->{
            dispatch(h,p,16,1);
            var book=p.getInventory().getItem(1);
            Logistics.advance(p);
            Container source=(Container)h.getBlockEntity(SOURCE),site=(Container)h.getBlockEntity(SITE);
            h.assertTrue(site.countItem(Items.IRON_INGOT)==16&&source.countItem(Items.IRON_INGOT)==36,"Subtract the four ingots already in the barrel");
            site.removeItem(0,8);
            Logistics.advance(p);
            h.assertTrue(site.countItem(Items.IRON_INGOT)==8,"Finished manifest stays finished");
            h.assertTrue(book.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getList("ManifestLines",10).size()==1,"Reuse the ordered list");
        });
    }

    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void maintainedSupplyReplenishesOnlyTheNewDeficit(GameTestHelper h){
        fixture(h,p->{
            dispatch(h,p,16,2);
            Logistics.advance(p);
            ((Container)h.getBlockEntity(SITE)).removeItem(0,9);
            Logistics.advance(p);Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==16&&ingots(h,SOURCE)==27,"Refilled only nine after the first delivery");
        });
    }
    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void redstoneCourierWaitsForAnotherRisingEdge(GameTestHelper h){
        fixture(h,p->{
            dispatch(h,p,16,3);
            Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==4,"Unpowered site is idle");
            h.setBlock(SITE.above(),Blocks.REDSTONE_BLOCK);
            Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==16,"First rising edge starts delivery");
            ((Container)h.getBlockEntity(SITE)).removeItem(0,5);
            Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==11,"Held signal does not repeat the order");
            h.setBlock(SITE.above(),Blocks.AIR);Logistics.advance(p);
            h.setBlock(SITE.above(),Blocks.REDSTONE_BLOCK);Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==16&&ingots(h,SOURCE)==31,"Second rising edge refills five");
        });
    }
    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void collectionUsesTheBoundStoreAsSource(GameTestHelper h){
        fixture(h,p->{
            dispatch(h,p,3,4);Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==1&&ingots(h,SOURCE)==51,"Collect moves three items out of the site");
            Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==0&&ingots(h,SOURCE)==52,"Collect finishes the partial batch");
        });
    }
    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void reshelvingOnlyReturnsMisplacedStock(GameTestHelper h){
        fixture(h,p->{
            dispatch(h,p,4,5);Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==4,"Matching stock stays put");
            var face=RuneSurfaces.getOrCreate(h.getLevel(),h.absolutePos(SITE),Direction.SOUTH);
            var filter=face.addLayer(RuneGlyph.id(RuneLayer.Mode.FILTER),RuneLayer.Mode.FILTER);
            filter.filter().add(FilterRules.Kind.ITEM,"minecraft:gold_ingot",false,ItemStack.EMPTY);filter.changed();
            Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==0&&ingots(h,SOURCE)==52,"Incompatible ingots returned to an accepting store");
        });
    }
    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void balanceConvergesAndOverflowCountsOnlyExternalStock(GameTestHelper h){
        fixture(h,p->{
            dispatch(h,p,20,6);Logistics.advance(p);Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==26&&ingots(h,SOURCE)==26,"Balanced exactly once");
            act(p,STOP,1,0);act(p,RUN,1,7);
            Logistics.advance(p);Logistics.advance(p);
            h.assertTrue(ingots(h,SITE)==32&&ingots(h,SOURCE)==20,"Overflow leaves the 20 external ingots alone");
        });
    }
    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void sweepSkipsPlayerDropsAndDelayedItemsAndHonorsBatch(GameTestHelper h){
        fixture(h,p->{
            dispatch(h,p,3,8);
            var pos=h.absolutePos(SITE).above().getCenter();
            ItemEntity tossed=new ItemEntity(h.getLevel(),pos.x,pos.y,pos.z,new ItemStack(Items.IRON_INGOT,9));
            ItemEntity delayed=new ItemEntity(h.getLevel(),pos.x,pos.y,pos.z,new ItemStack(Items.IRON_INGOT,8));
            ItemEntity loose=new ItemEntity(h.getLevel(),pos.x,pos.y,pos.z,new ItemStack(Items.IRON_INGOT,7));
            tossed.setThrower(p);tossed.setNoPickUpDelay();delayed.setDefaultPickUpDelay();loose.setNoPickUpDelay();
            for(var drop:java.util.List.of(tossed,delayed,loose))h.getLevel().addFreshEntity(drop);
            Logistics.advance(p);
            h.assertTrue(tossed.getItem().getCount()==9&&delayed.getItem().getCount()==8,"Protected drops are untouched");
            h.assertTrue(loose.getItem().getCount()==4&&((Container)h.getBlockEntity(SITE)).countItem(Items.IRON_INGOT)==7,"One batch moves into the bound barrel");
            tossed.discard();delayed.discard();loose.discard();
        });
    }

    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void builderMaintainsExactSlotsOnlyWhileBound(GameTestHelper h){
        fixture(h,p->{
            var orb=new ItemStack(AstralContent.ASTRAL_NEXUS.get());
            PhysicalProgramming.bind(orb,"BoundNexus",GlobalPos.of(h.getLevel().dimension(),h.absolutePos(NEXUS)));
            p.setItemInHand(InteractionHand.OFF_HAND,orb);
            var upgrade=new ItemStack(AstralContent.BUILDER_ATTUNEMENT.get());
            p.getInventory().selected=1;
            p.setItemInHand(InteractionHand.MAIN_HAND,upgrade);
            upgrade.getItem().use(h.getLevel(),p,InteractionHand.MAIN_HAND);
            act(p,HOTBAR,12,0);
            Logistics.advance(p);
            h.assertTrue(p.getInventory().getItem(0).getCount()==12,"Upgrade supplies the pinned slot");
            p.getInventory().setItem(0,new ItemStack(Items.GOLD_INGOT));
            Logistics.advance(p);
            h.assertTrue(p.getInventory().getItem(0).is(Items.GOLD_INGOT),"A different item is never overwritten");
            p.getInventory().setItem(0,ItemStack.EMPTY);p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
            Logistics.advance(p);
            h.assertTrue(p.getInventory().getItem(0).isEmpty(),"Missing orb pauses builder supply");
            p.setItemInHand(InteractionHand.OFF_HAND,orb);
            Logistics.advance(p);
            h.assertTrue(p.getInventory().getItem(0).getCount()==12,"Returning the bound orb restores supply");
        });
    }

    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void savedLoadoutKeepsSlotsAndPersonalDeliveriesAreAdditional(GameTestHelper h){
        fixture(h,p->{
            act(p,SAVE_KIT,1,1);
            p.getInventory().setItem(0,ItemStack.EMPTY);
            act(p,FILL_KIT,1,1);
            Logistics.advance(p);
            h.assertTrue(p.getInventory().getItem(0).getCount()==2,"Loadout restores the original quantity");
            act(p,DELIVER,5,0);
            Logistics.advance(p);
            h.assertTrue(p.getInventory().getItem(0).getCount()==7,"Personal delivery adds the requested five");
            Logistics.advance(p);
            h.assertTrue(p.getInventory().getItem(0).getCount()==7,"Completed deliveries cannot replay");
        });
    }

    @GameTest(templateNamespace="astral_repository",template="empty_workshop",timeoutTicks=400)
    public static void stockkeepingCountsOpenJobsBeforeOrderingAgain(GameTestHelper h){
        var shelfPos=new BlockPos(4,2,6);
        h.setBlock(shelfPos,Blocks.CHISELED_BOOKSHELF);
        var tome=new ItemStack(AstralContent.RECIPE_TOME.get());
        CustomData.update(DataComponents.CUSTOM_DATA,tome,t->t.put("Output",new ItemStack(Items.IRON_INGOT).save(h.getLevel().registryAccess())));
        ((Container)h.getBlockEntity(shelfPos)).setItem(0,tome);
        fixture(h,p->{
            var net=NetworkManager.get(p.server).networkAt(GlobalPos.of(h.getLevel().dimension(),h.absolutePos(NEXUS)));
            Logistics.handle(p,new Logistics.Command(84,STOCK,0,53,64,1,0,false,new ItemStack(Items.IRON_INGOT)));
            Logistics.advance(p);Logistics.advance(p);
            var jobs=net.crafting().statuses().stream().filter(s->s.owner().equals(p.getUUID())).toList();
            h.assertTrue(jobs.size()==1&&jobs.getFirst().count()==12,"52 stored plus one pending batch covers 64");
            net.cancelPlayerJobs(p);
        });
    }
}
