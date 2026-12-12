package com.cappleapple.astralrepository.network;

import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.crafting.*;
import com.cappleapple.astralrepository.menu.NexusMenu;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.network.FriendlyByteBuf;
import com.cappleapple.astralrepository.platform.StreamCodec;
import com.cappleapple.astralrepository.platform.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import com.cappleapple.astralrepository.platform.IEventBus;
import com.cappleapple.astralrepository.platform.network.PacketDistributor;
import com.cappleapple.astralrepository.platform.network.event.RegisterPayloadHandlersEvent;

/** This desk only exists over a valid full-network Nexus menu. No preview reserves materials. */
public final class CraftDeskPackets {
    private CraftDeskPackets() {}
    public static Consumer<Page> receiver = ignored -> {};
    public enum Operation { PLAN, TOTAL, MAX, SHELVES, COPY, CATALOGUE, INSCRIBE, JOURNAL, FIRST, LAST, ALERTS, ORDER, FILL }
    public enum Kind { PROCESS, STOCK, BYPRODUCT, SHORTAGE, BOOK, DUPLICATE, CONFLICT, RECIPE, ACTIVE, EXTERNAL, FINISHED }
    private static final int LIMIT = 128, BATCH = 16;
    private static final Set<ServerPlayer> busy = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ServerPlayer,Long> requests = new WeakHashMap<>();
    private static String trim(String text, int limit) { return text.substring(0,Math.min(limit,text.length())); }
    private static int size(FriendlyByteBuf buffer, int maximum) {
        int n=buffer.readVarInt();
        if (n<0 || n>maximum) throw new IllegalArgumentException("Invalid craft desk page");
        return n;
    }
    public record Action(int menu, int token, Operation operation, ItemStack target, int amount,
                         String query, String section, List<String> keys) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(new ResourceLocation("astral_repository","desk_action"));
        public static final StreamCodec<FriendlyByteBuf,Action> CODEC = StreamCodec.of((b,a) -> {
            b.writeVarInt(a.menu); b.writeVarInt(a.token); b.writeEnum(a.operation);
            com.cappleapple.astralrepository.platform.Backport.ITEM_CODEC.encode(b,a.target); b.writeVarInt(a.amount);
            b.writeUtf(a.query,64); b.writeUtf(a.section,32); b.writeVarInt(a.keys.size());
            for(var key:a.keys)b.writeUtf(key,512);
        }, b -> {
            int menu=b.readVarInt(),token=b.readVarInt(); var op=b.readEnum(Operation.class);
            var item=com.cappleapple.astralrepository.platform.Backport.ITEM_CODEC.decode(b);int amount=b.readVarInt();
            String query=b.readUtf(64),section=b.readUtf(32);
            int n=size(b,BATCH);var keys=new ArrayList<String>();
            for(int i=0;i<n;i++)keys.add(b.readUtf(512));
            return new Action(menu,token,op,item,amount,query,section,keys);
        });
        @Override public Type<Action> type() { return TYPE; }
    }
    public record Row(Kind kind, ItemStack icon, int depth, long amount, long stock, long extra,
                      String label, String detail, String key, List<Integer> inputs) {
        public Row(Kind kind, ItemStack icon, int depth, long amount, long stock, long extra,
                   String label, String detail, String key) {
            this(kind,icon,depth,amount,stock,extra,label,detail,key,List.of());
        }
    }
    public record Page(int menu, int token, String message, int amount, long stored, long ticks,
                       boolean alerts, List<Row> rows) implements CustomPacketPayload {
        public static final Type<Page> TYPE = new Type<>(new ResourceLocation("astral_repository","desk_page"));
        public static final StreamCodec<FriendlyByteBuf,Page> CODEC = StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu); b.writeVarInt(p.token); b.writeUtf(trim(p.message,256),256);
            b.writeVarInt(p.amount); b.writeVarLong(p.stored); b.writeVarLong(p.ticks); b.writeBoolean(p.alerts);
            int start=b.writerIndex();
            b.writeInt(0);
            int count=0;
            for(var row:p.rows){
                int before=b.writerIndex();
                b.writeEnum(row.kind); com.cappleapple.astralrepository.platform.Backport.ITEM_CODEC.encode(b,row.icon);
                b.writeVarInt(row.depth); b.writeVarLong(row.amount); b.writeVarLong(row.stock); b.writeVarLong(row.extra);
                b.writeUtf(trim(row.label,128),128); b.writeUtf(trim(row.detail,512),512); b.writeUtf(trim(row.key,512),512);
                b.writeVarInt(row.inputs.size());for(int parent:row.inputs)b.writeVarInt(parent);
                if(b.writerIndex()-start>800000){b.writerIndex(before);break;}
                if(++count>=LIMIT)break;
            }
            b.setInt(start,count);
        },b->{
            int menu=b.readVarInt(),token=b.readVarInt();String message=b.readUtf(256);
            int amount=b.readVarInt();long stored=b.readVarLong(),ticks=b.readVarLong();boolean alerts=b.readBoolean();
            int n=b.readInt();if(n<0||n>LIMIT)throw new IllegalArgumentException("Invalid craft desk row count");
            var rows=new ArrayList<Row>();
            for(int i=0;i<n;i++)rows.add(new Row(b.readEnum(Kind.class),com.cappleapple.astralrepository.platform.Backport.ITEM_CODEC.decode(b),b.readVarInt(),
                    b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readUtf(128),b.readUtf(512),b.readUtf(512),readInputs(b)));
            return new Page(menu,token,message,amount,stored,ticks,alerts,List.copyOf(rows));
        });
        @Override public Type<Page> type(){return TYPE;}
        private static List<Integer> readInputs(FriendlyByteBuf b) {
            int n=size(b,LIMIT);
            var result=new ArrayList<Integer>();
            for(int i=0;i<n;i++)result.add(size(b,LIMIT));
            return List.copyOf(result);
        }
    }

    public static void setup(IEventBus bus) { register(new RegisterPayloadHandlersEvent()); }
    private static void register(RegisterPayloadHandlersEvent event) {
        var registrar=event.registrar("1");
        registrar.playToServer(Action.TYPE,Action.CODEC,(a,context)->{
            if(context.player() instanceof ServerPlayer player && player.containerMenu instanceof NexusMenu menu
                    && menu.containerId==a.menu && menu.stillValid(player)) dispatch(player,menu,a);
        });
        registrar.playToClient(Page.TYPE,Page.CODEC,(p,context)->receiver.accept(p));
    }
    private static void send(ServerPlayer p, Action a, String message, int amount, long stored, long ticks, List<Row> rows) {
        PacketDistributor.sendToPlayer(p,new Page(a.menu,a.token,message,amount,stored,ticks,CraftingService.alerts(p),rows));
    }
    private static void error(ServerPlayer p,Action a,String message){send(p,a,message,0,0,0,List.of());}

    private static void dispatch(ServerPlayer player, NexusMenu menu, Action a) {
        var net=menu.network();
        if(net==null || !menu.isNetworkMenu() || player.isSpectator()) {
            error(player,a,"Open a Storage Nexus to use the workshop."); return;
        }
        long tick=player.server.getTickCount();
        if (requests.getOrDefault(player,Long.MIN_VALUE)==tick) { error(player,a,"Please refresh in a moment."); return; }
        requests.put(player,tick);
        var owner=player.getUUID();
        var service=net.crafting();
        if(!net.allows(owner,"craft")) {error(player,a,"Crafting access required.");return;}
        switch(a.operation){
            case ALERTS, JOURNAL, FIRST, LAST -> {
                if(a.operation==Operation.ALERTS)CraftingService.toggleAlerts(player);
                if((a.operation==Operation.FIRST || a.operation==Operation.LAST) && a.keys.size()==1) {
                    try {service.move(owner,UUID.fromString(a.keys.get(0)),a.operation==Operation.FIRST);}
                    catch(IllegalArgumentException ignored){return;}
                }
                var rows=new ArrayList<Row>();
                for(var job:service.journal(owner)){
                    Kind kind=switch(job.state()){
                        case "COMPLETE","CANCELLED","FAILED" -> Kind.FINISHED;
                        case "EXTERNAL" -> Kind.EXTERNAL;
                        default -> Kind.ACTIVE;
                    };
                    rows.add(new Row(kind,job.target(),0,job.count(),job.completed(),job.total(),
                            job.state(),job.message(),job.id().toString()));
                }
                send(player,a,"Your orders  /  recent history",0,0,0,rows);
            }
            case SHELVES,COPY -> library(player,a,net);
            case CATALOGUE,INSCRIBE -> catalogue(player,a,net);
            case ORDER,FILL,PLAN,TOTAL,MAX -> {
                if (!net.allows(owner,"withdraw")) {error(player,a,"Viewing materials requires withdrawal access.");return;}
                if (a.amount<1 || a.amount>4096 || a.target.isEmpty()){error(player,a,"Choose an amount from 1 to 4096.");return;}
                var product=net.exposedProducts().stream().filter(x->ItemStack.isSameItemSameTags(x,a.target)).findFirst();
                if(product.isEmpty()){error(player,a,"No connected tome teaches this product.");return;}
                var key=new ItemKey(product.get());
                long stored=net.snapshot().getOrDefault(key,0L);
                int add=a.amount;
                if(a.operation==Operation.TOTAL || a.operation==Operation.FILL){
                    add-=com.cappleapple.astralrepository.platform.Backport.clamp(stored,0,a.amount);
                    for(var job:service.statuses())if(key.matches(job.target()) &&
                            !Set.of("COMPLETE","FAILED","CANCELLED").contains(job.state()))add-=com.cappleapple.astralrepository.platform.Backport.clamp(job.count(),0,add);
                }
                if(add<=0){send(player,a,"Covered by stock or open orders",0,stored,0,List.of());return;}
                if(a.operation==Operation.ORDER || a.operation==Operation.FILL) {
                    menu.action(new NetworkPackets.Action(menu.containerId,NetworkPackets.CRAFT,product.get(),add,0,""));
                    return;
                }
                if(!busy.add(player)){error(player,a,"Previous plan still calculating. Refresh shortly.");return;}
                try {
                    var estimate=service.preview(product.get(),add,a.operation==Operation.MAX);
                    var server=player.server;
                    estimate.result().whenCompleteAsync((result,failure)->{
                        busy.remove(player);
                        if(player.containerMenu!=menu || !menu.stillValid(player))return;
                        if(failure!=null || menu.network()!=net || !net.allows(owner,"withdraw") || !net.allows(owner,"craft")){
                            error(player,a,"Plan unavailable. Refresh to retry.");return;
                        }
                        var rows=new ArrayList<Row>();
                        if(result.plan()==null){
                            for(var missing:result.missing()){
                                if(rows.size()==LIMIT)break;
                                rows.add(new Row(Kind.SHORTAGE,ResourcePresentation.icon(missing.alternatives().get(0)),
                                        0,missing.count(),0,0,missing.tag().isEmpty()?"Missing":"#"+missing.tag(),result.error(),""));
                            }
                            send(player,a,rows.isEmpty()?result.error():"Missing ingredients",0,stored,0,rows);return;
                        }
                        var plan=result.plan();
                        var branches=CraftTree.summarize(plan,LIMIT+1);
                        var productIndices=new HashMap<com.cappleapple.astralrepository.api.ResourceKey,Integer>();
                        for(int i=0;i<Math.min(branches.size(),LIMIT);i++)productIndices.put(branches.get(i).product(),i);
                        var products=branches.stream().filter(b->b.operations()>0).map(CraftTree.Branch::product).collect(Collectors.toSet());
                        var candidates=estimate.recipes().stream()
                                .filter(r->products.contains(r.output())&&estimate.processes().contains(r.process()))
                                .collect(Collectors.groupingBy(CraftRecipe::output));
                        for(var branch:branches){
                            if(rows.size()>LIMIT)break;
                            var names=new LinkedHashSet<String>();var ids=new LinkedHashSet<String>();
                            var notes=new ArrayList<String>();
                            var sideOutputs=new ArrayList<Row>();
                            for(var recipe:branch.recipes()){
                                var binding=estimate.owners().get(recipe.id());
                                String name=binding==null?"":binding.workstationLabel(net,recipe.id());
                                names.add(name.isBlank()?recipe.process():name);ids.add(recipe.id());
                                if(Set.of("smelting","smoking","blasting").contains(recipe.process()))
                                    notes.add("Fuel is supplied during processing.");
                                if(binding==null)continue;
                                var bounds=binding.outputBounds(recipe.id());
                                if(bounds.maximum().containsKey(branch.product()) && !bounds.minimum().containsKey(branch.product()))
                                    notes.add("Chance output. Extra attempts may be needed.");
                                for(var part:bounds.maximum().entrySet()){
                                    if(part.getKey().equals(branch.product()) || sideOutputs.size()==8)continue;
                                    sideOutputs.add(new Row(Kind.BYPRODUCT,ResourcePresentation.icon(part.getKey()),branch.depth()+1,
                                            part.getValue(),bounds.minimum().getOrDefault(part.getKey(),0L),0,
                                            "Byproduct per operation",recipe.id(),""));
                                }
                            }
                            var alternatives=candidates.getOrDefault(branch.product(),List.of()).stream().map(CraftRecipe::id)
                                    .filter(id->!ids.contains(id)).distinct().sorted().limit(3).toList();
                            if(!ids.isEmpty())notes.add("Selected  "+String.join(", ",ids));
                            if(!alternatives.isEmpty())notes.add("Alternatives  "+String.join(", ",alternatives));
                            rows.add(new Row(branch.recipes().isEmpty()?Kind.STOCK:Kind.PROCESS,ResourcePresentation.icon(branch.product()),
                                    branch.depth(),branch.produced(),branch.reserved(),branch.extra(),
                                    names.isEmpty()?"Storage":String.join(" / ",names),String.join("\n",notes),
                                    Long.toString(estimate.stock().getOrDefault(branch.product(),0L)),
                                    branch.inputs().stream().map(productIndices::get).filter(Objects::nonNull).toList()));
                            rows.addAll(sideOutputs);
                        }
                        long ticks=plan.nodes().stream().mapToLong(n->n.recipe().durationTicks()).sum();
                        send(player,a,plan.nodes().size()+(plan.nodes().size()==1?" operation":" operations")+(rows.size()>LIMIT?"  /  first "+LIMIT+" shown":""),
                                Math.toIntExact(plan.count()),stored,ticks,rows);
                    },server);
                } catch(RejectedExecutionException e){busy.remove(player);error(player,a,"Planner busy. Refresh shortly.");}
                catch(RuntimeException e){busy.remove(player);throw e;}
            }
        }
    }
    private static boolean matches(Action a,ItemKey key,String text) {
        String q=a.query.strip().toLowerCase(Locale.ROOT);
        return q.isEmpty() || key.id().toString().contains(q) || text.toLowerCase(Locale.ROOT).contains(q)
                || key.sample().getHoverName().getString().toLowerCase(Locale.ROOT).contains(q);
    }
    private static void library(ServerPlayer player,Action a,AstralNetwork net) {
        var books=a.operation==Operation.COPY?TomeLibrary.scan(net):TomeLibrary.shelves(net);
        var grouped=books.stream().collect(Collectors.groupingBy(TomeLibrary.Volume::product));
        List<Row> rows=new ArrayList<>();
        String status="";
        if(a.operation==Operation.COPY){
            status="Select an inscribed tome first.";
            for(var book:books)if(a.keys.size()==1 && book.id().equals(a.keys.get(0)) && book.product().matches(a.target)){
                status=TomeLibrary.inscribe(player,book.product(),book.recipe(),book.section(),book.preferred(),book.blocked())
                        ?"Copied to a blank inventory tome.":"A blank Recipe Tome is required.";
                break;
            }
        }
        int total=0;
        for(var book:books){
            if(!matches(a,book.product(),book.section()+" "+book.recipe()))continue;
            if(total++>=LIMIT)continue;
            var same=grouped.get(book.product());
            boolean conflict=same.stream().anyMatch(other->!other.blocked().equals(book.blocked())
                    || other.preferred() && book.preferred() && !other.recipe().equals(book.recipe()));
            var pos=book.location();
            rows.add(new Row(conflict?Kind.CONFLICT:same.size()>1?Kind.DUPLICATE:Kind.BOOK,
                    book.product().sample(),0,same.size(),book.blocked().size(),book.preferred()?1:0,
                    pos.pos().toShortString()+"  /  "+(book.slot()+1),
                    (book.section().isBlank()?"Unfiled":book.section())+"\n"+pos.dimension().location()+"\n"+book.recipe(),book.id()));
        }
        int shelves=net.recipeShelves().size();
        if(status.isEmpty())status=total+(total==1?" tome":" tomes")+"  /  "+shelves+(shelves==1?" shelf":" shelves")
                +(total>LIMIT?"  •  refine search":"");
        send(player,a,status,0,0,0,rows);
    }
    private static void catalogue(ServerPlayer player,Action a,AstralNetwork net) {
        var recipes=net.crafting().catalogSnapshot();
        int written=0;
        if(a.operation==Operation.INSCRIBE){
            var keys=new LinkedHashSet<>(a.keys);
            for(var r:recipes)if(r.output() instanceof ItemKey item && keys.remove(r.id())
                    && item.sample().isItemEnabled(player.level().enabledFeatures())) {
                if(!TomeLibrary.inscribe(player,item,TomeLibrary.canonical(net.crafting(),r.id()),a.section.strip(),false,Set.of()))break;
                written++;
            }
        }
        var rows=new ArrayList<Row>();int total=0;
        for(var r:recipes)if(r.output() instanceof ItemKey item && r.id().length()<=512 && matches(a,item,r.id())){
            if(!item.sample().isItemEnabled(player.level().enabledFeatures()))continue;
            if(total++>=LIMIT)continue;
            rows.add(new Row(Kind.RECIPE,item.sample(),0,r.outputCount(),0,0,r.process(),r.id(),r.id()));
        }
        long blanks=player.getInventory().items.stream().filter(TomeLibrary::blank).count();
        String status=a.operation==Operation.INSCRIBE ? "Inscribed "+written+" / "+a.keys.size()+"  •  Place tomes on shelves"
                :total+(total==1?" recipe":" recipes")+"  /  "+blanks+(blanks==1?" blank tome":" blank tomes")
                        +(total>LIMIT?"  •  refine search":"");
        send(player,a,status,0,blanks,0,rows);
    }
}
