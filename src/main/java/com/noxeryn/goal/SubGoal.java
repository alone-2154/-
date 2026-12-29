package com.noxeryn.goal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentLinkedQueue;

public class SubGoal implements ModInitializer {
    private static final int PORT = 8767;
    private static final int GOAL = 1000;
    private static final String BAR = "subgoal:subs";

    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("subgoal.txt");
    private final ConcurrentLinkedQueue<String> names = new ConcurrentLinkedQueue<>();
    private volatile int count = 787;
    private int ticks;
    private int cooldown;
    private int party;
    private volatile boolean partyRequested;
    private volatile boolean fromYouTube;
    private String apiKey = "";
    private String channelId = "UCwz7QvPL8B1n0sLbDal_How";
    private final Path settings = FabricLoader.getInstance().getConfigDir().resolve("subgoal.properties");
    private final Path done = FabricLoader.getInstance().getConfigDir().resolve("subgoal-done.txt");

    // last chat lines, read by the screen overlay
    static final List<String[]> CHAT = new ArrayList<>();

    @Override
    public void onInitialize() {
        load();
        loadSettings();
        watchYouTube();
        try {
            HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
            // /sub?name=Ahmed adds one subscriber
            http.createContext("/sub", ex -> {
                String value = read(ex, "name=");
                boolean ok = value != null && names.size() < 200;
                if (ok) {
                    // with an API key the number comes from YouTube only
                    if (!fromYouTube) synchronized (this) { count++; save(); }
                    names.add(clean(value));
                }
                reply(ex, ok);
            });
            // /set?count=800 corrects the number
            http.createContext("/set", ex -> {
                String value = read(ex, "count=");
                boolean ok = value != null && value.matches("\\d{1,7}");
                if (ok) {
                    synchronized (this) { count = Integer.parseInt(value); save(); }
                }
                reply(ex, ok);
            });
            // /chat?user=Ali&msg=hello shows a chat line on screen
            http.createContext("/chat", ex -> {
                String value = read(ex, "user=");
                int split = value == null ? -1 : value.indexOf("&msg=");
                if (split >= 0) {
                    synchronized (CHAT) {
                        CHAT.add(new String[] {clean(value.substring(0, split)), text(value.substring(split + 5), 200)});
                        while (CHAT.size() > 10) CHAT.remove(0);
                    }
                }
                reply(ex, split >= 0);
            });
            // /party tries the celebration
            http.createContext("/party", ex -> {
                String site = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");
                boolean ok = site == null || site.equals("none");
                if (ok) partyRequested = true;
                reply(ex, ok);
            });
            http.start();
        } catch (IOException e) {
            System.err.println("[SubGoal] Port " + PORT + " unavailable: " + e.getMessage());
        }
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    // returns null for requests made by web pages or with the wrong parameter
    private static String read(HttpExchange ex, String key) {
        String site = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");
        String query = ex.getRequestURI().getRawQuery();
        if (site != null && !site.equals("none")) return null;
        return query != null && query.startsWith(key) ? query.substring(key.length()) : null;
    }

    private static void reply(HttpExchange ex, boolean ok) throws IOException {
        byte[] body = (ok ? "OK" : "ERROR").getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(ok ? 200 : 400, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }

    private static String clean(String raw) {
        return text(raw, 32);
    }

    private static String text(String raw, int max) {
        String s;
        try {
            s = URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            s = raw;
        }
        s = s.replaceAll("[\\p{Cntrl}§\"\\\\]", "").trim();
        if (s.startsWith("@")) s = s.substring(1);
        return s.length() > max ? s.substring(0, max) : s;
    }

    private void loadSettings() {
        try {
            if (!Files.exists(settings)) {
                Files.writeString(settings, "api_key=\nchannel_id=" + channelId + "\n");
            }
            Properties p = new Properties();
            try (var in = Files.newInputStream(settings)) {
                p.load(in);
            }
            apiKey = p.getProperty("api_key", "").trim();
            channelId = p.getProperty("channel_id", channelId).trim();
        } catch (IOException e) {
            System.err.println("[SubGoal] Cannot read settings: " + e.getMessage());
        }
    }

    // reads the real subscriber count once a minute
    private void watchYouTube() {
        if (apiKey.isEmpty()) return;
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        Pattern pattern = Pattern.compile("\"subscriberCount\"\\s*:\\s*\"(\\d+)\"");
        var timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "subgoal-youtube");
            t.setDaemon(true);
            return t;
        });
        timer.scheduleWithFixedDelay(() -> {
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(
                        "https://www.googleapis.com/youtube/v3/channels?part=statistics&id=" + channelId + "&key=" + apiKey))
                        .timeout(Duration.ofSeconds(10)).build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                Matcher m = pattern.matcher(response.body());
                if (response.statusCode() == 200 && m.find()) {
                    synchronized (this) { count = Integer.parseInt(m.group(1)); fromYouTube = true; save(); }
                } else {
                    System.err.println("[SubGoal] YouTube answered " + response.statusCode() + ", check the API key");
                }
            } catch (Exception e) {
                System.err.println("[SubGoal] Cannot reach YouTube: " + e.getClass().getSimpleName());
            }
        }, 0, 60, TimeUnit.SECONDS);
    }

    private void load() {
        try {
            if (Files.exists(file)) count = Integer.parseInt(Files.readString(file).trim());
        } catch (IOException | NumberFormatException e) {
            System.err.println("[SubGoal] Cannot read saved count: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.writeString(file, Integer.toString(count));
        } catch (IOException e) {
            System.err.println("[SubGoal] Cannot save count: " + e.getMessage());
        }
    }

    private void tick(MinecraftServer server) {
        if (++ticks % 20 != 0 || server.getPlayerList().getPlayers().isEmpty()) return;
        int now = count;
        run(server, "bossbar add " + BAR + " \"Subs\"");
        run(server, "bossbar set " + BAR + " max " + GOAL);
        run(server, "bossbar set " + BAR + " value " + Math.min(now, GOAL));
        run(server, "bossbar set " + BAR + " name {text:\"المشتركين  " + now + " / " + GOAL + "\",color:\"gold\"}");
        run(server, "bossbar set " + BAR + " color " + (now >= GOAL ? "green" : "red"));
        run(server, "bossbar set " + BAR + " style notched_10");
        run(server, "bossbar set " + BAR + " players @a");

        if (now >= GOAL && !Files.exists(done)) {
            partyRequested = true;
            try {
                Files.writeString(done, "celebrated");
            } catch (IOException e) {
                System.err.println("[SubGoal] Cannot save: " + e.getMessage());
            }
        }
        if (partyRequested) {
            partyRequested = false;
            party = 60; // seconds
        }
        if (party > 0) celebrate(server);

        if (cooldown > 0) { cooldown--; return; }
        String name = names.poll();
        if (name == null) return;
        cooldown = 3;
        String headline = now >= GOAL ? "وصلنا الهدف!" : "مشترك جديد!";
        run(server, "title @a subtitle {text:\"" + name + "\",color:\"yellow\"}");
        run(server, "title @a title {text:\"" + headline + "\",color:\"gold\"}");
        run(server, "execute as @a at @s run playsound minecraft:entity.player.levelup player @s");
        run(server, "execute at @a run summon minecraft:firework_rocket ~ ~1 ~ {LifeTime:20,FireworksItem:{id:\"minecraft:firework_rocket\",count:1,"
                + "components:{\"minecraft:fireworks\":{explosions:[{shape:\"large_ball\",colors:[16711680,16776960]}]}}}}");
    }

    private void celebrate(MinecraftServer server) {
        if (party == 60) {
            run(server, "title @a subtitle {text:\"شكراً ليكم كلكم\",color:\"yellow\"}");
            run(server, "title @a title {text:\"وصلنا " + GOAL + " مشترك!\",color:\"gold\"}");
            run(server, "execute as @a at @s run playsound minecraft:ui.toast.challenge_complete master @s");
            run(server, "execute as @a at @s run playsound minecraft:music_disc.pigstep record @s");
        }
        String[][] rockets = {{"~4 ~1 ~", "16711680,16776960"}, {"~-4 ~1 ~", "65280,65535"}, {"~ ~1 ~4", "255,16711935"}, {"~ ~1 ~-4", "16753920,16777215"}};
        for (String[] r : rockets) {
            run(server, "execute at @a run summon minecraft:firework_rocket " + r[0] + " {LifeTime:25,FireworksItem:{id:\"minecraft:firework_rocket\",count:1,"
                    + "components:{\"minecraft:fireworks\":{explosions:[{shape:\"large_ball\",has_twinkle:true,colors:[" + r[1] + "]}]}}}}");
        }
        if (--party == 0) run(server, "execute as @a run stopsound @s record");
    }

    private static void run(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), command);
    }
}
