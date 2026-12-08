package io.github.oondraa.opensosactv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * OpenSosacTV pro Android TV: web OpenSosacTV na celou obrazovku, ovládaný ovladačem.
 *
 * Web už ovladač umí (šipky, OK, Zpět, tlačítka přehrávání). Aplikace k tomu přidává:
 *  - Zpět z ovladače posílá webu jako klávesu GoBack (Android ji jinak webu nedá),
 *  - most OsctvAndroid: exit() zavře aplikaci (Zpět na Domů), playing() drží obrazovku zapnutou,
 *  - značku "OpenSosacTV-TV" v user agentu, podle které web vypne dotykové ovládání.
 * Obsah je vždy aktuální web, takže aplikaci není potřeba aktualizovat s každou změnou.
 */
public class MainActivity extends Activity {

    private static final String UA_MARK = " OpenSosacTV-TV/" + BuildConfig.VERSION_NAME;

    /** Hlídá přehrávání videa, ať televize během filmu nezhasne. */
    private static final String PLAYBACK_WATCH =
            "(function(){if(window.__osctvWatch)return;window.__osctvWatch=1;"
            + "var f=function(){var v=[].slice.call(document.querySelectorAll('video'));"
            + "OsctvAndroid.playing(v.some(function(x){return !x.paused&&!x.ended;}));};"
            + "['play','playing','pause','ended','emptied'].forEach(function(t){document.addEventListener(t,f,true);});})();";

    private static final String BACK_KEY =
            "(function(){var t=document.activeElement||document.body;"
            + "var o={key:'GoBack',code:'GoBack',bubbles:true,cancelable:true};"
            + "t.dispatchEvent(new KeyboardEvent('keydown',o));t.dispatchEvent(new KeyboardEvent('keyup',o));})();";

    private WebView web;
    private FrameLayout root;
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(5, 5, 5));
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(5, 5, 5));
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        hideSystemBars();

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(s.getUserAgentString() + UA_MARK);

        web.addJavascriptInterface(new Bridge(), "OsctvAndroid");
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(BuildConfig.APP_URL);
        web.requestFocus();
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                if (fullscreenView != null) exitFullscreen();
                else web.evaluateJavascript(BACK_KEY, null);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        web.resumeTimers();
    }

    @Override
    protected void onPause() {
        // Ztlumí a pozastaví video, když se odejde na domovskou obrazovku TV.
        web.onPause();
        web.pauseTimers();
        setKeepScreenOn(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        root.removeView(web);
        web.destroy();
        super.onDestroy();
    }

    private void setKeepScreenOn(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void exitFullscreen() {
        if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
    }

    private void showError() {
        String html = "<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width'>"
                + "<style>body{margin:0;height:100vh;display:flex;align-items:center;justify-content:center;background:#050505;"
                + "color:#f5f5f7;font:28px system-ui,sans-serif;text-align:center}p{color:rgba(235,235,245,.64);font-size:22px}"
                + "button{margin-top:28px;font:600 24px system-ui,sans-serif;padding:18px 44px;border:0;border-radius:999px;"
                + "background:#f5f5f7;color:#0a0a0a}button:focus{outline:4px solid #ff5a36;outline-offset:4px}</style></head>"
                + "<body><div><div>OpenSosacTV se nepodařilo načíst</div><p>Zkontroluj připojení k internetu.</p>"
                + "<button autofocus onclick=\"location.href='" + BuildConfig.APP_URL + "'\">Zkusit znovu</button></div>"
                + "<script>document.querySelector('button').focus()</script></body></html>";
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    private class Bridge {
        @JavascriptInterface
        public void exit() {
            runOnUiThread(MainActivity.this::finish);
        }

        @JavascriptInterface
        public void playing(boolean on) {
            runOnUiThread(() -> setKeepScreenOn(on));
        }
    }

    private class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            String app = Uri.parse(BuildConfig.APP_URL).getHost();
            if (app != null && app.equals(url.getHost())) return false;
            if ("http".equals(url.getScheme()) || "https".equals(url.getScheme())) {
                // Cizí odkazy (třeba Streamuj kvůli VIP) otevřít v prohlížeči TV, pokud nějaký je.
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, url));
                } catch (Exception ignored) {
                }
                return true;
            }
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            view.evaluateJavascript(PLAYBACK_WATCH, null);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) showError();
        }
    }

    private class Chrome extends WebChromeClient {
        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            if (fullscreenView != null) {
                callback.onCustomViewHidden();
                return;
            }
            fullscreenView = view;
            fullscreenCallback = callback;
            root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            web.setVisibility(View.GONE);
            hideSystemBars();
        }

        @Override
        public void onHideCustomView() {
            if (fullscreenView == null) return;
            root.removeView(fullscreenView);
            fullscreenView = null;
            fullscreenCallback = null;
            web.setVisibility(View.VISIBLE);
            web.requestFocus();
        }
    }
}
