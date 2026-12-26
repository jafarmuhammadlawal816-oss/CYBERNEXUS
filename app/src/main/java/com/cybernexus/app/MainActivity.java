package com.cybernexus.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

public class MainActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        window.setStatusBarColor(Color.rgb(5, 11, 22));
        window.setNavigationBarColor(Color.rgb(5, 11, 22));
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new NexusView());
    }

    private final class NexusView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String[] tabs = {"COMMAND", "NEXUS AI", "NETWORK", "THREAT INTEL", "ACADEMY"};
        private int selected = 0;
        private long start = System.currentTimeMillis();
        private float density;
        private float downX, downY;

        NexusView() {
            super(MainActivity.this);
            density = getResources().getDisplayMetrics().density;
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        private float d(float v) { return v * density; }
        private void paint(int color, float width) {
            p.reset(); p.setAntiAlias(true); p.setColor(color); p.setStrokeWidth(d(width));
        }
        private void text(Canvas c, String s, float x, float y, float size, int color, boolean bold) {
            paint(color, 1); p.setTextSize(d(size));
            p.setTypeface(bold ? android.graphics.Typeface.create("sans-serif", 1)
                    : android.graphics.Typeface.create("sans-serif", 0));
            c.drawText(s, d(x), d(y), p);
        }
        private void panel(Canvas c, float l, float t, float r, float b, int fill) {
            paint(fill, 1); p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(d(l), d(t), d(r), d(b)), d(16), d(16), p);
            paint(Color.argb(75, 50, 205, 255), 1); p.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(new RectF(d(l), d(t), d(r), d(b)), d(16), d(16), p);
            p.setStyle(Paint.Style.FILL);
        }
        private void line(Canvas c, float x1, float y1, float x2, float y2, int color, float width) {
            paint(color, width); p.setStyle(Paint.Style.STROKE);
            c.drawLine(d(x1), d(y1), d(x2), d(y2), p); p.setStyle(Paint.Style.FILL);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth() / density, h = getHeight() / density;
            long now = System.currentTimeMillis();
            float pulse = (float)(0.5 + 0.5 * Math.sin((now - start) / 650.0));
            paint(Color.rgb(5, 11, 22), 1);
            p.setShader(new LinearGradient(0, 0, 0, getHeight(),
                    new int[]{Color.rgb(8, 20, 39), Color.rgb(4, 9, 19)}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, getWidth(), getHeight(), p); p.setShader(null);

            // Subtle technical grid
            for (int x = 0; x < w; x += 24) line(canvas, x, 0, x, h, Color.argb(13, 50, 170, 220), .5f);
            for (int y = 0; y < h; y += 24) line(canvas, 0, y, w, y, Color.argb(13, 50, 170, 220), .5f);

            // Header
            text(canvas, "CYBER", 18, 34, 19, Color.WHITE, true);
            text(canvas, "NEXUS", 76, 34, 19, Color.rgb(34, 211, 238), true);
            text(canvas, "SECURITY COMMAND CENTRE", 19, 51, 7, Color.rgb(118, 153, 184), true);
            paint(Color.rgb(35, 220, 157), 1); canvas.drawCircle(d(w - 22), d(25), d(3.5f), p);
            text(canvas, "SYSTEM ONLINE", w - 106, 29, 8, Color.rgb(91, 220, 180), true);
            line(canvas, 16, 63, w - 16, 63, Color.argb(65, 54, 180, 220), 1);

            if (selected == 0) drawCommand(canvas, w, h, pulse, now);
            else drawModule(canvas, w, h, selected, pulse);

            drawNavigation(canvas, w, h);
            postInvalidateDelayed(40);
        }

        private void drawCommand(Canvas c, float w, float h, float pulse, long now) {
            text(c, "GLOBAL THREAT OVERVIEW", 18, 83, 9, Color.rgb(135, 174, 204), true);
            text(c, "Your digital perimeter at a glance.", 18, 98, 8, Color.rgb(95, 126, 154), false);

            float cx = w / 2f, cy = Math.min(220, h * .285f), radius = Math.min(91, w * .255f);
            // Orbital glow and holographic globe
            paint(Color.argb((int)(18 + pulse * 16), 22, 183, 255), 1);
            p.setShader(new RadialGradient(d(cx), d(cy), d(radius * 1.6f),
                    new int[]{Color.argb(80, 0, 180, 255), Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
            c.drawCircle(d(cx), d(cy), d(radius * 1.6f), p); p.setShader(null);
            paint(Color.argb(210, 14, 74, 111), 1);
            p.setShader(new RadialGradient(d(cx - radius * .25f), d(cy - radius * .3f), d(radius * 1.3f),
                    new int[]{Color.rgb(20, 100, 145), Color.rgb(7, 30, 57), Color.rgb(3, 13, 28)},
                    new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(d(cx), d(cy), d(radius), p); p.setShader(null);
            paint(Color.argb(190, 35, 205, 255), 1.1f); p.setStyle(Paint.Style.STROKE);
            c.drawCircle(d(cx), d(cy), d(radius), p);
            c.drawOval(new RectF(d(cx - radius), d(cy - radius * .34f), d(cx + radius), d(cy + radius * .34f)), p);
            c.drawOval(new RectF(d(cx - radius * .42f), d(cy - radius), d(cx + radius * .42f), d(cy + radius)), p);
            c.drawOval(new RectF(d(cx - radius), d(cy - radius * .68f), d(cx + radius), d(cy + radius * .68f)), p);
            p.setStyle(Paint.Style.FILL);
            // Animated orbit
            float a = (now - start) / 950f;
            float ox = cx + (float)Math.cos(a) * radius * 1.22f;
            float oy = cy + (float)Math.sin(a) * radius * .48f;
            paint(Color.argb(110, 30, 210, 255), 1); p.setStyle(Paint.Style.STROKE);
            c.drawOval(new RectF(d(cx-radius*1.22f), d(cy-radius*.48f), d(cx+radius*1.22f), d(cy+radius*.48f)), p);
            p.setStyle(Paint.Style.FILL);
            paint(Color.rgb(111, 238, 255), 1); c.drawCircle(d(ox), d(oy), d(3.2f), p);
            text(c, "NEXUS CORE", cx - 27, cy + 4, 8, Color.WHITE, true);
            text(c, "LIVE TELEMETRY", cx - 29, cy + 17, 6, Color.rgb(92, 207, 239), true);

            float cardTop = Math.min(cy + radius + 22, h - 174);
            float gap = 9, cardW = (w - 36 - gap * 2) / 3;
            String[] labels = {"NETWORK", "THREATS", "PROTECTION"};
            String[] values = {"READY", "MONITOR", "ACTIVE"};
            int[] colors = {Color.rgb(46, 211, 245), Color.rgb(255, 183, 77), Color.rgb(64, 225, 167)};
            for (int i=0;i<3;i++) {
                float x = 18 + i * (cardW + gap);
                panel(c, x, cardTop, x + cardW, cardTop + 57, Color.argb(205, 10, 27, 47));
                text(c, labels[i], x + 8, cardTop + 17, 7, Color.rgb(128, 163, 190), true);
                text(c, values[i], x + 8, cardTop + 38, cardW < 100 ? 8 : 9, colors[i], true);
            }
            float infoY = cardTop + 70;
            panel(c, 18, infoY, w - 18, infoY + 43, Color.argb(170, 9, 24, 42));
            text(c, "COMMAND STATUS", 30, infoY + 16, 7, Color.rgb(113, 153, 184), true);
            text(c, "All core modules initialized", 30, infoY + 31, 9, Color.WHITE, false);
            text(c, "v1.0", w - 49, infoY + 26, 8, Color.rgb(51, 199, 231), true);
        }

        private void drawModule(Canvas c, float w, float h, int tab, float pulse) {
            String[] titles = {"", "NEXUS AI", "NETWORK", "THREAT INTELLIGENCE", "CYBER ACADEMY"};
            String[] subtitles = {"", "Your cybersecurity copilot", "Network visibility workspace",
                    "Understand and track security risks", "Build practical security knowledge"};
            text(c, titles[tab], 18, 91, 17, Color.WHITE, true);
            text(c, subtitles[tab], 18, 110, 9, Color.rgb(120, 161, 190), false);
            float y = 137;
            String[] rows;
            if (tab == 1) rows = new String[]{"AI ASSISTANT", "Ask security questions and explore defensive guidance.",
                    "THREAT EXPLAINER", "Understand alerts, vulnerabilities and mitigations.", "STATUS", "AI service connection: not configured"};
            else if (tab == 2) rows = new String[]{"LOCAL NETWORK", "Network diagnostics workspace", "DEVICE VISIBILITY", "Permission-based discovery tools", "STATUS", "No scan has been started"};
            else if (tab == 3) rows = new String[]{"THREAT FEED", "Threat intelligence integration point", "RISK ANALYSIS", "Review indicators and defensive context", "STATUS", "Live feed: not connected"};
            else rows = new String[]{"LEARNING PATHS", "Beginner to advanced cybersecurity topics", "PRACTICE LABS", "Safe, guided defensive exercises", "STATUS", "Learning modules coming online"};
            for (int i=0;i<3;i++) {
                panel(c, 18, y, w-18, y+78, Color.argb(205, 10, 27, 47));
                text(c, rows[i*2], 32, y+23, 9, Color.rgb(54, 214, 242), true);
                text(c, rows[i*2+1], 32, y+43, 8, Color.rgb(201, 219, 233), false);
                y += 91;
            }
            text(c, "CYBERNEXUS // DEFENSIVE SECURITY", 18, h-91, 7, Color.rgb(86, 128, 158), true);
        }

        private void drawNavigation(Canvas c, float w, float h) {
            float top = h - 66;
            paint(Color.argb(245, 5, 14, 27), 1); c.drawRect(0, d(top), getWidth(), getHeight(), p);
            line(c, 0, top, w, top, Color.argb(90, 40, 180, 225), 1);
            float itemW = w / tabs.length;
            for (int i=0;i<tabs.length;i++) {
                float x = itemW * i + itemW/2;
                int col = i == selected ? Color.rgb(49, 218, 245) : Color.rgb(100, 130, 155);
                if (i == selected) {
                    paint(Color.argb(35, 25, 190, 245), 1);
                    c.drawRoundRect(new RectF(d(itemW*i+5), d(top+7), d(itemW*(i+1)-5), d(h-5)), d(10), d(10), p);
                }
                text(c, new String[]{"⌂","✧","⌁","◇","▤"}[i], x-5, top+27, 15, col, true);
                String label = tabs[i];
                float size = label.length()>8 ? 5.5f : 6.5f;
                paint(col, 1); p.setTextSize(d(size)); p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                c.drawText(label, d(x-p.measureText(label)/density/2), d(top+45), p);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) { downX=e.getX(); downY=e.getY(); return true; }
            if (e.getAction() == MotionEvent.ACTION_UP) {
                float w=getWidth()/density, h=getHeight()/density;
                if (downY/density > h-75) {
                    int index=Math.min(tabs.length-1, Math.max(0, (int)((e.getX()/density)/w*tabs.length)));
                    selected=index; invalidate(); return true;
                }
                if (Math.abs(e.getX()-downX)>d(70)) {
                    selected=Math.min(tabs.length-1, Math.max(0, selected+(e.getX()<downX?1:-1)));
                    invalidate(); return true;
                }
                return true;
            }
            return true;
        }
    }
}
