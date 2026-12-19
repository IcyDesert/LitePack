package dev.litepack.plan;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.litepack.plan.Planner.*;

public final class Progress {
    private Progress() {}

    public static Batch update(Batch batch, List<Layer> previous, List<Layer> current) {
        Map<String, Integer> need = new HashMap<>();
        int start = batch.start();
        for (Layer layer : current) {
            if (!batch.includes(layer.at()) || layer.items().isEmpty()) continue;
            if (need.isEmpty()) start = layer.at();
            layer.items().forEach((id, n) -> need.merge(id, n, Integer::sum));
        }
        if (batch.partial()) {
            // 本层分批时只扣除本趟实际放掉的数量，否则每次扫描都会重新要求带满背包。
            Map<String, Integer> prior = previous.stream().filter(l -> l.at() == batch.start())
                    .findFirst().map(Layer::items).orElse(Map.of());
            need.keySet().retainAll(batch.need().keySet());
            need.replaceAll((id, n) -> Math.min(n, batch.need().get(id) + n - prior.getOrDefault(id, 0)));
            need.values().removeIf(n -> n <= 0);
        }
        return new Batch(start, batch.end(), batch.partial(), need);
    }
}
