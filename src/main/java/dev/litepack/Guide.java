package dev.litepack;

import dev.litepack.plan.Planner;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

record Guide(Catalog catalog, Planner.Batch batch, Planner.Advice advice, int capacity,
             List<Row> rows, Map<Integer, Kind> slots, Kind hint, Set<String> extras,
             Map<String, Integer> firstUse) {
    enum Kind {
        STORE(0xFFFF8B82), MERGE(0xFF9ECBFF), TAKE(0xFFFFD479), KEEP(0xFF7CE8BA),
        BOX(0xFFC8ADFF), BUNDLE(0xFFC8ADFF), PACKED(0xFF83DCCF), LOCK(0xFFB7C1D1);

        final int color;
        Kind(int color) {
            this.color = color;
        }
    }

    record Row(Kind kind, String item, int count) {}

    static Guide create(Survey.Result survey, Backpack pack, Planner.Batch batch, Planner planner) {
        Catalog catalog = survey.catalog();
        var advice = planner.advise(survey.layers(), batch, pack.capacity(), pack.loose());
        var slots = new HashMap<Integer, Kind>();
        var store = new HashMap<String, Integer>();
        var keep = new HashMap<String, Integer>();
        var merge = new HashMap<String, Integer>();
        for (var pile : pack.loose()) {
            if (advice.store().contains(pile.slot())) {
                slots.put(pile.slot(), Kind.STORE);
                store.merge(pile.item(), advice.deposits().get(pile.slot()), Integer::sum);
            }
            if (advice.merge().contains(pile.slot())) {
                slots.putIfAbsent(pile.slot(), Kind.MERGE);
                merge.merge(pile.item(), pile.count() - advice.deposits().getOrDefault(pile.slot(), 0), Integer::sum);
            } else if (advice.keep().contains(pile.slot())) {
                slots.put(pile.slot(), Kind.KEEP);
                keep.merge(pile.item(), pile.count(), Integer::sum);
            }
        }
        pack.boxes().forEach((slot, contents) -> {
            if (!Collections.disjoint(contents.keySet(), batch.need().keySet())) slots.put(slot, Kind.KEEP);
        });
        var rows = new ArrayList<Row>();
        append(rows, Kind.STORE, store);
        append(rows, Kind.MERGE, merge);
        append(rows, Kind.TAKE, advice.take());
        Kind hint = null;
        Set<String> extras = Set.of();
        if (batch.partial() && (pack.emptyBoxes() > 0 || pack.emptyBundles() > 0)) {
            var remainder = survey.layers().stream().filter(layer -> layer.at() == batch.start())
                    .findFirst().map(layer -> Planner.packRemainder(layer, batch)).orElse(Map.of());
            if (!remainder.isEmpty() && remainder.keySet().stream()
                    .allMatch(id -> catalog.sample(id).getItem().canFitInsideContainerItems())) {
                if (pack.emptyBundles() > 0 && planner.fitsBundle(remainder)) hint = Kind.BUNDLE;
                else if (planner.slots(remainder) <= pack.boxSpace()) hint = Kind.BOX;
                if (hint != null) {
                    extras = Set.copyOf(remainder.keySet());
                    append(rows, hint, remainder);
                }
            }
        }
        append(rows, Kind.KEEP, keep);
        var packed = new HashMap<String, Integer>();
        batch.need().forEach((id, n) -> {
            int inside = Math.min(n, pack.packed().getOrDefault(id, 0));
            if (inside > 0) packed.put(id, inside);
        });
        append(rows, Kind.PACKED, packed);
        return new Guide(catalog, batch, advice, pack.capacity(), List.copyOf(rows), Map.copyOf(slots),
                hint, extras, survey.firstUse());
    }

    int firstLayer(String item) {
        return firstUse.getOrDefault(item, batch.start());
    }

    private static void append(List<Row> rows, Kind kind, Map<String, Integer> counts) {
        counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> rows.add(new Row(kind, e.getKey(), e.getValue())));
    }

    Kind source(ItemStack stack, boolean countBoxes) {
        if (stack.isEmpty() || advice.take().isEmpty() && hint == null) return null;
        if (!advice.take().isEmpty() && countBoxes &&
                Backpack.containsAny(stack, catalog, advice.take().keySet())) return Kind.TAKE;
        String id = catalog.match(stack);
        if (id == null) return null;
        if (advice.take().containsKey(id)) return Kind.TAKE;
        return extras.contains(id) ? hint : null;
    }

    boolean canMark(Survey.Marker marker) {
        return batch.includes(marker.layer()) &&
                batch.need().getOrDefault(marker.item(), 0) > advice.take().getOrDefault(marker.item(), 0);
    }

    boolean ready() {
        return advice.take().isEmpty() && advice.store().isEmpty() && advice.merge().isEmpty()
                && advice.shortage() == 0 && !batch.need().isEmpty();
    }
}
