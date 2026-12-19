package dev.litepack.plan;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.litepack.plan.Planner.*;

public final class PlannerTest {
    private static final Planner planner = new Planner(Map.of("sign", 16, "bed", 1));

    public static void main(String[] args) {
        skipsFinishedLayers();
        keepsHoppers();
        usesSpareSpace();
        splitsOneLayerByDemand();
        countsActualStackLimits();
        forgetsOnlyAnExtraStack();
        evictsLatestUseFirst();
        mergesFragments();
        handlesNoRoom();
        realFactory();
        subtractsBagsOnlyOnce();
        reportsPackingAlternative();
        updatesWithoutMovingTarget();
        supportsOneMoreBox();
        mixedInventoryChanges();
        ProgressTest.check();
        mergeOverflow();
        reserveNextUse();
        randomizedBags();
        System.out.println("配包测试通过");
    }

    private static void skipsFinishedLayers() {
        List<Layer> layers = List.of(new Layer(77, Map.of()), new Layer(76, Map.of("iron", 20)),
                new Layer(75, Map.of("iron", 44)), new Layer(74, Map.of("iron", 1)));
        Batch batch = planner.choose(layers, 1, List.of());
        equal(76, batch.start());
        equal(75, batch.end());
        equal(Map.of("iron", 64), batch.need());
        equal(false, batch.partial());
        equal(true, planner.choose(List.of(new Layer(5, Map.of())), 3, List.of()).need().isEmpty());
    }

    private static void keepsHoppers() {
        List<Layer> layers = List.of(new Layer(5, Map.of("iron", 73)),
                new Layer(6, Map.of("hopper", 7)), new Layer(7, Map.of("chest", 4)));
        List<Pile> held = List.of(loose(0, "hopper", 44), loose(3, "lever", 61));
        Batch batch = planner.choose(layers, 3, held);
        equal(6, batch.end());
        Advice advice = planner.advise(layers, batch, 3, held);
        equal(Set.of(3), advice.store());
        equal(Set.of(0), advice.keep());
        equal(Map.of("iron", 73), advice.take());
        equal(3, advice.slots());
        equal(0, advice.shortage());
    }

    private static void usesSpareSpace() {
        List<Layer> layers = List.of(new Layer(5, Map.of("glass", 48)));
        List<Pile> held = List.of(loose(0, "glass", 32), loose(2, "lever", 61));
        Advice advice = planner.advise(layers, planner.choose(layers, 2, held), 2, held);
        equal(Set.of(), advice.store());
        equal(Map.of("glass", 16), advice.take());
        equal(2, advice.slots());
    }

    private static void splitsOneLayerByDemand() {
        var layers = List.of(new Layer(1, Map.of("tuff", 1046, "grass", 660, "dirt", 36, "cut", 6)));
        Batch first = planner.choose(layers, 23, List.of());
        equal(true, first.partial());
        equal(Map.of("tuff", 896, "grass", 576), first.need());
        var uneven = List.of(new Layer(1, Map.of("stone", 65, "glass", 63)));
        equal(Map.of("stone", 64, "glass", 63), planner.choose(uneven, 2, List.of()).need());
    }

    private static void countsActualStackLimits() {
        var layers = List.of(new Layer(1, Map.of("bed", 2, "sign", 17, "stone", 20)));
        equal(Map.of("stone", 20, "sign", 16), planner.choose(layers, 2, List.of()).need());
        equal(false, planner.choose(layers, 5, List.of()).partial());
        equal(true, planner.choose(layers, 4, List.of()).partial());
    }

    private static void forgetsOnlyAnExtraStack() {
        var layers = List.of(new Layer(5, Map.of("hopper", 7, "glass", 128)));
        var held = List.of(loose(1, "hopper", 64), loose(2, "hopper", 12), loose(3, "stone", 45));
        Advice advice = planner.advise(layers, planner.choose(layers, 3, held), 3, held);
        equal(Set.of(2, 3), advice.store());
        equal(Set.of(1), advice.keep());
        equal(Map.of("glass", 128), advice.take());
    }

    private static void evictsLatestUseFirst() {
        var layers = List.of(new Layer(1, Map.of("brick", 64)), new Layer(2, Map.of("iron", 150)),
                new Layer(3, Map.of("gold", 2)));
        var held = List.of(loose(8, "iron", 64), loose(2, "gold", 64));
        equal(Set.of(2), planner.advise(layers, planner.choose(layers, 2, held), 2, held).store());
    }

    private static void mergesFragments() {
        var layers = List.of(new Layer(1, Map.of("glass", 50, "red", 10)));
        var held = List.of(loose(8, "glass", 30), loose(3, "glass", 20));
        var advice = planner.advise(layers, planner.choose(layers, 2, held), 2, held);
        equal(Set.of(), advice.store());
        equal(Set.of(3), advice.merge());
        equal(Map.of("red", 10), advice.take());
        equal(0, advice.shortage());
    }

    private static void handlesNoRoom() {
        var layers = List.of(new Layer(1, Map.of("glass", 1)));
        var empty = planner.choose(layers, 0, List.of());
        equal(true, empty.partial());
        equal(Map.of(), empty.need());
        var previous = planner.choose(layers, 1, List.of());
        equal(1, planner.advise(layers, previous, 0, List.of()).shortage());
    }

    private static void realFactory() {
        // 熔炉工厂投影，第 4 层按整组备料后的余量和随后两层的需求。
        String[] items = {"wall","trapdoor","log","stairs","pane","brickWall","chest","blackstone",
                "poweredRail","rail","redstone","ladder","deepWall","bulb","granite","gStairs",
                "slab","hopper","anvil","lever"};
        int[] left = {22,48,30,36,28,54,0,46,0,0,0,60,62,0,62,60,62,44,0,61};
        var held = new ArrayList<Pile>();
        for (int i = 0; i < left.length; i++) {
            if (left[i] > 0) held.add(loose(i, items[i], left[i]));
        }
        var layers = List.of(layer(5,items,42,14,34,28,36,10,6,6,73,9,8,4,2,2,4,6,2,0,0,0),
                layer(6,items,42,12,34,20,34,10,0,0,0,0,0,4,0,0,8,6,10,7,2,0),
                new Layer(7, Map.of("trapdoor", 252)));
        var batch = planner.choose(layers, 23, held);
        equal(6, batch.end());
        var a = planner.advise(layers, batch, 23, held);
        equal(Set.of(19), a.store());
        equal(true, a.keep().contains(17));
        equal(23, a.slots());
        equal(Map.of("wall",62, "stairs",12, "pane",42, "log",38, "chest",6, "bulb",2,
                "redstone",8, "anvil",2, "poweredRail",73, "rail",9), a.take());
        equal(Set.of(), planner.advise(layers, batch, 24, held).store());
    }

    private static Layer layer(int y, String[] names, int... counts) {
        Map<String,Integer> result = new java.util.HashMap<>();
        for (int i=0; i<counts.length; i++) if (counts[i]>0) result.put(names[i],counts[i]);
        return new Layer(y, result);
    }

    private static void subtractsBagsOnlyOnce() {
        var packed = new Planner(Map.of(), Map.of("hopper", 44, "lever", 61));
        var layers = List.of(new Layer(5, Map.of("stone", 64)), new Layer(6, Map.of("hopper", 7)),
                new Layer(7, Map.of("hopper", 38)));
        var batch = packed.choose(layers, 1, List.of());
        equal(6, batch.end());
        equal(Map.of("stone",64, "hopper",7), batch.need());
        equal(Map.of("stone",64), packed.advise(layers, batch, 1, List.of()).take());
        var all = packed.choose(layers, 2, List.of());
        equal(Map.of("stone",64, "hopper",1), packed.advise(layers, all, 2, List.of()).take());
        var onlyBag = packed.choose(List.of(new Layer(2, Map.of("hopper", 7))), 0, List.of());
        equal(false, onlyBag.partial());
        equal(Map.of("hopper", 7), onlyBag.need());
    }

    private static void reportsPackingAlternative() {
        var many = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < 22; i++) many.put("main"+i, 64);
        for (int i = 0; i < 12; i++) many.put("part"+i, 1);
        var layer = new Layer(8, many);
        var hint = packRemainder(layer, planner.choose(List.of(layer), 22, List.of()));
        equal(12, hint.size());
        equal(12, hint.values().stream().mapToInt(Integer::intValue).sum());
        equal(true, planner.fitsBundle(hint));
        equal(false, planner.fitsBundle(Map.of("bed",1,"stone",1)));
        equal(false, planner.fitsBundle(Map.of("sign", 17)));
        equal(true, planner.fitsBundle(Map.of("sign", 13, "hopper", 12)));
    }

    private static void updatesWithoutMovingTarget() {
        var layers = List.of(new Layer(3, Map.of("stone", 80, "hopper", 7)));
        var batch = planner.choose(layers, 2, List.of());
        equal(Map.of("stone",80), batch.need());
        var packed = new Planner(Map.of(), Map.of("stone", 41));
        var held = List.of(loose(4, "stone", 30));
        equal(Map.of("stone",9),packed.advise(layers,batch,2,held).take());
        equal(Map.of("stone",80), batch.need());
    }

    private static void supportsOneMoreBox() {
        var layers = List.of(new Layer(1, Map.of("chest",6, "rail",9, "red",8, "stone",100)));
        var packed = new Planner(Map.of(), Map.of("chest",6, "rail",9, "red",8));
        equal(true, planner.choose(layers,3,List.of()).partial());
        equal(false, packed.choose(layers,2,List.of()).partial());
        var partial = packed.choose(layers,1,List.of());
        equal(Map.of("chest",6, "rail",9, "red",8, "stone",64), partial.need());
    }

    private static void mixedInventoryChanges() {
        var layers = List.of(new Layer(7, Map.of("glass", 100, "iron", 100)));
        var held = List.of(loose(1,"glass",64),loose(8,"iron",36));
        var packed = new Planner(Map.of(), Map.of("iron",64));
        var b = packed.choose(layers,3,held);
        equal(Map.of("glass",36), packed.advise(layers,b,3,held).take());
        equal(Set.of(1,8), packed.advise(layers,b,3,held).keep());
    }

    private static void mergeOverflow() {
        var layers = List.of(new Layer(7, Map.of("stone",60, "glass",12)));
        var held = List.of(loose(1,"stone",40), loose(2,"stone",40));
        var advice = planner.advise(layers, planner.choose(layers,2,held),2,held);
        equal(Set.of(1), advice.store());
        equal(Set.of(1), advice.merge());
        equal(16, advice.deposits().get(1));
        equal(Map.of("glass",12), advice.take());
    }

    private static void reserveNextUse() {
        var layers = List.of(new Layer(1, Map.of("glass",64)), new Layer(2, Map.of("stone",128)));
        var held = List.of(loose(1,"stone",40),loose(2,"stone",21));
        var advice = planner.advise(layers,planner.choose(layers,2,held),2,held);
        equal(Set.of(1), advice.keep());
        equal(Set.of(2), advice.merge());
        equal(Set.of(), advice.store());
    }

    private static void randomizedBags() {
        var random = new java.util.Random(701);
        String[] names = {"glass","stone","bed","sign","log","wood","hopper"};
        for (int t=0; t<2500; t++) {
            int cap = 1 + random.nextInt(36);
            var held = new ArrayList<Pile>();
            var packed = new java.util.HashMap<String,Integer>();
            var have = new java.util.HashMap<String,Integer>();
            var need = new java.util.HashMap<String,Integer>();
            for (String id : names) {
                if (random.nextBoolean()) packed.put(id, random.nextInt(80));
                if (random.nextBoolean()) need.put(id, 1+random.nextInt(160));
            }
            for (int j=0; j<cap; j++) {
                if (random.nextInt(5)==0) continue;
                String id = names[random.nextInt(names.length)];
                int n = random.nextInt(maxStack(id))+1;
                held.add(loose(j,id,n));
                have.merge(id,n,Integer::sum);
            }
            var layers = List.of(new Layer(6, need), new Layer(7, Map.of("glass",32,"stone",72)));
            var test = new Planner(Map.of("sign",16,"bed",1),packed);
            var batch = test.choose(layers,cap,held);
            var advice = test.advise(layers,batch,cap,held);
            var count = new java.util.HashMap<String,Integer>();
            for (var pile : held) {
                int removed = advice.deposits().getOrDefault(pile.slot(),0);
                if (removed < 0 || removed > pile.count()) throw new AssertionError(advice);
                have.merge(pile.item(),-removed,Integer::sum);
                if (removed < pile.count() && !advice.merge().contains(pile.slot())) {
                    count.merge(pile.item(),1,Integer::sum);
                }
            }
            int used = 0;
            for (String id : names) {
                int remaining = have.getOrDefault(id,0);
                int slots = count.getOrDefault(id,0);
                if (remaining > slots * maxStack(id)) throw new AssertionError(held + " " + advice);
                int target = batch.need().getOrDefault(id,0);
                int take = Math.max(0, target-remaining-packed.getOrDefault(id,0));
                equal(take, advice.take().getOrDefault(id,0));
                used += Math.max(slots, (remaining+take+maxStack(id)-1)/maxStack(id));
            }
            equal(used,advice.slots());
            if (used>cap) throw new AssertionError(advice);
            equal(0,advice.shortage());
            java.util.Collections.reverse(held);
            equal(batch, test.choose(layers,cap,held));
            equal(advice, test.advise(layers,batch,cap,held));
        }
    }

    private static int maxStack(String id) {
        return switch(id) {
            case "bed" -> 1;
            case "sign" -> 16;
            default -> 64;
        };
    }

    static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("预期 " + expected + "，实际 " + actual);
    }
}
