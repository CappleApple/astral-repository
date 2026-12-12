package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.AstralServerConfig;
import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.network.*;
import com.cappleapple.astralrepository.network.RuneRouting.ItemEndpoint;
import java.util.*;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static com.cappleapple.astralrepository.logistics.SupplyBook.*;

/** One line per program per cadence. Every operation resolves live network and physical providers again. */
final class SupplyRunner {
    final ServerPlayer player;
    final SupplyBook book;
    final NetworkManager manager;
    private final IdentityHashMap<AstralNetwork, Map<ItemKey,Long>> pending=new IdentityHashMap<>();
    private boolean changed;

    SupplyRunner(ServerPlayer player,SupplyBook book){
        this.player=player;this.book=book;manager=NetworkManager.get(player.level().getServer());
    }

    boolean run(){
        for(Work work:List.of(book.stock,book.personal,book.builder,book.dispatch)){
            if(!work.active())continue;
            var level=player.level().getServer().getLevel(work.origin.dimension());
            if(level==null || !level.hasChunkAt(work.origin.pos()) || !(level.getBlockEntity(work.origin.pos()) instanceof CrystalNodeBlockEntity node)
                    || node.kind()!=NodeKind.NEXUS)continue;
            var net=manager.networkAt(work.origin);
            if(net==null)continue;
            if(work==book.personal||work==book.builder) {
                boolean remote=work==book.builder||!manager.canAccess(player,work.origin,false);
                if(!manager.canAccess(player,work.origin,remote) || work==book.builder&&!hasUpgrade(player,work.origin))continue;
                if(player.containerMenu!=player.inventoryMenu && !(player.containerMenu instanceof com.cappleapple.astralrepository.menu.NexusMenu))continue;
                if(!player.containerMenu.getCarried().isEmpty())continue;
                personal(work,net,remote);
            } else if(net.allows(player.getUUID(),"manage")) {
                if(work==book.stock)stock(work,net);
                else if(net.allows(player.getUUID(),"deposit")&&net.allows(player.getUUID(),"withdraw"))dispatch(work,net);
            }
        }
        return changed;
    }
    static boolean hasUpgrade(ServerPlayer player,GlobalPos origin) {
        for(int i=0;i<=36;i++) {
            var stack=i==36?player.getOffhandItem():player.getInventory().getItem(i);
            if(BuilderAttunementItem.installed(stack)&&origin.equals(AstralNexusItem.bound(stack)))return true;
        }
        return false;
    }

    private Map<ItemKey,Long> jobs(AstralNetwork net){
        return pending.computeIfAbsent(net,n->n.crafting().pendingProducts());
    }
    private void order(AstralNetwork net,ItemKey key,int goal,long available){
        if(!net.allows(player.getUUID(),"craft")||net.automationFloor(key)==Long.MAX_VALUE)return;
        var jobs=jobs(net);
        int amount=SupplyMath.shortfall(goal,available,jobs.getOrDefault(key,0L));
        if(amount==0)return;
        var result=net.crafting().request(player,key.sample(),amount);
        if(result.accepted())jobs.merge(key,(long)amount,Long::sum);
        book.status=result.accepted()?"Requested "+amount+" × "+key.sample().getHoverName().getString():result.message();
    }

    private void stock(Work work,AstralNetwork net){
        Line l=work.next();
        long available=net.snapshot().getOrDefault(l.key,0L);
        boolean filling=SupplyMath.needsStock(available,l.low,l.goal,l.filling);
        if(filling!=l.filling){l.filling=filling;changed=true;}
        if(filling)order(net,l.key,l.goal,available);
    }

    private void personal(Work work,AstralNetwork net,boolean remote){
        Line l=work.next();
        if(l.remaining<=0 && work.mode==Mode.ONCE)return;
        var inventory=player.getInventory();
        int slot=l.slot;
        int max=l.key.sample().getMaxStackSize();
        if(slot<0){
            int empty=-1;
            for(int i=0;i<36;i++){
                var stack=inventory.getItem(i);
                if(l.key.matches(stack)&&stack.getCount()<max){slot=i;break;}
                if(empty<0&&stack.isEmpty())empty=i;
            }
            if(slot<0)slot=empty;
        }
        if(slot<0){book.status="Delivery waiting for inventory space";return;}
        ItemStack held=inventory.getItem(slot);
        if(!held.isEmpty()&&!l.key.matches(held))return;
        int goal=l.slot<0?Math.min(l.remaining,max-held.getCount()):Math.min(l.goal,max)-held.getCount();
        if(goal<0 && work.returns && net.allows(player.getUUID(),"deposit") && net.payForAccess(player,work.origin,remote)){
            var excess=held.split(-goal);
            var rest=net.insertAt(excess,work.origin);
            held.grow(rest.getCount());
            inventory.setChanged();
        }
        if(goal<=0){
            if(work.mode==Mode.ONCE){l.remaining=0;work.finish();changed=true;}
            return;
        }
        if(!net.allows(player.getUUID(),"withdraw"))return;
        long available=net.availableForAutomation(l.key);
        int amount=(int)Math.min(Math.max(0,available),goal);
        int delivered=0;
        if(amount>0&&net.payForAccess(player,work.origin,remote)){
            var cargo=net.extractAt(l.key,amount,work.origin);
            delivered=cargo.getCount();
            if(delivered>0) {
                if(held.isEmpty())inventory.setItem(slot,cargo);
                else held.grow(delivered);
                inventory.setChanged();
                if(work.mode==Mode.ONCE){
                    l.remaining=l.slot<0?l.remaining-delivered:goal-delivered;
                    work.finish();changed=true;
                }
                var endpoint=GlobalPos.of(player.level().dimension(),player.blockPosition());
                if(endpoint.dimension().equals(work.origin.dimension())&&endpoint.pos().distSqr(work.origin.pos())<256)
                    TransferVisuals.send(player.level().getServer(),List.of(work.origin,endpoint),cargo,COLORS[book.tint],-5);
                else TransferVisuals.send(player.level().getServer(),List.of(endpoint,endpoint),cargo,COLORS[book.tint],-5);
                book.status="Delivered "+delivered+" × "+l.key.sample().getHoverName().getString();
            }
        }
        if(work.crafting&&goal>delivered)order(net,l.key,l.slot<0?l.remaining:goal-delivered,net.availableForAutomation(l.key));
    }

    private void dispatch(Work work,AstralNetwork net){
        GlobalPos site=work.site;
        boolean any=work.mode==Mode.BALANCE;
        if(!any){
            if(site==null)return;
            var level=player.level().getServer().getLevel(site.dimension());
            if(level==null||!level.hasChunkAt(site.pos())||!net.covers(site)||ContainerRuneRules.blocked(level,site.pos())){
                book.status="Destination disconnected";return;
            }
            if(work.mode==Mode.PULSE){
                boolean signal=level.hasNeighborSignal(site.pos());
                if(signal!=work.signal){work.togglePulse(signal);changed=true;}
                if(!work.armed)return;
            }
        }
        var l=work.next();
        if((work.mode==Mode.PULSE||work.mode==Mode.ONCE)&&l.remaining==0)return;
        var key=l.key;
        var items=(RuneRouting.Items)net.runeItems(work.origin,Set.of(),null);
        var targets=items.destinations(key);
        if(work.mode==Mode.SWEEP) {
            for(var to:targets)if(to.position().equals(site)){
                sweep(net,to,l);
                break;
            }
            return;
        }
        var sources=items.sources(key);
        ItemEndpoint source=null,target=null;
        int cap=key.sample().getMaxStackSize();
        long available=net.availableForAutomation(key);
        if(any){
            long min=Long.MAX_VALUE,max=0;
            for(var from:sources){
                long have=count(from,key);
                if(have>max){source=from;max=have;}
            }
            for(var to:targets){
                if(source==null||same(source,to))continue;
                long have=count(to,key);
                if(have<min&&accepts(to,key)){target=to;min=have;}
            }
            cap=SupplyMath.balance(max,min,cap);
        } else if(work.mode==Mode.COLLECT||work.mode==Mode.SORT){
            for(var from:sources)if(from.position().equals(site)){source=from;break;}
            if(source==null)return;
            if(work.mode==Mode.SORT&&ContainerRuneRules.allows(player.level().getServer().getLevel(site.dimension()),site.pos(),key.sample()))return;
            for(var to:targets)if(!same(source,to)&&accepts(to,key)){target=to;break;}
            cap=(int)Math.min(cap,Math.min(l.goal,available));
        } else {
            for(var to:targets)if(to.position().equals(site)){target=to;break;}
            if(target==null){book.status="Check destination, filter and route";return;}
            long stored=count(target,key);
            if(work.mode==Mode.OVERFLOW)cap=SupplyMath.overflow(available,stored,l.goal,cap);
            else {
                int need=SupplyMath.shortfall(l.goal,stored,0);
                if(work.mode!=Mode.MAINTAIN){
                    if(!l.filling){l.filling=true;l.remaining=need;changed=true;}
                    need=Math.min(need,l.remaining);
                    if(need==0){l.remaining=0;work.finish();changed=true;return;}
                }
                cap=Math.min(need,cap);
                long elsewhere=Math.min(available,Math.max(0,net.snapshot().getOrDefault(key,0L)-stored));
                if(need>0 && accepts(target,key) && work.crafting)order(net,key,need,elsewhere);
                cap=(int)Math.min(cap,elsewhere);
            }
            if(cap>0)for(var from:sources)if(!same(from,target)){source=from;break;}
        }
        if(source==null||target==null||cap<=0)return;
        int moved=transfer(net,source,target,key,cap);
        if(moved>0){
            book.status="Courier moved "+moved+" × "+key.sample().getHoverName().getString();
            if(work.mode==Mode.ONCE||work.mode==Mode.PULSE){l.remaining-=moved;work.finish();changed=true;}
        }
    }
    private static boolean same(ItemEndpoint a,ItemEndpoint b){
        return a.position().equals(b.position())||Objects.equals(a.provider().identity(),b.provider().identity());
    }
    private void sweep(AstralNetwork net,ItemEndpoint to,Line line) {
        var site=to.position();
        var level=player.level().getServer().getLevel(site.dimension());
        if(level==null||!to.provider().valid()||!accepts(to,line.key))return;
        var center=Vec3.atCenterOf(site.pos());
        var drops=new ArrayList<ItemEntity>();
        level.getEntities(EntityTypeTest.forClass(ItemEntity.class),AABB.ofSize(center,6,6,6),
                item->item.distanceToSqr(center)<=9 && line.key.matches(item.getItem())&&DropProvenance.eligible(item),drops,16);
        for(var drop:drops) {
            var from=GlobalPos.of(site.dimension(),drop.blockPosition());
            var path=manager.route(from,site,net.nodes().getFirst().channel(),AstralServerConfig.wandBindingRange.get());
            if(path.size()<2)continue;
            ItemStack original=drop.getItem().copy();
            int amount=Math.min(line.goal,Math.min(original.getCount(),original.getMaxStackSize()));
            amount-=to.provider().insert(original.copyWithCount(amount),true).getCount();
            if(amount<=0||!DropProvenance.eligible(drop)||!ItemStack.matches(original,drop.getItem()))continue;
            // Remove the offered units first. A failed commit cannot leave an uncertain copy in-world.
            int untouched=original.getCount()-amount;
            drop.setItem(original.copyWithCount(untouched));
            ItemStack rest;
            try{rest=to.provider().insert(original.copyWithCount(amount),false);}
            catch(RuntimeException uncertain) {
                if(untouched==0)drop.discard();
                uncertain(to,line.key,amount);
                return;
            }
            int moved=amount-rest.getCount();
            if(drop.isAlive()&&drop.getItem().getCount()==untouched&&(untouched==0||line.key.matches(drop.getItem()))){
                if(moved==original.getCount())drop.discard();
                else drop.setItem(original.copyWithCount(original.getCount()-moved));
            }else if(!rest.isEmpty())net.drop(from,rest);
            if(moved>0){
                TransferVisuals.send(player.level().getServer(),path,original.copyWithCount(moved),COLORS[book.tint],-5);
                book.status="Swept up "+moved+" × "+original.getHoverName().getString();
            }
            return;
        }
    }
    private static long count(ItemEndpoint at,ItemKey key){return at.provider().snapshot().getOrDefault(key,0L);}
    private static boolean accepts(ItemEndpoint at,ItemKey key){return at.provider().insert(key.sample(),true).isEmpty();}
    private int transfer(AstralNetwork net,ItemEndpoint from,ItemEndpoint to,ItemKey key,int amount){
        if(same(from,to)||net.crafting().isProcessingPosition(from.position()))return 0;
        var start=from.position();var end=to.position();
        var path=manager.route(start,end,net.nodes().getFirst().channel(),AstralServerConfig.wandBindingRange.get());
        if(path.size()<2)return 0;
        var offer=from.provider().extract(key,amount,true);
        if(offer.isEmpty())return 0;
        int accepted=offer.getCount()-to.provider().insert(offer.copy(),true).getCount();
        if(accepted<=0)return 0;
        ItemStack cargo;
        try{cargo=from.provider().extract(key,accepted,false);}
        catch(RuntimeException uncertain){uncertain(from,key,accepted);return 0;}
        if(cargo.isEmpty())return 0;
        ItemStack rest;
        try{rest=to.provider().insert(cargo.copy(),false);}
        catch(RuntimeException uncertain){uncertain(to,key,cargo.getCount());return 0;}
        int moved=cargo.getCount()-rest.getCount();
        if(!rest.isEmpty()){
            // Ordinary insertion already journals ambiguous commits. Never retry those units.
            var left=net.insertAt(rest,start);
            if(!left.isEmpty())net.drop(start,left);
        }
        if(moved>0)TransferVisuals.send(player.level().getServer(),path,cargo.copyWithCount(moved),COLORS[book.tint],-5);
        return moved;
    }
    private void uncertain(ItemEndpoint at,ItemKey key,int count){
        TransferRecoveryData.get(player.level().getServer()).put(at.position(),key,count,true,at.provider().id(),at.side());
        book.dispatch.mode=Mode.IDLE;changed=true;
        book.status="Courier stopped. Check the transfer recovery log.";
    }
}
