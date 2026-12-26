package dev.phonemod.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.phonemod.client.PhoneModClient;
import dev.phonemod.client.PhoneState;
import dev.phonemod.client.config.PhoneConfig;
import dev.phonemod.client.net.PhoneNet;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.util.FormattedCharSequence;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

public class PhoneScreen extends Screen {
    private static final int W = 150, H = 300;
    private static final int ACCENT = 0xFF9B5CFF, CARD = 0xE61C1A24, TEXT = 0xFFF4F2FA, DIM = 0xFFA7A2B8;
    private static final int[][] WALLPAPERS = {
            {0xFF2A1550, 0xFF0B0A10}, {0xFF14324A, 0xFF090B12},
            {0xFF4A1535, 0xFF100A0E}, {0xFF202024, 0xFF08080A}};
    private static final String[] NAMES = {"Violet", "Midnight", "Plum", "Charcoal"};

    private enum App { HOME, SETTINGS, WALLPAPER, CONTACTS, FRIEND, BLOCKED, MESSAGES, CHAT, GROUPINFO, NEWGROUP }

    private record Row(String label, String value, Runnable action) {}

    private final PhoneConfig cfg = PhoneConfig.get();
    private App app = App.HOME, shown = App.SETTINGS;
    private float pull, appAnim;
    private boolean closing, binding, dragging;
    private long last = Util.getMillis();
    private float originX, originY, scale;
    private String input = "", target = "", targetName = "";
    private final Set<String> picked = new LinkedHashSet<>();
    private int scroll;
    private long typingSent;

    public PhoneScreen() { super(Component.literal("Phone Mod")); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        long now = Util.getMillis();
        float step = Math.min(now - last, 50L);
        last = now;
        pull = clamp(pull + (closing ? -step : step) / 260f);
        appAnim = clamp(appAnim + (app == App.HOME ? -step : step) / 200f);
        PhoneState.set(ease(pull));
        if (closing && pull <= 0) { minecraft.setScreen(null); return; }

        layout();
        g.pose().pushMatrix();
        g.pose().translate(originX, originY);
        g.pose().scale(scale, scale);
        drawFrame(g);
        drawHome(g);
        if (appAnim > 0) {
            float t = ease(appAnim);
            g.pose().pushMatrix();
            g.pose().translate(W / 2f * (1 - t), H / 2f * (1 - t));
            g.pose().scale(t, t);
            drawApp(g);
            g.pose().popMatrix();
        }
        drawStatusAndNav(g);
        g.pose().popMatrix();
    }

    private void layout() {
        scale = Math.min(cfg.scale, (height - 8f) / H);
        float baseX = cfg.leftHand ? 16 : width - W * scale - 16;
        float baseY = height - H * scale - 4;
        originX = Math.max(0, Math.min(width - W * scale, baseX + cfg.offsetX));
        originY = Math.max(0, Math.min(height - H * scale, baseY + cfg.offsetY));
        originY += (1 - ease(pull)) * (height - originY);
    }

    private void drawFrame(GuiGraphics g) {
        Draw.round(g, -2, -2, W + 4, H + 4, 22, 0x449B5CFF);
        Draw.round(g, 0, 0, W, H, 20, 0xFF4B4857);
        Draw.round(g, 1, 1, W - 2, H - 2, 19, 0xFF050507);
        int[] wp = WALLPAPERS[Math.floorMod(cfg.wallpaper, WALLPAPERS.length)];
        Draw.gradient(g, 5, 5, W - 10, H - 10, 15, wp[0], wp[1]);
    }

    private void drawStatusAndNav(GuiGraphics g) {
        Draw.round(g, W / 2 - 22, 9, 44, 11, 5, 0xFF000000);
        Draw.round(g, W / 2 + 12, 12, 5, 5, 2, 0xFF1B2440);
        g.drawString(font, time(), 12, 11, TEXT, false);
        Draw.round(g, W - 29, 11, 16, 8, 2, 0xFF77728A);
        g.fill(W - 27, 13, W - 17, 17, TEXT);
        g.fill(W - 13, 13, W - 12, 17, 0xFF77728A);
        Draw.round(g, W / 2 - 26, H - 13, 52, 4, 2, TEXT);
    }

    private void drawHome(GuiGraphics g) {
        LocalDateTime t = LocalDateTime.now();
        g.pose().pushMatrix();
        g.pose().translate(W / 2f, 48);
        g.pose().scale(2.5f, 2.5f);
        g.drawCenteredString(font, time(), 0, 0, TEXT);
        g.pose().popMatrix();
        g.drawCenteredString(font, t.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.ENGLISH)), W / 2, 76, DIM);
        int unread = PhoneNet.unreadTotal(), requests = PhoneNet.state.incoming.size();
        icon(g, 24, 112, unread > 0 ? "Messages " + unread : "Messages", "✉", 0xFF34B36B);
        icon(g, 90, 112, requests > 0 ? "Contacts " + requests : "Contacts", "☺", 0xFF3D7BE0);
        icon(g, 24, 176, "Settings", "⚙", 0xFF6B6680);
        icon(g, 90, 176, "Wallpaper", "✦", ACCENT);
    }

    private void icon(GuiGraphics g, int x, int y, String name, String glyph, int color) {
        Draw.gradient(g, x, y, 36, 36, 9, color, Draw.mix(color, 0xFF000000, 0.45f));
        g.drawCenteredString(font, glyph, x + 18, y + 14, TEXT);
        g.drawCenteredString(font, name, x + 18, y + 41, TEXT);
    }

    private void drawApp(GuiGraphics g) {
        Draw.round(g, 5, 5, W - 10, H - 10, 15, 0xFF100F16);
        g.drawString(font, "‹ Back", 12, 30, ACCENT, false);
        String net = PhoneNet.status;
        g.drawString(font, net, W - 12 - font.width(net), 30, DIM, false);
        g.drawString(font, font.plainSubstrByWidth(title(), W - 24), 12, 46, TEXT, false);
        if (shown == App.CHAT) drawChat(g);
        else {
            List<Row> rows = rows();
            scroll = Math.max(0, Math.min(scroll, rows.size() - visible()));
            for (int i = 0; i < visible() && i + scroll < rows.size(); i++) {
                Row r = rows.get(i + scroll);
                row(g, i, r.label(), r.value());
            }
            if (shown == App.WALLPAPER) {
                for (int i = 0; i < WALLPAPERS.length; i++)
                    Draw.gradient(g, 84, rowY(i) + 4, 18, 18, 4, WALLPAPERS[i][0], WALLPAPERS[i][1]);
            }
        }
        if (hint() != null) {
            Draw.round(g, 10, H - 42, W - 20, 20, 8, CARD);
            String text = input.isEmpty() ? hint() : input + "_";
            while (font.width(text) > W - 32) text = text.substring(1);
            g.drawString(font, text, 16, H - 36, input.isEmpty() ? DIM : TEXT, false);
        }
        if (!PhoneNet.notice.isEmpty())
            g.drawCenteredString(font, font.plainSubstrByWidth(PhoneNet.notice, W - 20), W / 2, H - 53, ACCENT);
    }

    private void drawChat(GuiGraphics g) {
        if (target.startsWith("g:")) g.drawString(font, "Info", W - 34, 46, ACCENT, false);
        List<PhoneNet.Message> list = PhoneNet.history.chats.getOrDefault(target, List.of());
        int y = H - 56;
        for (int i = list.size() - 1 - scroll; i >= 0; i--) {
            PhoneNet.Message m = list.get(i);
            boolean mine = m.from.equals(PhoneNet.state.me);
            List<FormattedCharSequence> lines = font.split(Component.literal(m.text), W - 36);
            int h = lines.size() * 10 + 6;
            y -= h + 12;
            if (y < 58) break;
            String when = Instant.ofEpochMilli(m.ts).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern(cfg.clock24h ? "HH:mm" : "h:mm a", Locale.ENGLISH));
            String head = mine ? when : m.name + " " + when;
            g.drawString(font, head, mine ? W - 12 - font.width(head) : 12, y, DIM, false);
            int widest = lines.stream().mapToInt(font::width).max().orElse(0) + 12;
            int x = mine ? W - 10 - widest : 10;
            Draw.round(g, x, y + 10, widest, h, 6, mine ? 0xFF6D35C9 : CARD);
            for (int n = 0; n < lines.size(); n++)
                g.drawString(font, lines.get(n), x + 6, y + 14 + n * 10, TEXT, false);
        }
        if (System.currentTimeMillis() < PhoneNet.typingUntil)
            g.drawString(font, PhoneNet.typingText, 12, H - 53, DIM, false);
    }

    private String title() {
        return switch (shown) {
            case SETTINGS -> "Settings";
            case WALLPAPER -> "Wallpaper";
            case CONTACTS -> "Contacts";
            case BLOCKED -> "Blocked players";
            case MESSAGES -> "Messages";
            case NEWGROUP -> "New group";
            default -> targetName;
        };
    }

    private String hint() {
        return switch (shown) {
            case CONTACTS -> "Add username + Enter";
            case CHAT -> "Message...";
            case NEWGROUP -> "Group name + Enter";
            case SETTINGS -> "New server + Enter";
            default -> null;
        };
    }

    private int visible() { return hint() == null ? 7 : 6; }

    private static String dm(String other) {
        String me = PhoneNet.state.me;
        return me.compareTo(other) < 0 ? "dm:" + me + ":" + other : "dm:" + other + ":" + me;
    }

    private static String badge(String chat) {
        int n = PhoneNet.history.unread.getOrDefault(chat, 0);
        return n > 0 ? "(" + n + ")" : "›";
    }

    private void chat(String id, String name) {
        target = id;
        targetName = name;
        open(App.CHAT);
    }

    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        PhoneNet.State s = PhoneNet.state;
        switch (shown) {
            case SETTINGS -> {
                rows.add(new Row("Open key", binding ? "Press..." : PhoneModClient.openKey.getTranslatedKeyMessage().getString(), () -> binding = true));
                rows.add(new Row("Phone hand", cfg.leftHand ? "Left" : "Right", () -> cfg.leftHand = !cfg.leftHand));
                rows.add(new Row("UI scale", Math.round(cfg.scale * 100) + "%", () -> cfg.scale = cfg.scale >= 1.15f ? 0.7f : cfg.scale + 0.1f));
                rows.add(new Row("24-hour clock", cfg.clock24h ? "On" : "Off", () -> cfg.clock24h = !cfg.clock24h));
                rows.add(new Row("Position", "Reset", () -> { cfg.offsetX = 0; cfg.offsetY = 0; }));
                rows.add(new Row("Notifications", cfg.notifications ? "On" : "Off", () -> cfg.notifications = !cfg.notifications));
                rows.add(new Row("Sounds", cfg.sounds ? "On" : "Off", () -> cfg.sounds = !cfg.sounds));
                rows.add(new Row("Do not disturb", cfg.dnd ? "On" : "Off", () -> { cfg.dnd = !cfg.dnd; PhoneNet.send("dnd", "value", cfg.dnd); }));
                rows.add(new Row("Blocked", "›", () -> open(App.BLOCKED)));
                rows.add(new Row("Reconnect", PhoneNet.status, PhoneNet::reconnect));
            }
            case WALLPAPER -> {
                for (int i = 0; i < WALLPAPERS.length; i++) {
                    int n = i;
                    rows.add(new Row(NAMES[i], cfg.wallpaper == i ? "✔" : "", () -> cfg.wallpaper = n));
                }
            }
            case CONTACTS -> {
                for (PhoneNet.Person p : s.incoming) {
                    rows.add(new Row(p.name, "Accept", () -> PhoneNet.send("respond", "id", p.id, "accept", true)));
                    rows.add(new Row(p.name, "Decline", () -> PhoneNet.send("respond", "id", p.id, "accept", false)));
                }
                for (PhoneNet.Person p : s.friends)
                    rows.add(new Row(p.name, !p.online ? "Offline" : p.dnd ? "Busy" : "Online",
                            () -> { target = p.id; targetName = p.name; open(App.FRIEND); }));
            }
            case FRIEND -> {
                String id = target, name = targetName;
                rows.add(new Row("Message", "›", () -> chat(dm(id), name)));
                rows.add(new Row("Remove friend", "", () -> { PhoneNet.send("unfriend", "id", id); open(App.CONTACTS); }));
                rows.add(new Row("Block", "", () -> { PhoneNet.send("block", "id", id); open(App.CONTACTS); }));
            }
            case BLOCKED -> {
                for (PhoneNet.Person p : s.blocked)
                    rows.add(new Row(p.name, "Unblock", () -> PhoneNet.send("unblock", "id", p.id)));
            }
            case MESSAGES -> {
                rows.add(new Row("New group", "+", () -> { picked.clear(); open(App.NEWGROUP); }));
                for (PhoneNet.Group group : s.groups)
                    rows.add(new Row(group.name, badge(group.id), () -> chat(group.id, group.name)));
                for (PhoneNet.Person p : s.friends)
                    rows.add(new Row(p.name, badge(dm(p.id)), () -> chat(dm(p.id), p.name)));
            }
            case NEWGROUP -> {
                for (PhoneNet.Person p : s.friends)
                    rows.add(new Row(p.name, picked.contains(p.id) ? "✔" : "Add",
                            () -> { if (!picked.remove(p.id)) picked.add(p.id); }));
            }
            case GROUPINFO -> {
                String id = target;
                s.groups.stream().filter(x -> x.id.equals(id)).findFirst().ifPresent(group -> {
                    rows.add(new Row("Leave group", "", () -> { PhoneNet.send("leave", "chat", id); open(App.MESSAGES); }));
                    for (PhoneNet.Person p : group.members) rows.add(new Row(p.name, "Member", () -> {}));
                    for (PhoneNet.Person p : s.friends)
                        if (group.members.stream().noneMatch(m -> m.id.equals(p.id)))
                            rows.add(new Row(p.name, "Add", () -> PhoneNet.send("groupAdd", "chat", id, "id", p.id)));
                });
            }
            default -> {}
        }
        return rows;
    }

    private void submit() {
        String text = input.trim();
        if (text.isEmpty()) return;
        switch (shown) {
            case CONTACTS -> PhoneNet.send("friend", "name", text);
            case CHAT -> PhoneNet.send("send", "chat", target, "text", text);
            case NEWGROUP -> {
                if (picked.isEmpty()) { PhoneNet.notice = "Pick a friend first"; return; }
                PhoneNet.send("group", "name", text, "members", picked);
                open(App.MESSAGES);
            }
            case SETTINGS -> {
                cfg.serverUrl = text;
                PhoneConfig.save();
                PhoneNet.reconnect();
                PhoneNet.notice = "Server saved";
            }
            default -> {}
        }
        input = "";
    }

    private void back() {
        switch (app) {
            case FRIEND -> open(App.CONTACTS);
            case CHAT, NEWGROUP -> open(App.MESSAGES);
            case GROUPINFO -> open(App.CHAT);
            case BLOCKED -> open(App.SETTINGS);
            default -> home();
        }
    }

    private void home() {
        app = App.HOME;
        input = "";
        PhoneNet.openChat = "";
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (app == App.HOME || hint() == null || binding || closing) return false;
        if (input.length() < 200) input += event.codepointAsString();
        if (shown == App.CHAT && System.currentTimeMillis() - typingSent > 2000) {
            typingSent = System.currentTimeMillis();
            PhoneNet.send("typing", "chat", target);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, scroll + (shown == App.CHAT ? (int) Math.signum(dy) : -(int) Math.signum(dy)));
        if (shown == App.CHAT)
            scroll = Math.min(scroll, Math.max(0, PhoneNet.history.chats.getOrDefault(target, List.of()).size() - 1));
        return true;
    }

    private static int rowY(int i) { return 62 + i * 30; }

    private void row(GuiGraphics g, int i, String label, String value) {
        Draw.round(g, 10, rowY(i), W - 20, 26, 7, CARD);
        g.drawString(font, label, 16, rowY(i) + 9, TEXT, false);
        g.drawString(font, value, W - 16 - font.width(value), rowY(i) + 9, ACCENT, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closing || event.button() != 0) return false;
        double x = (event.x() - originX) / scale, y = (event.y() - originY) / scale;
        if (x < 0 || y < 0 || x > W || y > H) return false;
        if (binding) return true;
        if (y < 24) { dragging = true; return true; }
        if (y > H - 22) { home(); return true; }
        if (app == App.HOME) {
            boolean left = x >= 24 && x <= 60, right = x >= 90 && x <= 126;
            if (y >= 112 && y <= 162) {
                if (left) open(App.MESSAGES);
                else if (right) open(App.CONTACTS);
            } else if (y >= 176 && y <= 226) {
                if (left) open(App.SETTINGS);
                else if (right) open(App.WALLPAPER);
            }
            return true;
        }
        if (y >= 26 && y <= 42 && x < 60) { back(); return true; }
        if (shown == App.CHAT) {
            if (target.startsWith("g:") && y >= 42 && y <= 58 && x > W - 40) open(App.GROUPINFO);
            return true;
        }
        int i = (int) Math.floor((y - 62) / 30);
        if (i < 0 || i >= visible() || x < 10 || x > W - 10 || y > rowY(i) + 26) return true;
        List<Row> rows = rows();
        if (i + scroll < rows.size()) {
            rows.get(i + scroll).action().run();
            PhoneConfig.save();
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) return false;
        cfg.offsetX += (float) dx;
        cfg.offsetY += (float) dy;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging) { dragging = false; PhoneConfig.save(); }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (binding) {
            if (event.key() != GLFW.GLFW_KEY_ESCAPE) {
                PhoneModClient.openKey.setKey(InputConstants.getKey(event));
                KeyMapping.resetMapping();
                minecraft.options.save();
            }
            binding = false;
            return true;
        }
        boolean typing = app != App.HOME && hint() != null;
        if (typing) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) { submit(); return true; }
            if (event.key() == GLFW.GLFW_KEY_BACKSPACE) {
                if (!input.isEmpty()) input = input.substring(0, input.offsetByCodePoints(input.length(), -1));
                return true;
            }
        }
        // Shift is needed for capitals, so the open key does not close the phone while typing.
        if (!typing && PhoneModClient.openKey.matches(event)) { closing = !closing; return true; }
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (app != App.HOME) back(); else closing = true;
            return true;
        }
        return false;
    }

    @Override
    public void removed() {
        PhoneState.reset();
        PhoneNet.openChat = "";
        PhoneConfig.save();
        PhoneNet.save();
    }

    private void open(App next) {
        app = next;
        shown = next;
        input = "";
        scroll = 0;
        PhoneNet.notice = "";
        PhoneNet.openChat = next == App.CHAT ? target : "";
        if (next == App.CHAT) PhoneNet.markRead(target);
    }
    private String time() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern(cfg.clock24h ? "HH:mm" : "h:mm", Locale.ENGLISH));
    }
    private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }
    private static float ease(float t) { return 1 - (1 - t) * (1 - t) * (1 - t); }
}
