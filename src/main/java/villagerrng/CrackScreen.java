package villagerrng;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMerchant;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.entity.IMerchant;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.village.MerchantRecipe;
import net.minecraft.village.MerchantRecipeList;
import net.minecraftforge.fml.common.registry.VillagerRegistry;
import net.minecraftforge.fml.common.registry.VillagerRegistry.VillagerCareer;
import net.minecraftforge.fml.common.registry.VillagerRegistry.VillagerProfession;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Configuration screen opened from the villager trade screen. Shows the trade
 * shapes of the next career level and lets the player set prices and enchantments
 * before starting the RNG crack.
 */
public final class CrackScreen extends GuiScreen {
    private static final int PANEL_W = 420;
    private static final int PANEL_H = 232;
    private static final int ROW_H = 11;

    private final GuiMerchant parent;
    private boolean loaded;
    private VillagerProfession prof;
    private String profName = "Unknown";
    private String careerName = "?";
    private int career = 1;
    private int level = 1;
    private List<TradeShape> shapes = new ArrayList<TradeShape>();
    private String noShapesNote = "";
    private int selected = -1;
    private int listScroll;
    private int enchScroll;
    private String status = "";

    private GuiTextField field1, field2;
    private GuiButton backButton, crackButton;

    private int px, py, pw, ph;
    private int listX, listW, listTop, listBottom, listRows;
    private int editorX, editorW, fieldX, fieldW, fieldY1, fieldY2;
    private int enchTop, enchBottom, enchRows;

    public CrackScreen(GuiMerchant parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        super.initGui();
        layout();
        if (!loaded) {
            loaded = true;
            loadData();
            selected = shapes.isEmpty() ? -1 : 0;
            field1 = new GuiTextField(0, fontRenderer, fieldX, fieldY1, fieldW, 14);
            field1.setMaxStringLength(3);
            field1.setValidator(s -> s.matches("[0-9]{0,3}"));
            field2 = new GuiTextField(1, fontRenderer, fieldX, fieldY2, fieldW, 14);
            field2.setMaxStringLength(3);
            field2.setValidator(s -> s.matches("[0-9]{0,3}"));
            refreshFields();
        }
        backButton = new GuiButton(1, px + 6, py + ph - 22, 56, 18, "Back");
        crackButton = new GuiButton(2, px + pw - 106, py + ph - 22, 100, 18, "Crack and Get");
        crackButton.enabled = !shapes.isEmpty();
        addButton(backButton);
        addButton(crackButton);
    }

    private void layout() {
        pw = Math.min(PANEL_W, Math.max(250, width - 8));
        ph = Math.min(PANEL_H, Math.max(170, height - 8));
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        listX = px + 6;
        listW = Math.min(180, Math.max(100, pw * 44 / 100));
        listTop = py + 30;
        listBottom = py + ph - 28;
        listRows = Math.max(1, (listBottom - listTop) / ROW_H);
        editorX = listX + listW + 8;
        editorW = Math.max(90, px + pw - 6 - editorX);
        fieldX = editorX + Math.min(96, Math.max(40, editorW * 42 / 100));
        fieldW = 36;
        fieldY1 = py + 48;
        fieldY2 = py + 65;
        enchTop = py + 87;
        enchBottom = py + ph - 42;
        enchRows = Math.max(1, (enchBottom - enchTop) / ROW_H);
        if (field1 != null) {
            field1.x = fieldX;
            field1.y = fieldY1;
            field1.width = fieldW;
            field2.x = fieldX;
            field2.y = fieldY2;
            field2.width = fieldW;
        }
    }

    private void loadData() {
        List<Offers.Offer> offers = new ArrayList<Offers.Offer>();
        IMerchant merchant = parent == null ? null : parent.getMerchant();
        MerchantRecipeList list = merchant == null || mc.player == null ? null : merchant.getRecipes(mc.player);
        if (list != null) {
            for (MerchantRecipe r : list) offers.add(Offers.fromRecipe(r));
        } else {
            offers.addAll(Listener.offers);
        }
        EntityVillager villager = Game.nearestVillager();
        int profession = villager == null ? 0 : Game.profession(villager);
        prof = VillagerRegistry.getById(profession);
        if (prof == null) prof = VillagerRegistry.getById(0);
        if (prof != null && prof.getRegistryName() != null) {
            profName = cap(prof.getRegistryName().getPath());
        }
        if (offers.isEmpty()) {
            noShapesNote = "Villager trades are not loaded.";
            return;
        }
        int[] info = Offers.detectCareer(prof, offers);
        career = info[0];
        level = info[1];
        List<VillagerCareer> careers = Offers.careers(prof);
        if (career >= 1 && career <= careers.size()) {
            careerName = cap(careers.get(career - 1).getName());
        }
        shapes = TradeShape.next(prof, career, level);
        if (shapes.isEmpty()) {
            noShapesNote = "No trades at the next level (highest level).";
        }
    }

    private static String cap(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private TradeShape shape() {
        return selected >= 0 && selected < shapes.size() ? shapes.get(selected) : null;
    }

    private void select(int idx) {
        if (idx < 0 || idx >= shapes.size() || idx == selected) return;
        flushFields();
        selected = idx;
        enchScroll = 0;
        status = "";
        refreshFields();
    }

    private void flushFields() {
        TradeShape s = shape();
        if (s == null) return;
        parseField(field1, s, 0);
        parseField(field2, s, 1);
    }

    private void parseField(GuiTextField f, TradeShape s, int idx) {
        if (f == null || !f.getVisible() || idx >= s.fieldCount()) return;
        int v = s.getValue(idx);
        try {
            v = Integer.parseInt(f.getText().trim());
        } catch (Exception ignored) {
        }
        s.setValue(idx, v);
        f.setText("" + s.getValue(idx));
    }

    private void refreshFields() {
        TradeShape s = shape();
        if (field1 == null) return;
        if (s != null && s.fieldCount() >= 1) {
            field1.setVisible(true);
            field1.setText("" + s.getValue(0));
        } else {
            field1.setVisible(false);
            field1.setFocused(false);
        }
        if (s != null && s.fieldCount() >= 2) {
            field2.setVisible(true);
            field2.setText("" + s.getValue(1));
        } else {
            field2.setVisible(false);
            field2.setFocused(false);
        }
    }

    private void back() {
        flushFields();
        mc.displayGuiScreen(parent);
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button == backButton) {
            back();
        } else if (button == crackButton) {
            TradeShape s = shape();
            if (s == null) return;
            if (s.kind == TradeShape.UNKNOWN) {
                status = "This trade type is not supported.";
                return;
            }
            if (VillagerRng.control != null) {
                status = "A search is already running.";
                VillagerRng.chat("Search running; press F7 to stop.");
                return;
            }
            flushFields();
            // Remember every configured trade shape, not just the selected one.
            List<Searcher.Objective> objectives = new ArrayList<Searcher.Objective>();
            for (TradeShape sh : shapes) {
                if (sh.kind == TradeShape.UNKNOWN) continue;
                objectives.add(sh.objective());
            }
            if (objectives.isEmpty()) {
                status = "No supported trades to crack.";
                return;
            }
            final Searcher.Objective objective = objectives.size() == 1
                    ? objectives.get(0)
                    : new Searcher.MultiObjective(objectives);
            StringBuilder desc = new StringBuilder("next trades: ");
            for (int i = 0; i < shapes.size(); ++i) {
                if (i > 0) desc.append("; ");
                desc.append(shapes.get(i).summary());
            }
            final String description = desc.toString();
            int candidates = Math.max(VillagerRng.maxCandidates, shapes.size());
            mc.displayGuiScreen(parent);
            VillagerRng.start(objective, description, candidates);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (field1 != null && field1.getVisible() && field1.isFocused()) {
            if (field1.textboxKeyTyped(typedChar, keyCode)) return;
        }
        if (field2 != null && field2.getVisible() && field2.isFocused()) {
            if (field2.textboxKeyTyped(typedChar, keyCode)) return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE || keyCode == mc.gameSettings.keyBindInventory.getKeyCode()) {
            back();
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (field1 != null) field1.updateCursorCounter();
        if (field2 != null) field2.updateCursorCounter();
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        int mouseX = Mouse.getEventX() * width / mc.displayWidth;
        int mouseY = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        int dir = wheel > 0 ? -1 : 1;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listTop && mouseY < listBottom) {
            listScroll = clamp(listScroll + dir, 0, Math.max(0, shapes.size() - listRows));
        } else if (mouseX >= editorX && mouseX < editorX + editorW
                && mouseY >= enchTop && mouseY < enchBottom) {
            TradeShape s = shape();
            if (s != null) {
                enchScroll = clamp(enchScroll + dir, 0, Math.max(0, s.enchantIds.size() - enchRows));
            }
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mc.currentScreen != this) return;
        TradeShape s = shape();
        boolean fieldHit = false;
        if (field1 != null && field1.getVisible() && field1.mouseClicked(mouseX, mouseY, mouseButton)) {
            fieldHit = true;
        }
        if (field2 != null && field2.getVisible() && field2.mouseClicked(mouseX, mouseY, mouseButton)) {
            fieldHit = true;
        }
        if (fieldHit) return;
        if (field1 != null) field1.setFocused(false);
        if (field2 != null) field2.setFocused(false);
        if (mouseButton != 0) return;
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listTop && mouseY < listBottom) {
            int row = (mouseY - listTop) / ROW_H + listScroll;
            if (row >= 0 && row < shapes.size()) select(row);
            return;
        }
        if (s == null || s.enchantIds.isEmpty()) return;
        if (mouseX < editorX || mouseX >= editorX + editorW || mouseY < enchTop || mouseY >= enchBottom) {
            return;
        }
        int row = (mouseY - enchTop) / ROW_H + enchScroll;
        if (row < 0 || row >= s.enchantIds.size()) return;
        int id = s.enchantIds.get(row);
        boolean sel = s.kind == TradeShape.BOOK ? s.enchantment == id : s.isChosen(id);
        int right = editorX + editorW;
        if (sel && mouseX >= right - 48 && mouseX < right - 32) {
            flushFields();
            if (s.kind == TradeShape.BOOK) {
                s.cycleBookLevel(-1);
                refreshFields();
            } else {
                s.cycleToolLevel(id, -1);
            }
            return;
        }
        if (sel && mouseX >= right - 14 && mouseX < right) {
            flushFields();
            if (s.kind == TradeShape.BOOK) {
                s.cycleBookLevel(1);
                refreshFields();
            } else {
                s.cycleToolLevel(id, 1);
            }
            return;
        }
        flushFields();
        if (s.kind == TradeShape.BOOK) {
            s.setBookEnchantment(id);
            refreshFields();
        } else if (s.kind == TradeShape.ENCHANTED_ITEM) {
            s.toggleEnchant(id);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(px, py, px + pw, py + ph, 0xD0101010);
        drawRect(px, py, px + pw, py + 1, 0xFF808080);
        drawRect(px, py + ph - 1, px + pw, py + ph, 0xFF808080);
        drawRect(px, py, px + 1, py + ph, 0xFF808080);
        drawRect(px + pw - 1, py, px + pw, py + ph, 0xFF808080);

        drawCenteredString(fontRenderer, "Villager RNG Manipulator", px + pw / 2, py + 5, 0xFFFFD700);
        String info = profName + " - " + careerName + ", level " + level + " -> next level " + (level + 1);
        drawCenteredString(fontRenderer, clip(info, pw - 10), px + pw / 2, py + 17, 0xFFFFFF);

        if (shapes.isEmpty()) {
            drawWrapped(noShapesNote, listX, listTop, listW - 2, 0xCCCCCC, 4);
        } else {
            listScroll = clamp(listScroll, 0, Math.max(0, shapes.size() - listRows));
            for (int r = 0; r < listRows; ++r) {
                int i = listScroll + r;
                if (i >= shapes.size()) break;
                int y = listTop + r * ROW_H;
                if (i == selected) {
                    drawRect(listX - 2, y - 1, listX + listW + 2, y + ROW_H - 1, 0x804B6EA8);
                }
                String text = (i + 1) + ". " + shapes.get(i).summary();
                fontRenderer.drawStringWithShadow(clip(text, listW - 2), listX, y,
                        i == selected ? 0xFFFFFF : 0xCCCCCC);
            }
            drawScrollbar(listX + listW, listTop, listBottom, shapes.size(), listRows, listScroll);
        }

        TradeShape s = shape();
        if (s != null) {
            fontRenderer.drawStringWithShadow(clip(s.title(), editorW), editorX, py + 31, 0xFFFFFF);
            if (s.fieldCount() >= 1) drawFieldLabel(s, 0);
            if (s.fieldCount() >= 2) drawFieldLabel(s, 1);
            if (!s.enchantIds.isEmpty()) {
                enchScroll = clamp(enchScroll, 0, Math.max(0, s.enchantIds.size() - enchRows));
                int right = editorX + editorW;
                for (int r = 0; r < enchRows; ++r) {
                    int i = enchScroll + r;
                    if (i >= s.enchantIds.size()) break;
                    int id = s.enchantIds.get(i);
                    int y = enchTop + r * ROW_H;
                    boolean sel = s.kind == TradeShape.BOOK ? s.enchantment == id : s.isChosen(id);
                    if (sel) drawRect(editorX - 2, y - 1, editorX + editorW + 2, y + ROW_H - 1, 0x804B6EA8);
                    String name = TradeShape.enchantLabel(id);
                    if (s.kind == TradeShape.ENCHANTED_ITEM) name = (sel ? "[x] " : "[ ] ") + name;
                    fontRenderer.drawStringWithShadow(clip(name, editorW - (sel ? 50 : 4)),
                            editorX, y, sel ? 0xFFFFFF : 0xCCCCCC);
                    if (sel) {
                        int lvl = s.kind == TradeShape.BOOK ? s.enchantmentLevel : s.chosenLevel(id);
                        fontRenderer.drawStringWithShadow("[-]", right - 48, y, 0xFFFFD700);
                        fontRenderer.drawStringWithShadow(Targets.roman(lvl), right - 31, y, 0xFFFFD700);
                        fontRenderer.drawStringWithShadow("[+]", right - 14, y, 0xFFFFD700);
                    }
                }
                drawScrollbar(right, enchTop, enchBottom, s.enchantIds.size(), enchRows, enchScroll);
            }
            if (s.fieldCount() >= 1 && field1 != null) {
                field1.x = fieldX;
                field1.y = fieldY1;
                field1.width = fieldW;
                field1.drawTextBox();
            }
            if (s.fieldCount() >= 2 && field2 != null) {
                field2.x = fieldX;
                field2.y = fieldY2;
                field2.width = fieldW;
                field2.drawTextBox();
            }
            String hint;
            if (!status.isEmpty()) hint = status;
            else if (s.kind == TradeShape.BOOK) hint = "Click an enchantment, then -/+ to change level.";
            else if (s.kind == TradeShape.ENCHANTED_ITEM) hint = "Click enchantments to require; -/+ changes level.";
            else if (s.fieldCount() > 0) hint = "Edit prices; values stay inside the shown range.";
            else hint = "";
            if (!hint.isEmpty()) {
                fontRenderer.drawStringWithShadow(clip(hint, pw - 12), listX, py + ph - 37,
                        status.isEmpty() ? 0xAAAAAA : 0xFF5555);
            }
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawFieldLabel(TradeShape s, int idx) {
        int y = idx == 0 ? fieldY1 : fieldY2;
        fontRenderer.drawStringWithShadow(clip(s.fieldLabel(idx), fieldX - editorX - 4),
                editorX, y + 3, 0xDDDDDD);
        String range = s.fieldMin(idx) == s.fieldMax(idx)
                ? "(" + s.fieldMin(idx) + ")" : "(" + s.fieldMin(idx) + ".." + s.fieldMax(idx) + ")";
        int maxRange = editorX + editorW - (fieldX + fieldW + 4);
        fontRenderer.drawStringWithShadow(clip(range, maxRange), fieldX + fieldW + 4, y + 3, 0xAAAAAA);
    }

    private void drawScrollbar(int x, int top, int bottom, int total, int visible, int scroll) {
        if (total <= visible) return;
        drawRect(x, top, x + 2, bottom, 0x40FFFFFF);
        int track = bottom - top;
        int thumb = Math.max(10, track * visible / total);
        int pos = top + (track - thumb) * scroll / Math.max(1, total - visible);
        drawRect(x, pos, x + 2, pos + thumb, 0xFFFFFFFF);
    }

    private void drawWrapped(String text, int x, int y, int maxWidth, int color, int maxLines) {
        if (text == null || text.isEmpty()) return;
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        int lines = 0;
        for (String w : words) {
            String test = line.length() == 0 ? w : line + " " + w;
            if (fontRenderer.getStringWidth(test) <= maxWidth || line.length() == 0) {
                line.setLength(0);
                line.append(test);
            } else {
                fontRenderer.drawStringWithShadow(line.toString(), x, y + lines * 11, color);
                lines++;
                if (lines >= maxLines) return;
                line.setLength(0);
                line.append(w);
            }
        }
        if (line.length() > 0 && lines < maxLines) {
            fontRenderer.drawStringWithShadow(line.toString(), x, y + lines * 11, color);
        }
    }

    private String clip(String text, int maxWidth) {
        if (text == null) return "";
        if (maxWidth <= 0) return "";
        if (fontRenderer.getStringWidth(text) <= maxWidth) return text;
        while (text.length() > 0 && fontRenderer.getStringWidth(text + "...") > maxWidth) {
            text = text.substring(0, text.length() - 1);
        }
        return text + "...";
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
