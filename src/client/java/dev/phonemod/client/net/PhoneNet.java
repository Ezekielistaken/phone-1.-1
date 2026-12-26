package dev.phonemod.client.net;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.phonemod.client.config.PhoneConfig;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.LoggerFactory;

/** Connection to the Phone Mod server. All state is touched on the game thread only. */
public final class PhoneNet {
    public static final class Person { public String id, name; public boolean online, dnd; }
    public static final class Group { public String id, name; public List<Person> members = new ArrayList<>(); }
    public static final class State {
        public String me = "";
        public List<Person> friends = new ArrayList<>(), incoming = new ArrayList<>(), blocked = new ArrayList<>();
        public List<Group> groups = new ArrayList<>();
    }
    public static final class Message { public String chat, from, name, text; public long ts; }
    public static final class History {
        public Map<String, List<Message>> chats = new HashMap<>();
        public Map<String, Integer> unread = new HashMap<>();
    }

    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public static State state = new State();
    public static History history = new History();
    public static String status = "Offline", notice = "", openChat = "", typingText = "";
    public static long typingUntil;

    private static WebSocket socket;
    private static CompletableFuture<?> sending = CompletableFuture.completedFuture(null);
    private static int attempt, failures;
    private static long retryAt;
    private static boolean connecting, dirty;
    private static Path historyFile;

    private PhoneNet() {}

    /** Called every client tick: connects, reconnects and saves history. */
    public static void tick() {
        long now = System.currentTimeMillis();
        if (socket == null && !connecting && now >= retryAt) connect();
        if (dirty && now % 1000 < 60) save();
    }

    public static void reconnect() {
        attempt++;
        if (socket != null) socket.abort();
        socket = null;
        connecting = false;
        retryAt = 0;
        failures = 0;
        status = "Offline";
    }

    private static void connect() {
        Minecraft mc = Minecraft.getInstance();
        URI uri;
        try {
            uri = URI.create(PhoneConfig.get().serverUrl);
            boolean local = "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
            if (!"wss".equals(uri.getScheme()) && !("ws".equals(uri.getScheme()) && local))
                throw new IllegalArgumentException("insecure");
        } catch (IllegalArgumentException e) {
            status = "Use a wss:// address";
            retryAt = System.currentTimeMillis() + 5000;
            return;
        }
        if (historyFile == null) load(mc.getUser().getProfileId().toString());
        connecting = true;
        status = "Connecting";
        int id = ++attempt;
        HTTP.newWebSocketBuilder().buildAsync(uri, new Listener(id)).whenComplete((ws, error) -> mc.execute(() -> {
            if (id != attempt) { if (ws != null) ws.abort(); return; }
            connecting = false;
            if (error != null) lost(id); else socket = ws;
        }));
    }

    private static void lost(int id) {
        if (id != attempt) return;
        attempt++;
        socket = null;
        connecting = false;
        status = "Offline";
        state.friends.forEach(f -> f.online = false);
        failures = Math.min(failures + 1, 5);
        retryAt = System.currentTimeMillis() + (1000L << failures);
    }

    public static void send(String type, Object... pairs) {
        if (socket == null) { notice = "Not connected"; return; }
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String key = (String) pairs[i];
            if (pairs[i + 1] instanceof Boolean b) o.addProperty(key, b);
            else if (pairs[i + 1] instanceof Iterable<?> list) {
                JsonArray array = new JsonArray();
                list.forEach(v -> array.add(v.toString()));
                o.add(key, array);
            } else o.addProperty(key, String.valueOf(pairs[i + 1]));
        }
        WebSocket ws = socket;
        String text = o.toString();
        sending = sending.handle((r, e) -> null).thenCompose(x -> ws.sendText(text, true));
    }

    private static void handle(JsonObject o) {
        switch (o.get("type").getAsString()) {
            case "hello" -> login(o.get("nonce").getAsString());
            case "ready" -> {
                status = "Online";
                failures = 0;
                send("dnd", "value", PhoneConfig.get().dnd);
            }
            case "state" -> state = GSON.fromJson(o, State.class);
            case "msg" -> {
                Message m = GSON.fromJson(o, Message.class);
                List<Message> list = history.chats.computeIfAbsent(m.chat, k -> new ArrayList<>());
                list.add(m);
                if (list.size() > 200) list.remove(0);
                typingUntil = 0;
                if (!m.from.equals(state.me) && !m.chat.equals(openChat)) {
                    history.unread.merge(m.chat, 1, Integer::sum);
                    alert(m.name, m.text);
                }
                dirty = true;
            }
            case "typing" -> {
                if (o.get("chat").getAsString().equals(openChat)) {
                    typingText = o.get("name").getAsString() + " is typing...";
                    typingUntil = System.currentTimeMillis() + 3000;
                }
            }
            case "notice" -> alert("Phone Mod", o.get("text").getAsString());
            case "error" -> notice = o.get("text").getAsString();
            default -> {}
        }
    }

    /** Proves to Mojang that we own this account. The token is only ever sent to Mojang. */
    private static void login(String nonce) {
        Minecraft mc = Minecraft.getInstance();
        String id = mc.getUser().getProfileId().toString().replace("-", "");
        String name = mc.getUser().getName();
        JsonObject body = new JsonObject();
        body.addProperty("accessToken", mc.getUser().getAccessToken());
        body.addProperty("selectedProfile", id);
        body.addProperty("serverId", nonce);
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://sessionserver.mojang.com/session/minecraft/join"))
                .header("Content-Type", "application/json").timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        int current = attempt;
        // A dev server ignores this result; a real one checks it with Mojang.
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((r, e) -> mc.execute(() -> {
            if (current == attempt) send("auth", "name", name, "id", id);
        }));
    }

    private static void alert(String title, String text) {
        if (!PhoneConfig.get().notifications) return;
        Minecraft mc = Minecraft.getInstance();
        SystemToast.add(mc.getToastManager(), new SystemToast.SystemToastId(),
                Component.literal(title), Component.literal(text));
        if (PhoneConfig.get().sounds)
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f));
    }

    public static int unreadTotal() {
        return history.unread.values().stream().mapToInt(Integer::intValue).sum();
    }

    public static void markRead(String chat) {
        if (history.unread.remove(chat) != null) dirty = true;
    }

    private static void load(String uuid) {
        historyFile = FabricLoader.getInstance().getConfigDir().resolve("phonemod-history-" + uuid + ".json");
        if (!Files.exists(historyFile)) return;
        try {
            History read = GSON.fromJson(Files.readString(historyFile), History.class);
            if (read != null) history = read;
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger("phonemod").warn("Could not read chat history", e);
        }
    }

    public static void save() {
        if (historyFile == null) return;
        try {
            Files.writeString(historyFile, GSON.toJson(history));
            dirty = false;
        } catch (IOException e) {
            LoggerFactory.getLogger("phonemod").warn("Could not save chat history", e);
        }
    }

    private static final class Listener implements WebSocket.Listener {
        private final int id;
        private final StringBuilder buffer = new StringBuilder();

        Listener(int id) { this.id = id; }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String text = buffer.toString();
                buffer.setLength(0);
                Minecraft.getInstance().execute(() -> {
                    // The socket field may not be assigned yet when the first frame arrives.
                    if (id != attempt) return;
                    socket = ws;
                    connecting = false;
                    try {
                        handle(com.google.gson.JsonParser.parseString(text).getAsJsonObject());
                    } catch (RuntimeException e) {
                        LoggerFactory.getLogger("phonemod").warn("Bad server message", e);
                    }
                });
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            Minecraft.getInstance().execute(() -> lost(id));
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            Minecraft.getInstance().execute(() -> lost(id));
        }
    }
}
