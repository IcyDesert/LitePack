package dev.litepack.plan;

import java.util.List;
import java.util.Map;

import static dev.litepack.plan.Planner.*;
import static dev.litepack.plan.PlannerTest.equal;

final class ProgressTest {
    static void check() {
        Planner planner = new Planner(Map.of());
        var old = List.of(new Layer(15, Map.of("a", 128, "b", 128)), new Layer(16, Map.of("b", 30)));
        var small = planner.choose(old, 2, List.of());
        equal(Map.of("a", 64, "b", 64), small.need());
        var now = List.of(new Layer(15, Map.of("a", 88, "b", 128)), old.getLast());
        var adjusted = Progress.update(small, old, now);
        equal(Map.of("a", 24, "b", 64), adjusted.need());
        var next = List.of(new Layer(15, Map.of("a", 64, "b", 64)), old.getLast());
        equal(true, Progress.update(adjusted, now, next).need().isEmpty());
        var whole = planner.choose(old, 5, List.of());
        equal(16, whole.end());
        var remaining = Progress.update(whole, old, List.of(old.getLast()));
        equal(16, remaining.start());
        equal(Map.of("b", 30), remaining.need());
        var descending = new Batch(16, 15, false, whole.need());
        equal(15, Progress.update(descending, old.reversed(), List.of(old.getFirst())).start());
        equal(16, Progress.update(whole, old, List.of(old.getFirst(), old.getLast(),
                new Layer(17, Map.of("c",12)))).end());
        equal(Map.of("a", 25, "b", 64), Progress.update(adjusted, now,
                List.of(new Layer(15, Map.of("a",89,"b",128)))).need());
        equal(Map.of("a",24,"b",64), adjusted.need());
        var reopened = List.of(new Layer(15, Map.of("a", 192, "b", 128)), old.getLast());
        var replanned = planner.resume(small, old, reopened, 2, List.of());
        equal(128, replanned.need().values().stream().mapToInt(Integer::intValue).sum());
        equal(15, planner.resume(remaining, List.of(old.getLast()), old, 5, List.of()).start());
        equal(15, planner.resume(small, old, next, 2, List.of()).start());
        equal(Map.of("a",64,"b",64), planner.resume(small,old,next,2,List.of()).need());
    }
}
