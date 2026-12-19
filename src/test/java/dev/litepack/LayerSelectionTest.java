package dev.litepack;

import fi.dy.masa.malilib.util.LayerMode;
import net.minecraft.core.Direction.Axis;

final class LayerSelectionTest {
    static void check() {
        assert Projection.order(LayerMode.SINGLE_LAYER, Axis.X, 6, 6, false, false)
                .equals(new Survey.Order(Axis.X, 6, false));
        assert Projection.order(LayerMode.SINGLE_LAYER, Axis.Y, 65, 65, false, true)
                .equals(new Survey.Order(Axis.Y, 66, false));
        assert Projection.order(LayerMode.LAYER_RANGE, Axis.Z, -17, -10, true, true)
                .equals(new Survey.Order(Axis.Z, -18, true));
        assert Projection.order(LayerMode.ALL_BELOW, Axis.Y, -30000000, 5, false, false)
                .equals(new Survey.Order(Axis.Y, 5, false));
        assert Projection.order(LayerMode.ALL_ABOVE, Axis.Y, 120, 30000000, false, true)
                .equals(new Survey.Order(Axis.Y, 119, true));
        assert Projection.order(LayerMode.ALL, Axis.X, -60, 70, false, true)
                .equals(new Survey.Order(Axis.Y, -59, false));
        System.out.println("施工方向和预览范围测试通过");
    }
}
