package com.cappleapple.astralrepository.network;

import com.cappleapple.astralrepository.port.NbtCodecs;
import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.NodeKind;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.permissions.Permissions;

import java.util.*;

/** Each loaded Nexus contributes its own policy. Joining another network cannot relax an existing rule. */
final class NetworkPolicy {
    private final MinecraftServer server;
    private final List<NetworkAnchor> nexuses;
    private final Map<ItemKey,Long> reserves = new HashMap<>();
    private boolean enchanted;
    private record Assignment(UUID member,long count){}
    private final Map<ItemKey,List<Assignment>> assignments=new HashMap<>();
    private final Map<GlobalPos,List<NetworkAnchor>> restricted=new HashMap<>();
    NetworkPolicy(AstralNetwork network,MinecraftServer server){
        this.server=server;
        nexuses=network.nodes().stream().filter(n->n.kind()==NodeKind.NEXUS).toList();
        refresh();
    }
    private void refresh(){
        reserves.clear();assignments.clear();restricted.clear();enchanted=false;
        for(var nexus:nexuses){
            var tag=nexus.getPersistentData();
            enchanted|=tag.getBooleanOr("ProtectEnchanted",false);
            for(var raw:tag.getListOrEmpty("AstralStores")){
                if(!(raw instanceof CompoundTag row))continue;
                try{
                    GlobalPos pos=AnchorAddress.load(row).position();
                    restricted.computeIfAbsent(pos,p->new ArrayList<>()).add(nexus);
                }catch(IllegalArgumentException ignored){}
            }
            for(var raw:tag.getListOrEmpty("AstralReserve")){
                if(!(raw instanceof CompoundTag row))continue;
                var s=NbtCodecs.item(server.registryAccess(),row.getCompoundOrEmpty("Item"));
                if(s.isEmpty())continue;
                var key=new ItemKey(s);
                long count=Math.max(0,row.getLongOr("Floor",0L));
                reserves.merge(key,count,Math::max);
                row.read("Member",UUIDUtil.CODEC).ifPresent(member ->
                        assignments.computeIfAbsent(key,k->new ArrayList<>()).add(new Assignment(member,count)));
            }
        }
    }
    private static boolean owns(CompoundTag tag,UUID who){
        return tag.read("AstralKeeper",UUIDUtil.CODEC).filter(id->id.equals(who)).isPresent();
    }
    static boolean keeper(NetworkAnchor nexus,ServerPlayer player){
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
                ||owns(nexus.getPersistentData(),player.getUUID());
    }
    static int mask(CompoundTag tag,UUID player){
        var members=tag.getCompoundOrEmpty("AstralMembers");
        if(player!=null&&members.contains(player.toString()))return members.getIntOr(player.toString(),0);
        return tag.contains("AstralVisitors")?tag.getIntOr("AstralVisitors",0):tag.contains("AstralMembers")?7:15;
    }
    boolean allows(UUID who,String action){
        var player=server.getPlayerList().getPlayer(who);
        if(player!=null&&player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))return true;
        int bit=switch(action){case "deposit"->1;case "withdraw"->2;case "craft"->4;case "manage"->8;case "open"->15;default->0;};
        for(var nexus:nexuses){
            var tag=nexus.getPersistentData();
            if(owns(tag,who))continue;
            if((mask(tag,who)&bit)==0)return false;
        }
        return true;
    }
    int jobLimit(UUID who){
        int limit=48;
        for(var nexus:nexuses){
            var tag=nexus.getPersistentData();
            int value=tag.getCompoundOrEmpty("AstralLimits").getIntOr(who.toString(),0);
            if(value==0)value=tag.getIntOr("AstralJobs",0);
            if(value>0)limit=Math.min(limit,value);
        }
        return limit;
    }
    long floor(ItemKey key){
        return enchanted && key.sample().isEnchanted()?Long.MAX_VALUE:reserves.getOrDefault(key,0L);
    }
    Map<ItemKey,Long> apply(Map<ItemKey,Long> source){
        if(!enchanted&&reserves.isEmpty())return source;
        var result=new HashMap<ItemKey,Long>();
        source.forEach((key,count)->{long remaining=count-floor(key);if(remaining>0)result.put(key,remaining);});
        return Map.copyOf(result);
    }
    long manualFloor(ItemKey key,UUID who){
        long protectedAmount=0;
        for(var rule:assignments.getOrDefault(key,List.of()))if(!rule.member.equals(who))protectedAmount=Math.max(protectedAmount,rule.count);
        return protectedAmount;
    }
    boolean mayWithdraw(GlobalPos pos,ServerPlayer who){
        for(var nexus:restricted.getOrDefault(pos,List.of()))if(!keeper(nexus,who))return false;
        return true;
    }
    boolean restricted(GlobalPos pos){return restricted.containsKey(pos);}
    String toggleStorage(ServerPlayer player,NetworkAnchor nexus,GlobalPos pos){
        if(nexus==null||!keeper(nexus,player))return "Only the placer or an operator can change storage access";
        var tag=nexus.getPersistentData();
        var list=tag.getListOrEmpty("AstralStores");
        var entry=new AnchorAddress(pos,null).save();
        if(!list.remove(entry)){
            if(list.size()>=128)return "Storage limit reached";
            list.add(entry);
        }
        tag.put("AstralStores",list);nexus.setChanged();refresh();
        return restricted(pos)?"Manual withdrawal restricted":"Manual withdrawal restored";
    }
    String assignment(NetworkAnchor nexus,ItemKey key){
        for(var row:nexus.getPersistentData().getListOrEmpty("AstralReserve")){
            if(!(row instanceof CompoundTag tag))continue;
            if(key.matches(NbtCodecs.item(server.registryAccess(),tag.getCompoundOrEmpty("Item"))))return tag.getStringOr("Label","");
        }
        return "";
    }
    NetworkAnchor at(GlobalPos origin){
        return nexuses.stream().filter(n->NetworkManager.location(n).equals(origin)).findFirst().orElse(null);
    }
    String change(ServerPlayer player,NetworkAnchor nexus,String op,String text,int value,ItemKey key){
        if(nexus==null||!keeper(nexus,player))return "Only the placer or an operator can edit this Nexus";
        var tag=nexus.getPersistentData();
        switch(op){
            case "rule","limit" -> {
                boolean rule=op.equals("rule");
                if(value< -1||value>(rule?15:48)||!rule&&value==0)return "Check the selected limit";
                if(text.isBlank()){
                    String field=rule?"AstralVisitors":"AstralJobs";
                    if(value<0)tag.remove(field);else tag.putInt(field,value);
                }else{
                    var target=server.getPlayerList().getPlayerByName(text);
                    String id;
                    if(target!=null)id=target.getUUID().toString();
                    else try{id=UUID.fromString(text).toString();}catch(IllegalArgumentException e){return "Enter an online player name or UUID";}
                    var field=rule?"AstralMembers":"AstralLimits";
                    var data=tag.getCompoundOrEmpty(field);
                    if(value<0)data.remove(id);
                    else if(data.size()<128||data.contains(id))data.putInt(id,value);
                    else return "Member limit reached";
                    if(data.isEmpty())tag.remove(field);else tag.put(field,data);
                }
            }
            case "reserve" -> {
                if(key==null||value<0)return "Select an item first";
                if(value>0&&NbtCodecs.save(key.sample(),server.registryAccess()).sizeInBytes()>8192)return "Item data too large to reserve";
                var member=text.startsWith("@")?server.getPlayerList().getPlayerByName(text.substring(1)):null;
                if(value>0&&text.startsWith("@")&&member==null)return "Use @ followed by an online player's name";
                var rows=tag.getListOrEmpty("AstralReserve");
                rows.removeIf(v->v instanceof CompoundTag row && key.matches(NbtCodecs.item(server.registryAccess(),row.getCompoundOrEmpty("Item"))));
                if(value>0){
                    if(rows.size()>=128)return "Reserve limit reached";
                    var row=new CompoundTag();row.put("Item",NbtCodecs.save(key.sample(),server.registryAccess()));row.putLong("Floor",value);
                    row.putString("Label",text.strip());if(member!=null)row.store("Member",UUIDUtil.CODEC,member.getUUID());rows.add(row);
                }
                tag.put("AstralReserve",rows);
            }
            case "protect" -> tag.putBoolean("ProtectEnchanted",value==1);
            default -> {return "Unknown setting";}
        }
        nexus.setChanged();refresh();return "Saved";
    }
}
