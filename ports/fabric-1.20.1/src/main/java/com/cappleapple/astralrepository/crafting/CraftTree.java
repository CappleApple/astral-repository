package com.cappleapple.astralrepository.crafting;

import java.util.*;

/** Collapse identical operations into a product tree. A shared branch appears once with its whole-plan totals. */
public final class CraftTree {
    private CraftTree() {}
    public record Branch<K>(K product, int depth, long produced, long reserved, long extra,
                            long operations, long ticks, List<CraftRecipe<K>> recipes, List<K> inputs) {}
    private static final class Product<K> {
        final Map<String,CraftRecipe<K>> recipes = new LinkedHashMap<>();
        final LinkedHashSet<K> inputs = new LinkedHashSet<>();
        long production, consumed, operations, ticks;
    }
    private record Visit<K>(K key, int depth) {}

    public static <K> List<Branch<K>> summarize(CraftPlan<K> plan, int limit) {
        var products = new LinkedHashMap<K,Product<K>>();
        for (var node : plan.nodes()) {
            var recipe = node.recipe();
            var product = products.computeIfAbsent(recipe.output(), key -> new Product<>());
            product.recipes.putIfAbsent(recipe.id(), recipe);
            product.production = Math.addExact(product.production, recipe.outputCount());
            product.operations++;
            product.ticks += recipe.durationTicks();
            for (var input : node.selected()) {
                if (input.key().equals(recipe.output()) && recipe.returnedSeedCount() > 0) continue;
                product.inputs.add(input.key());
                var ingredient = products.computeIfAbsent(input.key(), key -> new Product<>());
                ingredient.consumed = Math.addExact(ingredient.consumed, input.count());
            }
        }
        var pending = new ArrayDeque<Visit<K>>();
        pending.push(new Visit<>(plan.target(), 0));
        var result = new ArrayList<Branch<K>>();
        var visited = new HashSet<K>();
        while (!pending.isEmpty() && result.size() < limit) {
            var visit = pending.pop();
            var key = visit.key();
            if (!visited.add(key)) continue;
            var product = products.get(key);
            if (product == null) continue;
            long reserved = plan.reservations().getOrDefault(key, 0L);
            long needed = key.equals(plan.target()) ? plan.count() : Math.max(0, product.consumed - reserved);
            result.add(new Branch<>(key,visit.depth(),product.production,reserved,
                    Math.max(0,product.production-needed), product.operations, product.ticks,
                    List.copyOf(product.recipes.values()),List.copyOf(product.inputs)));
            for (var input : com.cappleapple.astralrepository.platform.Backport.reverse(List.copyOf(product.inputs))) pending.push(new Visit<>(input,visit.depth()+1));
        }
        return List.copyOf(result);
    }
}
