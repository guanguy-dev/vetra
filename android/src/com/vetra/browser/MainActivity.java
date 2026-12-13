package com.vetra.browser;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final int BG = 0xFF08080A;
    private static final int FG = 0xFFF2F2F5;
    private static final int DIM = 0xFF7B7B85;
    private static final int HAIR = 0x1FFFFFFF;

    // 搜索接口以混淆字节存放，dex 里不出现明文
    private static final byte[] Q = new byte[]{
            (byte) 0x05, (byte) 0xe6, (byte) 0xc3, (byte) 0xac, (byte) 0x72, (byte) 0x1c,
            (byte) 0x64, (byte) 0x5f, (byte) 0xe2, (byte) 0xcd, (byte) 0xa8, (byte) 0x2a,
            (byte) 0x4b, (byte) 0x27, (byte) 0x1d, (byte) 0xff, (byte) 0x93, (byte) 0x81,
            (byte) 0x68, (byte) 0x41, (byte) 0x7e, (byte) 0x05, (byte) 0xfe, (byte) 0xa1,
            (byte) 0x97, (byte) 0x69, (byte) 0x47, (byte) 0x6b, (byte) 0x08, (byte) 0xa3};
    private static final int QK = 0x6D;

    private FrameLayout root;
    private FrameLayout homeLayer;
    private EditText homeSearch;
    private LinearLayout webLayer;
    private WebView web;
    private EditText urlBar;
    private ProgressBar prog;
    private FrameLayout panelLayer;
    private FrameLayout card;
    private ImageView glassBg;
    private View glassTint;
    private LinearLayout panelBody;

    private Store store;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private boolean panelOpen = false;
    private boolean onWeb = false;
    private Bitmap glassSrc;
    private String pendingUrl = null;
    private int lastGlass = -1;
    private boolean sheetExpanded = false;

    private String homeTitle = "";

    // ───────────────────────── 基础工具 ─────────────────────────

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private GradientDrawable round(int color, int radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    private GradientDrawable glowDrawable() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF0A0A0F, 0xFF08080A, 0xFF060608});
        g.setShape(GradientDrawable.RECTANGLE);
        return g;
    }

    private TextView label(String text, int size, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private TextView action(String text, View.OnClickListener l) {
        TextView t = label(text, 12, FG);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(0x14FFFFFF, 13, HAIR));
        t.setOnClickListener(l);
        return t;
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    // ───────────────────────── 生命周期 ─────────────────────────

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            store = new Store(this);
            Window w = getWindow();
            w.setStatusBarColor(BG);
            w.setNavigationBarColor(BG);
            build();
            showHome(false);
        } catch (Throwable t) {
            safeRestart();
        }
    }

    private void safeRestart() {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {
        }
        finish();
    }

    // ───────────────────────── 界面 ─────────────────────────

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        // 背景极淡光晕（固定底图，不抢内容）
        View wash = new View(this);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xFF0D0D16, 0xFF08080A, 0xFF08080A});
        wash.setBackground(gd);
        root.addView(wash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        buildHome();
        buildWeb();
        buildPanel();

        root.addView(homeLayer);
        root.addView(webLayer);
        root.addView(panelLayer);
        setContentView(root);
    }

    private void buildHome() {
        homeLayer = new FrameLayout(this);
        homeLayer.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams midLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        midLp.gravity = Gravity.CENTER;
        mid.setLayoutParams(midLp);

        TextView brand = label("VETRA", 20, 0xFF34343C);
        brand.setLetterSpacing(0.62f);
        brand.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = dp(26);
        mid.addView(brand, bLp);

        homeSearch = new EditText(this);
        homeSearch.setSingleLine(true);
        homeSearch.setTextSize(15);
        homeSearch.setTextColor(FG);
        homeSearch.setHintTextColor(0xFF5E5E68);
        homeSearch.setHint("搜索或输入网址");
        homeSearch.setGravity(Gravity.CENTER);
        homeSearch.setBackground(round(0x12FFFFFF, 26, HAIR));
        homeSearch.setPadding(dp(20), 0, dp(20), 0);
        homeSearch.setInputType(InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_CLASS_TEXT);
        homeSearch.setImeOptions(EditorInfo.IME_ACTION_GO);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        sLp.leftMargin = dp(26);
        sLp.rightMargin = dp(26);
        homeSearch.setLayoutParams(sLp);
        homeSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    submit(homeSearch.getText().toString());
                    return true;
                }
                return false;
            }
        });
        mid.addView(homeSearch);

        homeLayer.addView(mid);

        // 右上角唯一的入口，极小、不抢眼
        TextView dots = label("\u22ee", 18, 0xFF44444C);
        dots.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(dp(48), dp(48));
        dLp.gravity = Gravity.TOP | Gravity.END;
        dLp.topMargin = dp(6);
        dLp.rightMargin = dp(6);
        dots.setLayoutParams(dLp);
        dots.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openPanel();
            }
        });
        homeLayer.addView(dots);

        if (Build.VERSION.SDK_INT >= 21) {
            homeSearch.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                public void onFocusChange(View v, boolean has) {
                    if (has) animateRise();
                }
            });
        }
    }

    private void animateRise() {
        try {
            homeLayer.animate().translationY(-dp(40)).setDuration(220).start();
        } catch (Throwable ignored) {
        }
    }

    private void buildWeb() {
        webLayer = new LinearLayout(this);
        webLayer.setOrientation(LinearLayout.VERTICAL);
        webLayer.setBackgroundColor(BG);
        webLayer.setVisibility(View.GONE);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(8), dp(8), dp(8));
        top.setBackgroundColor(0xFF0B0B0F);

        TextView back = label("\u2039", 24, FG);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(38)));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                goBack();
            }
        });

        urlBar = new EditText(this);
        urlBar.setSingleLine(true);
        urlBar.setTextSize(12);
        urlBar.setTextColor(0xFFB9B9C4);
        urlBar.setHintTextColor(0xFF55555E);
        urlBar.setHint("搜索或输入网址");
        urlBar.setBackground(round(0x10FFFFFF, 17, HAIR));
        urlBar.setPadding(dp(14), 0, dp(14), 0);
        urlBar.setInputType(InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_CLASS_TEXT);
        urlBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        uLp.leftMargin = dp(2);
        uLp.rightMargin = dp(2);
        urlBar.setLayoutParams(uLp);
        urlBar.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    submit(urlBar.getText().toString());
                    return true;
                }
                return false;
            }
        });

        TextView menu = label("\u22ee", 20, FG);
        menu.setGravity(Gravity.CENTER);
        menu.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(38)));
        menu.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openPanel();
            }
        });

        top.addView(back);
        top.addView(urlBar);
        top.addView(menu);

        prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        prog.setMax(100);
        prog.setProgress(0);
        prog.setVisibility(View.GONE);
        prog.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));
        if (Build.VERSION.SDK_INT >= 21) {
            prog.setProgressTintList(ColorStateList.valueOf(0xFFA9A9B8));
            prog.setProgressBackgroundTintList(ColorStateList.valueOf(0x0DFFFFFF));
        }

        FrameLayout webHolder = new FrameLayout(this);
        webHolder.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        webLayer.addView(top);
        webLayer.addView(prog);
        webLayer.addView(webHolder);

        this.webHolder = webHolder;
    }

    private FrameLayout webHolder;

    private void buildPanel() {
        panelLayer = new FrameLayout(this);
        panelLayer.setVisibility(View.GONE);
        panelLayer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closePanel();
            }
        });

        card = new FrameLayout(this);
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.gravity = Gravity.BOTTOM;
        cLp.setMargins(dp(12), dp(12), dp(12), dp(14));
        card.setLayoutParams(cLp);
        if (Build.VERSION.SDK_INT >= 21) {
            card.setElevation(dp(18));
            card.setClipToOutline(true);
            card.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    // 吃掉点击，避免穿透到遮罩层把面板关掉
                }
            });
            card.setOutlineProvider(new android.view.ViewOutlineProvider() {
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(26));
                }
            });
        }

        glassBg = new ImageView(this);
        glassBg.setScaleType(ImageView.ScaleType.FIT_XY);
        glassBg.setAlpha(0.96f);
        card.addView(glassBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        glassTint = new View(this);
        glassTint.setBackground(round(0xF0101016, 26, 0x26FFFFFF));
        card.addView(glassTint, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View sheen = new View(this);
        GradientDrawable sh = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x14FFFFFF, 0x00FFFFFF, 0x00000000});
        sh.setCornerRadius(dp(26));
        sheen.setBackground(sh);
        card.addView(sheen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(false);
        FrameLayout.LayoutParams svLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sv.setLayoutParams(svLp);

        panelBody = new LinearLayout(this);
        panelBody.setOrientation(LinearLayout.VERTICAL);
        panelBody.setPadding(dp(18), dp(16), dp(18), dp(18));
        sv.addView(panelBody);
        card.addView(sv);

        buildPanelContent();
        panelLayer.addView(card);
    }

    private void buildPanelContent() {
        panelBody.removeAllViews();

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView brand = label("VETRA", 10, DIM);
        brand.setLetterSpacing(0.34f);
        brand.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView close = label("\u00d7", 22, DIM);
        close.setGravity(Gravity.CENTER);
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closePanel();
            }
        });

        head.addView(brand);
        head.addView(close);
        panelBody.addView(head);

        final TextView gl = label("液态玻璃  " + store.glass() + "%", 11, DIM);
        gl.setPadding(0, dp(4), 0, 0);
        panelBody.addView(gl);

        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(store.glass());
        sb.setPadding(0, dp(2), 0, dp(2));
        if (Build.VERSION.SDK_INT >= 21) {
            sb.setProgressTintList(ColorStateList.valueOf(FG));
            sb.setThumbTintList(ColorStateList.valueOf(FG));
            sb.setProgressBackgroundTintList(ColorStateList.valueOf(0x22FFFFFF));
        }
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                gl.setText("液态玻璃  " + value + "%");
                store.setGlass(value);
                renderGlass(value);
            }

            public void onStartTrackingTouch(SeekBar s) {
            }

            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        panelBody.addView(sb);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setPadding(0, dp(10), 0, 0);
        navRow.addView(action("书签", new View.OnClickListener() {
            public void onClick(View v) {
                sheet("书签", store.bookmarks());
            }
        }), rowLp());
        navRow.addView(action("历史", new View.OnClickListener() {
            public void onClick(View v) {
                sheet("历史", store.history());
            }
        }), rowLp());
        navRow.addView(action("下载", new View.OnClickListener() {
            public void onClick(View v) {
                sheet("下载", store.downloads());
            }
        }), rowLp());
        panelBody.addView(navRow);

        LinearLayout switchRow = new LinearLayout(this);
        switchRow.setOrientation(LinearLayout.HORIZONTAL);
        switchRow.setGravity(Gravity.CENTER_VERTICAL);
        switchRow.setPadding(0, dp(8), 0, 0);

        final Switch incog = new Switch(this);
        incog.setText("无痕");
        incog.setTextColor(FG);
        incog.setTextSize(12);
        incog.setChecked(store.incognito());
        incog.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        incog.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = incog.isChecked();
                store.setIncognito(on);
                try {
                    CookieManager cm = CookieManager.getInstance();
                    cm.setAcceptCookie(!on);
                    if (on) cm.removeAllCookies(null);
                } catch (Throwable ignored) {
                }
                toast(on ? "无痕已开" : "无痕已关");
            }
        });

        final Switch ad = new Switch(this);
        ad.setText("去广告");
        ad.setTextColor(FG);
        ad.setTextSize(12);
        ad.setChecked(store.adblock());
        ad.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ad.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                store.setAdblock(ad.isChecked());
                toast(ad.isChecked() ? "去广告已开" : "去广告已关");
            }
        });

        switchRow.addView(incog);
        switchRow.addView(ad);
        panelBody.addView(switchRow);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setPadding(0, dp(10), 0, 0);
        tools.addView(action("\u2039 后退", new View.OnClickListener() {
            public void onClick(View v) {
                goBack();
                closePanel();
            }
        }), rowLp());
        tools.addView(action("刷新", new View.OnClickListener() {
            public void onClick(View v) {
                reload();
                closePanel();
            }
        }), rowLp());
        tools.addView(action("首页", new View.OnClickListener() {
            public void onClick(View v) {
                closePanel();
                showHome(true);
            }
        }), rowLp());
        panelBody.addView(tools);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setVisibility(View.GONE);
        listBox.setBackground(round(0x0DFFFFFF, 16, 0));
        listBox.setPadding(dp(6), dp(6), dp(6), dp(6));
        LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbLp.topMargin = dp(10);
        panelBody.addView(listBox, lbLp);

        if (onWeb) {
            LinearLayout foot = new LinearLayout(this);
            foot.setOrientation(LinearLayout.HORIZONTAL);
            foot.setPadding(0, dp(10), 0, 0);
            foot.addView(action("收藏此页", new View.OnClickListener() {
                public void onClick(View v) {
                    String u = web == null ? null : web.getUrl();
                    if (u == null) return;
                    boolean had = store.isBookmarked(u);
                    store.toggleBookmark(u, web.getTitle());
                    toast(had ? "已取消收藏" : "已收藏");
                }
            }), rowLp());
            foot.addView(action("清空历史", new View.OnClickListener() {
                public void onClick(View v) {
                    store.clearHistory();
                    toast("历史已清空");
                }
            }), rowLp());
            panelBody.addView(foot);
        }
    }

    private LinearLayout listBox;

    private void sheet(String title, List<Store.Item> items) {
        if (listBox == null) return;
        if (sheetExpanded) {
            listBox.removeAllViews();
            listBox.setVisibility(View.GONE);
            sheetExpanded = false;
            return;
        }
        listBox.removeAllViews();
        TextView t = label(title + "  " + items.size(), 10, DIM);
        t.setLetterSpacing(0.18f);
        t.setPadding(dp(8), dp(4), dp(8), dp(6));
        listBox.addView(t);
        if (items.isEmpty()) {
            TextView e = label("还没有内容", 12, 0xFF6E6E78);
            e.setPadding(dp(8), dp(6), dp(8), dp(8));
            listBox.addView(e);
        }
        int n = 0;
        for (int i = 0; i < items.size() && n < 8; i++, n++) {
            final Store.Item it = items.get(i);
            TextView r = label(TextUtils.isEmpty(it.title) ? it.url : it.title, 12, 0xFFD6D6DE);
            r.setSingleLine(true);
            r.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            r.setPadding(dp(8), dp(9), dp(8), dp(9));
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    closePanel();
                    submit(it.url);
                }
            });
            listBox.addView(r);
        }
        listBox.setVisibility(View.VISIBLE);
        sheetExpanded = true;
    }

    // ───────────────────────── 玻璃 ─────────────────────────

    private void renderGlass(int value) {
        int v = Math.max(0, Math.min(100, value));
        int alpha = (int) (238 - 152 * (v / 100f));
        try {
            glassTint.setBackground(round(Color.argb(alpha, 0x0D, 0x0D, 0x13), 26, 0x26FFFFFF));
        } catch (Throwable ignored) {
        }
        if (glassSrc != null && !glassSrc.isRecycled()) {
            try {
                Bitmap b = Glass.blur(glassSrc, v);
                if (b != null && !b.isRecycled()) {
                    Bitmap old = null;
                    try {
                        android.graphics.drawable.Drawable d = glassBg.getDrawable();
                        if (d instanceof android.graphics.drawable.BitmapDrawable) {
                            old = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                        }
                    } catch (Throwable ignored) {
                    }
                    glassBg.setImageBitmap(b);
                    glassBg.setAlpha(v == 0 ? 0.35f : 0.98f);
                    if (old != null && old != b && old != glassSrc && !old.isRecycled()) {
                        old.recycle();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        lastGlass = v;
    }

    // ───────────────────────── 面板开合 ─────────────────────────

    private void openPanel() {
        if (panelOpen) return;
        panelOpen = true;
        sheetExpanded = false;
        if (listBox != null) {
            listBox.removeAllViews();
            listBox.setVisibility(View.GONE);
        }
        buildPanelContent();
        hideKeyboard();

        // 面板先以透明状态站好位（有尺寸但看不见），再抓它背后的真实画面
        card.setAlpha(0f);
        card.setTranslationY(0);
        panelLayer.setVisibility(View.VISIBLE);
        card.postDelayed(new Runnable() {
            public void run() {
                Glass.captureRegion(MainActivity.this, card, 4, new Glass.Callback() {
                    public void onGlass(Bitmap bmp) {
                        if (bmp != null) {
                            if (glassSrc != null && !glassSrc.isRecycled()) glassSrc.recycle();
                            glassSrc = bmp;
                        }
                        if (panelOpen) {
                            renderGlass(store.glass());
                            try {
                                card.setTranslationY(dp(26));
                                card.animate().translationY(0).alpha(1f).setDuration(190).start();
                            } catch (Throwable ignored) {
                                card.setAlpha(1f);
                            }
                        }
                    }
                });
            }
        }, 40);
    }

    private void closePanel() {
        panelOpen = false;
        try {
            card.animate().translationY(dp(24)).alpha(0f).setDuration(140).start();
        } catch (Throwable ignored) {
        }
        ui.postDelayed(new Runnable() {
            public void run() {
                panelLayer.setVisibility(View.GONE);
                card.setAlpha(1f);
            }
        }, 150);
    }

    // ───────────────────────── 网页 ─────────────────────────

    private boolean ensureWeb() {
        if (web != null) return true;
        try {
            WebView w = new WebView(this);
            try {
                if (Build.VERSION.SDK_INT >= 19) WebView.setWebContentsDebuggingEnabled(false);
            } catch (Throwable ignored) {
            }
            w.setBackgroundColor(BG);
            w.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            setupWeb(w);
            webHolder.addView(w);
            web = w;
            return true;
        } catch (Throwable t) {
            toast("网页组件启动失败，请重试");
            return false;
        }
    }

    private void setupWeb(final WebView w) {
        try {
            WebSettings s = w.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            if (Build.VERSION.SDK_INT >= 16) {
                s.setAllowFileAccessFromFileURLs(false);
                s.setAllowUniversalAccessFromFileURLs(false);
            }
            s.setSupportZoom(true);
            s.setBuiltInZoomControls(true);
            s.setDisplayZoomControls(false);
            s.setLoadWithOverviewMode(true);
            s.setUseWideViewPort(true);
            s.setJavaScriptCanOpenWindowsAutomatically(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setGeolocationEnabled(false);
            s.setSaveFormData(false);
            s.setUserAgentString(s.getUserAgentString());
            if (Build.VERSION.SDK_INT >= 21) {
                try {
                    s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }

        try {
            w.setWebChromeClient(new WebChromeClient() {
                public void onProgressChanged(WebView v, int p) {
                    try {
                        if (p >= 100) {
                            prog.setVisibility(View.GONE);
                        } else {
                            prog.setVisibility(View.VISIBLE);
                            prog.setProgress(p);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });

            w.setWebViewClient(new WebViewClient() {
                public boolean shouldOverrideUrlLoading(WebView v, String url) {
                    if (url == null) return true;
                    if (url.startsWith("http") || url.startsWith("about")) return false;
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    } catch (Throwable ignored) {
                    }
                    return true;
                }

                public WebResourceResponse shouldInterceptRequest(WebView v, String url) {
                    try {
                        if (store.adblock() && AdBlock.blocked(url)) {
                            return new WebResourceResponse("text/plain", "utf-8",
                                    new ByteArrayInputStream(new byte[0]));
                        }
                    } catch (Throwable ignored) {
                    }
                    return null;
                }

                public void onPageFinished(WebView v, String url) {
                    try {
                        if (url != null && !url.startsWith("about:") && !urlBar.hasFocus()) {
                            urlBar.setText(url);
                        }
                        if (!store.incognito()) store.addHistory(url, v.getTitle());
                        prog.setVisibility(View.GONE);
                    } catch (Throwable ignored) {
                    }
                }

                public void onReceivedError(WebView v, int code, String desc, String url) {
                    try {
                        prog.setVisibility(View.GONE);
                    } catch (Throwable ignored) {
                    }
                }

                public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                    try {
                        webHolder.removeAllViews();
                        v.destroy();
                    } catch (Throwable ignored) {
                    }
                    web = null;
                    toast("页面进程重载，正在恢复");
                    if (pendingUrl != null) {
                        final String u = pendingUrl;
                        ui.postDelayed(new Runnable() {
                            public void run() {
                                submit(u);
                            }
                        }, 400);
                    }
                    return true;
                }
            });

            w.setDownloadListener(new DownloadListener() {
                public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                    try {
                        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                        r.setMimeType(mime);
                        r.addRequestHeader("User-Agent", ua);
                        String ck = CookieManager.getInstance().getCookie(url);
                        if (ck != null) r.addRequestHeader("Cookie", ck);
                        String name = android.webkit.URLUtil.guessFileName(url, cd, mime);
                        r.setTitle(name);
                        r.setNotificationVisibility(
                                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                        r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                        DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
                        if (dm != null) dm.enqueue(r);
                        store.addDownload(url, name);
                        toast("开始下载：" + name);
                    } catch (Throwable t) {
                        toast("这个文件下不了，换个链接试试");
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private String normalize(String input) {
        String q = input == null ? "" : input.trim();
        if (q.length() == 0) return null;
        if (q.startsWith("http://") || q.startsWith("https://")) return q;
        if (q.startsWith("about:")) return q;
        boolean looksUrl = q.indexOf('.') > 0 && q.indexOf(' ') < 0;
        if (looksUrl) return "https://" + q;
        return Crypto.s(Q, QK) + Uri.encode(q);
    }

    private void submit(String input) {
        String url = normalize(input);
        if (url == null) return;
        pendingUrl = url;
        homeSearch.clearFocus();
        hideKeyboard();
        showWeb();
        if (!ensureWeb()) return;
        try {
            web.loadUrl(url);
        } catch (Throwable t) {
            try {
                web.loadUrl("about:blank");
            } catch (Throwable ignored) {
            }
        }
        try {
            urlBar.setText(url);
        } catch (Throwable ignored) {
        }
    }

    private void showWeb() {
        onWeb = true;
        homeLayer.setVisibility(View.GONE);
        webLayer.setVisibility(View.VISIBLE);
    }

    private void showHome(boolean clear) {
        onWeb = false;
        webLayer.setVisibility(View.GONE);
        homeLayer.setVisibility(View.VISIBLE);
        try {
            homeLayer.animate().translationY(0).setDuration(180).start();
        } catch (Throwable ignored) {
        }
        if (clear) {
            homeSearch.setText("");
            if (homeSearch != null) homeSearch.clearFocus();
            hideKeyboard();
        }
    }

    private void reload() {
        if (web == null) return;
        try {
            web.reload();
        } catch (Throwable ignored) {
        }
    }

    private void goBack() {
        try {
            if (web != null && web.canGoBack()) {
                web.goBack();
                return;
            }
        } catch (Throwable ignored) {
        }
        showHome(true);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            View f = getCurrentFocus();
            if (im != null && f != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
    }

    private void toast(String m) {
        try {
            Toast.makeText(this, m, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    // ───────────────────────── 系统事件 ─────────────────────────

    @Override
    public void onBackPressed() {
        if (panelOpen) {
            closePanel();
            return;
        }
        if (onWeb) {
            if (web != null && web.canGoBack()) {
                web.goBack();
                return;
            }
            showHome(true);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        try {
            if (intent != null && intent.getData() != null) {
                submit(intent.getData().toString());
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            if (web != null) web.onPause();
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            if (web != null) web.onResume();
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        trim();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) trim();
    }

    private void trim() {
        try {
            if (glassSrc != null && !glassSrc.isRecycled() && !panelOpen) {
                glassSrc.recycle();
                glassSrc = null;
            }
            if (web != null) web.clearCache(false);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (glassSrc != null && !glassSrc.isRecycled()) glassSrc.recycle();
        } catch (Throwable ignored) {
        }
        try {
            if (web != null) {
                web.loadUrl("about:blank");
                web.destroy();
                web = null;
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
