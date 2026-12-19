package dev.litepack;

import dev.litepack.plan.Planner;
import fi.dy.masa.malilib.event.InitializationHandler;
import fi.dy.masa.malilib.event.RenderEventHandler;
import fi.dy.masa.malilib.event.TickHandler;
import fi.dy.masa.malilib.mixin.screen.IMixinAbstractContainerScreen;
import fi.dy.masa.malilib.registry.Registry;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.util.nbt.NbtInventory;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;

import java.util.Objects;

public final class LitePack implements ClientModInitializer {
    Settings settings;
    private Level level;
    private boolean enabled;
    boolean preview;
    boolean enderUnknown;
    int page;
    Survey.Order order;
    Survey scan;
    Survey.Result survey;
    Guide guide;
    private Backpack backpack;
    private Projection projection;
    private Survey.Memory memory;
    private int tick;
    private int nextScan;

    @Override
    public void onInitializeClient() {
        InitializationHandler.getInstance().registerInitializationHandler(() -> {
            settings = new Settings(this);
            settings.register();
            var overlay = new Overlay(this);
            RenderEventHandler.getInstance().registerInGameGuiRenderer(overlay);
            RenderEventHandler.getInstance().registerWorldLastRenderer(overlay);
            TickHandler.getInstance().registerClientTickHandler(this::tick);
            ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
                if (screen instanceof AbstractContainerScreen<?> && !(screen instanceof CreativeModeInventoryScreen)
                        && screen instanceof IMixinAbstractContainerScreen container) {
                    ScreenEvents.afterForeground(screen).register((active, graphics, x, y, delta) -> {
                        if (visible()) overlay.container(GuiContext.fromGuiGraphics(graphics),
                                container.malilib_getX(), container.malilib_getY());
                    });
                }
            });
        });
    }

    boolean acceptsKeys(String action) {
        if (Minecraft.getInstance().player == null) return false;
        var screen = GuiUtils.getCurrentScreen();
        if (screen != null && !(screen instanceof AbstractContainerScreen<?>)) return false;
        if (screen instanceof CreativeModeInventoryScreen) return false;
        return enabled || action.equals("toggle") || action.equals("config") || action.equals("next");
    }

    void toggle() {
        enabled = !enabled;
        preview = false;
        invalidate();
    }

    void preview() {
        enabled = true;
        preview = !preview;
        invalidate();
    }

    void refresh() {
        preview = false;
        invalidate();
    }

    void page(int change) {
        page = Math.max(0, page + change);
    }

    void toggleLock() {
        var screen = GuiUtils.getCurrentScreen();
        if (screen instanceof IMixinAbstractContainerScreen container) {
            var slot = container.malilib_getFocusedSlot();
            var player = Minecraft.getInstance().player;
            if (slot != null && player != null && slot.container == player.getInventory()) {
                settings.toggleLock(slot.getContainerSlot());
                guide = null;
            }
        }
    }

    void invalidate() {
        scan = null;
        survey = null;
        guide = null;
        backpack = null;
        page = 0;
        enderUnknown = false;
        nextScan = 0;
    }

    private void tick(Minecraft mc) {
        if (level != mc.level || mc.player == null) {
            level = mc.level;
            projection = null;
            memory = null;
            preview = false;
            invalidate();
        }
        if (!enabled || level == null || mc.player == null) return;
        tick++;
        if (projection == null || tick % 5 == 0 || scan == null && survey == null) {
            var current = Projection.current();
            if (!Objects.equals(current, projection)) {
                if (projection == null || current == null || projection.placement() != current.placement()
                        || !projection.regions().equals(current.regions())) {
                    memory = null;
                }
                if (projection != null) preview = false;
                projection = current;
                invalidate();
            }
        }
        if (projection == null || !mc.player.containerMenu.getCarried().isEmpty()) return;
        var screen = GuiUtils.getCurrentScreen();
        boolean container = screen instanceof AbstractContainerScreen<?>;
        if (scan == null && tick >= nextScan && (survey == null || !container)) {
            order = projection.order(settings.reverse.getBooleanValue(), preview);
            if (memory == null) memory = new Survey.Memory();
            scan = new Survey(projection.regions(), order, mc.player.blockPosition(), memory);
        }
        Survey.Result prior = survey;
        if (scan != null && scan.advance(pos -> level.isLoaded(pos) ? level.getBlockState(pos) : null, 8192)) {
            survey = scan.finish();
            scan = null;
            nextScan = tick + 20;
        }
        if (survey == null) return;
        if (prior == survey && guide != null && tick % (container ? 2 : 5) != 0) return;

        var current = Backpack.read(mc.player.getInventory(), survey.catalog(), settings.locks(),
                settings.boxes.getBooleanValue(), ender(), survey.firstUse().keySet());
        if (prior == survey && guide != null && current.equals(backpack)) return;
        Planner.Batch batch = guide == null ? null : guide.batch();
        var planner = new Planner(survey.catalog().limits(), current.packed());
        // 拿取散装材料时保持本趟计划，格数、盒内库存或施工批次变化时再选层。
        if (batch == null || batch.need().isEmpty() || backpack == null ||
                current.capacity() != backpack.capacity() || !current.packed().equals(backpack.packed())) {
            batch = planner.choose(survey.layers(), current.capacity(), current.loose());
            page = 0;
        } else if (prior != survey && prior != null) {
            var next = planner.resume(batch, prior.layers(), survey.layers(), current.capacity(), current.loose());
            if (batch.start() != next.start() || batch.end() != next.end()) page = 0;
            batch = next;
        }
        backpack = current;
        guide = Guide.create(survey, current, batch, planner);
    }

    private Container ender() {
        if (!settings.ender.getBooleanValue()) return null;
        var cache = Registry.ENTITY_DATA_REGISTRY.chestTracker().getEnderCache();
        var inventory = cache == null ? null : cache.toInventory(NbtInventory.DEFAULT_SIZE);
        enderUnknown = inventory == null;
        return inventory;
    }

    boolean visible() {
        return enabled && level != null;
    }

    boolean selected() {
        return projection != null;
    }
}
