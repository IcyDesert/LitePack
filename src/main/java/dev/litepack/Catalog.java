package dev.litepack;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Catalog {
    private final Map<Item, List<String>> variants = new HashMap<>();
    private final Map<String, ItemStack> samples = new HashMap<>();
    private final Map<String, Integer> limits = new HashMap<>();

    String add(ItemStack stack) {
        String key = match(stack);
        if (key != null) return key;
        var ids = variants.computeIfAbsent(stack.getItem(), item -> new ArrayList<>());
        key = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (!ids.isEmpty()) key += "#" + ids.size();
        ids.add(key);
        samples.put(key, stack.copyWithCount(1));
        limits.put(key, stack.getMaxStackSize());
        return key;
    }

    String match(ItemStack stack) {
        if (stack.isEmpty()) return null;
        for (String key : variants.getOrDefault(stack.getItem(), List.of())) {
            if (ItemStack.isSameItemSameComponents(stack, samples.get(key))) return key;
        }
        return null;
    }

    String match(ItemStackTemplate item) {
        var ids = variants.get(item.item().value());
        if (ids == null) return null;
        if (item.components().isEmpty() && samples.get(ids.getFirst()).getComponentsPatch().isEmpty()) {
            return ids.getFirst();
        }
        return match(item.create());
    }

    ItemStack sample(String id) {
        return samples.get(id);
    }

    Map<String, Integer> limits() {
        return limits;
    }
}
