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
    public static final String ACTION_OPEN_APP = "com.cybernexus.app.AUTONOMY_OPEN_APP";
    public static final String ACTION_TAP_TEXT = "com.cybernexus.app.AUTONOMY_TAP_TEXT";
    public static final String ACTION_TYPE_TEXT = "com.cybernexus.app.AUTONOMY_TYPE_TEXT";
    public static final String ACTION_SCROLL = "com.cybernexus.app.AUTONOMY_SCROLL";
    public static final String ACTION_BACK = "com.cybernexus.app.AUTONOMY_BACK";
    public static final String EXTRA_VALUE = "value";
    private String lastScreenSummary = "";

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            StringBuilder visible = new StringBuilder();
            collectVisibleText(root, visible, 0);
            lastScreenSummary = visible.toString();
            getSharedPreferences("nexus", MODE_PRIVATE).edit()
                    .putString("autonomy_screen_summary", lastScreenSummary)
                    .putLong("autonomy_screen_updated", System.currentTimeMillis()).apply();
        } finally {
            root.recycle();
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        String value = intent.getStringExtra(EXTRA_VALUE);
        if (ACTION_OPEN_APP.equals(action)) openApp(value);
        else if (ACTION_TAP_TEXT.equals(action)) tapVisibleText(value);
        else if (ACTION_TYPE_TEXT.equals(action)) typeIntoFocusedField(value);
        else if (ACTION_SCROLL.equals(action)) scroll(value);
        else if (ACTION_BACK.equals(action)) performGlobalAction(GLOBAL_ACTION_BACK);
        return START_NOT_STICKY;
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

    private void tapVisibleText(String target) {
        if (target == null || target.trim().isEmpty()) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { recordError("No active screen is available."); return; }
        try {
            if (!tapMatch(root, target.trim().toLowerCase(Locale.ROOT), 0))
                recordError("Could not find a visible clickable item matching: " + target);
        } finally { root.recycle(); }
    }

    private boolean tapMatch(AccessibilityNodeInfo node, String target, int depth) {
        if (node == null || depth > 35) return false;
        CharSequence label = node.getText();
        CharSequence description = node.getContentDescription();
        String text = label == null ? "" : label.toString().toLowerCase(Locale.ROOT);
        String desc = description == null ? "" : description.toString().toLowerCase(Locale.ROOT);
        if ((text.equals(target) || desc.equals(target)) && node.isVisibleToUser()) {
            AccessibilityNodeInfo current = node;
            for (int i = 0; i < 5 && current != null; i++) {
                if (current.isClickable() && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                current = current.getParent();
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

    private void typeIntoFocusedField(String value) {
        if (value == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { recordError("No active screen is available."); return; }
        try {
            AccessibilityNodeInfo field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (field == null || !field.isEditable()) {
                recordError("No editable field is focused. NEXUS will not guess where to type.");
                return;
            }
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
            if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
                recordError("Android did not allow text entry in the focused field.");
            field.recycle();
        } finally { root.recycle(); }
    }

    private void scroll(String direction) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            int action = "up".equalsIgnoreCase(direction)
                    ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                    : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
            if (!scrollNode(root, action, 0)) recordError("No accessible scrollable area was found.");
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
