package dev.litepack;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.util.PositionUtils;
import fi.dy.masa.malilib.util.LayerMode;
import net.minecraft.core.Direction.Axis;

import java.util.ArrayList;
import java.util.List;

record Projection(SchematicPlacement placement, List<Survey.Region> regions, LayerMode mode,
                  Axis axis, int low, int high) {
    static Projection current() {
        var manager = DataManager.getSchematicPlacementManager();
        var placement = manager.getSelectedSchematicPlacement();
        if (placement == null) {
            for (var candidate : manager.getAllSchematicsPlacements()) {
                if (!candidate.isEnabled()) continue;
                if (placement != null) return null;
                placement = candidate;
            }
        }
        if (placement == null || !placement.isEnabled()) return null;
        var schematic = placement.getSchematic();
        var regions = new ArrayList<Survey.Region>();
        int bottom = Integer.MAX_VALUE;
        int top = Integer.MIN_VALUE;
        for (var e : placement.getEnabledRelativeSubRegionPlacements().entrySet()) {
            var sub = e.getValue();
            var data = schematic.getSubRegionContainer(e.getKey());
            var size = schematic.getAreaSize(e.getKey());
            if (size == null || data == null) continue;
            var origin = PositionUtils.getTransformedBlockPos(sub.getPos(), placement.getMirror(),
                    placement.getRotation()).offset(placement.getOrigin());
            var region = Survey.Region.create(data, size, origin, placement.getMirror(), placement.getRotation(),
                    sub.getMirror(), sub.getRotation());
            regions.add(region);
            bottom = Math.min(bottom, region.corner().getY());
            top = Math.max(top, region.corner().getY() + data.getSize().getY() - 1);
        }
        if (regions.isEmpty()) return null;
        var range = DataManager.getRenderLayerRange();
        boolean all = range.getLayerMode() == LayerMode.ALL;
        return new Projection(placement, List.copyOf(regions), range.getLayerMode(), range.getAxis(),
                all ? bottom : range.getMinLayerBoundary(), all ? top : range.getMaxLayerBoundary());
    }

    Survey.Order order(boolean reverse, boolean next) {
        return order(mode, axis, low, high, reverse, next);
    }

    static Survey.Order order(LayerMode mode, Axis axis, int low, int high, boolean reverse, boolean next) {
        boolean down = (mode == LayerMode.ALL_ABOVE) != reverse;
        int start = switch (mode) {
            case ALL_ABOVE -> low;
            case ALL_BELOW -> high;
            case LAYER_RANGE -> (down != next) ? high : low;
            case ALL, SINGLE_LAYER -> down ? high : low;
        };
        if (next) start += down ? -1 : 1;
        return new Survey.Order(mode == LayerMode.ALL ? Axis.Y : axis, start, down);
    }
}
