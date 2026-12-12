package com.cappleapple.astralrepository.network;

import com.cappleapple.astralrepository.port.NbtCodecs;
import com.cappleapple.astralrepository.platform.WorkshopData;
import com.cappleapple.astralrepository.AstralRepository;
import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.menu.NexusMenu;
import net.minecraft.core.GlobalPos;
import net.minecraft.util.StringUtil;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import com.cappleapple.astralrepository.platform.IEventBus;
import com.cappleapple.astralrepository.platform.network.PacketDistributor;
import com.cappleapple.astralrepository.platform.network.event.RegisterPayloadHandlersEvent;
import java.util.*;
import java.util.function.Consumer;

/** Menu-scoped survey. All positions and item identities come from the open server menu. */
public final class AtlasPackets {
    public static Consumer<View> receiver = packet->{};
    public record Query(int menu,String op,String name,int value,int slot,long revision) implements CustomPacketPayload {
        static final Type<Query> TYPE=new Type<>(Identifier.fromNamespaceAndPath(AstralRepository.MOD_ID,"atlas_query"));
        static final StreamCodec<RegistryFriendlyByteBuf,Query> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu);b.writeUtf(p.op,16);b.writeUtf(p.name,128);b.writeInt(p.value);b.writeInt(p.slot);b.writeLong(p.revision);
        },b->new Query(b.readVarInt(),b.readUtf(16),b.readUtf(128),b.readInt(),b.readInt(),b.readLong()));
        public Type<Query> type(){return TYPE;}
    }
    public record View(int menu,CompoundTag data) implements CustomPacketPayload {
        static final Type<View> TYPE=new Type<>(Identifier.fromNamespaceAndPath(AstralRepository.MOD_ID,"atlas_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu);b.writeNbt(p.data);
        },b->new View(b.readVarInt(),Objects.requireNonNull(b.readNbt())));
        public Type<View> type(){return TYPE;}
    }
    public static void setup(IEventBus bus){register(new RegisterPayloadHandlersEvent());}
    private static void register(RegisterPayloadHandlersEvent event){
        var r=event.registrar("10");
        r.playToServer(Query.TYPE,Query.CODEC,(q,c)->{
            if(c.player() instanceof ServerPlayer p && p.containerMenu instanceof NexusMenu m && m.containerId==q.menu
                    &&m.stillValid(p)&&!p.isSpectator())m.atlas.handle(q,p,m);
        });
        r.playToClient(View.TYPE,View.CODEC,(packet,c)->{
            if(c.player().containerMenu instanceof NexusMenu m&&packet.menu==m.containerId)receiver.accept(packet);
        });
    }
    private static CompoundTag personal(ServerPlayer player){
        var root=WorkshopData.of(player);
        if(!root.contains("PlayerPersisted"))root.put("PlayerPersisted",new CompoundTag());
        return root.getCompoundOrEmpty("PlayerPersisted");
    }
    public static final class Session {
        private int nextSurvey, lastTick, actions, period=60;
        private List<ItemKey> flowKeys=List.of();
        private List<GlobalPos> mapped=List.of();
        private ItemKey focus;
        private Set<ItemKey> pins;
        public Set<ItemKey> pins(ServerPlayer player){
            if(pins==null){
                pins=new LinkedHashSet<>();
                for(var entry:personal(player).getListOrEmpty("AstralPins")){
                    if(pins.size()>=24)break;
                    if(entry instanceof CompoundTag tag) {
                        var stack=NbtCodecs.item(player.registryAccess(),tag);
                        if(!stack.isEmpty())pins.add(new ItemKey(stack));
                    }
                }
            }
            return Collections.unmodifiableSet(pins);
        }
        private void handle(Query q,ServerPlayer player,NexusMenu menu){
            var net=menu.network();if(net==null||!net.allows(player.getUUID(),"open"))return;
            int tick=player.level().getServer().getTickCount();
            if(lastTick!=tick){lastTick=tick;actions=0;}
            if(q.op.equals("refresh")&&tick<nextSurvey||++actions>4)return;
            nextSurvey=tick+8;
            String message="";
            var prefs=personal(player);
            var tabs=prefs.getListOrEmpty("AstralTabs");
            var data=new CompoundTag();
            var nexus=net.policy.at(menu.origin);
            pins(player);
            switch(q.op){
                case "inspect","pin" -> {
                    var page=menu.currentPage();
                    if(page==null||page.revision()!=q.revision||q.slot<0||q.slot>=page.entries().size()){focus=null;message="Storage changed. Select again.";}
                    else {
                        focus=new ItemKey(page.entries().get(q.slot).stack());
                        if(q.op.equals("pin")){
                            if(!pins.remove(focus)){
                                if(pins.size()>=24)message="Remove a pin first (24 maximum)";
                                else if(NbtCodecs.save(focus.sample(),player.registryAccess()).sizeInBytes()>8192)message="Item data too large to pin";
                                else pins.add(focus);
                            }
                            var list=new ListTag();
                            for(var key:pins)list.add(NbtCodecs.save(key.sample(),player.registryAccess()));
                            prefs.put("AstralPins",list);
                            menu.pinsChanged();
                        }
                    }
                }
                case "tab" -> {
                    var name=StringTag.valueOf(q.name.strip());
                    if(!tabs.remove(name)&&!q.name.isBlank()){
                        if(tabs.size()<12)tabs.add(name);else message="Remove a search first (12 maximum)";
                    }
                    prefs.put("AstralTabs",tabs);
                }
                case "deposit" -> menu.depositMatching();
                case "clear" -> focus=null;
                case "period" -> period=q.value==300?300:q.value==15?15:60;
                case "flow" -> {
                    var keys=flowKeys;
                    if(q.value>=0&&q.value<keys.size())focus=keys.get(q.value);
                }
                case "lock" -> {
                    if(!menu.isNetworkMenu()||q.value<0||q.value>=mapped.size()||!net.covers(mapped.get(q.value)))return;
                    message=net.policy.toggleStorage(player,nexus,mapped.get(q.value));
                }
                case "rename" -> {
                    if(!menu.isNetworkMenu()||nexus==null||!NetworkPolicy.keeper(nexus,player)||!net.allows(player.getUUID(),"manage"))return;
                    if(q.value<0||q.value>=mapped.size())return;
                    var pos=mapped.get(q.value);
                    var target=net.nodes().stream().filter(n->NetworkManager.location(n).equals(pos)).findFirst().orElse(null);
                    if(target==null||net.policy.at(pos)!=null&&!NetworkPolicy.keeper(target,player))return;
                    target.getPersistentData().putString("AstralName",StringUtil.truncateStringIfNecessary(q.name.strip(),24,false));
                    target.setChanged();message="Name saved";
                }
                case "refresh","hello" -> {}
                default -> {
                    if(!menu.isNetworkMenu())return;
                    message=net.policy.change(player,nexus,q.op,q.name,q.value,focus);
                }
            }
            data.put("Tabs",tabs.copy());data.putString("Message",message);
            data.putBoolean("Local",!menu.isNetworkMenu());
            if(menu.isNetworkMenu()&&!q.op.equals("hello")&&!q.op.equals("pin")&&!q.op.equals("tab")&&!q.op.equals("deposit")){
                flowKeys=net.ledger.recent().stream().limit(20).toList();
                mapped=net.survey(data,menu.origin,focus,period,player.getUUID(),flowKeys);
                if(nexus!=null&&NetworkPolicy.keeper(nexus,player)){
                    data.putBoolean("Keeper",true);
                    if(focus!=null)data.putString("ReservedFor",net.policy.assignment(nexus,focus));
                    var tag=nexus.getPersistentData();
                    data.putInt("Mask",NetworkPolicy.mask(tag,null));
                    data.putInt("Limit",tag.contains("AstralJobs")?tag.getIntOr("AstralJobs",0):48);
                    data.putBoolean("Protect",tag.getBooleanOr("ProtectEnchanted",false));
                    var permissions=tag.getCompoundOrEmpty("AstralMembers");
                    var limits=tag.getCompoundOrEmpty("AstralLimits");
                    var members=new ListTag();
                    Set<String> ids=new TreeSet<>(permissions.keySet());ids.addAll(limits.keySet());
                    for(var id:ids){
                        var row=new CompoundTag();
                        var user=player.level().getServer().getPlayerList().getPlayer(UUID.fromString(id));
                        row.putString("Name",user==null?id:user.getGameProfile().name());
                        row.putInt("Mask",NetworkPolicy.mask(tag,UUID.fromString(id)));
                        row.putInt("Limit",limits.contains(id)?limits.getIntOr(id,0):data.getIntOr("Limit",0));members.add(row);
                    }
                    data.put("Members",members);
                }
            }
            PacketDistributor.sendToPlayer(player,new View(menu.containerId,data));
        }
    }
}
