package dev.litepack;

import com.google.gson.JsonObject;
import fi.dy.masa.malilib.config.ConfigManager;
import fi.dy.masa.malilib.config.ConfigUtils;
import fi.dy.masa.malilib.config.IConfigBase;
import fi.dy.masa.malilib.config.IConfigHandler;
import fi.dy.masa.malilib.config.options.ConfigBoolean;
import fi.dy.masa.malilib.config.options.ConfigHotkey;
import fi.dy.masa.malilib.config.options.ConfigInteger;
import fi.dy.masa.malilib.config.options.ConfigString;
import fi.dy.masa.malilib.event.InputEventHandler;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.GuiConfigsBase;
import fi.dy.masa.malilib.hotkeys.IKeybindManager;
import fi.dy.masa.malilib.hotkeys.IKeybindProvider;
import fi.dy.masa.malilib.hotkeys.KeyAction;
import fi.dy.masa.malilib.hotkeys.KeybindSettings;
import fi.dy.masa.malilib.registry.Registry;
import fi.dy.masa.malilib.util.FileUtils;
import fi.dy.masa.malilib.util.data.ModInfo;
import fi.dy.masa.malilib.util.data.json.JsonUtils;
import net.minecraft.world.entity.player.Inventory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

final class Settings implements IConfigHandler, IKeybindProvider {
    private static final String PREFIX = "litepack.config";
    private static final KeybindSettings ANY = KeybindSettings.create(KeybindSettings.Context.ANY,
            KeyAction.PRESS, false, true, false, true);

    final ConfigBoolean boxes = new ConfigBoolean("boxes", true).apply(PREFIX);
    final ConfigBoolean ender = new ConfigBoolean("ender", false).apply(PREFIX);
    final ConfigBoolean reverse = new ConfigBoolean("reverse", false).apply(PREFIX);
    final ConfigBoolean markers = new ConfigBoolean("markers", true).apply(PREFIX);
    final ConfigInteger rows = new ConfigInteger("rows", 8, 3, 18).apply(PREFIX);
    final ConfigString locked = new ConfigString("locked", "").apply(PREFIX);

    private final Path path = FileUtils.getConfigDirectory().resolve("litepack.json");
    private final List<ConfigHotkey> keys = new ArrayList<>();
    private final List<IConfigBase> options = new ArrayList<>(List.of(boxes, ender, reverse, markers, rows, locked));
    private final LitePack owner;
    private Set<Integer> locks = Set.of();

    Settings(LitePack owner) {
        this.owner = owner;
        bind("toggle", "P", ANY, owner::toggle);
        bind("next", "N", ANY, owner::preview);
        bind("refresh", "R", ANY, owner::refresh);
        bind("config", "K", KeybindSettings.DEFAULT, () -> GuiBase.openGui(new Screen()));
        bind("lock", "L", KeybindSettings.GUI, owner::toggleLock);
        bind("prevPage", "LEFT", ANY, () -> owner.page(-1));
        bind("nextPage", "RIGHT", ANY, () -> owner.page(1));
        options.addAll(keys);
    }

    void register() {
        ConfigManager.getInstance().registerConfigHandler("litepack", this);
        Registry.CONFIG_SCREEN.registerConfigScreenFactory(new ModInfo("litepack", "LitePack", Screen::new));
        InputEventHandler.getKeybindManager().registerKeybindProvider(this);
    }

    private void bind(String name, String key, KeybindSettings context, Runnable action) {
        var hotkey = new ConfigHotkey(name, "LEFT_ALT," + key, context).apply(PREFIX);
        hotkey.getKeybind().setCallback((press, binding) -> {
            if (!owner.acceptsKeys(name)) return false;
            action.run();
            return true;
        });
        keys.add(hotkey);
    }

    @Override
    public void addKeysToMap(IKeybindManager manager) {
        keys.forEach(key -> manager.addKeybindToMap(key.getKeybind()));
    }

    @Override
    public void addHotkeys(IKeybindManager manager) {
        manager.addHotkeysForCategory("LitePack", "litepack.keys", keys);
    }

    Set<Integer> locks() {
        return locks;
    }

    void toggleLock(int index) {
        if (index < 0 || index >= Inventory.INVENTORY_SIZE) return;
        var values = new TreeSet<>(locks);
        if (!values.add(index)) values.remove(index);
        locked.setStringValue(values.stream().map(i -> String.valueOf(i + 1)).collect(Collectors.joining(",")));
        locks = Set.copyOf(values);
        save();
    }

    @Override
    public void load() {
        if (Files.isReadable(path)) {
            var json = JsonUtils.parseJsonFile(path);
            if (json != null && json.isJsonObject()) ConfigUtils.readConfigBase(json.getAsJsonObject(), "LitePack", options);
        }
        locks = Backpack.parseLocks(locked.getStringValue());
        owner.invalidate();
    }

    @Override
    public void save() {
        var json = new JsonObject();
        ConfigUtils.writeConfigBase(json, "LitePack", options);
        JsonUtils.writeJsonToFile(json, path);
    }

    private final class Screen extends GuiConfigsBase {
        Screen() {
            super(10, 38, "litepack", null, "litepack.settings");
        }

        @Override
        public List<ConfigOptionWrapper> getConfigs() {
            return ConfigOptionWrapper.createFor(options);
        }
    }
}
