package dev.litepack;

import dev.litepack.plan.Planner;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class InventoryTest {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(VanillaRegistries.createWorldLookup())
                .forEach(components -> components.apply());

        Catalog catalog = new Catalog();
        String hopper = catalog.add(new ItemStack(Items.HOPPER));
        String glass = catalog.add(new ItemStack(Items.GLASS));
        String sign = catalog.add(new ItemStack(Items.OAK_SIGN));
        assert catalog.limits().get(sign) == 16;
        assert catalog.limits().get(catalog.add(new ItemStack(Items.BED.white()))) == 1;

        SimpleContainer bag = new SimpleContainer(41);
        bag.setItem(0, new ItemStack(Items.GLASS, 25));
        bag.setItem(1, new ItemStack(Items.DIAMOND_PICKAXE));
        bag.setItem(2, new ItemStack(Items.HOPPER, 1));
        bag.setItem(3, new ItemStack(Items.GLASS, 1));
        bag.getItem(3).set(DataComponents.CUSTOM_NAME, Component.literal("私人收藏"));
        bag.setItem(4, new ItemStack(Items.COOKED_BEEF, 50));
        bag.setItem(40, new ItemStack(Items.GLASS, 42));

        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new ItemStackTemplate(Items.HOPPER, 4), new ItemStackTemplate(Items.GLASS, 10))));
        ItemStack box = new ItemStack(Items.DYED_SHULKER_BOX.red());
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                List.of(bundle, new ItemStack(Items.HOPPER, 40))));
        bag.setItem(5, box);
        bag.setItem(6, bundle.copy());
        bag.setItem(7, new ItemStack(Items.SHULKER_BOX));
        bag.setItem(8, new ItemStack(Items.BUNDLE));
        var locked = Set.of(2, 10);
        var pack = Backpack.read(bag, catalog, locked, true, null, Set.of(glass, hopper));
        assert pack.capacity() == 27 : pack;
        assert pack.loose().equals(List.of(Planner.loose(0, glass, 25)));
        assert pack.packed().equals(Map.of(hopper,48,glass,20)) : pack.packed();
        assert pack.boxes().keySet().equals(Set.of(5,6));
        assert pack.emptyBoxes() == 1 && pack.emptyBundles() == 1;
        assert Backpack.read(bag, catalog, locked, false, null, Set.of(glass, hopper)).packed().isEmpty();
        assert Backpack.read(bag, catalog, locked, false, null, Set.of(glass, hopper)).capacity() == 27;

        SimpleContainer ender = new SimpleContainer(27);
        ender.setItem(2, new ItemStack(Items.GLASS, 32));
        ender.setItem(5, box.copy());
        var withEnder = Backpack.read(bag, catalog, locked, true, ender, Set.of(glass, hopper));
        assert withEnder.packed().equals(Map.of(hopper,92,glass,62));
        assert withEnder.capacity() == 27;
        assert bag.getItem(0).getCount() == 25;
        assert bag.getItem(5).get(DataComponents.CONTAINER).size() == 2;
        assert bag.getItem(3).getCustomName().getString().equals("私人收藏");
        System.out.println("原版背包、锁定格、潜影盒、收纳袋、末影箱测试通过");
        boxesWithSpareItems();
        SurveyTest.check();
        LayerSelectionTest.check();
        ExampleTest.check(java.nio.file.Path.of(args.length == 0 ? "examples/LitePack.litematic" : args[0]));
        var layers = List.of(new Planner.Layer(2,Map.of(glass, 64, hopper, 7)));
        var job = new Survey.Result(catalog, layers, false, List.of());
        var load = new Planner(catalog.limits(), pack.packed());
        var batch = load.choose(layers, pack.capacity(), pack.loose());
        var guide = Guide.create(job, pack, batch, load);
        assert guide.advice().take().equals(Map.of(glass, 19));
        assert guide.slots().get(0) == Guide.Kind.KEEP;
        assert guide.slots().get(5) == Guide.Kind.KEEP;
        assert guide.slots().get(6) == Guide.Kind.KEEP;
        assert !guide.slots().containsKey(1);
        assert guide.rows().getFirst().equals(new Guide.Row(Guide.Kind.TAKE, glass, 19));
        assert guide.rows().contains(new Guide.Row(Guide.Kind.PACKED,glass,20));
        assert guide.rows().contains(new Guide.Row(Guide.Kind.PACKED,hopper,7));
        assert guide.firstLayer(hopper)==2;
        var source = new ItemStack(Items.GLASS,64);
        assert guide.source(source, true) == Guide.Kind.TAKE;
        assert guide.source(box, true) == Guide.Kind.TAKE;
        assert guide.source(box, false) == null;
        assert guide.source(new ItemStack(Items.HOPPER), true) == null;
        assert guide.source(bag.getItem(3), true) == null;
        var limited = new Backpack(1, List.of(), Map.of(), Map.of(), 0, 1);
        var small = new Planner(catalog.limits());
        var bulk = Guide.create(job, limited, small.choose(layers, 1, List.of()), small);
        assert bulk.hint() == Guide.Kind.BUNDLE;
        assert bulk.rows().contains(new Guide.Row(Guide.Kind.BUNDLE, hopper, 7));
        assert bulk.source(new ItemStack(Items.HOPPER, 64), true) == Guide.Kind.BUNDLE;
        var ready = Guide.create(job, withEnder, batch, new Planner(catalog.limits(), withEnder.packed()));
        assert ready.advice().take().isEmpty();
        assert ready.source(source, true) == null;
        assert ready.ready();
        assert ready.rows().contains(new Guide.Row(Guide.Kind.PACKED,glass,62));
        var preserved = small.choose(List.of(new Planner.Layer(3, Map.of(glass, 64, hopper, 90))), 1, List.of());
        var changedPlan = new Survey.Result(catalog, List.of(new Planner.Layer(3, Map.of(glass,64, hopper,70))),false,List.of());
        var fixed = Guide.create(changedPlan, new Backpack(1,List.of(),Map.of(),Map.of(),1,0), preserved, small);
        assert fixed.hint()==Guide.Kind.BOX;
        assert fixed.rows().contains(new Guide.Row(Guide.Kind.BOX, glass, 64));
        assert fixed.rows().contains(new Guide.Row(Guide.Kind.BOX, hopper, 6));
        System.out.println("备料行、容器高亮和混装建议测试通过");
    }

    private static void boxesWithSpareItems() {
        var catalog = new Catalog();
        String glass = catalog.add(new ItemStack(Items.GLASS));
        String lever = catalog.add(new ItemStack(Items.LEVER));
        var bag = new SimpleContainer(36);
        var locks = new java.util.HashSet<Integer>();
        for (int i = 1; i < 36; i++) locks.add(i);
        var box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.LEVER, 62))));
        bag.setItem(0, box);
        var needed = Set.of(glass);
        var later = Backpack.read(bag,catalog,locks,true,null,Set.of(glass,lever));
        assert later.capacity()==0 && later.packed().get(lever)==62;
        var pack = Backpack.read(bag,catalog,locks,true,null,needed);
        assert pack.capacity()==1 && pack.loose().size()==1;
        var planner = new Planner(catalog.limits(),pack.packed());
        var layers = List.of(new Planner.Layer(4,Map.of(glass,56)));
        var advice = planner.advise(layers,planner.choose(layers,pack.capacity(),pack.loose()),
                pack.capacity(),pack.loose());
        assert advice.store().equals(Set.of(0));
        assert advice.take().equals(Map.of(glass,56));
        box.set(DataComponents.CUSTOM_NAME, Component.literal("随身常用"));
        assert Backpack.read(bag,catalog,locks,true,null,needed).capacity()==0;
        box.remove(DataComponents.CUSTOM_NAME);
        box.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(
                List.of(new ItemStack(Items.LEVER), new ItemStack(Items.DIAMOND_PICKAXE))));
        assert Backpack.read(bag,catalog,locks,true,null,needed).capacity()==0;
        System.out.println("整盒去留及私人物品保护测试通过");
    }
}
