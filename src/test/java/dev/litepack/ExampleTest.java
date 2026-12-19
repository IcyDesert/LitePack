package dev.litepack;

import dev.litepack.plan.Planner;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ExampleTest {
    static void check(Path path) throws IOException {
        var root = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
        assert root.getIntOr("Version", -1) == 7;
        var region = root.getCompoundOrEmpty("Regions").getCompoundOrEmpty("LitePack");
        var size = region.getCompoundOrEmpty("Size");
        var dims = new BlockPos(size.getIntOr("x",0),size.getIntOr("y",0),size.getIntOr("z",0));
        var palette = region.getListOrEmpty("BlockStatePalette");
        int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
        var container = new LitematicaBlockStateContainer(dims, bits, region.getLongArray("BlockStates").orElseThrow());
        for (int i=0; i<palette.size(); i++) {
            var tag = palette.getCompoundOrEmpty(i);
            tag.putString("id", tag.getStringOr("Name", ""));
            tag.put("properties", tag.getCompoundOrEmpty("Properties"));
            var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, tag);
            int id = container.getPalette().idFor(state);
            assert id == i;
        }
        var r = Survey.Region.create(container,dims,BlockPos.ZERO, Mirror.NONE, Rotation.NONE,Mirror.NONE,Rotation.NONE);
        var scan = new Survey(List.of(r), Projection.order(fi.dy.masa.malilib.util.LayerMode.ALL,
                Axis.Y,0,2,false,true), BlockPos.ZERO);
        while (!scan.advance(p -> Blocks.AIR.defaultBlockState(), 32)) {}
        var result = scan.finish();
        assert result.layers().equals(List.of(new Planner.Layer(1,Map.of("minecraft:stone",73)),
                new Planner.Layer(2,Map.of("minecraft:hopper",7)))) : result.layers();
        var bag = new SimpleContainer(36);
        bag.setItem(0,new ItemStack(Items.HOPPER,44));
        bag.setItem(1,new ItemStack(Items.LEVER,61));
        var locks = Backpack.parseLocks("4-36");
        assert locks.size()==33;
        assert Backpack.parseLocks("1, 2-4，3,000,8-4,37,?,36").equals(Set.of(0,1,2,3,35));
        var pack = Backpack.read(bag,result.catalog(),locks,true,null,result.firstUse().keySet());
        var planner = new Planner(result.catalog().limits());
        var batch = planner.choose(result.layers(),pack.capacity(),pack.loose());
        var guide = Guide.create(result, pack, batch, planner);
        assert guide.slots().get(0)==Guide.Kind.KEEP;
        assert guide.slots().get(1)==Guide.Kind.STORE;
        assert guide.firstLayer("minecraft:hopper")==2;
        assert guide.advice().take().equals(Map.of("minecraft:stone",73));
        bag.setItem(1, new ItemStack(Items.STONE,64));
        pack = Backpack.read(bag,result.catalog(),locks,true,null,result.firstUse().keySet());
        assert Guide.create(result, pack, batch, planner).advice().take().equals(Map.of("minecraft:stone",9));
        bag.setItem(2,new ItemStack(Items.STONE,9));
        pack = Backpack.read(bag,result.catalog(),locks,true,null,result.firstUse().keySet());
        assert Guide.create(result, pack, batch, planner).ready();
        System.out.println("示例投影和三格配包流程测试通过");
    }
}
