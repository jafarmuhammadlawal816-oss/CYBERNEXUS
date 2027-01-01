package com.cybernexus.app;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * User-initiated browser research collector.
 * Reads visible page text only in supported browsers while a mission is active.
 */
public final class NexusResearchService extends AccessibilityService {
    public static final String ACTION_START = "com.cybernexus.app.RESEARCH_START";
    public static final String ACTION_STOP = "com.cybernexus.app.RESEARCH_STOP";
    private static final String CHANNEL = "nexus_research";
    private static final int NOTIFICATION_ID = 8801;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<JSONObject> pages = new ArrayList<>();
    private final Set<String> visited = new HashSet<>();
    private String mission = "";
    private String worker = "";
    private boolean active = false;
    private boolean clickedFirstResult = false;
    private boolean finishing = false;
    private int capturedCount = 0;
    private int scrollSteps = 0;
    private int sourcePagesOpened = 0;
    private int captureRetries = 0;
    private boolean scrollingArticle = false;

    // Last observed browser/accessibility state, included in the research failure report.
    private String lastAccessibilityEventPackage = "none";
    private String lastActiveRootPackage = "none";
    private String lastCandidatePackage = "none";
    private int browserAccessibilityEvents = 0;
    private int interactiveWindowCount = -1;
    private int activeRootTextLength = -1;
    private int bestBrowserRootTextLength = -1;

    public static boolean isEnabled(Context context) {
        ComponentName expected = new ComponentName(context, NexusResearchService.class);
        String enabled = android.provider.Settings.Secure.getString(
                context.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && enabled.toLowerCase(Locale.ROOT)
                .contains(expected.flattenToString().toLowerCase(Locale.ROOT));
    }

    @Override public void onServiceConnected() {
        super.onServiceConnected();
        // Some browser builds expose page content only through interactive window roots.
        try {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                        | android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                        | android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
                setServiceInfo(info);
            }
        } catch (Exception ignored) { }
        SharedPreferences prefs = getSharedPreferences("nexus", MODE_PRIVATE);
        if (prefs.getBoolean("research_active", false)) beginMission();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            finishMission("Research stopped by Boss.");
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_START.equals(intent.getAction())) beginMission();
        return START_NOT_STICKY;
    }

    private void beginMission() {
        if (active) return;
        SharedPreferences prefs = getSharedPreferences("nexus", MODE_PRIVATE);
        mission = prefs.getString("research_mission", "").trim();
        worker = prefs.getString("research_worker", "").trim();
        if (mission.isEmpty() || !worker.startsWith("https://")) {
            finishMission("Research could not start: mission or secure Worker URL is missing.");
            return;
        }
        active = true;
        finishing = false;
        clickedFirstResult = false;
        capturedCount = 0;
        scrollSteps = 0;
        sourcePagesOpened = 0;
        captureRetries = 0;
        scrollingArticle = false;
        pages.clear();
        visited.clear();
        showResearchNotification("Preparing live browser research");
        handler.postDelayed(() -> {
            if (!active) return;
            try {
                String query = Uri.encode(mission);
                Intent browser = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://www.google.com/search?q=" + query));
                // Explicitly target Chrome. ACTION_VIEW without a package can be
                // intercepted by the Google app's search/deep-link handlers.
                browser.setPackage("com.android.chrome");
                browser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(browser);
                // Do not depend on Chrome delivering an accessibility event.
                // Some Android/browser combinations omit the first content event.
                handler.postDelayed(captureRunnable, 2200);
            } catch (Exception ex) {
                finishMission("Unable to open a browser: " + ex.getMessage());
            }
        }, 500);
        handler.postDelayed(() -> {
            if (active) finishMission("Research time limit reached. Preparing the evidence collected so far.");
        }, 180000);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!active || event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        lastAccessibilityEventPackage = pkg;
        browserAccessibilityEvents++;
        if (!isSupportedBrowser(pkg)) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_VIEW_SCROLLED
                && type != AccessibilityEvent.TYPE_VIEW_CLICKED
                && type != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return;
        handler.removeCallbacks(captureRunnable);
        handler.postDelayed(captureRunnable, 1800);
    }

    private final Runnable captureRunnable = new Runnable() {
        @Override public void run() {
            capturePage();
        }
    };

    private void capturePage() {
        if (!active) return;
        AccessibilityNodeInfo root = getBrowserRoot();
        if (root == null) {
            retryCapture("Waiting for the browser page to become accessible");
            return;
        }
        try {
            String pageUrl = findUrl(root);
            StringBuilder visible = new StringBuilder();
            appendVisibleText(root, visible, 0);
            String content = visible.toString().trim();
            if (isSensitivePage(pageUrl)) return;
            if (content.length() < 120) {
                retryCapture("Waiting for readable public page text");
                return;
            }
            captureRetries = 0;

            String key = pageUrl.isEmpty()
                    ? content.substring(0, Math.min(160, content.length())) : pageUrl;
            JSONObject existing = null;
            for (JSONObject item : pages) {
                if (key.equals(item.optString("url"))) { existing = item; break; }
            }
            if (existing == null) {
                JSONObject page = new JSONObject();
                page.put("url", pageUrl.isEmpty()
                        ? "URL not exposed by browser accessibility tree" : pageUrl);
                page.put("content", content.substring(0, Math.min(4500, content.length())));
                page.put("capturedAt", System.currentTimeMillis());
                pages.add(page);
                capturedCount++;
                existing = page;
                showResearchNotification("Collected " + capturedCount + " source page(s)");
            } else {
                String old = existing.optString("content", "");
                if (content.length() > old.length()) {
                    existing.put("content", content.substring(0, Math.min(4500, content.length())));
                    existing.put("lastScrolledAt", System.currentTimeMillis());
                }
            }

            String lowerContent = content.toLowerCase(Locale.ROOT);
            boolean searchPage = (pageUrl.contains("google.") && pageUrl.contains("/search"))
                    || pageUrl.contains("bing.com/search")
                    || (!clickedFirstResult && (lowerContent.contains("search results")
                        || lowerContent.contains("people also ask")
                        || lowerContent.contains("web results")
                        || lowerContent.contains("results for")));
            if (searchPage && !clickedFirstResult) {
                clickedFirstResult = clickFirstOrganicResult(root);
                if (clickedFirstResult) {
                    sourcePagesOpened++;
                    scrollingArticle = true;
                    scrollSteps = 0;
                    showResearchNotification("Opening a public source and reading the article");
                    handler.postDelayed(captureRunnable, 2200);
                } else {
                    showResearchNotification("Search results detected; waiting for a readable result link");
                    retryCapture("Waiting for a clickable search result");
                }
            } else if (!searchPage && (!pageUrl.isEmpty() || scrollingArticle)) {
                scrollingArticle = true;
                if (scrollSteps < 6) {
                    boolean moved = performScrollForward(root);
                    scrollSteps++;
                    showResearchNotification("Reading source " + sourcePagesOpened
                            + " · scroll " + scrollSteps + "/6");
                    if (moved) handler.postDelayed(captureRunnable, 1700);
                    else handler.postDelayed(() -> {
                        if (active) finishMission("Finished reading the accessible source page.");
                    }, 900);
                } else {
                    finishMission("Finished collecting the accessible source page.");
                }
            }
        } catch (Exception ex) {
            retryCapture("Browser page capture failed: " + ex.getClass().getSimpleName());
        } finally {
            root.recycle();
        }
    
    }

    /**
     * Chrome and some Android browser versions expose the active page in a
     * different interactive window from the service's default active root.
     * Check the available application windows before declaring the page unreadable.
     */
    private AccessibilityNodeInfo getBrowserRoot() {
        AccessibilityNodeInfo best = null;
        int bestLength = -1;
        String bestPackage = "none";
        interactiveWindowCount = -1;
        activeRootTextLength = -1;
        bestBrowserRootTextLength = -1;
        lastActiveRootPackage = "none";
        lastCandidatePackage = "none";

        AccessibilityNodeInfo activeRoot = getRootInActiveWindow();
        if (activeRoot != null) {
            CharSequence packageValue = activeRoot.getPackageName();
            String packageName = packageValue == null ? "" : packageValue.toString();
            lastActiveRootPackage = packageName.isEmpty() ? "unknown" : packageName;
            StringBuilder sample = new StringBuilder();
            appendVisibleText(activeRoot, sample, 0);
            activeRootTextLength = sample.length();
            if ((packageName.isEmpty() || isSupportedBrowser(packageName))
                    && sample.length() > bestLength) {
                best = activeRoot;
                bestLength = sample.length();
                bestPackage = packageName.isEmpty() ? "unknown" : packageName;
            } else {
                activeRoot.recycle();
            }
        }

        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            interactiveWindowCount = windows == null ? 0 : windows.size();
            if (windows != null) {
                for (AccessibilityWindowInfo window : windows) {
                    if (window == null || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    AccessibilityNodeInfo candidate = window.getRoot();
                    if (candidate == null) continue;
                    CharSequence packageValue = candidate.getPackageName();
                    String packageName = packageValue == null ? "" : packageValue.toString();
                    lastCandidatePackage = packageName.isEmpty() ? "unknown" : packageName;
                    if (!packageName.isEmpty() && !isSupportedBrowser(packageName)) {
                        candidate.recycle();
                        continue;
                    }
                    StringBuilder sample = new StringBuilder();
                    appendVisibleText(candidate, sample, 0);
                    if (sample.length() > bestLength) {
                        if (best != null) best.recycle();
                        best = candidate;
                        bestLength = sample.length();
                        bestPackage = packageName.isEmpty() ? "unknown" : packageName;
                    } else {
                        candidate.recycle();
                    }
                }
            }
        } catch (Exception ex) {
            lastCandidatePackage = "window-error:" + ex.getClass().getSimpleName();
        }

        bestBrowserRootTextLength = bestLength;
        if (best != null && bestPackage.equals("unknown")) {
            // Keep package diagnostics explicit when Android omits the root package.
            lastCandidatePackage = "root-package-unavailable";
        } else if (best != null) {
            lastCandidatePackage = bestPackage;
        }
        return best;
    }

    private String browserDiagnostic() {
        return "Browser diagnostics: last browser event=" + lastAccessibilityEventPackage
                + "; browser events=" + browserAccessibilityEvents
                + "; active root package=" + lastActiveRootPackage
                + "; active root readable characters=" + activeRootTextLength
                + "; interactive windows=" + interactiveWindowCount
                + "; selected browser root=" + lastCandidatePackage
                + "; selected root readable characters=" + bestBrowserRootTextLength + ".";
    }

    private void retryCapture(String status) {
        if (!active) return;
        if (captureRetries >= 10) {
            finishMission("The browser did not expose readable page content after repeated attempts. "
                    + status + " " + browserDiagnostic()
                    + " Confirm NEXUS Research accessibility is enabled for Chrome, then retry.");
            return;
        }
        captureRetries++;
        showResearchNotification(status + " · retry " + captureRetries + "/10"
                + " · " + browserDiagnostic());
        handler.removeCallbacks(captureRunnable);
        handler.postDelayed(captureRunnable, 1800);
    }

    private boolean performScrollForward(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isScrollable()
                && node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean moved = performScrollForward(child);
            child.recycle();
            if (moved) return true;
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
    }

    private boolean clickFirstOrganicResult(AccessibilityNodeInfo node) {
        if (node == null) return false;
        CharSequence raw = node.getText();
        String label = raw == null ? "" : raw.toString().trim();
        if (label.length() >= 28 && label.length() <= 180) {
            String lower = label.toLowerCase(Locale.ROOT);
            if (!lower.contains("sponsored") && !lower.contains("advertisement")
                    && !lower.equals("people also ask") && !lower.equals("feedback")) {
                AccessibilityNodeInfo candidate = node;
                for (int depth = 0; depth < 4 && candidate != null; depth++) {
                    if (candidate.isClickable()
                            && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                    candidate = candidate.getParent();
                }
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean clicked = clickFirstOrganicResult(child);
            child.recycle();
            if (clicked) return true;
        }
        return false;
    }

    private String findUrl(AccessibilityNodeInfo node) {
        if (node == null) return "";
        String id = node.getViewIdResourceName();
        CharSequence value = node.getText();
        if (id != null && (id.toLowerCase(Locale.ROOT).contains("url_bar")
                || id.toLowerCase(Locale.ROOT).contains("location_bar"))) {
            String candidate = value == null ? "" : value.toString().trim();
            if (candidate.startsWith("http")) return candidate;
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null) {
            String candidate = desc.toString().trim();
            if (candidate.startsWith("https://") || candidate.startsWith("http://")) return candidate;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            String found = findUrl(child);
            child.recycle();
            if (!found.isEmpty()) return found;
        }
        return "";
    }

    private void appendVisibleText(AccessibilityNodeInfo node, StringBuilder out, int depth) {
        if (node == null || depth > 45 || out.length() > 12000) return;
        CharSequence text = node.getText();
        if (text != null) {
            String value = text.toString().trim();
            if (value.length() >= 3 && !value.equalsIgnoreCase("search")) {
                if (out.length() > 0) out.append("\n");
                out.append(value);
            }
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null && desc.length() > 3 && out.length() < 12000) {
            out.append("\n").append(desc);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            appendVisibleText(child, out, depth + 1);
            child.recycle();
        }
    }

    private boolean isSensitivePage(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        String url = rawUrl.toLowerCase(Locale.ROOT);
        return url.contains("/login") || url.contains("/signin") || url.contains("/sign-in")
                || url.contains("/oauth") || url.contains("/account") || url.contains("/checkout")
                || url.contains("password");
    }

    private boolean isSupportedBrowser(String pkg) {
        return pkg.equals("com.android.chrome") || pkg.equals("org.mozilla.firefox")
                || pkg.equals("com.microsoft.emmx") || pkg.equals("com.brave.browser")
                || pkg.equals("com.opera.browser") || pkg.equals("com.sec.android.app.sbrowser")
                || pkg.equals("com.chrome.beta");
    }

    private void finishMission(String reason) {
        if (!active || finishing) return;
        finishing = true;
        active = false;
        handler.removeCallbacksAndMessages(null);
        getSharedPreferences("nexus", MODE_PRIVATE).edit().putBoolean("research_active", false).apply();
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
        if (pages.isEmpty()) {
            saveReport("NEXUS RESEARCH RESULT\n" + reason
                    + "\nNo readable public page content was collected. Check that an enabled supported browser was used and try again.");
            stopSelf();
            return;
        }
        // Keep the serialized request comfortably below the Worker 24 KB body limit.
        // Accessibility can collect many long pages; select a bounded evidence set.
        final JSONArray evidence = new JSONArray();
        final int evidenceLimit = Math.min(6, pages.size());
        for (int i = 0; i < evidenceLimit; i++) {
            JSONObject source = pages.get(i);
            JSONObject compact = new JSONObject();
            String sourceText = source.optString("content", "");
            try {
                compact.put("url", source.optString("url", "URL unavailable"));
                compact.put("content", sourceText.substring(0, Math.min(1300, sourceText.length())));
                evidence.put(compact);
            } catch (org.json.JSONException ignored) {
                // Skip a malformed evidence entry and continue with the remaining sources.
            }
        }
        final String prompt = "You are NEXUS CORE, producing an evidence-based research brief. "
                + "Use ONLY the browser evidence below. Do not invent facts, dates, statistics, authors, or URLs. "
                + "Separate observed source claims from your analysis. Cite every source with its exact URL. "
                + "If a URL was not exposed, label it URL unavailable and do not invent one. "
                + "Identify evidence limitations and conflicting claims. Give an executive summary, key findings, "
                + "technical explanation, practical implications, conclusion, and numbered references. "
                + "Research mission: " + mission + "\nCollection note: " + reason
                + "\nPages collected: " + pages.size()
                + "; source pages included in this bounded request: " + evidence.length()
                + "\nBROWSER EVIDENCE JSON:\n" + evidence.toString();
        new Thread(() -> {
            HttpURLConnection connection = null;
            String report;
            try {
                connection = (HttpURLConnection) new URL(worker + "/chat").openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(90000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                JSONArray messages = new JSONArray();
                messages.put(new JSONObject().put("role", "user").put("content", prompt));
                JSONObject payload = new JSONObject().put("messages", messages);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(payload.toString().getBytes("UTF-8"));
                }
                int status = connection.getResponseCode();
                java.io.InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                StringBuilder body = new StringBuilder();
                if (stream != null) {
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                }
                JSONObject result = new JSONObject(body.toString());
                if (status < 200 || status >= 300) throw new Exception(result.optString("error", "Worker returned HTTP " + status));
                report = "MISSION: " + mission + "\nPAGES COLLECTED: " + pages.size()
                        + "\n\n" + result.optString("reply", "The research model returned no report.");
            } catch (Exception ex) {
                report = "MISSION: " + mission + "\nPAGES COLLECTED: " + pages.size()
                        + "\nREPORT GENERATION FAILED: " + ex.getMessage()
                        + "\n\nCollected source evidence is stored locally only for this session.";
            } finally {
                if (connection != null) connection.disconnect();
            }
            saveReport(report);
            stopSelf();
        }).start();
    }

    private void saveReport(String report) {
        getSharedPreferences("nexus", MODE_PRIVATE).edit()
                .putString("research_report", report)
                .putBoolean("research_report_pending", true)
                .putBoolean("research_active", false).commit();
        // Return to CYBERNEXUS automatically so MainActivity can display and speak the report.
        try {
            Intent returnToApp = new Intent(this, MainActivity.class);
            returnToApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(returnToApp);
        } catch (Exception ignored) {
            // The report remains saved; the notification's content action is a manual fallback.
        }
    }

    private void showResearchNotification(String status) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "NEXUS live research", NotificationManager.IMPORTANCE_LOW));
        }
        Intent stop = new Intent(this, NexusResearchService.class).setAction(ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getService(this, 8802, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Intent openApp = new Intent(this, MainActivity.class);
        openApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 8803, openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification notification = builder.setSmallIcon(android.R.drawable.ic_menu_search)
                .setContentTitle("NEXUS research active")
                .setContentText(status)
                .setContentIntent(openPending)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_media_pause, "STOP RESEARCH", stopPending)
                .build();
        try { manager.notify(NOTIFICATION_ID, notification); } catch (SecurityException ignored) {}
    }

    @Override public void onInterrupt() {
        if (active) finishMission("Browser accessibility was interrupted.");
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
