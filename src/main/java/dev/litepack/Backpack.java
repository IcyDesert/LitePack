package dev.litepack;

import dev.litepack.plan.Planner;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

record Backpack(int capacity, List<Planner.Pile> loose, Map<String, Integer> packed,
                Map<Integer, Map<String, Integer>> boxes, int emptyBoxes, int emptyBundles) {
    private static final int MAX_DEPTH = 8;

    static Set<Integer> parseLocks(String text) {
        var locked = new HashSet<Integer>();
        for (String token : text.split("[,，\\s]+")) {
            if (!token.matches("[0-9]{1,2}(-[0-9]{1,2})?")) continue;
            String[] range = token.split("-");
            int start = Integer.parseInt(range[0]);
            int end = Integer.parseInt(range[range.length - 1]);
            if (start < 1 || end > Inventory.INVENTORY_SIZE) continue;
            for (int i = start; i <= end; i++) locked.add(i-1);
        }
        return Set.copyOf(locked);
    }

    static Backpack read(Container bag, Catalog catalog, Set<Integer> locked, boolean countBoxes,
                         Container ender, Set<String> upcoming) {
        int emptySlots = 0;
        int emptyBoxes = 0;
        int emptyBundles = 0;
        var loose = new ArrayList<Planner.Pile>();
        var packed = new HashMap<String, Integer>();
        var boxes = new HashMap<Integer, Map<String, Integer>>();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (locked.contains(slot)) continue;
            var stack = bag.getItem(slot);
            if (stack.isEmpty()) {
                emptySlots++;
                continue;
            }
            if (portable(stack.getItem())) {
                if (!countBoxes) continue;
                var inside = new HashMap<String, Integer>();
                boolean materialsOnly = count(stack, catalog, inside, 0, 1);
                if (!inside.isEmpty()) {
                    // 仅当容器内全是本投影的建材，且余下各层都用不到时，才考虑整盒存回。
                    if (materialsOnly && Collections.disjoint(inside.keySet(), upcoming)) {
                        loose.add(Planner.loose(slot, catalog.add(stack), stack.getCount()));
                        continue;
                    }
                    boxes.put(slot, inside);
                    inside.forEach((id, n) -> packed.merge(id, n, Integer::sum));
                    continue;
                }
                if (stack.getItem() instanceof BundleItem) {
                    var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
                    if (bundle == null || bundle.isEmpty()) emptyBundles++;
                    continue;
                }
                var contents = stack.get(DataComponents.CONTAINER);
                if (contents != null && contents.nonEmptyItems().iterator().hasNext()) continue;
                if (catalog.match(stack) == null) {
                    emptyBoxes++;
                    continue;
                }
            }
            String id = catalog.match(stack);
            // 只有投影用到的物品能成为存回候选。私人改名品、工具和补给保留原位。
            if (id != null && movable(stack)) {
                loose.add(Planner.loose(slot, id, stack.getCount()));
            }
        }
        if (ender != null) {
            for (int i = 0; i < ender.getContainerSize(); i++) {
                var stack = ender.getItem(i);
                if (!portable(stack.getItem()) || countBoxes) count(stack, catalog, packed, 0, 1);
            }
        }
        return new Backpack(emptySlots + loose.size(), List.copyOf(loose), Map.copyOf(packed), Map.copyOf(boxes),
                emptyBoxes, emptyBundles);
    }

    int boxSpace() {
        return emptyBoxes * ShulkerBoxBlockEntity.CONTAINER_SIZE;
    }

    private static boolean portable(Item item) {
        return item instanceof BundleItem || item instanceof BlockItem block && block.getBlock() instanceof ShulkerBoxBlock;
    }

    private static boolean movable(ItemStack stack) {
        return stack.getCustomName() == null && !stack.isDamageableItem() && !stack.has(DataComponents.FOOD);
    }

    private static Iterable<ItemStackTemplate> contents(ItemStack stack) {
        if (stack.getItem() instanceof BundleItem) {
            var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            return bundle == null ? List.of() : bundle.items();
        }
        var box = stack.get(DataComponents.CONTAINER);
        return box == null ? List.of() : box.nonEmptyItems();
    }

    static boolean containsAny(ItemStack stack, Catalog catalog, Set<String> wanted) {
        return containsAny(stack, catalog, wanted, 0);
    }

    private static boolean containsAny(ItemStack stack, Catalog catalog, Set<String> wanted, int depth) {
        if (depth >= MAX_DEPTH || !portable(stack.getItem())) return false;
        for (var item : contents(stack)) {
            if (portable(item.item().value())) {
                if (containsAny(item.create(), catalog, wanted, depth + 1)) return true;
            } else {
                String id = catalog.match(item);
                if (id != null && wanted.contains(id)) return true;
            }
        }
        return false;
    }

    private static boolean count(ItemStack stack, Catalog catalog, Map<String, Integer> result, int depth, int scale) {
        if (stack.isEmpty() || depth > MAX_DEPTH) return false;
        int count = scale * stack.getCount();
        boolean safe = movable(stack);
        if (portable(stack.getItem())) {
            for (var item : contents(stack)) safe &= count(item.create(), catalog, result, depth + 1, count);
        } else {
            String id = catalog.match(stack);
            if (id == null) return false;
            result.merge(id, count, Integer::sum);
        }
        return safe;
    }
}
