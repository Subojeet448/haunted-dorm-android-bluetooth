package com.hauntedbt.app;

import android.Manifest;
import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.*;
import java.io.*;
import java.util.HashMap;

public class MainActivity extends Activity {
    private WebView web;
    private BtBridge bridge;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        bridge = new BtBridge(this, web);
        web.addJavascriptInterface(bridge, "HDBT");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String path = r.getUrl().getPath();
                if ("app.local".equals(r.getUrl().getHost()) && path != null) {
                    try {
                        InputStream in = getAssets().open("www" + path);
                        return new WebResourceResponse(mime(path), "UTF-8", in);
                    } catch (IOException ignored) { }
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                        new HashMap<>(), new ByteArrayInputStream(new byte[0]));
            }
        });
        if (Build.VERSION.SDK_INT >= 31) requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
        web.loadUrl("https://app.local/h5games/game/haunted-dorm/index.html");
    }

    private static String mime(String p) {
        String e = p.substring(p.lastIndexOf('.') + 1);
        switch (e) {
            case "html": return "text/html";
            case "js": return "application/javascript";
            case "json": case "atlas": return "application/json";
            case "png": return "image/png";
            case "jpg": return "image/jpeg";
            case "ogg": return "audio/ogg";
            case "mp3": return "audio/mpeg";
            default: return "application/octet-stream";
        }
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) web.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override public void onBackPressed() { moveTaskToBack(true); }

    @Override protected void onDestroy() { bridge.stop(); web.destroy(); super.onDestroy(); }
}
