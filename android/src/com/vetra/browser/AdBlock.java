package com.vetra.browser;

import java.util.HashSet;

public class AdBlock {

    private static final HashSet<String> HOSTS = new HashSet<String>();

    static {
        String[] list = new String[]{
                "doubleclick.net", "googlesyndication.com", "googleadservices.com",
                "google-analytics.com", "googletagmanager.com", "adservice.google.com",
                "ads.yahoo.com", "advertising.com", "adnxs.com", "rubiconproject.com",
                "pubmatic.com", "openx.net", "criteo.com", "criteo.net", "taboola.com",
                "outbrain.com", "scorecardresearch.com", "quantserve.com", "zedo.com",
                "popads.net", "popcash.net", "propellerads.com", "adcash.com",
                "exoclick.com", "juicyads.com", "trafficjunky.net", "adsterra.com",
                "hilltopads.net", "clickadu.com", "mgid.com", "revcontent.com",
                "media.net", "adcolony.com", "applovin.com", "umeng.com",
                "cnzz.com", "hm.baidu.com", "pos.baidu.com", "cpro.baidu.com",
                "tanx.com", "mmstat.com", "alimama.com", "gdt.qq.com",
                "e.qq.com", "irs01.com", "51.la", "adview.cn", "domob.cn", "youmi.net"
        };
        for (int i = 0; i < list.length; i++) HOSTS.add(list[i]);
    }

    public static boolean blocked(String url) {
        if (url == null) return false;
        String low = url.toLowerCase();
        if (!low.startsWith("http")) return false;
        int s = low.indexOf("://");
        if (s < 0) return false;
        String rest = low.substring(s + 3);
        int slash = rest.indexOf('/');
        String host = slash < 0 ? rest : rest.substring(0, slash);
        int colon = host.indexOf(':');
        if (colon >= 0) host = host.substring(0, colon);
        if (host.startsWith("www.")) host = host.substring(4);
        if (HOSTS.contains(host)) return true;
        for (String h : HOSTS) {
            if (host.endsWith("." + h)) return true;
        }
        return false;
    }
}
