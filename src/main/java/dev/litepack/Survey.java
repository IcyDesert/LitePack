package dev.litepack;

import dev.litepack.plan.Planner.Layer;
import fi.dy.masa.litematica.materials.MaterialCache;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.litematica.util.PositionUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.SectionPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

final class Survey {
    record Order(Axis axis, int start, boolean descending) {}

    record Region(LitematicaBlockStateContainer data, BlockPos corner, BlockPos dx, BlockPos dz) {
        static Region create(LitematicaBlockStateContainer data, BlockPos size, BlockPos anchor,
                             Mirror mirror, Rotation rotation, Mirror localMirror, Rotation localRotation) {
            // 负尺寸子区的原点是末端。投影文件始终从最小坐标开始存储。
            var offset = new BlockPos(Math.min(0, size.getX()+1), Math.min(0, size.getY()+1),
                    Math.min(0, size.getZ()+1));
            Function<BlockPos, BlockPos> transform = p -> PositionUtils.getTransformedBlockPos(
                    PositionUtils.getTransformedBlockPos(p, mirror, rotation), localMirror, localRotation);
            return new Region(data, anchor.offset(transform.apply(offset)),
                    transform.apply(new BlockPos(1,0,0)), transform.apply(new BlockPos(0,0,1)));
        }

        BlockPos world(int x, int y, int z) {
            return world(new BlockPos.MutableBlockPos(), x, y, z).immutable();
        }

        BlockPos.MutableBlockPos world(BlockPos.MutableBlockPos pos, int x, int y, int z) {
            return pos.setWithOffset(corner, x * dx.getX() + z * dz.getX(), y, x * dx.getZ() + z * dz.getZ());
        }

        Span clip(Order order) {
            // 投影轴经过两次旋转和镜像后，沿着文件中的某一轴正向或反向递增。
            Axis a = order.axis();
            boolean x = dx.get(a) != 0;
            boolean z = dz.get(a) != 0;
            int sign = x ? dx.get(a) : z ? dz.get(a) : 1;
            int cut = sign * (order.start() - corner.get(a));
            var size = data.getSize();
            int length = x ? size.getX() : z ? size.getZ() : size.getY();
            boolean from = order.descending() == (sign < 0);
            int first = from ? Math.clamp(cut, 0, length) : 0;
            int count = from ? length - first : Math.clamp(cut + 1, 0, length);
            return new Span(this, x ? first : 0, a == Axis.Y ? first : 0, z ? first : 0,
                    x ? count : size.getX(), a == Axis.Y ? count : size.getY(), z ? count : size.getZ());
        }
    }

    private record Span(Region region, int x0, int y0, int z0, int w, int h, int d) {
        long volume() {
            return (long) w * h * d;
        }

        AABB bounds() {
            return AABB.encapsulatingFullBlocks(region.world(x0, y0, z0),
                    region.world(x0 + w - 1, y0 + h - 1, z0 + d - 1));
        }
    }

    record Marker(BlockPos pos, int layer, String item) {}
    record Result(Catalog catalog, List<Layer> layers, boolean estimated, List<Marker> markers,
                  Map<String, Integer> firstUse) {
        Result(Catalog catalog, List<Layer> layers, boolean estimated, List<Marker> markers) {
            this(catalog, layers, estimated, markers, index(layers));
        }

        private static Map<String, Integer> index(List<Layer> layers) {
            var first = new HashMap<String, Integer>();
            for (var layer : layers) {
                for (String id : layer.items().keySet()) first.putIfAbsent(id, layer.at());
            }
            return Map.copyOf(first);
        }
    }

    private static final class Positions {
        private final Long2ObjectOpenHashMap<BitSet> sections = new Long2ObjectOpenHashMap<>();

        boolean add(BlockPos pos) {
            BitSet section = sections.computeIfAbsent(SectionPos.asLong(pos),
                    key -> new BitSet(SectionPos.SECTION_BLOCK_COUNT));
            int index = SectionPos.sectionRelativePos(pos);
            if (section.get(index)) return false;
            section.set(index);
            return true;
        }

        boolean contains(BlockPos pos) {
            BitSet section = sections.get(SectionPos.asLong(pos));
            return section != null && section.get(SectionPos.sectionRelativePos(pos));
        }

        void remove(BlockPos pos) {
            BitSet section = sections.get(SectionPos.asLong(pos));
            if (section != null) section.clear(SectionPos.sectionRelativePos(pos));
        }
    }

    // 出门取料后区块可能卸载。已完成位置按区段存一位，部分完工的台阶等单独记状态。
    static final class Memory {
        private final Positions finished = new Positions();
        private final Long2ObjectOpenHashMap<BlockState> partial = new Long2ObjectOpenHashMap<>();

        BlockState resolve(BlockPos pos, BlockState target, BlockState actual,
                           Function<BlockState, Map<String, Integer>> materials) {
            if (actual == null) {
                return finished.contains(pos) ? target : partial.get(pos.asLong());
            }
            boolean same = actual.getBlock() == target.getBlock();
            if (actual == target || same && materials.apply(actual).equals(materials.apply(target))) {
                finished.add(pos);
                if (!partial.isEmpty()) partial.remove(pos.asLong());
                return target;
            }
            finished.remove(pos);
            if (same) partial.put(pos.asLong(), actual);
            else if (!partial.isEmpty()) partial.remove(pos.asLong());
            return actual;
        }
    }

    private final Memory memory;
    private final List<Span> spans;
    private final Order order;
    private final BlockPos player;
    private final Catalog catalog = new Catalog();
    private final Map<BlockState, Map<String, Integer>> costs = new IdentityHashMap<>();
    private final Map<Integer, Object2IntOpenHashMap<String>> remaining;
    private final List<Marker> nearby = new ArrayList<>();
    private final Positions counted;
    private final long volume;
    private int regionIndex;
    private long cursor;
    private long done;
    private boolean estimated;

    Survey(List<Region> regions, Order order, BlockPos player) {
        this(regions, order, player, new Memory());
    }

    Survey(List<Region> regions, Order order, BlockPos player, Memory memory) {
        this.memory = memory;
        this.spans = regions.stream().map(r -> r.clip(order)).filter(s -> s.volume() > 0).toList();
        this.order = order;
        this.player = player;
        this.remaining = new TreeMap<Integer, Object2IntOpenHashMap<String>>(
                order.descending() ? Comparator.reverseOrder() : Comparator.naturalOrder());
        this.counted = overlaps(spans) ? new Positions() : null;
        this.volume = spans.stream().mapToLong(Span::volume).sum();
        for (Region r : regions) {
            var palette = r.data().getPalette();
            for (int i = 0; i < palette.getPaletteSize(); i++) {
                BlockState state = palette.getBlockState(i);
                if (state != null && !state.isAir()) materials(state);
            }
        }
    }

    private static boolean overlaps(List<Span> spans) {
        if (spans.size() < 2) return false;
        var boxes = spans.stream().map(Span::bounds).sorted(Comparator.comparingDouble(b -> b.minX)).toList();
        for (int i = 0; i < boxes.size(); i++) {
            var a = boxes.get(i);
            for (int j = i+1; j < boxes.size() && boxes.get(j).minX < a.maxX; j++) {
                if (a.intersects(boxes.get(j))) return true;
            }
        }
        return false;
    }

    int percent() {
        return volume == 0 ? 100 : (int) (100 * done / volume);
    }

    boolean advance(Function<BlockPos, BlockState> world, int budget) {
        var pos = new BlockPos.MutableBlockPos();
        while (regionIndex < spans.size()) {
            Span span = spans.get(regionIndex);
            Region region = span.region();
            long cells = span.volume();
            while (cursor < cells) {
                if (budget-- <= 0) return false;
                int x = span.x0() + (int) (cursor % span.w());
                long row = cursor++ / span.w();
                int y = span.y0() + (int) (row / span.d());
                int z = span.z0() + (int) (row % span.d());
                done++;
                var state = region.data().get(x, y, z);
                if (state.isAir() || state.getBlock() == Blocks.STRUCTURE_VOID) continue;
                region.world(pos, x, y, z);
                int layer = pos.get(order.axis());
                if (counted != null && !counted.add(pos)) continue;
                var loaded = world.apply(pos);
                if (loaded == null) estimated = true;
                var existing = memory.resolve(pos, state, loaded, this::materials);
                if (existing == state) continue;
                // 朝向、邻接和生长状态的差异交给投影校验器。双台阶等仍需补足差量。
                var placed = existing != null && existing.getBlock() == state.getBlock()
                        ? materials(existing) : Map.<String, Integer>of();
                for (var cost : materials(state).entrySet()) {
                    int missing = cost.getValue() - placed.getOrDefault(cost.getKey(), 0);
                    if (missing <= 0) continue;
                    remaining.computeIfAbsent(layer, k -> new Object2IntOpenHashMap<>())
                            .addTo(cost.getKey(), missing);
                    if (loaded != null && pos.distSqr(player) <= 12*12) {
                        nearby.add(new Marker(pos.immutable(), layer, cost.getKey()));
                    }
                }
            }
            regionIndex++;
            cursor = 0;
        }
        return true;
    }

    private Map<String, Integer> materials(BlockState state) {
        return costs.computeIfAbsent(state, key -> {
            var cache = MaterialCache.getInstance();
            var amounts = new HashMap<String, Integer>();
            if (key.hasProperty(BlockStateProperties.WATERLOGGED) && key.getValue(BlockStateProperties.WATERLOGGED)) {
                amounts.put(catalog.add(new ItemStack(Items.WATER_BUCKET)), 1);
                key = key.setValue(BlockStateProperties.WATERLOGGED, false);
            }
            if (cache.requiresMultipleItems(key)) {
                for (var stack : cache.getItems(key)) add(amounts, stack);
            } else {
                add(amounts, cache.getRequiredBuildItemForState(key));
            }
            return amounts;
        });
    }

    private void add(Map<String, Integer> amounts, ItemStack stack) {
        if (!stack.isEmpty()) amounts.merge(catalog.add(stack), stack.getCount(), Integer::sum);
    }

    Result finish() {
        if (regionIndex < spans.size()) throw new IllegalStateException("投影统计仍在进行");
        var layers = remaining.entrySet().stream().map(e -> new Layer(e.getKey(), e.getValue())).toList();
        nearby.sort(Comparator.comparingDouble(m -> m.pos().distSqr(player)));
        return new Result(catalog, layers, estimated, List.copyOf(nearby));
    }
}
