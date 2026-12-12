package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.AstralRepository;
import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.AstralContent;
import com.cappleapple.astralrepository.menu.NexusMenu;
import com.cappleapple.astralrepository.network.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import com.cappleapple.astralrepository.platform.StreamCodec;
import com.cappleapple.astralrepository.platform.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.cappleapple.astralrepository.platform.IEventBus;
import com.cappleapple.astralrepository.platform.event.tick.ServerTickEvent;
import com.cappleapple.astralrepository.platform.network.PacketDistributor;
import com.cappleapple.astralrepository.platform.network.event.RegisterPayloadHandlersEvent;
import static com.cappleapple.astralrepository.logistics.SupplyBook.*;

public final class Logistics {
    public enum Action { READ, STOCK, REMOVE_STOCK, TOGGLE_STOCK, DELIVER, SAVE_KIT, FILL_KIT, STOP_PERSONAL,
        HOTBAR, TOGGLE_BUILDER, BUILDER_CRAFT, RETURN_EXCESS, ADD_LINE, REMOVE_LINE, RUN, STOP, TINT }
    public record Command(int menu,Action action,int slot,int low,int goal,int book,int arg,boolean craft,ItemStack sample) implements CustomPacketPayload {
        static final Type<Command> TYPE=new Type<>(new ResourceLocation("astral_repository","supply_command"));
        static final StreamCodec<FriendlyByteBuf,Command> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu);b.writeEnum(p.action);b.writeVarInt(p.slot);b.writeVarInt(p.low);b.writeVarInt(p.goal);
            b.writeVarInt(p.book);b.writeVarInt(p.arg);b.writeBoolean(p.craft);com.cappleapple.astralrepository.platform.Backport.ITEM_CODEC.encode(b,p.sample);
        },b->new Command(b.readVarInt(),b.readEnum(Action.class),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),com.cappleapple.astralrepository.platform.Backport.ITEM_CODEC.decode(b)));
        public Type<Command> type(){return TYPE;}
    }
    record View(int menu,CompoundTag state) implements CustomPacketPayload {
        static final Type<View> TYPE=new Type<>(new ResourceLocation("astral_repository","supply_view"));
        static final StreamCodec<FriendlyByteBuf,View> CODEC=StreamCodec.of((b,p)->{b.writeVarInt(p.menu);b.writeNbt(p.state);},b->new View(b.readVarInt(),b.readNbt()));
        public Type<View> type(){return TYPE;}
    }
    static Consumer<View> receiver=view->{};
    public static void setup(IEventBus bus) {
        register(new RegisterPayloadHandlersEvent());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> tick(new ServerTickEvent.Post(server)));
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((original,replacement,alive) ->
                PlayerPreferences.data(replacement).merge(PlayerPreferences.data(original)));
    }
    private static void register(RegisterPayloadHandlersEvent event){
        var channels=event.registrar("1");
        channels.playToClient(View.TYPE,View.CODEC,(packet,context)->receiver.accept(packet));
        channels.playToServer(Command.TYPE,Command.CODEC,(packet,context)->{
            if(context.player() instanceof ServerPlayer player)handle(player,packet);
        });
    }
    private static final String KEY="AstralRepositoryLogistics";
    private static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    private static final class Session {
        final SupplyBook book;
        int tick=-1,calls;
        Session(ServerPlayer player) {
            var tag=PlayerPreferences.data(player).getCompound("PlayerPersisted");
            book=SupplyBook.read(tag.getCompound(KEY),player.level().registryAccess());
        }
        void save(ServerPlayer player){
            var data=PlayerPreferences.data(player);
            var tag=data.getCompound("PlayerPersisted");
            tag.put(KEY,book.save(player.level().registryAccess()));
            data.put("PlayerPersisted",tag);
        }
    }
    private static void tick(ServerTickEvent.Post event) {
        var server=event.getServer();
        if(!LogisticsTiming.automaticDue(server.getTickCount()))return;
        for(ServerPlayer player:server.getPlayerList().getPlayers()) advance(player);
    }
    /** Server-thread cadence callback, including the same owner checks for simulated players. */
    public static void advance(ServerPlayer player) {
            if(!player.isAlive()||player.isSpectator())return;
            var s=sessions.computeIfAbsent(player,Session::new);
            if(!s.book.stock.active()&&!s.book.dispatch.active()&&!s.book.personal.active()&&!s.book.builder.active())return;
            try {
                if(new SupplyRunner(player,s.book).run())s.save(player);
            } catch(RuntimeException error) {
                for(var work:List.of(s.book.stock,s.book.personal,s.book.builder,s.book.dispatch))work.mode=Mode.IDLE;
                s.book.status="Programs paused after a provider error";
                s.save(player);
                AstralRepository.LOGGER.error("Paused supply programs for {}",player.getUUID(),error);
            }
    }

    public static void handle(ServerPlayer player,Command c){
        if(!(player.containerMenu instanceof NexusMenu menu) || menu.containerId!=c.menu || !menu.isNetworkMenu() || !menu.stillValid(player)
                || !menu.getCarried().isEmpty() || player.isSpectator() || !player.isAlive() || menu.network()==null)return;
        var s=sessions.computeIfAbsent(player,Session::new);
        int tick=player.server.getTickCount();
        if(s.tick!=tick){s.tick=tick;s.calls=0;}
        if(++s.calls>6)return;
        if(c.action!=Action.READ) {
            s.book.status=apply(player,menu,s.book,c);
            s.save(player);
            player.getInventory().setChanged();
            menu.broadcastChanges();
        }
        var state=s.book.save(player.level().registryAccess());
        state.putString("Status",s.book.status);
        state.putBoolean("Upgraded",SupplyRunner.hasUpgrade(player,menu.origin));
        state.putBoolean("LocalStock",s.book.stock.here(menu.origin));
        state.putBoolean("LocalBuilder",s.book.builder.here(menu.origin));
        var stock=menu.network().snapshot();
        state.putLongArray("Available",s.book.stock.lines.stream().mapToLong(l->stock.getOrDefault(l.key,0L)).toArray());
        PacketDistributor.sendToPlayer(player,new View(menu.containerId,state));
    }
    // Command samples are assertions only. Always copy the server's actual inventory or current Nexus row.
    private static ItemStack sample(ServerPlayer player,NexusMenu menu,Command c){
        ItemStack stack=ItemStack.EMPTY;
        if(c.slot>=0&&c.slot<36)stack=player.getInventory().getItem(c.slot);
        if(c.slot>=36&&menu.currentPage()!=null&&c.slot-36<menu.currentPage().entries().size())
            stack=menu.currentPage().entries().get(c.slot-36).stack();
        return ItemStack.isSameItemSameTags(stack,c.sample)&&acceptable(stack,player.level().registryAccess())?stack:ItemStack.EMPTY;
    }
    private static String apply(ServerPlayer p,NexusMenu menu,SupplyBook b,Command c){
        var net=menu.network();var lookup=p.level().registryAccess();var id=p.getUUID();
        if(c.goal<1||c.goal>4096||c.low<1||c.low>c.goal)return "Choose thresholds from 1 to 4,096";
        boolean manage=net.allows(id,"manage");
        boolean craft=net.allows(id,"craft");
        boolean withdraw=net.allows(id,"withdraw");
        var stack=sample(p,menu,c);
        ItemStack book=c.book>=0&&c.book<36?p.getInventory().getItem(c.book):ItemStack.EMPTY;
        var stock=b.stock;var builder=b.builder;
        String denied="Network permission required", missing="Select a current network or inventory item";
        switch(c.action){
            case STOCK -> {
                if(!manage||!craft)return denied;
                if(stack.isEmpty())return missing;
                if(stock.origin!=null&&!stock.here(menu.origin)&&!stock.lines.isEmpty())return "Clear your previous Nexus stock rules first";
                var key=new ItemKey(stack);
                if(net.exposedProducts().stream().noneMatch(key::matches))return "Teach this product with a Recipe Tome first";
                stock.lines.removeIf(l->l.key.equals(key));
                if(stock.lines.size()>=18)return "Stock list full";
                stock.lines.add(new Line(key,c.low,c.goal,-1));stock.origin=menu.origin;stock.mode=Mode.MAINTAIN;
                return "Stockkeeping active";
            }
            case REMOVE_STOCK -> {
                if(c.arg>=0&&c.arg<stock.lines.size())stock.lines.remove(c.arg);
                if(stock.lines.isEmpty())stock.mode=Mode.IDLE;
                return "Removed stock rule";
            }
            case TOGGLE_STOCK -> {
                if(stock.active()){stock.mode=Mode.IDLE;return "Stockkeeping paused";}
                if(!stock.here(menu.origin)||stock.lines.isEmpty())return "Add a stock rule at this Nexus first";
                if(!manage||!craft)return denied;
                stock.mode=Mode.MAINTAIN;return "Stockkeeping active";
            }
            case DELIVER,FILL_KIT -> {
                if(!withdraw||c.craft&&!craft)return denied;
                if(b.personal.active())return "Stop your active delivery first";
                List<Line> items;
                if(c.action==Action.DELIVER){
                    if(stack.isEmpty())return missing;
                    items=List.of(new Line(new ItemKey(stack),1,c.goal,-1));
                } else {
                    if(c.arg<0||c.arg>=b.kits.size()||b.kits.get(c.arg).isEmpty())return "Save this loadout first";
                    items=b.kits.get(c.arg);
                }
                b.personal.start(menu.origin,null,Mode.ONCE,items);b.personal.crafting=c.craft;
                return "Delivery queued • occupied slots stay intact";
            }
            case STOP_PERSONAL -> {b.personal.mode=Mode.IDLE;return "Personal delivery stopped";}
            case SAVE_KIT -> {
                if(c.arg<0||c.arg>=b.kits.size())return "Invalid loadout";
                var kit=b.kits.get(c.arg);kit.clear();
                for(int i=0;i<36;i++){
                    var item=p.getInventory().getItem(i);
                    if(acceptable(item,lookup)&&!item.is(AstralContent.ASTRAL_NEXUS.get()))kit.add(new Line(new ItemKey(item),1,item.getCount(),i));
                }
                return "Saved "+kit.size()+" exact slot targets";
            }
            case HOTBAR,TOGGLE_BUILDER -> {
                if(c.action==Action.TOGGLE_BUILDER&&builder.active()){builder.mode=Mode.IDLE;return "Hotbar supply paused";}
                if(!withdraw)return denied;
                if(!SupplyRunner.hasUpgrade(p,menu.origin))return "Bring a bound, builder-attuned Astral Nexus";
                if(c.action==Action.HOTBAR){
                    if(c.arg<0||c.arg>8)return "Select a hotbar slot";
                    if(!builder.here(menu.origin))builder.lines.clear();
                    if(builder.lines.removeIf(l->l.slot==c.arg)){
                        if(builder.lines.isEmpty())builder.mode=Mode.IDLE;
                        return "Released hotbar slot "+(c.arg+1);
                    }
                    var item=p.getInventory().getItem(c.arg);
                    if(!acceptable(item,lookup)||item.is(AstralContent.ASTRAL_NEXUS.get()))return "Choose a filled slot";
                    builder.lines.add(new Line(new ItemKey(item),1,Math.min(item.getMaxStackSize(),c.goal),c.arg));
                    builder.origin=menu.origin;
                }
                if(!builder.here(menu.origin)||builder.lines.isEmpty())return "Select a hotbar slot first";
                builder.mode=Mode.MAINTAIN;
                return "Hotbar supply active";
            }
            case BUILDER_CRAFT -> {if(!craft)return denied;builder.crafting=!builder.crafting;return "Updated replacement crafting";}
            case RETURN_EXCESS -> {if(!net.allows(id,"deposit"))return denied;builder.returns=!builder.returns;return "Updated excess returns";}
            case TINT -> {b.tint=Math.floorMod(c.arg,COLORS.length);return "Changed courier color";}
            case STOP -> {b.dispatch.mode=Mode.IDLE;return "Courier stopped";}
            case ADD_LINE,REMOVE_LINE,RUN -> {
                if(!book.is(AstralContent.ASTRAL_MANIFEST.get()))return "Carry an Astral Manifest";
                var entries=manifest(book,lookup);
                if(c.action==Action.RUN) {
                    if(!manage||!withdraw||!net.allows(id,"deposit")||c.craft&&!craft)return denied;
                    if(c.arg<=0||c.arg>=Mode.values().length)return "Invalid dispatch";
                    Mode mode=Mode.values()[c.arg];
                    if(entries.isEmpty())return "Add a manifest entry first";
                    if(b.dispatch.active())return "Stop the active courier first";
                    var site=ManifestItem.site(book);
                    if(mode!=Mode.BALANCE&&(site==null||!net.covers(site)))return "Shift-use the manifest on connected storage";
                    b.dispatch.start(menu.origin,site,mode,entries);b.dispatch.crafting=c.craft;
                    return "Courier dispatched";
                }
                if(c.action==Action.REMOVE_LINE){
                    if(c.arg>=0&&c.arg<entries.size())entries.remove(c.arg);
                }else {
                    if(stack.isEmpty())return missing;
                    var key=new ItemKey(stack);
                    entries.removeIf(l->l.key.equals(key));
                    if(entries.size()>=18)return "Manifest full";
                    entries.add(new Line(key,1,c.goal,-1));
                }
                writeManifest(book,entries,lookup);return "Saved on your manifest";
            }
            default -> {return "";}
        }
    }
    private Logistics(){}
}
