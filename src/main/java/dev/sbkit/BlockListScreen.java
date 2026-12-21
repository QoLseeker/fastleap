package dev.sbkit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

/** Edits a {@link Setting.Blocks}: type an id and add it, click an entry to remove it, scroll for more. */
final class BlockListScreen extends Screen {
    private static final int W = 230, ROW_H = 16, STEP = 18;

    private final Setting.Blocks setting;
    private int scroll;
    private String typed = "", error = "";
    private EditBox box;

    BlockListScreen(Setting.Blocks setting) {
        super(Component.literal(setting.label));
        this.setting = setting;
    }

    private int visibleRows() { return Math.max(1, (height - 100) / STEP); }

    @Override
    protected void init() {
        var font = Minecraft.getInstance().font;
        int x = (width - W) / 2, y = 10;
        addRenderableWidget(new StringWidget(x, y, W, ROW_H, title, font));
        y += STEP;
        box = new EditBox(font, x, y, W - 44, ROW_H, Component.literal("Block id"));
        box.setMaxLength(100);
        box.setValue(typed);
        box.setResponder(s -> typed = s);
        addRenderableWidget(box);
        setInitialFocus(box);
        addRenderableWidget(Button.builder(Component.literal("Add"), b -> add()).bounds(x + W - 40, y, 40, ROW_H).build());
        y += STEP;
        String hint = error.isEmpty() ? "e.g. stone, #c:glass_panes, * (all). Click to remove." : "§c" + error;
        addRenderableWidget(new StringWidget(x, y, W, ROW_H, Component.literal(hint), font));
        y += STEP;

        List<String> list = setting.get();
        scroll = Math.max(0, Math.min(scroll, list.size() - visibleRows()));
        for (String id : list.subList(scroll, Math.min(list.size(), scroll + visibleRows()))) {
            addRenderableWidget(Button.builder(Component.literal(id), b -> { setting.remove(id); rebuildWidgets(); })
                .bounds(x, y, W, ROW_H).build());
            y += STEP;
        }
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(x, height - 24, W, ROW_H).build());
    }

    private void add() {
        String id = Setting.Blocks.id(typed);
        // Tags come from the server, so only plain ids can be checked against the game's block list.
        boolean known = id != null && (id.equals("*") || id.startsWith("#")
            || BuiltInRegistries.BLOCK.containsKey(Identifier.parse(id)));
        if (known) {
            setting.add(id);
            typed = "";
            error = "";
            scroll = Integer.MAX_VALUE; // show the new entry; init clamps it
        } else {
            error = "No block with that id";
        }
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.isConfirmation() && getFocused() == box) { add(); return true; }
        return super.keyPressed(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll -= (int) Math.signum(dy);
        rebuildWidgets();
        return true;
    }

    @Override
    public void onClose() { SettingsScreen.rebuild(); }

    @Override
    public void removed() { Config.save(Features.ALL); }
}
