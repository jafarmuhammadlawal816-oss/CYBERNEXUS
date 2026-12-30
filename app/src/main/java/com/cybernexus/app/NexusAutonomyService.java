package com.cybernexus.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;

/**
 * User-started, foreground Android UI automation controller.
 * Operates only on visible UI exposed by Android Accessibility.
 */
public final class NexusAutonomyService extends AccessibilityService {
    private static volatile NexusAutonomyService activeInstance;

    public static boolean isEnabled(android.content.Context context) {
        String enabled = android.provider.Settings.Secure.getString(
                context.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null || enabled.trim().isEmpty()) return false;
        String expectedPackage = context.getPackageName();
        String expectedClass = NexusAutonomyService.class.getName();
        String[] components = enabled.split(":");
        for (String raw : components) {
            android.content.ComponentName component =
                    android.content.ComponentName.unflattenFromString(raw.trim());
            if (component != null
                    && expectedPackage.equals(component.getPackageName())
                    && expectedClass.equals(component.getClassName())) return true;
        }
        // Some Android/OEM builds expose a differently cased flattened component string.
        String expected = expectedPackage + "/" + expectedClass;
        return enabled.toLowerCase(Locale.ROOT).contains(expected.toLowerCase(Locale.ROOT));
    }

    public static boolean isConnected() {
        return activeInstance != null;
    }

    public static boolean performUserAction(android.content.Context context, String action, String value) {
        if (context == null || action == null) return false;
        NexusAutonomyService service = activeInstance;
        if (service != null) {
            service.getSharedPreferences("nexus", MODE_PRIVATE).edit().remove("autonomy_last_error").apply();
            if (ACTION_OPEN_INTERFACE.equals(action)) return service.openInterface();
            if (ACTION_OPEN_APP.equals(action)) return service.openAppAndReport(value);
            if (ACTION_SCROLL.equals(action)) return service.scroll(value);
            if (ACTION_TAP_TEXT.equals(action)) return service.tapVisibleText(value);
            if (ACTION_TYPE_TEXT.equals(action)) return service.typeIntoFocusedField(value);
            if (ACTION_OPEN_FIRST_VIDEO.equals(action)) return service.openFirstVideoResult();
            if (ACTION_FIND_SEARCH_FIELD.equals(action)) return service.focusSearchField();
            if (ACTION_BACK.equals(action)) return service.performGlobalAction(GLOBAL_ACTION_BACK);
            return false;
        }
        // Do not report success merely because Android accepted a service-start
        // request. An enabled Accessibility component can still be disconnected;
        // in that state no service instance exists to perform the requested action.
        context.getSharedPreferences("nexus", MODE_PRIVATE).edit()
                .putString("autonomy_last_error",
                        "NEXUS Android Autonomy is enabled but not connected. Reopen Accessibility settings and enable the NEXUS Android Autonomy service.")
                .apply();
        return false;
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        activeInstance = this;
        getSharedPreferences("nexus", MODE_PRIVATE).edit().putBoolean("autonomy_service_connected", true).apply();
    }

    @Override public boolean onUnbind(Intent intent) {
        if (activeInstance == this) activeInstance = null;
        getSharedPreferences("nexus", MODE_PRIVATE).edit().putBoolean("autonomy_service_connected", false).apply();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        if (activeInstance == this) activeInstance = null;
        getSharedPreferences("nexus", MODE_PRIVATE).edit().putBoolean("autonomy_service_connected", false).apply();
        super.onDestroy();
    }
    public static final String ACTION_OPEN_APP = "com.cybernexus.app.AUTONOMY_OPEN_APP";
    public static final String ACTION_OPEN_INTERFACE = "com.cybernexus.app.AUTONOMY_OPEN_INTERFACE";
    public static final String ACTION_TAP_TEXT = "com.cybernexus.app.AUTONOMY_TAP_TEXT";
    public static final String ACTION_TYPE_TEXT = "com.cybernexus.app.AUTONOMY_TYPE_TEXT";
    public static final String ACTION_SCROLL = "com.cybernexus.app.AUTONOMY_SCROLL";
    public static final String ACTION_BACK = "com.cybernexus.app.AUTONOMY_BACK";
    public static final String ACTION_OPEN_FIRST_VIDEO = "com.cybernexus.app.AUTONOMY_OPEN_FIRST_VIDEO";
    public static final String ACTION_FIND_SEARCH_FIELD = "com.cybernexus.app.AUTONOMY_FIND_SEARCH_FIELD";
    public static final String EXTRA_VALUE = "value";
    private String lastScreenSummary = "";
    private static final String PLAY_STORE_PACKAGE = "com.android.vending";
    private static final String PREF_PLAY_INSTALL_ACTIVE = "play_install_active";
    private static final String PREF_PLAY_INSTALL_APP = "play_install_app";
    private static final String PREF_PLAY_INSTALL_STAGE = "play_install_stage";
    private static final String PREF_PLAY_INSTALL_STATUS = "play_install_status";
    private long lastPlayActionAt = 0;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            StringBuilder visible = new StringBuilder();
            collectVisibleText(root, visible, 0);
            lastScreenSummary = visible.toString();
            StringBuilder structured = new StringBuilder();
            collectScreenContext(root, structured, 0);
            String packageName = root.getPackageName() == null ? "" : root.getPackageName().toString();
            getSharedPreferences("nexus", MODE_PRIVATE).edit()
                    .putString("autonomy_screen_summary", lastScreenSummary)
                    .putString("autonomy_screen_context", structured.toString())
                    .putString("autonomy_screen_package", packageName)
                    .putLong("autonomy_screen_updated", System.currentTimeMillis()).apply();
            handlePlayStoreInstallScreen(root, lastScreenSummary);
            handlePendingCallConfirmation(root, lastScreenSummary, packageName);
        } finally {
            root.recycle();
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        String value = intent.getStringExtra(EXTRA_VALUE);
        boolean ok = false;
        if (ACTION_OPEN_INTERFACE.equals(action)) ok = openInterface();
        else if (ACTION_OPEN_APP.equals(action)) ok = openAppAndReport(value);
        else if (ACTION_TAP_TEXT.equals(action)) ok = tapVisibleText(value);
        else if (ACTION_TYPE_TEXT.equals(action)) ok = typeIntoFocusedField(value);
        else if (ACTION_SCROLL.equals(action)) ok = scroll(value);
        else if (ACTION_BACK.equals(action)) ok = performGlobalAction(GLOBAL_ACTION_BACK);
        else if (ACTION_FIND_SEARCH_FIELD.equals(action)) ok = focusSearchField();
        else if (ACTION_OPEN_FIRST_VIDEO.equals(action)) ok = openFirstVideoResult();
        if (!ok) {
            String detail = getSharedPreferences("nexus", MODE_PRIVATE)
                    .getString("autonomy_last_error", "");
            if (detail == null || detail.trim().isEmpty()) {
                recordError("Android received the " + (action == null ? "screen" : action)
                        + " command, but could not complete it. Check that NEXUS Android Autonomy is enabled in Accessibility settings.");
            }
        }
        return START_NOT_STICKY;
    }

    private void handlePendingCallConfirmation(AccessibilityNodeInfo root, String visibleText,
                                               String packageName) {
        android.content.SharedPreferences prefs = getSharedPreferences("nexus", MODE_PRIVATE);
        if (!prefs.getBoolean("call_confirmation_pending", false)) return;
        long expires = prefs.getLong("call_confirmation_expires", 0L);
        if (System.currentTimeMillis() > expires) {
            prefs.edit().putBoolean("call_confirmation_pending", false)
                    .putString("call_confirmation_status", "Timed out; no call button was pressed").apply();
            return;
        }
        String pkg = packageName == null ? "" : packageName.toLowerCase(Locale.ROOT);
        if (!pkg.contains("dialer") && !pkg.contains("phone")) return;

        String contact = prefs.getString("call_confirmation_contact", "").trim().toLowerCase(Locale.ROOT);
        String number = prefs.getString("call_confirmation_number", "").replaceAll("[^0-9+]", "");
        String screen = visibleText == null ? "" : visibleText.toLowerCase(Locale.ROOT);
        String screenDigits = screen.replaceAll("[^0-9+]", "");
        boolean identityVisible = (!contact.isEmpty() && screen.contains(contact))
                || (!number.isEmpty() && screenDigits.contains(number));
        if (!identityVisible) return;

        if (tapConfirmedCallButton(root, 0)) {
            prefs.edit().putBoolean("call_confirmation_pending", false)
                    .putString("call_confirmation_status", "Matched contact and tapped the dialer's Call button").apply();
        }
    }

    private boolean tapConfirmedCallButton(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 35) return false;
        CharSequence rawText = node.getText();
        CharSequence rawDesc = node.getContentDescription();
        String label = ((rawText == null ? "" : rawText.toString()) + " "
                + (rawDesc == null ? "" : rawDesc.toString())).trim().toLowerCase(Locale.ROOT);
        boolean exactCallControl = label.equals("call") || label.equals("voice call")
                || label.equals("place call") || label.equals("make call")
                || label.equals("call now") || label.equals("dial");
        if (exactCallControl && node.isVisibleToUser() && node.isEnabled()) {
            AccessibilityNodeInfo current = node;
            for (int i = 0; i < 6 && current != null; i++) {
                if (current.isClickable() && current.isEnabled()
                        && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                current = current.getParent();
            }
            android.graphics.Rect bounds = new android.graphics.Rect();
            node.getBoundsInScreen(bounds);
            if (!bounds.isEmpty() && android.os.Build.VERSION.SDK_INT >= 24) {
                android.graphics.Path path = new android.graphics.Path();
                path.moveTo(bounds.centerX(), bounds.centerY());
                android.accessibilityservice.GestureDescription gesture =
                        new android.accessibilityservice.GestureDescription.Builder()
                                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 90))
                                .build();
                if (dispatchGesture(gesture, null, null)) return true;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean clicked = tapConfirmedCallButton(child, depth + 1);
            child.recycle();
            if (clicked) return true;
        }
        return false;
    }

    private void handlePlayStoreInstallScreen(AccessibilityNodeInfo root, String visibleText) {
        android.content.SharedPreferences prefs = getSharedPreferences("nexus", MODE_PRIVATE);
        if (!prefs.getBoolean(PREF_PLAY_INSTALL_ACTIVE, false)) return;
        if (!PLAY_STORE_PACKAGE.equals(root.getPackageName() == null ? "" : root.getPackageName().toString())) return;
        String lower = visibleText == null ? "" : visibleText.toLowerCase(Locale.ROOT);
        String app = prefs.getString(PREF_PLAY_INSTALL_APP, "");
        String stage = prefs.getString(PREF_PLAY_INSTALL_STAGE, "SEARCH");
        long now = System.currentTimeMillis();
        if (now - lastPlayActionAt < 1800) return;

        if ("SEARCH".equals(stage)) {
            // Do not click the search box containing the query. Find a visible
            // result title below the Play Store search header and tap its row.
            if (!app.isEmpty() && lower.contains(app.toLowerCase(Locale.ROOT))
                    && tapPlayStoreResult(root, app, 0)) {
                lastPlayActionAt = now;
                prefs.edit().putString(PREF_PLAY_INSTALL_STAGE, "LISTING")
                        .putString(PREF_PLAY_INSTALL_STATUS, "Opened matching Google Play result").apply();
            }
            return;
        }
        if ("LISTING".equals(stage)) {
            if (lower.matches("(?s).*\\b(open|uninstall)\\b.*")) {
                prefs.edit().putBoolean(PREF_PLAY_INSTALL_ACTIVE, false)
                        .putString(PREF_PLAY_INSTALL_STAGE, "DONE")
                        .putString(PREF_PLAY_INSTALL_STATUS, "App already appears installed").apply();
                return;
            }
            if (lower.contains("install") && tapExactOrContains(root, "Install", 0)) {
                lastPlayActionAt = now;
                prefs.edit().putString(PREF_PLAY_INSTALL_STAGE, "DOWNLOADING")
                        .putString(PREF_PLAY_INSTALL_STATUS, "Install tapped; waiting for Google Play").apply();
            }
            return;
        }
        if ("DOWNLOADING".equals(stage)) {
            if (lower.matches("(?s).*\\b(open|uninstall)\\b.*")) {
                prefs.edit().putBoolean(PREF_PLAY_INSTALL_ACTIVE, false)
                        .putString(PREF_PLAY_INSTALL_STAGE, "DONE")
                        .putString(PREF_PLAY_INSTALL_STATUS, "Installation complete").apply();
            } else if (lower.contains("pending") || lower.contains("installing")
                    || lower.contains("downloading") || lower.contains("waiting")) {
                prefs.edit().putString(PREF_PLAY_INSTALL_STATUS, "Google Play is processing the installation").apply();
            }
        }
    }

    private boolean tapPlayStoreResult(AccessibilityNodeInfo node, String target, int depth) {
        if (node == null || depth > 35) return false;
        String wanted = target == null ? "" : target.trim().toLowerCase(Locale.ROOT);
        CharSequence textValue = node.getText();
        CharSequence descValue = node.getContentDescription();
        String label = textValue == null ? "" : textValue.toString().trim().toLowerCase(Locale.ROOT);
        String description = descValue == null ? "" : descValue.toString().trim().toLowerCase(Locale.ROOT);
        boolean matches = !wanted.isEmpty() && (label.equals(wanted) || description.equals(wanted)
                || label.startsWith(wanted + " ") || description.startsWith(wanted + " ")
                || label.contains(wanted) || description.contains(wanted));
        if (matches && node.isVisibleToUser() && !node.isEditable()) {
            android.graphics.Rect rootBounds = new android.graphics.Rect();
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                root.getBoundsInScreen(rootBounds);
                root.recycle();
            }
            android.graphics.Rect bounds = new android.graphics.Rect();
            node.getBoundsInScreen(bounds);
            boolean belowSearchHeader = rootBounds.isEmpty()
                    || bounds.centerY() > rootBounds.top + (int) (rootBounds.height() * 0.10f);
            if (belowSearchHeader && !bounds.isEmpty()) {
                AccessibilityNodeInfo current = AccessibilityNodeInfo.obtain(node);
                for (int i = 0; i < 8 && current != null; i++) {
                    if (!current.isEditable() && current.isClickable()
                            && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        current.recycle();
                        return true;
                    }
                    AccessibilityNodeInfo parent = current.getParent();
                    current.recycle();
                    current = parent;
                }
                android.graphics.Path path = new android.graphics.Path();
                path.moveTo(bounds.centerX(), bounds.centerY());
                android.accessibilityservice.GestureDescription gesture =
                        new android.accessibilityservice.GestureDescription.Builder()
                                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 100)).build();
                if (dispatchGesture(gesture, null, null)) return true;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean tapped = tapPlayStoreResult(child, target, depth + 1);
            child.recycle();
            if (tapped) return true;
        }
        return false;
    }

    private boolean tapExactOrContains(AccessibilityNodeInfo node, String target, int depth) {
        if (node == null || depth > 35) return false;
        String wanted = target.toLowerCase(Locale.ROOT);
        CharSequence text = node.getText();
        CharSequence desc = node.getContentDescription();
        String label = text == null ? "" : text.toString().toLowerCase(Locale.ROOT);
        String description = desc == null ? "" : desc.toString().toLowerCase(Locale.ROOT);
        boolean match = label.equals(wanted) || description.equals(wanted)
                || (!wanted.isEmpty() && (label.contains(wanted) || description.contains(wanted)));
        if (match && node.isVisibleToUser()) {
            AccessibilityNodeInfo current = node;
            for (int i = 0; i < 5 && current != null; i++) {
                if (current.isClickable() && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                current = current.getParent();
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean done = tapExactOrContains(child, target, depth + 1);
            child.recycle();
            if (done) return true;
        }
        return false;
    }

    private boolean openInterface() {
        try {
            Intent launch = new Intent(this, MainActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            return bringActivityForward(launch, "CYBERNEXUS");
        } catch (Exception ex) {
            recordError("Could not bring CYBERNEXUS to the foreground: " + ex.getMessage());
            return false;
        }
    }

    private boolean openAppAndReport(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return false;
        Intent launch = getPackageManager().getLaunchIntentForPackage(packageName.trim());
        if (launch == null) {
            recordError("No launchable activity found for " + packageName);
            return false;
        }
        try {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            return bringActivityForward(launch, packageName);
        } catch (Exception ex) {
            recordError("Could not open app: " + ex.getMessage());
            return false;
        }
    }

    private boolean bringActivityForward(Intent launch, String target) {
        // Accessibility commands can arrive while another app owns the foreground.
        // Move to Home first, then launch from a foreground state; Android may silently
        // suppress a direct background Activity launch on some OEM builds.
        boolean movedHome = performGlobalAction(GLOBAL_ACTION_HOME);
        if (!movedHome) {
            try {
                startActivity(launch);
                return true;
            } catch (Exception ex) {
                recordError("Could not open " + target + ": " + ex.getMessage());
                return false;
            }
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            try {
                startActivity(launch);
            } catch (Exception ex) {
                recordError("Could not open " + target + " after returning Home: " + ex.getMessage());
            }
        }, 250);
        return true;
    }

    private void openApp(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return;
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(packageName.trim());
            if (launch == null) {
                getSharedPreferences("nexus", MODE_PRIVATE).edit()
                        .putString("autonomy_last_error", "No launchable activity found for " + packageName).apply();
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } catch (Exception ex) {
            recordError("Could not open app: " + ex.getMessage());
        }
    }

    private boolean openFirstVideoResult() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { recordError("No active screen is available."); return false; }
        try {
            String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
            if (!pkg.contains("youtube") && !pkg.contains("browser")) {
                recordError("The first-video command is intended for YouTube or a browser search-results page.");
                return false;
            }
            android.graphics.Rect rootBounds = new android.graphics.Rect();
            root.getBoundsInScreen(rootBounds);
            return findFirstVideoCandidate(root, rootBounds, 0);
        } finally { root.recycle(); }
    }

    private boolean findFirstVideoCandidate(AccessibilityNodeInfo node,
                                             android.graphics.Rect rootBounds, int depth) {
        if (node == null || depth > 30) return false;
        if (node.isVisibleToUser() && node.isClickable()) {
            android.graphics.Rect bounds = new android.graphics.Rect();
            node.getBoundsInScreen(bounds);
            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            String label = ((text == null ? "" : text.toString()) + " "
                    + (desc == null ? "" : desc.toString())).toLowerCase(Locale.ROOT);
            boolean videoHint = label.contains("views") || label.contains("view ")
                    || label.contains("video") || label.contains("watch")
                    || label.contains("ago") || label.contains("shorts");
            boolean plausiblePosition = bounds.width() > rootBounds.width() * 0.35f
                    && bounds.height() > 0 && bounds.top > rootBounds.top + rootBounds.height() * 0.08f
                    && bounds.top < rootBounds.bottom - rootBounds.height() * 0.12f;
            if (videoHint && plausiblePosition
                    && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean opened = findFirstVideoCandidate(child, rootBounds, depth + 1);
            child.recycle();
            if (opened) return true;
        }
        return false;
    }

    private boolean tapVisibleText(String target) {
        if (target == null || target.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { recordError("No active screen is available."); return false; }
        try {
            boolean tapped = tapMatch(root, target.trim().toLowerCase(Locale.ROOT), 0);
            if (!tapped) recordError("Could not find a visible clickable item matching: " + target
                    + ". The app may not expose that control to Android Accessibility.");
            return tapped;
        } finally { root.recycle(); }
    }

    private boolean tapMatch(AccessibilityNodeInfo node, String target, int depth) {
        if (node == null || depth > 35) return false;
        CharSequence label = node.getText();
        CharSequence description = node.getContentDescription();
        String text = label == null ? "" : label.toString().toLowerCase(Locale.ROOT).trim();
        String desc = description == null ? "" : description.toString().toLowerCase(Locale.ROOT).trim();
        boolean exact = text.equals(target) || desc.equals(target);
        boolean partial = !target.isEmpty() && (text.contains(target) || desc.contains(target));
        if ((exact || partial) && node.isVisibleToUser()) {
            AccessibilityNodeInfo current = node;
            for (int i = 0; i < 7 && current != null; i++) {
                if (current.isClickable() && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                current = current.getParent();
            }
            android.graphics.Rect bounds = new android.graphics.Rect();
            node.getBoundsInScreen(bounds);
            if (!bounds.isEmpty() && android.os.Build.VERSION.SDK_INT >= 24) {
                android.graphics.Path path = new android.graphics.Path();
                path.moveTo(bounds.centerX(), bounds.centerY());
                android.accessibilityservice.GestureDescription gesture =
                        new android.accessibilityservice.GestureDescription.Builder()
                                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 80)).build();
                if (dispatchGesture(gesture, null, null)) return true;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean done = tapMatch(child, target, depth + 1);
            child.recycle();
            if (done) return true;
        }
        return false;
    }

    private boolean focusSearchField() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { recordError("No active screen is available to find a search field."); return false; }
        try {
            AccessibilityNodeInfo field = findSearchField(root, 0);
            if (field == null) {
                recordError("I couldn't find an exposed search or editable field on this screen. The app may hide its search control from Accessibility.");
                return false;
            }
            boolean focused = field.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            boolean clicked = field.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            boolean ok = focused || clicked;
            if (!ok) {
                android.graphics.Rect bounds = new android.graphics.Rect();
                field.getBoundsInScreen(bounds);
                if (!bounds.isEmpty() && android.os.Build.VERSION.SDK_INT >= 24) {
                    android.graphics.Path path = new android.graphics.Path();
                    path.moveTo(bounds.centerX(), bounds.centerY());
                    ok = dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
                            .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 90)).build(), null, null);
                }
            }
            field.recycle();
            if (!ok) recordError("The search field was found, but Android would not focus it.");
            return ok;
        } finally { root.recycle(); }
    }

    private AccessibilityNodeInfo findSearchField(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 35) return null;
        if (node.isVisibleToUser() && node.isEnabled() && node.isEditable()) {
            StringBuilder hint = new StringBuilder();
            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            CharSequence hintText = android.os.Build.VERSION.SDK_INT >= 26 ? node.getHintText() : null;
            CharSequence id = node.getViewIdResourceName();
            if (text != null) hint.append(text).append(' ');
            if (desc != null) hint.append(desc).append(' ');
            if (hintText != null) hint.append(hintText).append(' ');
            if (id != null) hint.append(id.toString().replace('_', ' ').replace('/', ' '));
            String label = hint.toString().toLowerCase(Locale.ROOT);
            if (label.contains("search") || label.contains("query") || label.contains("find")
                    || label.contains("url") || label.contains("address")) return AccessibilityNodeInfo.obtain(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo match = findSearchField(child, depth + 1);
            child.recycle();
            if (match != null) return match;
        }
        return null;
    }

    private boolean typeIntoFocusedField(String value) {
        if (value == null) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { recordError("No active screen is available."); return false; }
        try {
            AccessibilityNodeInfo field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (field == null || !field.isEditable()) {
                recordError("No editable field is focused. Tap a text field first.");
                return false;
            }
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
            boolean ok = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            field.recycle();
            if (!ok) recordError("Android did not allow text entry in the focused field.");
            return ok;
        } finally { root.recycle(); }
    }

    private boolean scroll(String direction) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { recordError("No active screen is available for scrolling."); return false; }
        try {
            int action = "up".equalsIgnoreCase(direction)
                    ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                    : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
            if (scrollNode(root, action, 0)) return true;

            // Many apps (including video feeds and custom-rendered screens) do not
            // expose a scrollable AccessibilityNode. Fall back to a user-requested swipe.
            android.graphics.Rect bounds = new android.graphics.Rect();
            root.getBoundsInScreen(bounds);
            int x = bounds.centerX();
            int startY = "up".equalsIgnoreCase(direction)
                    ? bounds.top + (int)(bounds.height() * 0.18f)
                    : bounds.top + (int)(bounds.height() * 0.88f);
            int endY = "up".equalsIgnoreCase(direction)
                    ? bounds.top + (int)(bounds.height() * 0.72f)
                    : bounds.top + (int)(bounds.height() * 0.30f);
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(x, startY);
            path.lineTo(x, endY);
            android.accessibilityservice.GestureDescription.StrokeDescription stroke =
                    new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 500);
            boolean dispatched = dispatchGesture(
                    new android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build(),
                    null, null);
            if (!dispatched) recordError("Android rejected the swipe gesture. Check that NEXUS Accessibility is enabled.");
            return dispatched;
        } finally { root.recycle(); }
    }

    private boolean scrollNode(AccessibilityNodeInfo node, int action, int depth) {
        if (node == null || depth > 35) return false;
        if (node.isScrollable() && node.performAction(action)) return true;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean moved = scrollNode(child, action, depth + 1);
            child.recycle();
            if (moved) return true;
        }
        return false;
    }

    private void collectScreenContext(AccessibilityNodeInfo node, StringBuilder out, int depth) {
        if (node == null || depth > 28 || out.length() >= 5500) return;
        if (node.isVisibleToUser()) {
            boolean password = node.isPassword();
            boolean editable = node.isEditable();
            CharSequence rawText = node.getText();
            CharSequence rawDescription = node.getContentDescription();
            String label = !password && !editable && rawText != null ? rawText.toString().trim() : "";
            String description = rawDescription == null ? "" : rawDescription.toString().trim();
            boolean clickable = node.isClickable();
            boolean scrollable = node.isScrollable();
            if (!label.isEmpty() || !description.isEmpty() || clickable || scrollable || editable) {
                android.graphics.Rect bounds = new android.graphics.Rect();
                node.getBoundsInScreen(bounds);
                String kind = node.getClassName() == null ? "element" : node.getClassName().toString();
                int dot = kind.lastIndexOf('.');
                if (dot >= 0) kind = kind.substring(dot + 1);
                out.append("- ").append(kind);
                if (!label.isEmpty()) out.append(" text=\"").append(label).append("\"");
                if (!description.isEmpty()) out.append(" description=\"").append(description).append("\"");
                if (editable) out.append(" [editable field; entered text withheld]");
                if (clickable) out.append(" [clickable]");
                if (scrollable) out.append(" [scrollable]");
                out.append(" bounds=").append(bounds.flattenToString()).append('\n');
            }
        }
        for (int i = 0; i < node.getChildCount() && out.length() < 5500; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            collectScreenContext(child, out, depth + 1);
            child.recycle();
        }
    }

    private void collectVisibleText(AccessibilityNodeInfo node, StringBuilder out, int depth) {
        if (node == null || depth > 35 || out.length() > 9000) return;
        if (node.isVisibleToUser()) {
            CharSequence value = node.getText();
            if (value != null && value.length() > 0) out.append(value).append('\n');
            CharSequence desc = node.getContentDescription();
            if (desc != null && desc.length() > 0) out.append(desc).append('\n');
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            collectVisibleText(child, out, depth + 1);
            child.recycle();
        }
    }

    private void recordError(String error) {
        getSharedPreferences("nexus", MODE_PRIVATE).edit()
                .putString("autonomy_last_error", error).apply();
    }

    @Override public void onInterrupt() { }
}
