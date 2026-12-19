package dev.litepack;

import dev.litepack.plan.Planner.Layer;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.List;
import java.util.Map;

final class SurveyTest {
    static void check() {
        // 预留七种方块状态，避开离线测试中依赖客户端世界注册表的调色板扩容。
        var data = new LitematicaBlockStateContainer(3, 2, 1, 3, null);
        var slab = Blocks.STONE_SLAB.defaultBlockState();
        data.set(0,0,0,Blocks.HOPPER.defaultBlockState());
        data.set(1,0,0,slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE));
        data.set(2,0,0,Blocks.OAK_DOOR.defaultBlockState());
        data.set(0,1,0,Blocks.GLASS.defaultBlockState());
        data.set(1,1,0,slab.setValue(BlockStateProperties.WATERLOGGED, true));
        data.set(2,1,0,Blocks.OAK_DOOR.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));

        var a = Survey.Region.create(data, new BlockPos(-3,2,1), new BlockPos(10,70,20),
                Mirror.FRONT_BACK, Rotation.CLOCKWISE_90, Mirror.NONE, Rotation.NONE);
        assert a.world(0,0,0).equals(new BlockPos(10,70,22));
        assert a.world(2,1,0).equals(new BlockPos(10,71,20));
        var memory = new Survey.Memory();
        var scan = new Survey(List.of(a,a), new Survey.Order(Axis.Y, 70, false), new BlockPos(11,70,20), memory);
        var world = Map.of(new BlockPos(10,70,22), Blocks.HOPPER.defaultBlockState(),
                new BlockPos(10,70,21), slab, new BlockPos(10,71,21), slab);
        int steps = 0;
        while (!scan.advance(p -> world.getOrDefault(p, Blocks.AIR.defaultBlockState()), 2)) {
            if (++steps > 12) throw new AssertionError();
        }
        assert steps >= 5;
        var res = scan.finish();
        assert res.layers().equals(List.of(
                new Layer(70,Map.of("minecraft:stone_slab",1,"minecraft:oak_door",1)),
                new Layer(71,Map.of("minecraft:glass",1,"minecraft:water_bucket",1)))) : res.layers();
        assert !res.estimated();
        assert res.catalog().limits().containsKey("minecraft:hopper");
        var away = new Survey(List.of(a), new Survey.Order(Axis.Y, 70, false), BlockPos.ZERO, memory);
        assert away.advance(p -> null,6);
        var cached = away.finish();
        assert cached.estimated();
        assert cached.layers().equals(res.layers()) : cached.layers();
        var changed = new Survey(List.of(a), new Survey.Order(Axis.Y, 70, false), BlockPos.ZERO, memory);
        assert changed.advance(p -> Blocks.AIR.defaultBlockState(),6);
        var again = new Survey(List.of(a), new Survey.Order(Axis.Y, 70, false), BlockPos.ZERO, memory);
        assert again.advance(p -> null,6);
        assert again.finish().layers().equals(changed.finish().layers());
        assert again.finish().layers().getFirst().items().get("minecraft:hopper") == 1;
        var other = new Survey(List.of(a), new Survey.Order(Axis.Z,21,true), BlockPos.ZERO);
        assert other.advance(p -> null, 4);
        var last = new Survey(List.of(a), new Survey.Order(Axis.Y, 71, false), BlockPos.ZERO);
        assert last.advance(p -> null, 3);
        assert last.finish().layers().size() == 1;
        for (var main : Rotation.values()) {
            for (var mirror : Mirror.values()) {
                for (var local : Rotation.values()) {
                    var r = Survey.Region.create(data, new BlockPos(-3,-2,-1), new BlockPos(-9,-3,9),
                            mirror, main, Mirror.LEFT_RIGHT, local);
                    for (var axis : Axis.values()) {
                        for (boolean down : List.of(false, true)) {
                            int center = r.world(1,0,0).get(axis);
                            for (int start = center - 3; start <= center + 3; start++) {
                                var order = new Survey.Order(axis,start,down);
                                var clipped = new Survey(List.of(r),order,BlockPos.ZERO);
                                var wanted = new java.util.HashSet<BlockPos>();
                                for (int x=0;x<3;x++) for (int y=0;y<2;y++) {
                                    var p = r.world(x,y,0);
                                    if (down ? p.get(axis) <= start : p.get(axis) >= start) wanted.add(p);
                                }
                                var seen = new java.util.HashSet<BlockPos>();
                                assert clipped.advance(p -> {
                                    seen.add(p.immutable());
                                    return Blocks.AIR.defaultBlockState();
                                },wanted.size());
                                assert wanted.equals(seen) : order;
                                assert clipped.percent()==100;
                            }
                        }
                    }
                }
            }
        }
        var forecast = other.finish();
        assert forecast.estimated();
        assert forecast.layers().getFirst().at()==21;
        assert forecast.layers().getFirst().items().get("minecraft:stone_slab")==3;
        assert forecast.layers().getLast().at()==20;
        System.out.println("投影坐标、分层、重叠区域与方块用量测试通过");
    }
}
