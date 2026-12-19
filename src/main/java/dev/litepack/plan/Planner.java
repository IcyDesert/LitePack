package dev.litepack.plan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class Planner {
    public record Layer(int at, Map<String, Integer> items) {
        public Layer {
            items = Map.copyOf(items);
        }
    }

    public record Pile(int slot, String item, int count) {}

    public static Pile loose(int slot, String item, int count) {
        return new Pile(slot, item, count);
    }

    public record Batch(int start, int end, boolean partial, Map<String, Integer> need) {
        public Batch {
            need = Map.copyOf(need);
        }

        public boolean includes(int layer) {
            return layer >= Math.min(start, end) && layer <= Math.max(start, end);
        }
    }

    public record Advice(int slots, int shortage, Map<Integer, Integer> deposits, Set<Integer> keep,
                         Set<Integer> merge, Map<String, Integer> take) {
        public Set<Integer> store() {
            return deposits.keySet();
        }
    }

    private final Map<String, Integer> limits;
    private final Map<String, Integer> packed;

    public Planner(Map<String, Integer> limits) {
        this(limits, Map.of());
    }

    public Planner(Map<String, Integer> limits, Map<String, Integer> packed) {
        this.limits = Map.copyOf(limits);
        this.packed = Map.copyOf(packed);
    }

    private int limit(String id) {
        return limits.getOrDefault(id, 64);
    }

    private int slots(String id, int n) {
        return n <= 0 ? 0 : (n - 1) / limit(id) + 1;
    }

    public int slots(Map<String, Integer> items) {
        int count = 0;
        for (var e : items.entrySet()) count += slots(e.getKey(), e.getValue());
        return count;
    }

    private static Map<String, Integer> subtract(Map<String, Integer> need, Map<String, Integer> available) {
        var result = new HashMap<String, Integer>();
        need.forEach((id, count) -> {
            int left = count - available.getOrDefault(id, 0);
            if (left > 0) result.put(id, left);
        });
        return result;
    }

    // 容量只包含可用于散装建材的格子。随身容器已占格，内容只在累计需求中抵扣一次。
    public Batch choose(List<Layer> layers, int capacity, List<Pile> held) {
        int start = 0, end = 0, used = 0;
        var need = new HashMap<String, Integer>();
        for (Layer layer : layers) {
            if (layer.items().isEmpty()) continue;
            for (var entry : layer.items().entrySet()) {
                String id = entry.getKey();
                int before = need.getOrDefault(id, 0) - packed.getOrDefault(id, 0);
                used += slots(id, before + entry.getValue()) - slots(id, before);
            }
            if (used > capacity) {
                if (!need.isEmpty()) break;
                var loose = subtract(layer.items(), packed);
                var target = subtract(layer.items(), loose);
                portion(loose, capacity, held).forEach((id, n) -> target.merge(id, n, Integer::sum));
                return new Batch(layer.at(), layer.at(), true, target);
            }
            if (need.isEmpty()) start = layer.at();
            end = layer.at();
            layer.items().forEach((id, n) -> need.merge(id, n, Integer::sum));
        }
        return new Batch(start, end, false, need);
    }

    public static Map<String, Integer> packRemainder(Layer layer, Batch batch) {
        return subtract(layer.items(), batch.need());
    }

    public Batch resume(Batch batch, List<Layer> before, List<Layer> now, int capacity, List<Pile> held) {
        var remaining = Progress.update(batch, before, now);
        // 玩家移除已放好的方块时，可能重新出现更早的缺料，或让这一批超出容量。
        if (remaining.need().isEmpty() || now.getFirst().at() != remaining.start()
                || slots(subtract(remaining.need(), packed)) > capacity) {
            return choose(now, capacity, held);
        }
        return remaining;
    }

    public boolean fitsBundle(Map<String, Integer> items) {
        int weight = 0;
        for (var e : items.entrySet()) {
            int limit = limit(e.getKey());
            if (limit > 64 || 64 % limit != 0) return false;
            weight += e.getValue() * (64 / limit);
            if (weight > 64) return false;
        }
        return true;
    }

    private Map<String, Integer> portion(Map<String, Integer> need, int capacity, List<Pile> held) {
        var result = new HashMap<String, Integer>();
        var carrying = new HashSet<String>();
        for (var pile : held) carrying.add(pile.item());
        var ids = need.keySet().stream().sorted().toList();
        for (int slot = 0; slot < capacity; slot++) {
            String best = null;
            int gain = 0;
            double score = 0;
            for (String id : ids) {
                int allocated = result.getOrDefault(id, 0);
                int next = Math.min(need.get(id) - allocated, limit(id));
                if (next <= 0) continue;
                // 同样能装满一格时，按各主材的需求比例配给，减少反复铺同一片地面。
                double weight = (double) need.get(id) / (slots(id, allocated) + 1);
                if (next > gain || next == gain && (weight > score ||
                        weight == score && carrying.contains(id) && !carrying.contains(best))) {
                    best = id;
                    gain = next;
                    score = weight;
                }
            }
            if (best == null) break;
            result.merge(best, gain, Integer::sum);
        }
        return result;
    }

    private record Spare(Pile pile, int nextUse) {}

    public Advice advise(List<Layer> layers, Batch batch, int capacity, List<Pile> held) {
        var groups = new TreeMap<String, List<Pile>>();
        for (Pile pile : held) groups.computeIfAbsent(pile.item(), k -> new ArrayList<>()).add(pile);
        var take = subtract(batch.need(), packed);
        var keep = new HashSet<Integer>();
        var spares = new ArrayList<Spare>();
        int used = slots(take);

        for (var entry : groups.entrySet()) {
            String id = entry.getKey();
            List<Pile> stacks = entry.getValue();
            stacks.sort(Comparator.comparingInt(Pile::count).thenComparingInt(Pile::slot));
            int total = stacks.stream().mapToInt(Pile::count).sum();
            int required = take.getOrDefault(id, 0);
            if (total >= required) take.remove(id);
            else take.put(id, required - total);
            int extra = Math.max(0, stacks.size() - slots(id, required));
            used += extra;
            for (int i = 0; i < stacks.size(); i++) {
                Pile pile = stacks.get(i);
                if (i >= extra) {
                    keep.add(pile.slot());
                    continue;
                }
                int room = (stacks.size() - i - 1) * limit(id);
                int next = total <= room ? Integer.MAX_VALUE : nextUse(layers, id, room);
                spares.add(new Spare(pile, next));
            }
        }
        var store = new HashMap<Integer, Integer>();
        var merge = new HashSet<Integer>();
        var freeing = new HashMap<String, Integer>();
        spares.sort(Comparator.comparingInt(Spare::nextUse).reversed()
                .thenComparingInt(s -> s.pile().count()).thenComparingInt(s -> s.pile().slot()));
        for (Spare spare : spares) {
            if (used > capacity) {
                freeing.merge(spare.pile().item(), 1, Integer::sum);
                used--;
            } else if (spare.nextUse() < Integer.MAX_VALUE) {
                keep.add(spare.pile().slot());
            }
        }
        // 确定同类要腾几格后再决定存回量，避免把已经合并的物品算进下一次可用空间。
        freeing.forEach((id, n) -> {
            var stacks = groups.get(id);
            int total = stacks.stream().mapToInt(Pile::count).sum();
            int room = (stacks.size() - n) * limit(id);
            int required = Math.max(0, batch.need().getOrDefault(id, 0) - packed.getOrDefault(id, 0));
            for (int i = 0; i < n; i++) {
                Pile pile = stacks.get(i);
                int amount = Math.min(pile.count(), Math.max(0, total - room));
                if (amount > 0 && total - pile.count() >= required &&
                        nextUse(layers, id, total - pile.count()) == nextUse(layers, id, total - amount)) {
                    amount = pile.count();
                }
                if (amount > 0) store.put(pile.slot(), amount);
                if (amount < pile.count()) merge.add(pile.slot());
                total -= amount;
            }
        });
        return new Advice(used, Math.max(0, used - capacity), Map.copyOf(store), Set.copyOf(keep),
                Set.copyOf(merge), Map.copyOf(take));
    }

    private int nextUse(List<Layer> layers, String id, int left) {
        left += packed.getOrDefault(id, 0);
        for (int i = 0; i < layers.size(); i++) {
            left -= layers.get(i).items().getOrDefault(id, 0);
            if (left < 0) return i;
        }
        return Integer.MAX_VALUE;
    }
}
