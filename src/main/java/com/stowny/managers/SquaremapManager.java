package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.ChunkPos;
import com.stowny.model.Kingdom;
import com.stowny.model.Royal;
import com.stowny.model.Town;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import xyz.jpenilla.squaremap.api.BukkitAdapter;
import xyz.jpenilla.squaremap.api.Key;
import xyz.jpenilla.squaremap.api.MapWorld;
import xyz.jpenilla.squaremap.api.Point;
import xyz.jpenilla.squaremap.api.SimpleLayerProvider;
import xyz.jpenilla.squaremap.api.SquaremapProvider;
import xyz.jpenilla.squaremap.api.marker.Marker;
import xyz.jpenilla.squaremap.api.marker.MarkerOptions;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * squaremap entegrasyonu: kasaba sinirlari (birlesik cizgi, ic delikler dahil), hover/click bilgi kutusu,
 * kasaba spawn isareti, krallik/kraliyete gore renk. squaremap yoksa sessizce pasif kalir.
 */
public class SquaremapManager {

    private static final Key LAYER_KEY = Key.of("s-towny");

    private final STowny plugin;
    private boolean enabled;
    private final Map<String, SimpleLayerProvider> layers = new HashMap<>();
    /** kasaba adi -> (dunya adi, marker anahtari) */
    private final Map<String, List<String[]>> markers = new HashMap<>();

    public SquaremapManager(STowny plugin) {
        this.plugin = plugin;
        if (!plugin.getConfig().getBoolean("squaremap.enabled", true)) return;
        if (Bukkit.getPluginManager().getPlugin("squaremap") == null) {
            plugin.getLogger().info("squaremap bulunamadi, harita entegrasyonu pasif.");
            return;
        }
        try {
            SquaremapProvider.get();
            enabled = true;
            plugin.getLogger().info("squaremap entegrasyonu aktif.");
        } catch (Throwable t) {
            plugin.getLogger().warning("squaremap API baslatilamadi: " + t.getMessage());
        }
    }

    public boolean isEnabled() { return enabled; }

    public void startTask() {
        if (!enabled) return;
        long ticks = plugin.getConfig().getLong("squaremap.full-refresh-minutes", 5) * 60L * 20L;
        Bukkit.getScheduler().runTaskTimer(plugin, this::refreshAll, 40L, Math.max(200L, ticks));
    }

    public void refreshAll() {
        if (!enabled) return;
        for (Town t : new ArrayList<>(plugin.data().allTowns().values())) {
            try { refreshTown(t); }
            catch (Throwable ex) { plugin.getLogger().warning("Squaremap: " + t.name + " cizilemedi: " + ex); }
        }
    }

    /** Squaremap Key sadece [a-z0-9._-] kabul eder; Turkce harfli (ü, ş, ı...) kasaba adlari icin guvenli kimlik. */
    private static String markerId(String townName) {
        String n = java.text.Normalizer.normalize(townName.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder("stowny_");
        for (char c : n.toCharArray()) sb.append((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') ? c : '_');
        return sb.append('_').append(Integer.toHexString(townName.toLowerCase(java.util.Locale.ROOT).hashCode())).toString();
    }

    private SimpleLayerProvider layerFor(String worldName) {
        SimpleLayerProvider existing = layers.get(worldName);
        if (existing != null) return existing;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        Optional<MapWorld> mw = SquaremapProvider.get().getWorldIfEnabled(BukkitAdapter.worldIdentifier(w));
        if (mw.isEmpty()) return null;
        SimpleLayerProvider provider = SimpleLayerProvider.builder(plugin.getConfig().getString("squaremap.layer-label", "S-Towny Kasabaları"))
                .showControls(true)
                .defaultHidden(false)
                .layerPriority(plugin.getConfig().getInt("squaremap.layer-priority", 5))
                .zIndex(plugin.getConfig().getInt("squaremap.z-index", 250))
                .build();
        mw.get().layerRegistry().register(LAYER_KEY, provider);
        layers.put(worldName, provider);
        return provider;
    }

    public void shutdown() {
        if (!enabled) return;
        for (Map.Entry<String, SimpleLayerProvider> e : layers.entrySet()) {
            World w = Bukkit.getWorld(e.getKey());
            if (w == null) continue;
            try {
                SquaremapProvider.get().getWorldIfEnabled(BukkitAdapter.worldIdentifier(w))
                        .ifPresent(mw -> mw.layerRegistry().unregister(LAYER_KEY));
            } catch (Throwable ignored) { }
        }
        layers.clear();
        markers.clear();
    }

    public void removeTown(String townName) {
        if (!enabled) return;
        List<String[]> list = markers.remove(townName.toLowerCase());
        if (list == null) return;
        for (String[] m : list) {
            SimpleLayerProvider l = layers.get(m[0]);
            if (l != null) l.removeMarker(Key.of(m[1]));
        }
    }

    public void refreshTown(Town town) {
        if (!enabled) return;
        try { refreshTown0(town); }
        catch (Throwable ex) { plugin.getLogger().warning("Squaremap: " + town.name + " guncellenemedi: " + ex); }
    }

    private void refreshTown0(Town town) {
        removeTown(town.name);
        if (town.claims.isEmpty()) return;

        Color base = colorFor(town);
        String tooltip = tooltip(town);
        double fillOpacity = plugin.getConfig().getDouble("squaremap.fill-opacity", 0.35);
        double strokeOpacity = plugin.getConfig().getDouble("squaremap.stroke-opacity", 0.9);
        int weight = plugin.getConfig().getInt("squaremap.stroke-weight", 2) + com.stowny.util.Tier.of(plugin, town).ordinal();

        Map<String, Set<long[]>> byWorld = new HashMap<>();
        for (ChunkPos c : town.claims) byWorld.computeIfAbsent(c.world(), k -> new HashSet<>()).add(new long[]{c.x(), c.z()});

        List<String[]> created = new ArrayList<>();
        for (Map.Entry<String, Set<long[]>> e : byWorld.entrySet()) {
            SimpleLayerProvider layer = layerFor(e.getKey());
            if (layer == null) continue;
            Set<Long> cells = new HashSet<>();
            for (long[] c : e.getValue()) cells.add(pack((int) c[0], (int) c[1]));
            int i = 0;
            for (Marker m : outline(cells)) {
                m.markerOptions(MarkerOptions.builder()
                        .strokeColor(base.darker())
                        .strokeWeight(weight)
                        .strokeOpacity(strokeOpacity)
                        .fillColor(base)
                        .fillOpacity(fillOpacity)
                        .hoverTooltip(tooltip)
                        .clickTooltip(tooltip));
                String id = markerId(town.name) + "_" + (i++);
                layer.addMarker(Key.of(id), m);
                created.add(new String[]{e.getKey(), id});
            }
        }

        if (plugin.getConfig().getBoolean("squaremap.show-spawn", true) && town.spawn != null && town.spawn.getWorld() != null) {
            SimpleLayerProvider layer = layerFor(town.spawn.getWorld().getName());
            if (layer != null) {
                Marker c = Marker.circle(Point.of(town.spawn.getX(), town.spawn.getZ()), 5);
                c.markerOptions(MarkerOptions.builder()
                        .strokeColor(Color.WHITE).strokeWeight(2).fillColor(base.brighter()).fillOpacity(0.9)
                        .hoverTooltip("<b>" + html(town.name) + "</b> spawn").clickTooltip(tooltip));
                String id = markerId(town.name) + "_spawn";
                layer.addMarker(Key.of(id), c);
                created.add(new String[]{town.spawn.getWorld().getName(), id});
            }
        }
        markers.put(town.name.toLowerCase(), created);
    }

    // ----------------------- cizgi (sinir) uretimi -----------------------
    private static long pack(int x, int z) { return (((long) x) << 32) | (z & 0xffffffffL); }
    private static int ux(long p) { return (int) (p >> 32); }
    private static int uz(long p) { return (int) p; }

    /** Chunk hucrelerinin dis sinirini (ve ic deliklerini) tek poligon(lar) olarak dondurur. */
    private List<Marker> outline(Set<Long> cells) {
        // Yonlu kenarlar: hucre baslangic noktasindan saat yonu tersine. Ters kenarlar birbirini yok eder.
        Map<Long, List<Long>> out = new HashMap<>();
        Set<String> edges = new HashSet<>();
        for (long c : cells) {
            int x = ux(c), z = uz(c);
            long a = pack(x, z), b = pack(x + 1, z), d = pack(x + 1, z + 1), e = pack(x, z + 1);
            edges.add(a + ">" + b);
            edges.add(b + ">" + d);
            edges.add(d + ">" + e);
            edges.add(e + ">" + a);
        }
        Set<String> kept = new HashSet<>();
        for (String s : edges) {
            String[] p = s.split(">");
            if (!edges.contains(p[1] + ">" + p[0])) kept.add(s);
        }
        for (String s : kept) {
            String[] p = s.split(">");
            out.computeIfAbsent(Long.parseLong(p[0]), k -> new ArrayList<>()).add(Long.parseLong(p[1]));
        }

        List<List<Long>> loops = new ArrayList<>();
        while (!out.isEmpty()) {
            long start = out.keySet().iterator().next();
            List<Long> loop = new ArrayList<>();
            long cur = start;
            int guard = 0;
            do {
                loop.add(cur);
                List<Long> next = out.get(cur);
                if (next == null || next.isEmpty()) break;
                long n = next.remove(next.size() - 1);
                if (next.isEmpty()) out.remove(cur);
                cur = n;
            } while (cur != start && ++guard < 1_000_000);
            if (loop.size() >= 3) loops.add(loop);
        }

        List<List<Long>> outers = new ArrayList<>();
        List<List<Long>> holes = new ArrayList<>();
        for (List<Long> l : loops) (area(l) > 0 ? outers : holes).add(l);

        List<Marker> result = new ArrayList<>();
        for (List<Long> o : outers) {
            List<List<Point>> myHoles = new ArrayList<>();
            for (List<Long> h : holes) {
                if (inside(o, ux(h.get(0)), uz(h.get(0)))) myHoles.add(points(simplify(h)));
            }
            result.add(Marker.polygon(points(simplify(o)), myHoles));
        }
        return result;
    }

    private double area(List<Long> l) {
        double a = 0;
        for (int i = 0; i < l.size(); i++) {
            long p = l.get(i), q = l.get((i + 1) % l.size());
            a += (double) ux(p) * uz(q) - (double) ux(q) * uz(p);
        }
        return a / 2.0;
    }

    private boolean inside(List<Long> poly, double px, double pz) {
        boolean in = false;
        for (int i = 0, j = poly.size() - 1; i < poly.size(); j = i++) {
            double xi = ux(poly.get(i)), zi = uz(poly.get(i)), xj = ux(poly.get(j)), zj = uz(poly.get(j));
            if (((zi > pz + 0.01) != (zj > pz + 0.01)) && (px + 0.01 < (xj - xi) * (pz + 0.01 - zi) / (zj - zi) + xi)) in = !in;
        }
        return in;
    }

    /** Dogrusal ara noktalari atar. */
    private List<Long> simplify(List<Long> l) {
        List<Long> r = new ArrayList<>();
        int n = l.size();
        for (int i = 0; i < n; i++) {
            long prev = l.get((i + n - 1) % n), cur = l.get(i), next = l.get((i + 1) % n);
            long cross = (long) (ux(cur) - ux(prev)) * (uz(next) - uz(cur)) - (long) (uz(cur) - uz(prev)) * (ux(next) - ux(cur));
            if (cross != 0) r.add(cur);
        }
        return r.size() >= 3 ? r : l;
    }

    private List<Point> points(List<Long> l) {
        List<Point> pts = new ArrayList<>();
        for (long p : l) pts.add(Point.of(ux(p) * 16.0, uz(p) * 16.0));
        return pts;
    }

    // ----------------------- gorunum -----------------------
    private Color colorFor(Town town) {
        if (!plugin.getConfig().getBoolean("squaremap.color-by-org", true)) return parse(plugin.getConfig().getString("squaremap.fill-color", "#55ff55"));
        String[] top = plugin.wars().topOrg(town);
        float hue = (Math.abs(top[1].toLowerCase().hashCode()) % 360) / 360f;
        return Color.getHSBColor(hue, 0.65f, 0.95f);
    }

    private Color parse(String hex) {
        try { return Color.decode(hex.startsWith("#") ? hex : "#" + hex); } catch (Exception e) { return new Color(0x55ff55); }
    }

    private String html(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private String tooltip(Town t) {
        Kingdom k = t.kingdomName != null ? plugin.data().getKingdom(t.kingdomName) : null;
        Royal r = k != null && k.royalName != null ? plugin.data().getRoyal(k.royalName) : null;
        OfflinePlayer mayor = Bukkit.getOfflinePlayer(t.mayor);
        StringBuilder sb = new StringBuilder();
        sb.append("<div style=\"min-width:150px\"><b style=\"font-size:14px\">").append(html(t.name)).append("</b><br>");
        sb.append("Seviye: ").append(com.stowny.util.Tier.of(plugin, t).label).append("<br>");
        sb.append("Başkan: ").append(html(mayor.getName() == null ? "?" : mayor.getName())).append("<br>");
        sb.append("Sakin: ").append(t.residents.size()).append("<br>");
        sb.append("Arazi: ").append(t.claims.size()).append(" chunk<br>");
        sb.append("PVP: ").append(t.pvpEnabled ? "Açık" : "Kapalı");
        if (plugin.wars().warOf(t.name) != null) sb.append("<br><b style=\"color:#d33\">SAVAŞTA</b>");
        sb.append("</div>");
        return sb.toString();
    }
}
