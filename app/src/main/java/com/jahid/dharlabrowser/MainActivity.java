package com.jahid.dharlabrowser;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import java.util.*;

public class MainActivity extends AppCompatActivity {

    // Views
    private WebView webView;
    private EditText urlBar;
    private ProgressBar progressBar;
    private SwipeRefreshLayout swipeRefresh;
    private ImageButton btnBack, btnForward, btnReload, btnHome;
    private ImageButton btnQr, btnVoice, btnSettings, btnIncognito, btnTabs;
    private ListView suggestList;
    private TextView pageTitle, lockIcon;
    private View topBar;
    private LinearLayout tabDots;

    // State
    private SharedPreferences prefs;
    private boolean isDark = true;
    private boolean isIncognito = false;
    private String homePage = "file:///android_asset/index.html";
    private String searchEngine = "https://www.google.com/search?q=";
    private int zoomLevel = 100;
    private GeolocationPermissions.Callback geoCallback;
    private String geoOrigin;
    private ValueCallback<Uri[]> fileCallback;

    // Tabs
    private List<String[]> tabs = new ArrayList<>(); // [url, title]
    private int activeTab = 0;

    // My suggested URLs
    private final String[] MY_URLS = {
        "https://e-upcertificate.great-site.net/",
        "https://jahidcse.vercel.app/",
        "https://jahidcsekurigram.github.io/portfolio/",
        "https://jahidcsekurigram.github.io/app/",
        "https://jahidcsekurigram.github.io/app/age-calculator/index2.html",
        "https://google.com", "https://youtube.com", "https://facebook.com",
        "https://github.com", "https://wikipedia.org", "https://prothomalo.com",
        "https://bing.com", "https://duckduckgo.com", "https://chatgpt.com"
    };

    private static final int REQ_PERM  = 100;
    private static final int REQ_QR    = 200;
    private static final int REQ_VOICE = 300;
    private static final int REQ_FILE  = 400;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        prefs = getSharedPreferences("dharla", MODE_PRIVATE);
        isDark = prefs.getBoolean("dark", true);
        homePage = prefs.getString("home", "file:///android_asset/index.html");
        searchEngine = prefs.getString("engine", "https://www.google.com/search?q=");
        zoomLevel = prefs.getInt("zoom", 100);

        // Dark/Light mode
        AppCompatDelegate.setDefaultNightMode(isDark ?
            AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);

        // Display cutout
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        // Edge-to-edge
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.parseColor(isDark ? "#0d2d42" : "#e8f4f8"));
        new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView())
            .setAppearanceLightStatusBars(!isDark);

        setContentView(R.layout.activity_main);

        // Safe area insets for notch
        topBar = findViewById(R.id.topbar);
        ViewCompat.setOnApplyWindowInsetsListener(topBar, (v, insets) -> {
            int top = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout()).top;
            v.setPadding(v.getPaddingLeft(), top, v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });

        bindViews();
        requestPerms();
        setupWebView();
        setupUrlBar();
        setupButtons();

        // First tab
        tabs.add(new String[]{homePage, "New Tab"});
        loadUrl(homePage);
        updateTabDots();
    }

    private void bindViews() {
        webView      = findViewById(R.id.webview);
        urlBar       = findViewById(R.id.url_bar);
        progressBar  = findViewById(R.id.progress_bar);
        swipeRefresh = findViewById(R.id.swipe_refresh);
        btnBack      = findViewById(R.id.btn_back);
        btnForward   = findViewById(R.id.btn_forward);
        btnReload    = findViewById(R.id.btn_reload);
        btnHome      = findViewById(R.id.btn_home);
        btnQr        = findViewById(R.id.btn_qr);
        btnVoice     = findViewById(R.id.btn_voice);
        btnSettings  = findViewById(R.id.btn_settings);
        btnIncognito = findViewById(R.id.btn_incognito);
        btnTabs      = findViewById(R.id.btn_tabs);
        suggestList  = findViewById(R.id.suggest_list);
        pageTitle    = findViewById(R.id.page_title);
        lockIcon     = findViewById(R.id.lock_icon);
        tabDots      = findViewById(R.id.tab_dots);
    }

    private void requestPerms() {
        String[] perms = {
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        };
        List<String> needed = new ArrayList<>();
        for (String p : perms)
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED)
                needed.add(p);
        if (!needed.isEmpty())
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == REQ_PERM && geoCallback != null) {
            boolean ok = r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED;
            geoCallback.invoke(geoOrigin, ok, true);
            geoCallback = null; geoOrigin = null;
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setGeolocationEnabled(true);
        ws.setGeolocationDatabasePath(getFilesDir().getPath());
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setSupportZoom(true);
        ws.setSupportMultipleWindows(false);
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(true);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setSavePassword(true);
        ws.setSaveFormData(true);
        ws.setTextZoom(zoomLevel);
        // Standard Chrome UA — prevents app redirects for YouTube/Facebook
        ws.setUserAgentString(
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        );

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, Bitmap fav) {
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setProgress(10);
                if (!url.startsWith("file://")) urlBar.setText(url);
                lockIcon.setText(url.startsWith("https://") ? "🔒" : "🔓");
                updateNav();
                if (activeTab < tabs.size()) tabs.get(activeTab)[0] = url;
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                progressBar.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                if (!url.startsWith("file://")) urlBar.setText(url);
                updateNav();
                // Incognito: clear after each page
                if (isIncognito) clearData();
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String url = req.getUrl().toString();
                // Block app intent redirects — keep in browser
                if (url.startsWith("intent://") || url.startsWith("fb://") ||
                    url.startsWith("youtube://") || url.startsWith("vnd.youtube:") ||
                    url.startsWith("market://")) {
                    // Try https instead
                    String https = url.replaceFirst("^[a-z]+://", "https://");
                    v.loadUrl(https);
                    return true;
                }
                v.loadUrl(url);
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                progressBar.setProgress(p);
                progressBar.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
            }
            @Override
            public void onReceivedTitle(WebView v, String title) {
                pageTitle.setText(title);
                if (activeTab < tabs.size()) tabs.get(activeTab)[1] = title;
            }
            // Geolocation — auto allow
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                if (ContextCompat.checkSelfPermission(MainActivity.this,
                        Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    cb.invoke(origin, true, true);
                } else {
                    geoCallback = cb; geoOrigin = origin;
                    requestPerms();
                }
            }
            // All permissions — allow
            @Override
            public void onPermissionRequest(PermissionRequest req) {
                req.grant(req.getResources());
            }
            // File upload
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                fileCallback = cb;
                try { startActivityForResult(p.createIntent(), REQ_FILE); }
                catch (Exception e) { fileCallback = null; return false; }
                return true;
            }
        });

        swipeRefresh.setOnRefreshListener(() -> webView.reload());
        swipeRefresh.setColorSchemeColors(Color.parseColor("#1a8fa8"), Color.parseColor("#f9d44a"));
        swipeRefresh.setProgressBackgroundColorSchemeColor(Color.parseColor("#0d2d42"));
    }

    private void setupUrlBar() {
        // Show suggestions when focused
        urlBar.setOnFocusChangeListener((v, focused) -> {
            if (focused) {
                urlBar.selectAll();
                showSuggestions("");
            } else {
                suggestList.setVisibility(View.GONE);
            }
        });

        // Filter suggestions as typing
        urlBar.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (urlBar.hasFocus()) showSuggestions(s.toString());
            }
            public void afterTextChanged(Editable s) {}
        });

        // Go on Enter
        urlBar.setOnEditorActionListener((v, id, event) -> {
            goToUrl(urlBar.getText().toString());
            urlBar.clearFocus();
            return true;
        });

        // Click suggestion
        suggestList.setOnItemClickListener((p, v, pos, id) -> {
            goToUrl((String) suggestList.getAdapter().getItem(pos));
            suggestList.setVisibility(View.GONE);
            urlBar.clearFocus();
        });
    }

    private void showSuggestions(String q) {
        List<String> list = new ArrayList<>();
        if (q.isEmpty()) {
            list.addAll(Arrays.asList(MY_URLS));
        } else {
            for (String url : MY_URLS)
                if (url.toLowerCase().contains(q.toLowerCase())) list.add(url);
        }
        if (list.isEmpty()) { suggestList.setVisibility(View.GONE); return; }
        suggestList.setAdapter(new ArrayAdapter<>(this, R.layout.suggest_item, list));
        suggestList.setVisibility(View.VISIBLE);
    }

    private void setupButtons() {
        btnBack.setOnClickListener(v -> { if (webView.canGoBack()) webView.goBack(); });
        btnForward.setOnClickListener(v -> { if (webView.canGoForward()) webView.goForward(); });
        btnReload.setOnClickListener(v -> {
            if (webView.getProgress() < 100) webView.stopLoading();
            else webView.reload();
        });
        btnHome.setOnClickListener(v -> goToUrl(homePage));

        // QR Scanner
        btnQr.setOnClickListener(v -> openQrScanner());

        // Voice Search
        btnVoice.setOnClickListener(v -> startVoice());

        // Incognito
        btnIncognito.setOnClickListener(v -> toggleIncognito());

        // Tabs
        btnTabs.setOnClickListener(v -> showTabs());

        // Settings
        btnSettings.setOnClickListener(v -> showSettings());
    }

    // ── Navigation ──
    private void goToUrl(String input) {
        input = input.trim();
        if (input.isEmpty()) return;
        String url;
        if (input.startsWith("http://") || input.startsWith("https://") || input.startsWith("file://"))
            url = input;
        else if (input.matches("^[\\w.-]+\\.[a-z]{2,}.*") && !input.contains(" "))
            url = "https://" + input;
        else
            url = searchEngine + Uri.encode(input);
        loadUrl(url);
        urlBar.clearFocus();
        suggestList.setVisibility(View.GONE);
    }

    private void loadUrl(String url) {
        webView.loadUrl(url);
        if (!url.startsWith("file://")) urlBar.setText(url);
    }

    private void updateNav() {
        btnBack.setAlpha(webView.canGoBack() ? 1f : 0.3f);
        btnForward.setAlpha(webView.canGoForward() ? 1f : 0.3f);
        btnBack.setEnabled(webView.canGoBack());
        btnForward.setEnabled(webView.canGoForward());
    }

    // ── QR Scanner (using Google ML Kit Intent / ZXing App) ──
    private void openQrScanner() {
        // Try ZXing app first, fallback to camera
        try {
            Intent intent = new Intent("com.google.zxing.client.android.SCAN");
            intent.putExtra("SCAN_MODE", "QR_CODE_MODE,PRODUCT_MODE,PDF417_MODE,DATA_MATRIX_MODE");
            startActivityForResult(intent, REQ_QR);
        } catch (Exception e) {
            // Fallback: open camera and let user scan
            new AlertDialog.Builder(this)
                .setTitle("📷 QR Scanner")
                .setMessage("ZXing Barcode Scanner app নেই।\n\nPlay Store থেকে 'Barcode Scanner' ইন্সটল করুন অথবা নিচে ম্যানুয়ালি URL দিন।")
                .setPositiveButton("Play Store", (d, w) ->
                    goToUrl("https://play.google.com/store/apps/details?id=com.google.zxing.client.android"))
                .setNegativeButton("Cancel", null)
                .show();
        }
    }

    // ── Voice Search ──
    private void startVoice() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "🎤 বলুন...");
        try { startActivityForResult(intent, REQ_VOICE); }
        catch (Exception e) { Toast.makeText(this, "Voice search নেই", Toast.LENGTH_SHORT).show(); }
    }

    // ── Incognito ──
    private void toggleIncognito() {
        isIncognito = !isIncognito;
        btnIncognito.setAlpha(isIncognito ? 1f : 0.45f);
        if (isIncognito) {
            webView.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
            Toast.makeText(this, "🕵️ Incognito ON — History সেভ হবে না", Toast.LENGTH_SHORT).show();
            topBar.setBackgroundColor(Color.parseColor("#1a0a2e"));
        } else {
            webView.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
            Toast.makeText(this, "🌊 Normal Mode", Toast.LENGTH_SHORT).show();
            topBar.setBackgroundColor(Color.parseColor("#0d2d42"));
        }
    }

    // ── Tabs ──
    private void showTabs() {
        String[] items = new String[tabs.size() + 2];
        for (int i = 0; i < tabs.size(); i++)
            items[i] = (i == activeTab ? "▶ " : "  ") + tabs.get(i)[1];
        items[tabs.size()]     = "+ New Tab";
        items[tabs.size() + 1] = "🕵️ New Incognito Tab";

        new AlertDialog.Builder(this)
            .setTitle("Tabs (" + tabs.size() + ")")
            .setItems(items, (d, w) -> {
                if (w < tabs.size()) {
                    activeTab = w;
                    loadUrl(tabs.get(w)[0]);
                } else if (w == tabs.size()) {
                    tabs.add(new String[]{homePage, "New Tab"});
                    activeTab = tabs.size() - 1;
                    loadUrl(homePage);
                    updateTabDots();
                } else {
                    toggleIncognito();
                    tabs.add(new String[]{homePage, "Incognito"});
                    activeTab = tabs.size() - 1;
                    loadUrl(homePage);
                    updateTabDots();
                }
            })
            .setNegativeButton("Close Current", (d, w) -> {
                if (tabs.size() > 1) {
                    tabs.remove(activeTab);
                    activeTab = Math.min(activeTab, tabs.size() - 1);
                    loadUrl(tabs.get(activeTab)[0]);
                    updateTabDots();
                }
            })
            .show();
    }

    private void updateTabDots() {
        if (tabDots == null) return;
        tabDots.removeAllViews();
        int dp4 = (int)(4 * getResources().getDisplayMetrics().density);
        int dp8 = dp4 * 2;
        for (int i = 0; i < Math.min(tabs.size(), 8); i++) {
            View dot = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp8, dp8);
            lp.setMargins(dp4, 0, dp4, 0);
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(i == activeTab ? R.drawable.dot_active : R.drawable.dot_inactive);
            tabDots.addView(dot);
        }
    }

    // ── Settings ──
    private void showSettings() {
        String[] opts = {
            isDark ? "☀️ Light Mode" : "🌙 Dark Mode",
            "🔍 Zoom: " + zoomLevel + "%",
            "🏠 Home Page সেট করুন",
            "🔎 Search Engine: " + getEngineName(),
            "🔍 Find in Page",
            "🗑️ সব Data Clear করুন",
            "🔑 Saved Passwords",
            "ℹ️ About Dharla Browser"
        };
        new AlertDialog.Builder(this)
            .setTitle("⚙️ Settings")
            .setItems(opts, (d, w) -> {
                switch (w) {
                    case 0: toggleTheme(); break;
                    case 1: showZoom(); break;
                    case 2: showHomePage(); break;
                    case 3: showEngines(); break;
                    case 4: showFind(); break;
                    case 5: clearData(); Toast.makeText(this,"✅ সব Data মুছে গেছে",Toast.LENGTH_SHORT).show(); break;
                    case 6: showPasswords(); break;
                    case 7: showAbout(); break;
                }
            }).show();
    }

    private void toggleTheme() {
        isDark = !isDark;
        prefs.edit().putBoolean("dark", isDark).apply();
        AppCompatDelegate.setDefaultNightMode(isDark ?
            AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        recreate();
    }

    private void showZoom() {
        String[] zooms = {"75%","85%","100%","110%","125%","150%","175%","200%"};
        int[] vals      = {75,   85,   100,  110,  125,  150,  175,  200};
        new AlertDialog.Builder(this)
            .setTitle("🔍 Zoom Level")
            .setItems(zooms, (d, w) -> {
                zoomLevel = vals[w];
                prefs.edit().putInt("zoom", zoomLevel).apply();
                webView.getSettings().setTextZoom(zoomLevel);
            }).show();
    }

    private void showHomePage() {
        final EditText et = new EditText(this);
        et.setText(homePage);
        et.setTextColor(isDark ? Color.WHITE : Color.BLACK);
        et.setHint("https://...");
        new AlertDialog.Builder(this)
            .setTitle("🏠 Home Page")
            .setView(et)
            .setPositiveButton("Save", (d, w) -> {
                homePage = et.getText().toString().trim();
                prefs.edit().putString("home", homePage).apply();
                Toast.makeText(this, "✅ Home page saved", Toast.LENGTH_SHORT).show();
            }).show();
    }

    private void showEngines() {
        String[] names = {"Google","Bing","DuckDuckGo","Yahoo","Yandex","Brave","Baidu"};
        String[] urls  = {
            "https://www.google.com/search?q=",
            "https://www.bing.com/search?q=",
            "https://duckduckgo.com/?q=",
            "https://search.yahoo.com/search?p=",
            "https://yandex.com/search/?text=",
            "https://search.brave.com/search?q=",
            "https://www.baidu.com/s?wd="
        };
        new AlertDialog.Builder(this)
            .setTitle("🔎 Search Engine")
            .setItems(names, (d, w) -> {
                searchEngine = urls[w];
                prefs.edit().putString("engine", searchEngine).apply();
                Toast.makeText(this, names[w] + " selected ✅", Toast.LENGTH_SHORT).show();
            }).show();
    }

    private String getEngineName() {
        if (searchEngine.contains("bing")) return "Bing";
        if (searchEngine.contains("duck")) return "DuckDuckGo";
        if (searchEngine.contains("yahoo")) return "Yahoo";
        if (searchEngine.contains("yandex")) return "Yandex";
        if (searchEngine.contains("brave")) return "Brave";
        if (searchEngine.contains("baidu")) return "Baidu";
        return "Google";
    }

    private void showFind() {
        final EditText et = new EditText(this);
        et.setHint("Search text...");
        et.setTextColor(isDark ? Color.WHITE : Color.BLACK);
        new AlertDialog.Builder(this)
            .setTitle("🔍 Find in Page")
            .setView(et)
            .setPositiveButton("Find ↓", (d, w) -> {
                webView.findAllAsync(et.getText().toString());
                webView.findNext(true);
            })
            .setNeutralButton("↑", (d, w) -> webView.findNext(false))
            .setNegativeButton("Close", (d, w) -> webView.clearMatches())
            .show();
        et.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){ webView.findAllAsync(s.toString()); }
            public void afterTextChanged(Editable s){}
        });
    }

    private void showPasswords() {
        String pw = prefs.getString("passwords", "");
        new AlertDialog.Builder(this)
            .setTitle("🔑 Saved Passwords")
            .setMessage(pw.isEmpty() ? "No saved passwords." : pw)
            .setPositiveButton("OK", null)
            .setNegativeButton("Clear", (d, w) -> prefs.edit().remove("passwords").apply())
            .show();
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
            .setTitle("🌊 Dharla Browser v2.0")
            .setMessage(
                "ধরলা নদীর অনুপ্রেরণায়\n\n" +
                "👨‍💻 Developer:\n" +
                "Engr. Md. Jahid Hasan (CSE)\n" +
                "Diploma in Computer Engineering\n" +
                "B.Sc in CSE (RSTU)\n\n" +
                "📧 jahidcsekurigram@gmail.com\n" +
                "📞 01792-940269\n" +
                "🌐 jahidcse.vercel.app"
            )
            .setPositiveButton("OK", null)
            .setNeutralButton("Visit Website", (d, w) -> goToUrl("https://jahidcse.vercel.app/"))
            .show();
    }

    // ── Clear Data ──
    private void clearData() {
        webView.clearCache(true);
        webView.clearHistory();
        webView.clearFormData();
        webView.clearSslPreferences();
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        WebStorage.getInstance().deleteAllData();
    }

    // ── Activity Results ──
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);

        if (req == REQ_QR && res == RESULT_OK && data != null) {
            String result = data.getStringExtra("SCAN_RESULT");
            if (result != null) {
                if (result.startsWith("http://") || result.startsWith("https://"))
                    goToUrl(result);
                else
                    new AlertDialog.Builder(this)
                        .setTitle("📷 QR Result")
                        .setMessage(result)
                        .setPositiveButton("Search", (d, w) -> goToUrl(result))
                        .setNegativeButton("Copy & Close", null)
                        .show();
            }
        }

        if (req == REQ_VOICE && res == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) goToUrl(results.get(0));
        }

        if (req == REQ_FILE) {
            if (fileCallback != null) {
                fileCallback.onReceiveValue(res == RESULT_OK && data != null ?
                    new Uri[]{data.getData()} : null);
                fileCallback = null;
            }
        }
    }

    // ── Back press — exit dialog ──
    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) { webView.goBack(); return; }
        new AlertDialog.Builder(this)
            .setTitle("🌊 Dharla Browser বন্ধ করবেন?")
            .setMessage("Exit করলে সব Cache, Cookie, History মুছে যাবে।")
            .setPositiveButton("Exit & Clear", (d, w) -> { clearData(); finish(); })
            .setNegativeButton("Cancel", null)
            .show();
    }

    @Override
    protected void onDestroy() {
        clearData();
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}
