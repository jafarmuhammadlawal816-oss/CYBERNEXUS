package com.cybernexus.app;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.JsResult;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
import android.graphics.Color;
import android.view.Window;
import android.view.WindowManager;
import org.json.JSONObject;

public class NexusWorldMapActivity extends Activity {
    public static final String EXTRA_ORIGIN = "nexus_world_origin";
    public static final String EXTRA_DESTINATION = "nexus_world_destination";
    public static final String EXTRA_PLACE = "nexus_world_place";
    public static final String EXTRA_LAYER = "nexus_world_layer";
    public static final String EXTRA_TRAVEL_MODE = "nexus_world_travel_mode";
    public static final String EXTRA_MAP_ACTION = "nexus_world_map_action";
    public static final String EXTRA_MAP_VALUE = "nexus_world_map_value";

    private WebView webView;
    private String origin = "";
    private String destination = "";
    private String place = "";
    private String layer = "street";
    private String mapAction = "";
    private String mapValue = "";
    private String travelMode = "driving";
    private TextToSpeech routeSpeaker;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        window.setStatusBarColor(Color.rgb(3, 3, 7));
        window.setNavigationBarColor(Color.rgb(3, 3, 7));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        origin = getIntent().getStringExtra(EXTRA_ORIGIN);
        destination = getIntent().getStringExtra(EXTRA_DESTINATION);
        place = getIntent().getStringExtra(EXTRA_PLACE);
        layer = getIntent().getStringExtra(EXTRA_LAYER);
        mapAction = getIntent().getStringExtra(EXTRA_MAP_ACTION);
        mapValue = getIntent().getStringExtra(EXTRA_MAP_VALUE);
        travelMode = getIntent().getStringExtra(EXTRA_TRAVEL_MODE);
        if (origin == null) origin = "";
        if (destination == null) destination = "";
        if (place == null) place = "";
        if (layer == null) layer = "street";
        if (mapAction == null) mapAction = "";
        if (mapValue == null) mapValue = "";
        if (travelMode == null) travelMode = "driving";

        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(5, 7, 13));
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setUserAgentString(webView.getSettings().getUserAgentString() + " CYBERNEXUS/1.0 (NEXUS WORLD)");
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(false);
        webView.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        routeSpeaker = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) routeSpeaker.setLanguage(Locale.getDefault());
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                if (message != null && message.startsWith("NEXUS_ROUTE_RESULT|")) {
                    try {
                        JSONObject data = new JSONObject(message.substring("NEXUS_ROUTE_RESULT|".length()));
                        double km = data.optDouble("distanceKm", 0);
                        int mins = data.optInt("durationMinutes", 0);
                        String from = data.optString("origin", "origin");
                        String to = data.optString("destination", "destination");
                        String duration = mins >= 60 ? (mins / 60) + " hours and " + (mins % 60) + " minutes" : mins + " minutes";
                        String mode = data.optString("travelMode", travelMode);
                        String spoken = "flight".equals(mode)
                                ? "Boss, the estimated straight-line flight distance from " + from + " to " + to
                                    + " is " + Math.round(km) + " kilometres, with an approximate airborne time of " + duration
                                    + " at a typical cruise-speed assumption. Airport procedures, wind, routing and layovers are not included."
                                : "Boss, the estimated driving route from " + from + " to " + to
                                    + " is " + Math.round(km) + " kilometres and approximately " + duration
                                    + ". This estimate does not include live traffic or stops.";
                        boolean outputMuted = getSharedPreferences("nexus", MODE_PRIVATE).getBoolean("speech_muted", false);
                        if (routeSpeaker != null && !outputMuted) routeSpeaker.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "nexus-world-route");
                    } catch (Exception ignored) { }
                    result.confirm();
                    return true;
                }
                result.confirm();
                return true;
            }
        });
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if ("satellite".equals(layer) || "terrain".equals(layer) || "3d".equals(layer)) {
                    view.evaluateJavascript("window.NEXUS_MAP && window.NEXUS_MAP.setLayer(" + JSONObject.quote(layer) + ")", null);
                }
                if (!mapAction.isEmpty()) {
                    String script = "window.NEXUS_MAP && window.NEXUS_MAP.command("
                            + JSONObject.quote(mapAction) + "," + JSONObject.quote(mapValue) + ")";
                    view.evaluateJavascript(script, null);
                    mapAction = "";
                    mapValue = "";
                }
                if (!origin.isEmpty() && !destination.isEmpty()) {
                    view.evaluateJavascript("window.NEXUS_MAP && window.NEXUS_MAP.showRoute("
                            + JSONObject.quote(origin) + "," + JSONObject.quote(destination) + "," + JSONObject.quote(travelMode) + ")", null);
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
        if (routeSpeaker != null) { routeSpeaker.stop(); routeSpeaker.shutdown(); routeSpeaker = null; }
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}