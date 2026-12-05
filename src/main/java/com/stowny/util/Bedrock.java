package com.stowny.util;

import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Bedrock (Floodgate/Geyser) oyuncu tespiti ve actionbar yedegi. */
public final class Bedrock {

    private static final Map<UUID, Long> busy = new HashMap<>();

    private Bedrock() {}

    /** Floodgate UUID'leri 0 ile baslar. */
    public static boolean is(Player p) {
        return p.getUniqueId().getMostSignificantBits() == 0L;
    }

    /** Actionbar mesaji gonderir ve belirtilen sure bolge yazisinin ustune binmesini engeller. */
    public static void action(Player p, String mini, long holdMillis) {
        p.sendActionBar(Msg.mm(mini));
        busy.put(p.getUniqueId(), System.currentTimeMillis() + holdMillis);
    }

    public static boolean isBusy(Player p) {
        Long t = busy.get(p.getUniqueId());
        return t != null && t > System.currentTimeMillis();
    }

    public static void clear(UUID id) { busy.remove(id); }
}
