package com.cybernexus.app;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.graphics.Color;
import android.view.Window;
import android.view.WindowManager;
import org.json.JSONObject;

public class NexusWorldMapActivity extends Activity {
    public static final String EXTRA_ORIGIN = "nexus_world_origin";
    public static final String EXTRA_DESTINATION = "nexus_world_destination";
    public static final String EXTRA_PLACE = "nexus_world_place";

    private WebView webView;
    private String origin = "";
    private String destination = "";
    private String place = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        window.setStatusBarColor(Color.rgb(3, 3, 7));
        window.setNavigationBarColor(Color.rgb(3, 3, 7));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        origin = getIntent().getStringExtra(EXTRA_ORIGIN);
        destination = getIntent().getStringExtra(EXTRA_DESTINATION);
        place = getIntent().getStringExtra(EXTRA_PLACE);
        if (origin == null) origin = "";
        if (destination == null) destination = "";
        if (place == null) place = "";

        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(5, 7, 13));
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(false);
        webView.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (!origin.isEmpty() && !destination.isEmpty()) {
                    view.evaluateJavascript("window.NEXUS_MAP && window.NEXUS_MAP.showRoute("
                            + JSONObject.quote(origin) + "," + JSONObject.quote(destination) + ")", null);
                } else if (!place.isEmpty()) {
                    view.evaluateJavascript("window.NEXUS_MAP && window.NEXUS_MAP.search("
                            + JSONObject.quote(place) + ")", null);
                }
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/nexus_world_map.html");
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}