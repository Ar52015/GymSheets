// GymSheets Android wrapper. SPDX-License-Identifier: GPL-3.0-or-later
package com.ar52015.gymsheet;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1, REQ_SAVE = 2;
    private WebView web;
    private ValueCallback<Uri[]> pickCallback;
    private String pendingBackup;
    private static volatile MainActivity live;
    private static volatile boolean front;
    private boolean askedNotif;

    static boolean isInFront() { return front; }

    /** A notification button changed the timer: let the page pick it up now if it's running. */
    static void ping() {
        final MainActivity a = live;
        if (a == null) return;
        a.runOnUiThread(new Runnable() { public void run() { if (a.web != null) a.web.evaluateJavascript("window.gsNative&&gsNative()", null); } });
    }

    @Override
    protected void onResume() {
        super.onResume();
        front = true;
        if (web != null) web.evaluateJavascript("window.gsNative&&gsNative()", null);
    }

    @Override
    protected void onPause() {
        front = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (live == this) live = null;
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        live = this;
        web = new WebView(this);
        setContentView(web);
        applyBars();
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.setBackgroundColor(isNight() ? 0xFF0E0F11 : Color.WHITE);
        web.addJavascriptInterface(new Bridge(), "GymsheetAndroid");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                Uri u = Uri.parse(url);
                if ("file".equals(u.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (pickCallback != null) pickCallback.onReceiveValue(null);
                pickCallback = cb;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try { startActivityForResult(i, REQ_PICK); } catch (Exception e) { pickCallback = null; return false; }
                return true;
            }
        });
        if (state != null) web.restoreState(state);
        else web.loadUrl("file:///android_asset/index.html");
    }

    private boolean isNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private void applyBars() {
        Window w = getWindow();
        boolean night = isNight();
        int bg = night ? 0xFF0E0F11 : Color.WHITE;
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(night ? 0xFF16181C : 0xFFF4F5F7);
        int flags = 0;
        if (!night) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (android.os.Build.VERSION.SDK_INT >= 26) flags |= 0x00000010; // SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        w.getDecorView().setSystemUiVisibility(flags);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyBars();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        // Once allowed, show the notification for a workout that is already running.
        if (req == 3 && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED)
            TimerKit.refresh(getApplicationContext(), TimerKit.state(getApplicationContext()));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK) {
            if (pickCallback != null) {
                Uri u = (res == RESULT_OK && data != null) ? data.getData() : null;
                pickCallback.onReceiveValue(u != null ? new Uri[]{u} : null);
                pickCallback = null;
            }
        } else if (req == REQ_SAVE) {
            String json = pendingBackup;
            pendingBackup = null;
            if (res != RESULT_OK || data == null || data.getData() == null || json == null) return;
            try (OutputStream o = getContentResolver().openOutputStream(data.getData(), "wt")) {
                o.write(json.getBytes(StandardCharsets.UTF_8));
                toastJs("Backup saved");
            } catch (Exception e) {
                toastJs("Could not save the backup");
            }
        }
    }

    private void toastJs(String msg) {
        web.evaluateJavascript("window.gsToast&&gsToast(" + org.json.JSONObject.quote(msg) + ")", null);
    }

    private class Bridge {
        @JavascriptInterface
        public void saveBackup(final String json, final String name) {
            runOnUiThread(new Runnable() {
                public void run() {
                    pendingBackup = json;
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/json");
                    i.putExtra(Intent.EXTRA_TITLE, name);
                    try { startActivityForResult(i, REQ_SAVE); } catch (Exception e) { toastJs("No file picker available"); }
                }
            });
        }

        @JavascriptInterface
        public void timer(String json) {
            TimerKit.apply(getApplicationContext(), json);
            if (!askedNotif && json.contains("\"on\":true") && android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                askedNotif = true;
                runOnUiThread(new Runnable() { public void run() { requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3); } });
            }
        }

        @JavascriptInterface
        public String takeEvents() { return TimerKit.takeEvents(getApplicationContext()); }

        @JavascriptInterface
        public void testAlert(boolean vib, boolean snd, boolean ear) { TimerKit.buzz(getApplicationContext(), vib, snd, ear); }

        @JavascriptInterface
        public boolean earphones() { return TimerKit.earphones(getApplicationContext()); }

        @JavascriptInterface
        public void copy(String text) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("GymSheets", text));
        }
    }
}
