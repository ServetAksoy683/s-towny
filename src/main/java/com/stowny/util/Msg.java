package com.stowny.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;

import java.text.NumberFormat;
import java.util.Locale;

/** MiniMessage + sayi bicimlendirme yardimcilari. */
public final class Msg {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final NumberFormat TR = NumberFormat.getNumberInstance(new Locale("tr", "TR"));

    static {
        TR.setMinimumFractionDigits(2);
        TR.setMaximumFractionDigits(2);
    }

    private Msg() {}

    public static Component mm(String s) {
        return MM.deserialize(s);
    }

    /** Italik olmayan bicim (esya adi / lore icin). */
    public static Component item(String s) {
        return MM.deserialize("<!italic>" + s);
    }

    public static void send(CommandSender to, String mini) {
        to.sendMessage(MM.deserialize(mini));
    }

    public static String esc(String s) {
        return MM.escapeTags(s);
    }

    public static String num(double v) {
        return TR.format(v);
    }

    public static String whole(long v) {
        return NumberFormat.getIntegerInstance(new Locale("tr", "TR")).format(v);
    }

    public static String bar(double ratio, int len) {
        int filled = (int) Math.round(Math.max(0, Math.min(1, ratio)) * len);
        return "<green>" + "▌".repeat(filled) + "<dark_gray>" + "▌".repeat(Math.max(0, len - filled));
    }

    public static String time(long millis) {
        long s = Math.max(0, millis / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (h > 0) return h + "sa " + m + "dk";
        if (m > 0) return m + "dk " + sec + "sn";
        return sec + "sn";
    }
}
