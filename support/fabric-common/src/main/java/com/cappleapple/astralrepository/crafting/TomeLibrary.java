package com.cappleapple.astralrepository.crafting;

import com.cappleapple.astralrepository.port.NbtCodecs;
import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.AstralContent;
import com.cappleapple.astralrepository.content.ContainerRuneRules;
import com.cappleapple.astralrepository.content.RecipeTomeItem;
import com.cappleapple.astralrepository.network.AstralNetwork;
import java.util.*;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;

/** The shelf remains authoritative. Copying knowledge only writes to an actual blank inventory tome. */
public final class TomeLibrary {
    private TomeLibrary() {}
    public record Volume(GlobalPos location, int slot, ItemKey product, String recipe, String section,
                         boolean preferred, Set<String> blocked) {
        public String id() { return location.dimension().identifier() + "/" + location.pos().asLong() + "/" + slot; }
    }
    private record Index(long revision, long tick, List<Volume> books, Map<ItemKey, String> preferences) {}
    private static final Map<AstralNetwork,Index> cache = new WeakHashMap<>();

    static String preference(AstralNetwork network, ItemKey key) {
        return index(network).preferences().getOrDefault(key, "");
    }
    public static List<Volume> shelves(AstralNetwork network) { return index(network).books(); }
    private static Index index(AstralNetwork network) {
        long tick = network.level().getGameTime(), revision = network.knowledgeRevision();
        Index old = cache.get(network);
        if (old != null && old.revision() == revision && tick - old.tick() < 20) return old;
        var books = scan(network);
        Map<ItemKey,String> preferred = new HashMap<>();
        for (var book : books) if (book.preferred()) preferred.putIfAbsent(book.product(),book.recipe());
        var next = new Index(revision, tick, books, Map.copyOf(preferred));
        cache.put(network, next);
        return next;
    }
    public static List<Volume> scan(AstralNetwork network) {
        var books = new ArrayList<Volume>();
        for (var pos : network.recipeShelves()) {
            var level = network.level().getServer().getLevel(pos.dimension());
            if (level == null || !level.hasChunkAt(pos.pos()) || ContainerRuneRules.blocked(level,pos.pos())
                    || !(level.getBlockEntity(pos.pos()) instanceof ChiseledBookShelfBlockEntity shelf)) continue;
            for (int i = 0; i < shelf.getContainerSize(); i++) {
                var tome = shelf.getItem(i);
                if (!tome.is(AstralContent.RECIPE_TOME.get())) continue;
                var output = RecipeTomeItem.product(tome,level.registryAccess());
                if (output.isEmpty()) continue;
                var tag = data(tome);
                String section = tag.getStringOr("Collection","");
                if (section.isBlank() && tome.has(DataComponents.CUSTOM_NAME)) section = tome.getHoverName().getString();
                books.add(new Volume(pos,i,new ItemKey(output),tag.getStringOr("Recipe",""),section,
                        tag.getBooleanOr("PreferRecipe",false),RecipeTomeItem.excludedRecipes(tome)));
            }
        }
        return List.copyOf(books);
    }
    private static CompoundTag data(ItemStack tome) {
        return tome.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }
    public static boolean blank(ItemStack tome) {
        return tome.is(AstralContent.RECIPE_TOME.get()) && tome.getCount() == 1 && !data(tome).contains("Output");
    }
    public static boolean inscribe(ServerPlayer player, ItemKey product, String recipe,
                                   String section, boolean preferred, Set<String> exclusions) {
        for (var tome : player.getInventory().getNonEquipmentItems()) {
            if (!blank(tome)) continue;
            var tag = data(tome);
            var output = product.sample();
            tag.put("Output", NbtCodecs.save(output,player.registryAccess()));
            tag.putString("OutputId", BuiltInRegistries.ITEM.getKey(output.getItem()).toString());
            tag.putString("Recipe",recipe);
            tag.putString("Collection",section.substring(0,Math.min(section.length(),32)));
            tag.putBoolean("PreferRecipe",preferred);
            var blocked = new CompoundTag();
            for (String id : exclusions) blocked.putBoolean(id,true);
            tag.put("ExcludedRecipes",blocked);
            tome.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            player.getInventory().setChanged();
            return true;
        }
        return false;
    }
    /** A catalogue alias may refer to an ordinary recipe or to a native machine's original ID. */
    public static String canonical(CraftingService service, String alias) {
        return service.sourceRecipes(alias).stream().map(NativeRecipeKnowledge::canonicalId).filter(Objects::nonNull)
                .map(Object::toString).sorted().findFirst().orElse(alias);
    }
}
