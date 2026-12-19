package dev.litepack;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.litepack.Guide.Kind;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.malilib.interfaces.IRenderer;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.MaLiLibPipelines;
import fi.dy.masa.malilib.render.RenderContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.util.data.Color4f;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import org.joml.Vector4f;

import java.util.Locale;

import static fi.dy.masa.malilib.render.RenderUtils.drawRect;
import static fi.dy.masa.malilib.util.StringUtils.translate;

final class Overlay implements IRenderer {
    private static final int WIDTH = 168;
    private static final int TEXT = 0xFFEAF4FB;
    private static final int MUTED = 0xFFB1C3D0;
    private static final Color4f OUTLINE = new Color4f(0.33f, 1.0f, 0.76f, 0.85f);
    private final LitePack mod;
    private boolean markerError;

    Overlay(LitePack mod) {
        this.mod = mod;
    }

    @Override
    public void onExtractGuiOverlayPost(GuiContext ctx, float partialTicks, ProfilerFiller profiler) {
        if (mod.visible() && GuiUtils.getCurrentScreen() == null) panel(ctx, 8, 10, WIDTH);
    }

    void container(GuiContext ctx, int left, int top) {
        var player = ctx.mc().player;
        if (player == null) return;
        var menu = player.containerMenu;
        int width = 176;
        for (var slot : menu.slots) {
            if (slot.isActive()) width = Math.max(width, slot.x + 24);
        }
        int right = left + width + 5;
        int room = GuiUtils.getScaledWindowWidth() - right - 4;
        if (room >= 64 || left - 8 <= room) panel(ctx, right, top, room);
        else panel(ctx, Math.max(4, left - WIDTH - 5), top, left - 9);
        boolean storage = menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu ||
                menu instanceof HopperMenu || menu instanceof DispenserMenu;
        for (var slot : menu.slots) {
            if (!slot.isActive()) continue;
            Kind action = null;
            if (slot.container == player.getInventory()) {
                int index = slot.getContainerSlot();
                if (mod.settings.locks().contains(index)) action = Kind.LOCK;
                else if (mod.guide != null) action = mod.guide.slots().get(index);
            } else if (storage && slot.hasItem() && mod.guide != null) {
                action = mod.guide.source(slot.getItem(), mod.settings.boxes.getBooleanValue());
            }
            if (action != null) {
                int x = left + slot.x;
                int y = top + slot.y;
                RenderUtils.drawOutline(ctx, x - 1, y - 1, 18, 18, action.color);
                drawRect(ctx, x, y, 4, 3, action.color);
            }
        }
    }

    private void panel(GuiContext ctx, int screenX, int screenY, int room) {
        if (room < 40) return;
        boolean compact = room < 130;
        int width = compact ? Math.max(80, room) : WIDTH;
        float scale = Math.min(1f, room / (float) width);
        int height = (int) (GuiUtils.getScaledWindowHeight() / scale);
        int x = Math.round(screenX / scale);
        var guide = mod.guide;
        int count = guide == null ? 0 : guide.rows().size();
        int header = compact ? 56 : 44;
        int lines = Math.min(mod.settings.rows.getIntegerValue(), Math.max(1, (height - header - 45) / 18));
        int pages = Math.max(1, (count + lines - 1) / lines);
        mod.page = Math.min(mod.page, pages - 1);
        int offset = mod.page * lines;
        int shown = Math.min(lines, count - offset);
        boolean estimate = mod.survey != null && mod.survey.estimated();
        int h = header + 2 + shown * 18 + (pages > 1 ? 13 : 0) + (estimate ? 13 : 0) + (mod.enderUnknown ? 13 : 0);
        int y = Math.max(3, Math.min(Math.round(screenY / scale), height - h - 3));
        ctx.pose().pushMatrix();
        try {
            ctx.pose().scale(scale, scale);
            drawRect(ctx, x, y, width, h, 0xEB101922);
            drawRect(ctx, x, y, width, 2, Kind.KEEP.color);
            text(ctx, x + 6, y + 6, "LitePack", Kind.KEEP.color);
            String scope = scope(guide, compact);
            if (compact) {
                if (mod.preview) right(ctx, x + width - 6, y + 6, "+1", Kind.TAKE.color);
                text(ctx, x + 6, y + 18, fit(ctx.mc().font, scope, width - 12), TEXT);
            } else {
                right(ctx, x + width - 6, y + 6, fit(ctx.mc().font, scope, width - 68), TEXT);
            }
            if (guide == null) {
                String state = !mod.selected() ? translate("litepack.select") :
                        translate("litepack.scanning", mod.scan == null ? 0 : mod.scan.percent());
                text(ctx, x + 6, y + 28, fit(ctx.mc().font, state, width - 12), TEXT);
                return;
            }
            String status = status(guide);
            int statusColor = guide.ready() ? Kind.KEEP.color : TEXT;
            String occupancy = translate("litepack.slots", guide.advice().slots(), guide.capacity());
            if (compact) {
                text(ctx, x + 6, y + 30, fit(ctx.mc().font, status, width - 12), statusColor);
                text(ctx, x + 6, y + 42, fit(ctx.mc().font, occupancy, width - 12), MUTED);
            } else {
                int free = width - 16 - ctx.mc().font.width(occupancy);
                text(ctx, x + 6, y + 19, fit(ctx.mc().font, status, free), statusColor);
                right(ctx, x + width - 6, y + 19, occupancy, MUTED);
                String details = guide.hint() == null
                        ? translate("litepack.summary", guide.advice().store().size(), guide.advice().take().size())
                        : translate("litepack.mix");
                text(ctx, x + 6, y + 31, fit(ctx.mc().font, details, width - 12), MUTED);
            }
            int rowY = y + header;
            if (estimate) {
                text(ctx, x + 6, rowY, fit(ctx.mc().font, translate("litepack.estimate"), width - 12), Kind.TAKE.color);
                rowY += 13;
            }
            if (mod.enderUnknown) {
                text(ctx, x + 6, rowY, fit(ctx.mc().font, translate("litepack.enderUnknown"), width - 12), Kind.TAKE.color);
                rowY += 13;
            }
            for (int i = 0; i < shown; i++) {
                drawRow(ctx, guide, guide.rows().get(offset + i), x, rowY, width, compact, i % 2 == 0);
                rowY += 18;
            }
            if (pages > 1) {
                String page = compact ? (mod.page + 1) + "/" + pages : translate("litepack.page", mod.page + 1, pages);
                text(ctx, x + 6, rowY + 2, fit(ctx.mc().font, page, width - 12), MUTED);
            }
        } finally {
            ctx.pose().popMatrix();
        }
    }

    private String scope(Guide guide, boolean compact) {
        String prefix = mod.preview && !compact ? translate("litepack.preview") : "";
        if (guide == null) return prefix;
        var batch = guide.batch();
        if (batch.need().isEmpty() && !batch.partial()) return prefix;
        String layers = batch.start() == batch.end() ? Integer.toString(batch.start())
                : batch.start() + " ~ " + batch.end();
        return (prefix.isEmpty() ? "" : prefix + " ") + mod.order.axis().name() + " " + layers;
    }

    private static String status(Guide guide) {
        int shortage = guide.advice().shortage();
        if (shortage > 0) return translate("litepack.shortage", shortage);
        boolean partial = guide.batch().partial();
        if (guide.batch().need().isEmpty()) return translate(partial ? "litepack.full" : "litepack.done");
        if (guide.ready()) return translate(partial ? "litepack.readyPart" : "litepack.ready");
        return translate(partial ? "litepack.partial" : "litepack.fill");
    }

    private void drawRow(GuiContext ctx, Guide guide, Guide.Row row, int x, int y, int width,
                         boolean compact, boolean shaded) {
        var stack = guide.catalog().sample(row.item());
        Font font = ctx.mc().font;
        int color = row.kind().color;
        String label = translate((compact ? "litepack.short." : "litepack.row.")
                + row.kind().name().toLowerCase(Locale.ROOT));
        String amount = Integer.toString(row.count());
        int next = guide.firstLayer(row.item());
        if (!compact && (row.kind() == Kind.KEEP || row.kind() == Kind.PACKED) && next != guide.batch().start()) {
            amount = mod.order.axis().name() + next + "  " + amount;
        }
        int nameX = x + 30 + font.width(label);
        int nameWidth = x + width - 11 - nameX - font.width(amount);
        if (shaded) drawRect(ctx, x + 3, y, width - 6, 18, 0x201E465E);
        ctx.renderItem(stack, x + 6, y + 1);
        text(ctx, x + 25, y + 5, label, color);
        if (nameWidth >= 28) {
            text(ctx, nameX, y + 5, fit(font, stack.getHoverName().getString(), nameWidth), TEXT);
        }
        right(ctx, x + width - 6, y + 5, amount, color);
    }

    private static void text(GuiContext ctx, int x, int y, String label, int color) {
        ctx.drawString(ctx.mc().font, label, x, y, color, false);
    }

    private static void right(GuiContext ctx, int x, int y, String label, int color) {
        text(ctx, x - ctx.mc().font.width(label), y, label, color);
    }

    private static String fit(Font font, String label, int width) {
        if (font.width(label) <= width) return label;
        int end = label.length();
        while (end > 0 && font.width(label.substring(0, end) + "…") > width) {
            end = label.offsetByCodePoints(end, -1);
        }
        return label.substring(0, end) + "…";
    }

    @Override
    public void onRenderWorldLast(RenderTarget fb, CameraRenderState camera, Frustum culling, RenderBuffers buffers,
                                  GpuBufferSlice fog, Vector4f color, ProfilerFiller profiler) {
        if (!mod.visible() || markerError || mod.guide == null || !mod.settings.markers.getBooleanValue()
                || GuiUtils.getCurrentScreen() != null || mod.survey.markers().isEmpty()) return;
        if (!Configs.Visuals.ENABLE_RENDERING.getBooleanValue() ||
                !Configs.Visuals.ENABLE_SCHEMATIC_RENDERING.getBooleanValue()) return;
        var guide = mod.guide;
        var range = DataManager.getRenderLayerRange();
        var markers = mod.survey.markers();
        try {
            var visible = markers.stream().filter(m -> guide.canMark(m) && range.isPositionWithinRange(m.pos()))
                    .limit(48).iterator();
            if (!visible.hasNext()) return;
            try (var ctx = new RenderContext(() -> "litepack:materials",
                    MaLiLibPipelines.FAKE_LINES_TRANSLUCENT_LEQUAL_DEPTH, 0)) {
                var buffer = ctx.getBuilder();
                visible.forEachRemaining(m -> RenderUtils.drawBlockBoundingBoxOutlinesBatchedFakeLinesSimple(
                        m.pos(), OUTLINE, 0.003, 1.5f, buffer));
                ctx.draw();
            }
        } catch (Exception e) {
            markerError = true;
            System.getLogger("LitePack").log(System.Logger.Level.WARNING, "施工位置标记已关闭", e);
        }
    }
}
