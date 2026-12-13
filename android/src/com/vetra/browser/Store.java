package com.vetra.browser;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地数据仓库。所有条目（书签/历史/下载）整块加密后存放，读取时才解密；
 * 偏好开关（玻璃强度、无痕、去广告）单独加密存放，避免明文暴露使用痕迹。
 */
public class Store {

    public static class Item {
        public String url;
        public String title;
        public long at;

        public Item(String u, String t, long a) {
            url = u;
            title = t;
            at = a;
        }
    }

    private static final String SEP_R = "\u0001";
    private static final String SEP_F = "\u0002";

    private final Context ctx;
    private final SharedPreferences sp;

    public Store(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("v3", Context.MODE_PRIVATE);
    }

    private String raw(String k) {
        String v = sp.getString(k, "");
        if (v == null || v.length() == 0) return "";
        String out = Crypto.decrypt(ctx, v);
        return out == null ? "" : out;
    }

    private void put(String k, String plain) {
        String enc = Crypto.encrypt(ctx, plain == null ? "" : plain);
        sp.edit().putString(k, enc).apply();
    }

    private List<Item> read(String key) {
        ArrayList<Item> out = new ArrayList<Item>();
        String body = raw(key);
        if (body.length() == 0) return out;
        String[] rows = body.split(SEP_R);
        for (int i = 0; i < rows.length; i++) {
            if (rows[i].length() == 0) continue;
            String[] f = rows[i].split(SEP_F, -1);
            if (f.length < 3) continue;
            long at = 0;
            try {
                at = Long.parseLong(f[2]);
            } catch (Throwable ignored) {
            }
            out.add(new Item(f[0], f[1], at));
        }
        return out;
    }

    private void write(String key, List<Item> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            Item it = list.get(i);
            if (i > 0) sb.append(SEP_R);
            sb.append(safe(it.url)).append(SEP_F).append(safe(it.title)).append(SEP_F).append(it.at);
        }
        put(key, sb.toString());
    }

    private String safe(String s) {
        if (s == null) return "";
        return s.replace(SEP_R, " ").replace(SEP_F, " ");
    }

    public List<Item> bookmarks() {
        return read("b");
    }

    public boolean isBookmarked(String url) {
        List<Item> l = read("b");
        for (int i = 0; i < l.size(); i++) if (l.get(i).url.equals(url)) return true;
        return false;
    }

    public void toggleBookmark(String url, String title) {
        List<Item> l = read("b");
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).url.equals(url)) {
                l.remove(i);
                write("b", l);
                return;
            }
        }
        l.add(0, new Item(url, title == null ? url : title, System.currentTimeMillis()));
        while (l.size() > 300) l.remove(l.size() - 1);
        write("b", l);
    }

    public void addHistory(String url, String title) {
        if (url == null || url.startsWith("about:")) return;
        List<Item> l = read("h");
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).url.equals(url)) {
                l.remove(i);
                break;
            }
        }
        l.add(0, new Item(url, title == null ? url : title, System.currentTimeMillis()));
        while (l.size() > 500) l.remove(l.size() - 1);
        write("h", l);
    }

    public List<Item> history() {
        return read("h");
    }

    public void clearHistory() {
        put("h", "");
    }

    public void addDownload(String url, String name) {
        List<Item> l = read("d");
        l.add(0, new Item(url, name, System.currentTimeMillis()));
        while (l.size() > 200) l.remove(l.size() - 1);
        write("d", l);
    }

    public List<Item> downloads() {
        return read("d");
    }

    public int glass() {
        return intPref("g", 70);
    }

    public void setGlass(int v) {
        put("g", String.valueOf(v));
    }

    public boolean incognito() {
        return "1".equals(raw("i"));
    }

    public void setIncognito(boolean v) {
        put("i", v ? "1" : "0");
    }

    public boolean adblock() {
        return !"0".equals(raw("a"));
    }

    public void setAdblock(boolean v) {
        put("a", v ? "1" : "0");
    }

    public boolean homeLight() {
        return !"0".equals(raw("l"));
    }

    public void setHomeLight(boolean v) {
        put("l", v ? "1" : "0");
    }

    private int intPref(String k, int def) {
        String v = raw(k);
        try {
            int n = Integer.parseInt(v);
            if (n < 0) return 0;
            if (n > 100) return 100;
            return n;
        } catch (Throwable t) {
            return def;
        }
    }
}
