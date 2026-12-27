package com.cybernexus.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import android.widget.Button;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.LinkProperties;
import android.media.MediaPlayer;
import java.io.File;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import android.os.Bundle;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.provider.MediaStore;
import android.util.Base64;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.graphics.Shader;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.net.URI;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.OutputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {
    private NexusView nexusView;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        window.setStatusBarColor(Color.rgb(8, 3, 8));
        window.setNavigationBarColor(Color.rgb(8, 3, 8));
        nexusView = new NexusView();
        setContentView(nexusView);
    }

    private final class NexusView extends View {
        private SpeechRecognizer speechRecognizer;
        private final Handler voiceHandler = new Handler(Looper.getMainLooper());
        private AlertDialog voiceDialog;
        private TextView voiceStatusView;
        private boolean voiceSessionActive = false;
        private boolean voiceStandby = false;
        private boolean listeningNow = false;
        private boolean speechOutputActive = false;
        private MediaPlayer nexusVoicePlayer;
        private static final int RECORD_AUDIO_REQUEST = 731;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String[] tabs = {"COMMAND", "NEXUS AI", "NETWORK", "THREAT INTEL", "ACADEMY"};
        private int selected = 0;
        private long start = System.currentTimeMillis();
        private float density;
        private float downX, downY;
        private String networkSummary = "Checking connection…";
        private String networkType = "UNKNOWN";
        private String networkAddress = "Not available";
        private boolean internetValidated = false;
        private long lastNetworkCheck = 0;
        private int lessonIndex = -1;
        private String threatResult = "No intelligence lookup yet";
        private String threatStatus = "LIVE INTELLIGENCE NOT CONFIGURED";
        private boolean threatBusy = false;
        private final ExecutorService aiExecutor = Executors.newSingleThreadExecutor();
        private final ArrayList<JSONObject> aiMessages = new ArrayList<>();
        private String aiEndpoint;
        private String aiStatus = "Cloud AI not configured";
        private String aiReply = "Configure your secure Cloudflare Worker endpoint to start chatting.";
        private TextView chatTranscriptView;
        private ScrollView chatScrollView;
        private boolean aiBusy = false;
        private static final int VISION_REQUEST = 732;
        private boolean visionBusy = false;

        NexusView() {
            super(MainActivity.this);
            density = getResources().getDisplayMetrics().density;
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            aiEndpoint = getSharedPreferences("nexus", MODE_PRIVATE).getString("worker_url", "");
            refreshNetwork();
        }

        private float d(float v) { return v * density; }
        private int shade(int a, int r, int g, int b) {
            int color = tone(r, g, b);
            return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
        }
        private int tone(int r, int g, int b) {
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            if (max - min < 24) return Color.rgb(r, g, b);
            int luminance = (r * 299 + g * 587 + b * 114) / 1000;
            return Color.rgb(Math.min(255, luminance + 34), Math.min(112, luminance / 5), Math.min(132, luminance / 4));
        }
        private void paint(int color, float width) {
            p.reset(); p.setAntiAlias(true); p.setColor(color); p.setStrokeWidth(d(width));
        }
        private void text(Canvas c, String s, float x, float y, float size, int color, boolean bold) {
            paint(color, 1);
            p.setTextSize(d(size));
            p.setTypeface(bold ? android.graphics.Typeface.create("sans-serif", 1)
                    : android.graphics.Typeface.create("sans-serif", 0));
            c.drawText(s, d(x), d(y), p);
        }
        private void panel(Canvas c, float l, float t, float r, float b, int fill) {
            paint(tone(45, 10, 18), 1);
            p.setShadowLayer(d(9), 0, d(2), tone(220, 12, 38));
            p.setStyle(Paint.Style.FILL);
            RectF bounds = new RectF(d(l), d(t), d(r), d(b));
            p.setShader(new LinearGradient(d(l), d(t), d(r), d(b),
                    new int[]{tone(28, 8, 15), fill, tone(8, 3, 8)}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(bounds, d(16), d(16), p);
            p.setShader(null); p.clearShadowLayer();
            paint(shade(120, 255, 55, 85), 1); p.setStyle(Paint.Style.STROKE);
            p.setShadowLayer(d(5), 0, 0, tone(255, 20, 55));
            c.drawRoundRect(new RectF(d(l), d(t), d(r), d(b)), d(16), d(16), p);
            p.setStyle(Paint.Style.FILL);
        }
        private void line(Canvas c, float x1, float y1, float x2, float y2, int color, float width) {
            paint(color, width); p.setStyle(Paint.Style.STROKE);
            c.drawLine(d(x1), d(y1), d(x2), d(y2), p); p.setStyle(Paint.Style.FILL);
        }

        private void refreshNetwork() {
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                Network active = cm == null ? null : cm.getActiveNetwork();
                NetworkCapabilities caps = active == null ? null : cm.getNetworkCapabilities(active);
                LinkProperties links = active == null ? null : cm.getLinkProperties(active);
                if (caps == null) {
                    networkType = "OFFLINE";
                    networkSummary = "No active network connection";
                    networkAddress = "No active interface";
                    internetValidated = false;
                } else {
                    boolean wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                    boolean mobile = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
                    boolean ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
                    networkType = wifi ? "WI-FI" : mobile ? "MOBILE DATA" : ethernet ? "ETHERNET" : "OTHER";
                    internetValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                    networkSummary = internetValidated ? "Internet access validated" : "Network present; internet not validated";
                    networkAddress = "Not available";
                    if (links != null && !links.getLinkAddresses().isEmpty()) {
                        networkAddress = links.getLinkAddresses().get(0).getAddress().getHostAddress();
                    }
                }
            } catch (Exception ex) {
                networkType = "UNKNOWN";
                networkSummary = "Unable to read network state";
                networkAddress = "Not available";
                internetValidated = false;
            }
            lastNetworkCheck = System.currentTimeMillis();
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth() / density, h = getHeight() / density;
            long now = System.currentTimeMillis();
            float pulse = (float)(0.5 + 0.5 * Math.sin((now - start) / 650.0));
            paint(tone(5, 2, 7), 1);
            p.setShader(new LinearGradient(0, 0, 0, getHeight(),
                    new int[]{tone(18, 3, 9), tone(3, 1, 4)}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, getWidth(), getHeight(), p); p.setShader(null);
            for (int x = 0; x < w; x += 24) line(canvas, x, 0, x, h, shade(22, 255, 24, 55), .5f);
            for (int y = 0; y < h; y += 24) line(canvas, 0, y, w, y, shade(22, 255, 24, 55), .5f);

            text(canvas, "CYBER", 18, 34, 19, Color.WHITE, true);
            text(canvas, "NEXUS", 76, 34, 19, tone(255, 48, 72), true);
            text(canvas, "SECURITY COMMAND CENTRE", 19, 51, 7, tone(170, 105, 120), true);
            paint(tone(35, 220, 157), 1); canvas.drawCircle(d(w - 22), d(25), d(3.5f), p);
            text(canvas, "SYSTEM ONLINE", w - 106, 29, 8, tone(255, 70, 85), true);
            line(canvas, 16, 63, w - 16, 63, shade(85, 255, 35, 65), 1);

            if (selected == 0) drawCommand(canvas, w, h, pulse, now);
            else if (selected == 1) drawAi(canvas, w, h);
            else if (selected == 2) drawNetwork(canvas, w, h);
            else if (selected == 3) drawThreat(canvas, w, h);
            else drawAcademy(canvas, w, h);

            drawNavigation(canvas, w, h);
            postInvalidateDelayed(500);
        }

        private void drawCommand(Canvas c, float w, float h, float pulse, long now) {
            // Full-screen CYBERNEXUS HUD inspired by the supplied reference.
            final float cx = w * .5f;
            final float scale = Math.min(1f, w / 360f);
            final float faceY = Math.max(205f, Math.min(h * .37f, 285f));
            final float rx = 103f * scale;
            final float ry = 119f * scale;
            final float bottom = h - 72f;

            // Framed identity cards.
            panel(c, 7, 78, 108, 139, shade(235, 8, 12, 19));
            text(c, "NEXUS", 51, 99, 10, Color.WHITE, true);
            text(c, "AI ASSISTANT", 51, 112, 6.5f, tone(190,205,215), true);
            text(c, "v2.0  /  CORE", 51, 128, 7.5f, tone(255,45,70), true);
            paint(tone(255,35,75),1); p.setStyle(Paint.Style.STROKE);
            c.drawCircle(d(29),d(108),d(17),p); p.setStyle(Paint.Style.FILL);
            paint(Color.rgb(50,210,245),1.4f); p.setStyle(Paint.Style.STROKE);
            c.drawCircle(d(29),d(108),d(12),p); p.setStyle(Paint.Style.FILL);
            paint(tone(50,210,245),1); c.drawCircle(d(29),d(108),d(3),p);

            panel(c, w-111, 78, w-7, 139, shade(235,8,12,19));
            text(c,"CREATOR:",w-99,99,6.5f,tone(190,205,215),true);
            text(c,"Jafar Muhammad",w-99,113,7.1f,Color.WHITE,false);
            text(c,"Lawal",w-99,125,7.1f,Color.WHITE,false);
            for(int i=0;i<4;i++) line(c,w-49+i*8,132,w-44+i*8,127,tone(255,35,65),2);

            // Threat and device mini-panels.
            panel(c, 7, 225, 91, 324, shade(230,7,12,18));
            text(c,"THREAT INTEL",14,240,6.2f,tone(190,225,235),true);
            text(c,"GLOBAL MONITOR",14,253,5.5f,tone(90,195,215),true);
            paint(tone(40,160,180),.6f); p.setStyle(Paint.Style.STROKE);
            c.drawOval(new RectF(d(16),d(263),d(82),d(292)),p); p.setStyle(Paint.Style.FILL);
            for(int i=0;i<3;i++){
                paint(i==0?tone(50,220,145):tone(255,55,70),1);
                c.drawCircle(d(16),d(303+i*7),d(2),p);
                text(c,new String[]{"SAFE","NO THREAT","MONITORING"}[i],22,306+i*7,5.7f,Color.WHITE,false);
            }
            panel(c,w-91,225,w-7,324,shade(230,7,12,18));
            text(c,"DEVICE STATUS",w-83,240,6.2f,tone(190,225,235),true);
            paint(tone(45,230,135),1); c.drawCircle(d(w-78),d(257),d(3.5f),p);
            text(c,"ONLINE",w-69,260,6.5f,tone(40,235,170),true);
            text(c,"▣  "+(internetValidated?"CONNECTED":"OFFLINE"),w-83,278,6,Color.WHITE,false);
            text(c,"⌁  "+networkType,w-83,294,6,Color.WHITE,false);
            text(c,"◆  SYNCED",w-83,310,6,Color.WHITE,false);

            // Reference palette: gunmetal Iron Man armour, cyan eyes/reactor, red HUD frame.
            // Helmet and upper body occupy the visual centre.
            drawUltronFace(c,cx,faceY,rx,ry,pulse,now);
            // Cyan optical highlights to match the reference image.
            for(int side=-1;side<=1;side+=2){
                float ex=cx+side*rx*.39f, ey=faceY-ry*.06f;
                paint(Color.argb((int)(210+pulse*35),45,225,255),2.4f);
                p.setShadowLayer(d(9),0,0,tone(20,205,255));
                c.drawLine(d(ex-rx*.20f),d(ey),d(ex+rx*.20f),d(ey-ry*.025f),p);
                p.clearShadowLayer();
            }
            drawNexusTorso(c,cx,faceY+ry*.78f,Math.min(1f,scale),pulse);

            // Animated reactor at the centre of the armour.
            float coreY=faceY+ry*1.48f;
            paint(Color.argb((int)(65+pulse*30),20,205,255),1);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(2));
            c.drawCircle(d(cx),d(coreY),d(38+pulse*3),p);
            c.drawCircle(d(cx),d(coreY),d(29),p);
            c.drawCircle(d(cx),d(coreY),d(19),p);
            p.setStyle(Paint.Style.FILL);
            paint(Color.rgb(30,205,255),1); p.setShadowLayer(d(15),0,0,tone(0,180,255));
            c.drawCircle(d(cx),d(coreY),d(12),p); p.clearShadowLayer();
            paint(Color.WHITE,1); c.drawCircle(d(cx),d(coreY),d(6),p);

            // Listening display and central microphone control.
            float listenY=Math.min(bottom-105,Math.max(coreY+68,h*.76f));
            panel(c, w*.22f, listenY-34, w*.78f, listenY+29, shade(245,18,3,10));
            paint(tone(255,35,65),2); p.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(new RectF(d(w*.22f),d(listenY-34),d(w*.78f),d(listenY+29)),d(13),d(13),p);
            p.setStyle(Paint.Style.FILL);
            String voiceLabel=voiceStandby?"STANDBY":(voiceSessionActive?(speechOutputActive?"NEXUS SPEAKING":"LISTENING"):"VOICE READY");
            text(c,"≋  "+voiceLabel+"  ≋",cx-48,listenY-3,11,Color.WHITE,true);
            text(c,voiceStandby?"Say “UNMUTE NEXUS”":(voiceSessionActive?"Speak now…":"Tap microphone to activate"),cx-37,listenY+17,7.5f,tone(210,215,225),false);

            float micY=Math.min(bottom-25,listenY+94);
            paint(Color.argb(55,20,200,255),1); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(1.2f));
            c.drawCircle(d(cx),d(micY),d(53),p); c.drawCircle(d(cx),d(micY),d(43),p);
            paint(tone(255,30,65),2); c.drawCircle(d(cx),d(micY),d(37),p);
            p.setStyle(Paint.Style.FILL);
            paint(Color.WHITE,1);
            c.drawRoundRect(new RectF(d(cx-5),d(micY-17),d(cx+5),d(micY+9)),d(5),d(5),p);
            paint(Color.WHITE,2); p.setStyle(Paint.Style.STROKE);
            c.drawArc(new RectF(d(cx-12),d(micY-13),d(cx+12),d(micY+14)),0,180,false,p);
            c.drawLine(d(cx),d(micY+14),d(cx),d(micY+21),p);
            c.drawLine(d(cx-7),d(micY+21),d(cx+7),d(micY+21),p);
            p.setStyle(Paint.Style.FILL);

            panel(c,7,micY-43,88,micY+45,shade(230,7,12,18));
            paint(tone(255,35,65),1); c.drawCircle(d(24),d(micY-20),d(5),p);
            text(c,voiceStandby?"STANDBY":"ONLINE",35,micY-17,7.5f,Color.WHITE,true);
            text(c,"NEXUS READY",17,micY+4,6.2f,tone(190,205,215),false);
            panel(c,w-91,micY-43,w-7,micY+45,shade(230,7,12,18));
            text(c,"VOICE CONTROL",w-83,micY-22,6.5f,tone(190,225,235),true);
            text(c,"✓ Wake word: NEXUS",w-83,micY-7,5.6f,tone(255,70,90),true);
            text(c,"✓ Voice active",w-83,micY+8,5.6f,tone(255,70,90),true);
            text(c,"✓ AI ready",w-83,micY+23,5.6f,tone(255,70,90),true);
        }

        private void drawNexusTorso(Canvas c,float cx,float top,float s,float pulse){
            // Layered gunmetal Iron Man-style chest and shoulder armour.
            float shoulder=119*s, bottom=top+194*s;
            android.graphics.Path torso=new android.graphics.Path();
            torso.moveTo(d(cx-shoulder),d(top+34*s));
            torso.lineTo(d(cx-shoulder*.79f),d(top+13*s));
            torso.lineTo(d(cx-shoulder*.40f),d(top-3*s));
            torso.lineTo(d(cx-shoulder*.18f),d(top+22*s));
            torso.lineTo(d(cx),d(top+30*s));
            torso.lineTo(d(cx+shoulder*.18f),d(top+22*s));
            torso.lineTo(d(cx+shoulder*.40f),d(top-3*s));
            torso.lineTo(d(cx+shoulder*.79f),d(top+13*s));
            torso.lineTo(d(cx+shoulder),d(top+34*s));
            torso.lineTo(d(cx+shoulder*.88f),d(bottom-12*s));
            torso.lineTo(d(cx+shoulder*.56f),d(bottom));
            torso.lineTo(d(cx-shoulder*.56f),d(bottom));
            torso.lineTo(d(cx-shoulder*.88f),d(bottom-12*s));
            torso.close();
            paint(Color.WHITE,1);
            p.setShader(new LinearGradient(d(cx-shoulder),d(top),d(cx+shoulder),d(bottom),
                    new int[]{Color.rgb(105,119,133),Color.rgb(25,34,45),Color.rgb(5,10,17),Color.rgb(91,105,119)},
                    null,Shader.TileMode.CLAMP));
            c.drawPath(torso,p); p.setShader(null);
            paint(Color.rgb(118,211,239),1.25f); p.setStyle(Paint.Style.STROKE); c.drawPath(torso,p); p.setStyle(Paint.Style.FILL);

            // Separate shoulder caps with bright metallic bevels.
            for(int side=-1;side<=1;side+=2){
                android.graphics.Path shoulderPlate=new android.graphics.Path();
                shoulderPlate.moveTo(d(cx+side*shoulder*.98f),d(top+37*s));
                shoulderPlate.lineTo(d(cx+side*shoulder*.78f),d(top+7*s));
                shoulderPlate.lineTo(d(cx+side*shoulder*.43f),d(top+27*s));
                shoulderPlate.lineTo(d(cx+side*shoulder*.53f),d(top+68*s));
                shoulderPlate.lineTo(d(cx+side*shoulder*.91f),d(top+83*s));
                shoulderPlate.close();
                paint(Color.WHITE,1);
                p.setShader(new LinearGradient(d(cx),d(top),d(cx+side*shoulder),d(top+75*s),
                        new int[]{Color.rgb(120,139,154),Color.rgb(18,28,40),Color.rgb(3,8,14)},
                        null,Shader.TileMode.CLAMP));
                c.drawPath(shoulderPlate,p); p.setShader(null);
                paint(Color.rgb(155,211,230),1); p.setStyle(Paint.Style.STROKE); c.drawPath(shoulderPlate,p); p.setStyle(Paint.Style.FILL);
                line(c,cx+side*shoulder*.78f,top+21*s,cx+side*shoulder*.52f,top+58*s,Color.rgb(255,35,63),2.8f);
                line(c,cx+side*shoulder*.49f,top+72*s,cx+side*shoulder*.34f,bottom-22*s,Color.rgb(91,207,239),1.4f);
            }

            // Central segmented breastplate and dark recessed panels.
            android.graphics.Path breast=new android.graphics.Path();
            breast.moveTo(d(cx-62*s),d(top+34*s));
            breast.lineTo(d(cx-35*s),d(top+19*s));
            breast.lineTo(d(cx),d(top+31*s));
            breast.lineTo(d(cx+35*s),d(top+19*s));
            breast.lineTo(d(cx+62*s),d(top+34*s));
            breast.lineTo(d(cx+48*s),d(top+116*s));
            breast.lineTo(d(cx),d(top+145*s));
            breast.lineTo(d(cx-48*s),d(top+116*s));
            breast.close();
            paint(Color.WHITE,1);
            p.setShader(new LinearGradient(d(cx-62*s),d(top),d(cx+62*s),d(top+145*s),
                    new int[]{Color.rgb(74,93,109),Color.rgb(8,17,27),Color.rgb(37,53,68)},
                    null,Shader.TileMode.CLAMP));
            c.drawPath(breast,p); p.setShader(null);
            paint(Color.rgb(100,194,222),1); p.setStyle(Paint.Style.STROKE); c.drawPath(breast,p); p.setStyle(Paint.Style.FILL);
            for(int side=-1;side<=1;side+=2){
                line(c,cx+side*53*s,top+48*s,cx+side*39*s,top+111*s,Color.rgb(161,198,216),1.2f);
                line(c,cx+side*25*s,top+52*s,cx+side*18*s,top+107*s,Color.rgb(48,91,116),1);
            }
            paint(Color.rgb(91,220,255),1);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d(2*s));
            c.drawArc(new RectF(d(cx-77*s),d(top+24*s),d(cx+77*s),d(top+178*s)),205,130,false,p);
            c.drawArc(new RectF(d(cx-94*s),d(top+33*s),d(cx+94*s),d(top+163*s)),25,130,false,p);
            p.setStyle(Paint.Style.FILL);
        }

        private void drawUltronFace(Canvas c, float cx, float cy, float rx, float ry,
                                    float pulse, long now) {
            c.save();
            float glow = .72f + pulse * .28f;

            // Holographic aura and rotating targeting rings.
            paint(Color.TRANSPARENT, 1);
            p.setShader(new RadialGradient(d(cx), d(cy), d(ry * 1.55f),
                    new int[]{Color.argb(78, 20, 205, 255), Color.argb(24, 0, 110, 180), Color.TRANSPARENT},
                    null, Shader.TileMode.CLAMP));
            c.drawCircle(d(cx), d(cy), d(ry * 1.55f), p);
            p.setShader(null);
            paint(Color.argb(105, 45, 215, 255), 1f);
            p.setStyle(Paint.Style.STROKE);
            c.drawOval(new RectF(d(cx-rx*1.16f), d(cy-ry*1.08f), d(cx+rx*1.16f), d(cy+ry*1.08f)), p);
            p.setStyle(Paint.Style.FILL);
            float sweep = (float)((now - start) / 1600.0);
            paint(shade(150, 255, 58, 78), 1);
            c.drawCircle(d(cx + (float)Math.cos(sweep) * rx * 1.19f),
                    d(cy + (float)Math.sin(sweep) * ry * 1.08f), d(2.2f), p);

            // Main helmet silhouette: broad crown, angular temples and tapered jaw.
            android.graphics.Path head = new android.graphics.Path();
            head.moveTo(d(cx), d(cy-ry));
            head.cubicTo(d(cx+rx*.68f),d(cy-ry*.98f),d(cx+rx*1.02f),d(cy-ry*.47f),d(cx+rx*.91f),d(cy+ry*.12f));
            head.cubicTo(d(cx+rx*.82f),d(cy+ry*.72f),d(cx+rx*.42f),d(cy+ry*.98f),d(cx),d(cy+ry));
            head.cubicTo(d(cx-rx*.42f),d(cy+ry*.98f),d(cx-rx*.82f),d(cy+ry*.72f),d(cx-rx*.91f),d(cy+ry*.12f));
            head.cubicTo(d(cx-rx*1.02f),d(cy-ry*.47f),d(cx-rx*.68f),d(cy-ry*.98f),d(cx),d(cy-ry));
            head.close();
            paint(Color.WHITE, 1);
            p.setShader(new LinearGradient(d(cx-rx),d(cy-ry),d(cx+rx),d(cy+ry),
                    new int[]{tone(92,101,112),tone(27,31,39),tone(126,130,136),tone(19,21,27)},
                    null,Shader.TileMode.CLAMP));
            c.drawPath(head,p); p.setShader(null);
            paint(shade(235,180,185,194),1.3f); p.setStyle(Paint.Style.STROKE);
            c.drawPath(head,p); p.setStyle(Paint.Style.FILL);

            // Crown armour plates.
            android.graphics.Path crown = new android.graphics.Path();
            crown.moveTo(d(cx),d(cy-ry*.94f));
            crown.lineTo(d(cx+rx*.57f),d(cy-ry*.72f));
            crown.lineTo(d(cx+rx*.39f),d(cy-ry*.27f));
            crown.lineTo(d(cx),d(cy-ry*.35f));
            crown.lineTo(d(cx-rx*.39f),d(cy-ry*.27f));
            crown.lineTo(d(cx-rx*.57f),d(cy-ry*.72f)); crown.close();
            paint(Color.WHITE,1);
            p.setShader(new LinearGradient(d(cx),d(cy-ry),d(cx),d(cy-ry*.25f),
                    new int[]{tone(170,174,181),tone(55,59,67),tone(22,24,30)},null,Shader.TileMode.CLAMP));
            c.drawPath(crown,p); p.setShader(null);
            paint(shade(155,225,225,230),.8f); p.setStyle(Paint.Style.STROKE); c.drawPath(crown,p); p.setStyle(Paint.Style.FILL);

            // Angular cheek plates and dark inset panels.
            for (int side=-1; side<=1; side+=2) {
                android.graphics.Path cheek = new android.graphics.Path();
                cheek.moveTo(d(cx+side*rx*.88f),d(cy-ry*.28f));
                cheek.lineTo(d(cx+side*rx*.62f),d(cy+ry*.02f));
                cheek.lineTo(d(cx+side*rx*.67f),d(cy+ry*.56f));
                cheek.lineTo(d(cx+side*rx*.34f),d(cy+ry*.79f));
                cheek.lineTo(d(cx+side*rx*.48f),d(cy+ry*.22f));
                cheek.close();
                paint(Color.WHITE,1);
                p.setShader(new LinearGradient(d(cx+side*rx*.9f),d(cy),d(cx+side*rx*.3f),d(cy+ry*.6f),
                        new int[]{tone(116,120,128),tone(39,43,51),tone(12,14,20)},null,Shader.TileMode.CLAMP));
                c.drawPath(cheek,p); p.setShader(null);
                paint(shade(180,190,193,200),.8f); p.setStyle(Paint.Style.STROKE); c.drawPath(cheek,p); p.setStyle(Paint.Style.FILL);
                line(c,cx+side*rx*.72f,cy+ry*.13f,cx+side*rx*.55f,cy+ry*.51f,shade(160,255,60,78),1);
                paint(shade(180,255,50,70),1); c.drawCircle(d(cx+side*rx*.78f),d(cy+ry*.03f),d(2.2f),p);
            }

            // Eye sockets and animated red optical cores.
            for (int side=-1; side<=1; side+=2) {
                float ex=cx+side*rx*.39f, ey=cy-ry*.06f;
                paint(Color.argb((int)(70+glow*35), 0, 190, 255),1);
                p.setShader(new RadialGradient(d(ex),d(ey),d(rx*.39f),
                        new int[]{Color.argb(150, 0, 210, 255),Color.argb(55, 0, 130, 220),Color.TRANSPARENT},
                        null,Shader.TileMode.CLAMP));
                c.drawCircle(d(ex),d(ey),d(rx*.39f),p); p.setShader(null);
                android.graphics.Path socket=new android.graphics.Path();
                socket.moveTo(d(ex-rx*.31f),d(ey-ry*.035f));
                socket.lineTo(d(ex-rx*.12f),d(ey-ry*.14f));
                socket.lineTo(d(ex+rx*.30f),d(ey-ry*.10f));
                socket.lineTo(d(ex+rx*.19f),d(ey+ry*.035f));
                socket.lineTo(d(ex-rx*.16f),d(ey+ry*.045f)); socket.close();
                paint(Color.BLACK,1); c.drawPath(socket,p);
                paint(Color.argb((int)(190+glow*60), 55, 230, 255),1);
                p.setShadowLayer(d(12),0,0,Color.rgb(0,205,255));
                c.drawLine(d(ex-rx*.19f),d(ey),d(ex+rx*.20f),d(ey-ry*.035f),p);
                p.clearShadowLayer();
                paint(Color.WHITE,1); c.drawCircle(d(ex+side*rx*.035f),d(ey-ry*.015f),d(1.8f),p);
                // Brow ridge gives the face a severe, focused expression.
                line(c,ex-rx*.34f,ey-ry*.17f,ex+rx*.22f,ey-ry*.21f,shade(210,205,207,214),3);
            }

            // Nose bridge, respirator and segmented jaw.
            android.graphics.Path nose=new android.graphics.Path();
            nose.moveTo(d(cx),d(cy-ry*.02f));
            nose.lineTo(d(cx+rx*.13f),d(cy+ry*.35f));
            nose.lineTo(d(cx),d(cy+ry*.43f));
            nose.lineTo(d(cx-rx*.13f),d(cy+ry*.35f)); nose.close();
            paint(Color.WHITE,1);
            p.setShader(new LinearGradient(d(cx-rx*.12f),d(cy),d(cx+rx*.12f),d(cy+ry*.4f),
                    new int[]{tone(145,149,156),tone(35,38,45),tone(10,12,17)},null,Shader.TileMode.CLAMP));
            c.drawPath(nose,p); p.setShader(null);
            line(c,cx,cy+ry*.36f,cx,cy+ry*.73f,shade(190,255,45,64),1.2f);
            paint(shade(210,9,10,14),1);
            c.drawRoundRect(new RectF(d(cx-rx*.34f),d(cy+ry*.48f),d(cx+rx*.34f),d(cy+ry*.72f)),d(7),d(7),p);
            for(int i=-2;i<=2;i++) line(c,cx+i*rx*.105f,cy+ry*.52f,cx+i*rx*.105f,cy+ry*.68f,shade(190,190,195,202),1.3f);
            line(c,cx-rx*.27f,cy+ry*.75f,cx,cy+ry*.82f,shade(180,210,215,220),1);
            line(c,cx,cy+ry*.82f,cx+rx*.27f,cy+ry*.75f,shade(180,210,215,220),1);

            // Forehead reactor and fine etched circuitry.
            paint(shade((int)(180+glow*70),255,30,52),1);
            p.setShadowLayer(d(9),0,0,Color.RED);
            c.drawCircle(d(cx),d(cy-ry*.53f),d(4.2f),p); p.clearShadowLayer();
            paint(shade(180,255,95,110),1); p.setStyle(Paint.Style.STROKE);
            c.drawCircle(d(cx),d(cy-ry*.53f),d(8),p); p.setStyle(Paint.Style.FILL);
            line(c,cx-rx*.23f,cy-ry*.62f,cx-rx*.12f,cy-ry*.43f,shade(140,255,60,78),.7f);
            line(c,cx+rx*.23f,cy-ry*.62f,cx+rx*.12f,cy-ry*.43f,shade(140,255,60,78),.7f);

            // Scanning beam and HUD ticks.
            float scanY=cy-ry*.78f+(float)((now-start)%2600)/2600f*ry*1.55f;
            line(c,cx-rx*.78f,scanY,cx+rx*.78f,scanY,shade(80,255,70,88),.7f);
            for(int i=0;i<9;i++){
                float tx=cx-rx*.82f+i*rx*.205f;
                line(c,tx,cy-ry*1.16f,tx,cy-ry*1.10f,shade(130,255,60,80),.8f);
            }
            c.restore();
        }
        private void drawAi(Canvas c, float w, float h) {
            text(c, "NEXUS AI", 18, 91, 17, Color.WHITE, true);
            text(c, "CORE AI  ·  CREATOR: JAFAR MUHAMMAD LAWAL  ·  26 DEC 2026", 18, 110, 6.4f, tone(255,115,130), true);
            panel(c,18,137,w-18,207,shade(220,13,3,9));
            text(c,"ASSISTANT STATUS",32,162,9,tone(255,55,78),true);
            text(c,aiBusy?"NEXUS is thinking…":aiStatus,32,184,8,Color.WHITE,false);
            text(c, voiceStandby ? "VOICE STANDBY" : (voiceSessionActive ? "VOICE SESSION ACTIVE" : "VOICE CONTROL READY"), w-160, 162, 7, tone(255,70,95), true);
            panel(c,18,220,w-18,294,shade(220,13,3,9));
            text(c,"LATEST RESPONSE",32,246,9,tone(255,55,78),true);
            String preview=aiReply.length()>76?aiReply.substring(0,73)+"...":aiReply;
            text(c,preview,32,269,7,Color.WHITE,false);
            panel(c,18,307,w-18,365,shade(220,22,4,11));
            text(c,"CHAT WITH NEXUS AI",32,341,9,tone(255,55,78),true);
            panel(c,18,378,w-18,431,shade(220,13,3,9));
            text(c,"CONFIGURE CLOUD CONNECTION",32,410,8,tone(255,55,78),true);
            panel(c,18,444,w-18,500,shade(220,13,3,9));
            text(c,"VOICE CONTROL  ·  TAP TO ACTIVATE",32,475,8,tone(255,55,78),true);
        }

        private void drawNetwork(Canvas c, float w, float h) {
            text(c, "NETWORK DIAGNOSTICS", 18, 91, 15, Color.WHITE, true);
            text(c, "Read-only status from this Android device", 18, 110, 8, tone(165,105,120), false);
            float y=132;
            String[] labels={"CONNECTION TYPE","INTERNET STATUS","LOCAL IP ADDRESS","NETWORK SUMMARY"};
            String[] values={networkType,internetValidated?"VALIDATED":"NOT VALIDATED",networkAddress,networkSummary};
            for(int i=0;i<labels.length;i++){
                panel(c,18,y,w-18,y+58,shade(220,13,3,9));
                text(c,labels[i],31,y+20,7,tone(255,55,78),true);
                text(c,values[i],31,y+40,8,Color.WHITE,false);
                y+=69;
            }
            panel(c,18,y+2,w-18,y+56,shade(220,22,4,11));
            text(c,"TAP HERE TO REFRESH",31,y+34,9,tone(255,55,78),true);
            text(c,"No port scans or device probing are performed.",18,y+75,7,tone(165,105,120),false);
        }

        private void drawThreat(Canvas c, float w, float h) {
            text(c,"THREAT INTELLIGENCE",18,91,15,Color.WHITE,true);
            text(c,"MULTI-SOURCE REPUTATION CONSOLE",18,110,7,tone(165,105,120),true);
            panel(c,18,128,w-18,188,shade(220,13,3,9));
            text(c,"INTELLIGENCE LINK",31,151,8,tone(255,55,78),true);
            text(c,threatBusy?"QUERY IN PROGRESS…":threatStatus,31,173,7,threatBusy?tone(255,190,70):tone(70,220,160),true);
            panel(c,18,201,w-18,267,shade(220,22,4,11));
            text(c,"SCAN URL  /  DOMAIN  /  IP",31,240,9,tone(255,75,105),true);
            panel(c,18,280,w-18,380,shade(220,13,3,9));
            text(c,"LATEST INTELLIGENCE REPORT",31,305,8,tone(255,55,78),true);
            String[] rows=threatResult.split("\\n");
            float yy=326;
            for(int i=0;i<rows.length && i<3;i++){
                String line=rows[i].length()>47?rows[i].substring(0,44)+"...":rows[i];
                text(c,line,31,yy,6.5f,Color.WHITE,false); yy+=16;
            }
            text(c,"Providers require API credentials on Cloudflare.",18,407,6.5f,tone(165,105,120),false);
        }

        private void drawAcademy(Canvas c, float w, float h) {
            text(c,"CYBER ACADEMY",18,91,16,Color.WHITE,true);
            text(c,"Choose a lesson to open its learning notes",18,110,8,tone(165,105,120),false);
            String[][] lessons={
                {"01  PASSWORD SECURITY","Passphrases, password managers and MFA"},
                {"02  PHISHING AWARENESS","Recognise suspicious messages and links"},
                {"03  NETWORK BASICS","Routers, Wi-Fi and safe public networks"},
                {"04  DEVICE HARDENING","Updates, screen locks and app permissions"}
            };
            float y=137;
            for(int i=0;i<lessons.length;i++){
                panel(c,18,y,w-18,y+65,shade(220,13,3,9));
                text(c,lessons[i][0],31,y+25,8,tone(255,55,78),true);
                text(c,lessons[i][1],31,y+45,7,Color.WHITE,false);
                y+=76;
            }
            text(c,"Tap any lesson to study.",18,y+3,7,tone(165,105,120),false);
        }

        private void drawNavigation(Canvas c, float w, float h) {
            float top = h - 66;
            paint(shade(250,5,2,6),1); c.drawRect(0,d(top),getWidth(),getHeight(),p);
            line(c,0,top,w,top,shade(100,255,35,65),1);
            float itemW=w/tabs.length;
            for(int i=0;i<tabs.length;i++){
                float x=itemW*i+itemW/2;
                int col=i==selected?tone(255,55,78):tone(120,75,88);
                if(i==selected){paint(shade(55,255,25,55),1);c.drawRoundRect(new RectF(d(itemW*i+5),d(top+7),d(itemW*(i+1)-5),d(h-5)),d(10),d(10),p);}
                text(c,new String[]{"⌂","✧","⌁","◇","▤"}[i],x-5,top+27,15,col,true);
                String label=tabs[i];float size=label.length()>8?5.5f:6.5f;
                paint(col,1);p.setTextSize(d(size));p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                c.drawText(label,d(x-p.measureText(label)/density/2),d(top+45),p);
            }
        }

        private void showThreatLookup() {
            if (aiEndpoint == null || aiEndpoint.trim().isEmpty()) {
                showNexusMessage("THREAT INTEL OFFLINE",
                        "Configure the Cloudflare Worker URL in NEXUS AI settings first.", "CLOSE");
                return;
            }
            final EditText input = new EditText(MainActivity.this);
            input.setSingleLine(true);
            input.setHint("example.com  |  https://...  |  8.8.8.8");
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            LinearLayout box = new LinearLayout(MainActivity.this);
            int pad = (int)d(16);
            box.setPadding(pad,pad,pad,pad);
            box.addView(input,new LinearLayout.LayoutParams(-1,-2));
            AlertDialog dialog = new AlertDialog.Builder(MainActivity.this)
                    .setTitle("LIVE THREAT INTELLIGENCE")
                    .setMessage("Look up a public URL, domain or IP address using connected intelligence providers.")
                    .setView(box).setNegativeButton("Cancel",null)
                    .setPositiveButton("LOOK UP",null).create();
            dialog.setOnShowListener(v -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn -> {
                String indicator = input.getText().toString().trim();
                if (indicator.isEmpty()) { input.setError("Enter a URL, domain or IP"); return; }
                dialog.dismiss();
                runThreatLookup(indicator);
            }));
            dialog.show();
        }

        private void runThreatLookup(String indicator) {
            threatBusy = true;
            threatStatus = "CONTACTING INTELLIGENCE PROVIDERS";
            threatResult = "Query submitted: " + indicator;
            invalidate();
            aiExecutor.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection)new URL(aiEndpoint + "/threat-intel").openConnection();
                    connection.setRequestMethod("POST");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(45000);
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
                    JSONObject payload = new JSONObject().put("indicator",indicator);
                    try (OutputStream out = connection.getOutputStream()) {
                        out.write(payload.toString().getBytes("UTF-8"));
                    }
                    int code = connection.getResponseCode();
                    java.io.InputStream stream = code >= 200 && code < 300
                            ? connection.getInputStream() : connection.getErrorStream();
                    StringBuilder response = new StringBuilder();
                    if (stream != null) {
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream,"UTF-8"))) {
                            String line;
                            while ((line=reader.readLine())!=null) response.append(line);
                        }
                    }
                    JSONObject result = new JSONObject(response.toString());
                    if (code < 200 || code >= 300) {
                        throw new Exception(result.optString("error","Threat lookup failed with HTTP "+code));
                    }
                    StringBuilder report = new StringBuilder();
                    report.append("INDICATOR: ").append(result.optString("indicator",indicator));
                    JSONArray providers = result.optJSONArray("providers");
                    if (providers != null) {
                        for (int i=0;i<providers.length();i++) {
                            JSONObject provider = providers.optJSONObject(i);
                            if (provider == null) continue;
                            report.append("\\n").append(provider.optString("name","Provider"))
                                    .append(": ").append(provider.optString("summary","No result"));
                        }
                    }
                    final String finalReport = report.toString();
                    final String finalStatus = result.optString("status","LOOKUP COMPLETE");
                    runOnUiThread(() -> {
                        threatBusy = false;
                        threatStatus = finalStatus;
                        threatResult = finalReport;
                        invalidate();
                        showNexusMessage("THREAT INTELLIGENCE REPORT", finalReport
                                + "\\n\\nProvider coverage depends on configured Cloudflare credentials. A clean result is not proof of safety.",
                                "CLOSE");
                    });
                } catch (Exception ex) {
                    final String message = ex.getMessage()==null?"Threat lookup unavailable.":ex.getMessage();
                    runOnUiThread(() -> {
                        threatBusy = false;
                        threatStatus = "LOOKUP FAILED";
                        threatResult = message;
                        invalidate();
                        showNexusMessage("INTELLIGENCE LINK ERROR",message,"CLOSE");
                    });
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }

        private void showUrlChecker() {
            final EditText input = new EditText(MainActivity.this);
            input.setSingleLine(true);
            input.setHint("https://example.com/login");
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            int pad=(int)d(16);
            LinearLayout box=new LinearLayout(MainActivity.this);
            box.setPadding(pad,pad,pad,pad);
            box.addView(input,new LinearLayout.LayoutParams(-1,-2));
            AlertDialog dialog=new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Inspect a URL")
                    .setMessage("Checks URL structure on this device. It does not visit the site.")
                    .setView(box)
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Analyse",null).create();
            dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
                String raw=input.getText().toString().trim();
                if(raw.isEmpty()){input.setError("Enter a URL");return;}
                threatResult=analyseUrl(raw);
                dialog.dismiss();
                invalidate();
                new AlertDialog.Builder(MainActivity.this).setTitle("URL check result")
                        .setMessage(threatResult+"\n\nThis is a basic offline heuristic, not a guarantee that a site is safe or malicious.")
                        .setPositiveButton("Close",null).show();
            }));
            dialog.getWindow();
            dialog.show();
        }

        private String analyseUrl(String raw) {
            try {
                String candidate=raw.contains("://")?raw:"https://"+raw;
                URI uri=new URI(candidate);
                String host=uri.getHost();
                if(host==null || host.trim().isEmpty()) return "INVALID URL — hostname could not be read.";
                host=host.toLowerCase();
                List<String> flags=new ArrayList<>();
                if(!"https".equalsIgnoreCase(uri.getScheme())) flags.add("Not using HTTPS");
                if(uri.getUserInfo()!=null) flags.add("Contains user-info before the hostname");
                if(host.startsWith("xn--") || host.contains(".xn--")) flags.add("Contains an internationalised/punycode hostname");
                if(host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) flags.add("Uses an IP address instead of a domain name");
                if(host.split("\\.").length>4) flags.add("Has an unusually deep subdomain structure");
                if(host.length()>60) flags.add("Hostname is unusually long");
                if(raw.contains("@")) flags.add("Contains an @ character that can be used to disguise URL destinations");
                if(flags.isEmpty()) return "NO BASIC STRUCTURE FLAGS FOUND for "+host+". This does not mean the site is trusted.";
                StringBuilder result=new StringBuilder("CAUTION — review these indicators for "+host+":");
                for(String flag:flags) result.append("\\n• ").append(flag);
                return result.toString();
            } catch(Exception ex) {
                return "INVALID URL — could not parse the address.";
            }
        }

        private void showLesson(int index) {
            String[] titles={"Password security","Phishing awareness","Network basics","Device hardening"};
            String[] notes={
                "Use a unique passphrase for every account. Store passwords in a reputable password manager. Enable multi-factor authentication, and never share one-time codes.",
                "Check the full sender address and destination domain. Be cautious with urgency, unexpected attachments and login links. Open important services using a saved bookmark instead of a message link.",
                "A router connects local devices to other networks. Prefer WPA2-AES or WPA3 Wi-Fi security. Avoid sensitive activity on untrusted public Wi-Fi; use trusted protections and keep sharing disabled.",
                "Install Android and app updates. Use a strong screen lock. Review app permissions, remove apps you no longer use, and install apps only from trusted sources."
            };
            new AlertDialog.Builder(MainActivity.this).setTitle(titles[index]).setMessage(notes[index])
                    .setPositiveButton("Got it",null).show();
        }

        private void configureAiEndpoint() {
            final EditText input = new EditText(MainActivity.this);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            input.setHint("https://your-worker.your-subdomain.workers.dev");
            input.setText(aiEndpoint);
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Connect NEXUS AI")
                    .setMessage("Paste your deployed Cloudflare Worker URL. Do not paste your Groq API key here.")
                    .setView(input).setNegativeButton("Cancel", null)
                    .setPositiveButton("Save", (dialog, which) -> {
                        String value=input.getText().toString().trim();
                        if(!value.startsWith("https://") || value.length()>240) {
                            new AlertDialog.Builder(MainActivity.this).setMessage("Enter a valid HTTPS Worker URL.")
                                    .setPositiveButton("OK",null).show(); return;
                        }
                        aiEndpoint=value.replaceAll("/+$","");
                        getSharedPreferences("nexus",MODE_PRIVATE).edit().putString("worker_url",aiEndpoint).apply();
                        aiStatus="Cloud Worker configured";
                        aiReply="Connection saved. Send a message to test NEXUS AI.";
                        invalidate();
                    }).show();
        }

        private GradientDrawable nexusSurface(int fill, int stroke) {
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(fill);
            shape.setCornerRadius(d(18));
            shape.setStroke((int)d(1), stroke);
            return shape;
        }

        private TextView nexusLabel(String value, float size, int color, boolean bold) {
            TextView view = new TextView(MainActivity.this);
            view.setText(value);
            view.setTextSize(size);
            view.setTextColor(color);
            view.setTypeface(android.graphics.Typeface.create(
                    bold ? "sans-serif" : "sans-serif-light",
                    bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
            return view;
        }

        private void showNexusMessage(String heading, String message, String buttonText) {
            LinearLayout shell = new LinearLayout(MainActivity.this);
            shell.setOrientation(LinearLayout.VERTICAL);
            shell.setPadding((int)d(20), (int)d(18), (int)d(20), (int)d(16));
            shell.setBackground(nexusSurface(Color.rgb(12, 5, 12), Color.rgb(150, 22, 48)));

            LinearLayout header = new LinearLayout(MainActivity.this);
            header.setOrientation(LinearLayout.VERTICAL);
            TextView eyebrow = nexusLabel("CYBERNEXUS  /  SECURE CHANNEL", 9, Color.rgb(255, 75, 105), true);
            TextView title = nexusLabel(heading, 21, Color.WHITE, true);
            title.setPadding(0, (int)d(6), 0, (int)d(4));
            TextView state = nexusLabel("●  ENCRYPTED RESPONSE DISPLAY", 9, Color.rgb(210, 92, 112), true);
            header.addView(eyebrow);
            header.addView(title);
            header.addView(state);
            shell.addView(header);

            View rule = new View(MainActivity.this);
            rule.setBackgroundColor(Color.rgb(120, 20, 42));
            LinearLayout.LayoutParams ruleParams = new LinearLayout.LayoutParams(-1, (int)d(1));
            ruleParams.topMargin = (int)d(14);
            ruleParams.bottomMargin = (int)d(14);
            shell.addView(rule, ruleParams);

            ScrollView scroll = new ScrollView(MainActivity.this);
            scroll.setFillViewport(false);
            TextView body = nexusLabel(message, 15, Color.rgb(238, 229, 233), false);
            body.setLineSpacing(d(4), 1.08f);
            body.setPadding((int)d(14), (int)d(14), (int)d(14), (int)d(14));
            body.setBackground(nexusSurface(Color.rgb(24, 10, 19), Color.rgb(82, 25, 43)));
            scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
            LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(-1, 0, 1f);
            shell.addView(scroll, scrollParams);

            Button close = new Button(MainActivity.this);
            close.setText(buttonText);
            close.setTextColor(Color.WHITE);
            close.setAllCaps(true);
            close.setBackground(nexusSurface(Color.rgb(145, 12, 43), Color.rgb(255, 76, 105)));
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, (int)d(48));
            buttonParams.topMargin = (int)d(14);
            shell.addView(close, buttonParams);

            AlertDialog dialog = new AlertDialog.Builder(MainActivity.this).create();
            dialog.setView(shell, 0, 0, 0, 0);
            close.setOnClickListener(v -> dialog.dismiss());
            dialog.show();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                dialog.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels * 0.92),
                        (int)(getResources().getDisplayMetrics().heightPixels * 0.72));
            }
        }

        private void showAiChatInput() {
            if(aiEndpoint==null || aiEndpoint.trim().isEmpty()) {
                new AlertDialog.Builder(MainActivity.this).setTitle("NEXUS AI setup")
                        .setMessage("Connect your Cloudflare Worker first. The Groq key stays securely on the Worker.")
                        .setNegativeButton("Later",null)
                        .setPositiveButton("Configure",(dialog,which)->configureAiEndpoint()).show(); return;
            }
            LinearLayout shell=new LinearLayout(MainActivity.this);
            shell.setOrientation(LinearLayout.VERTICAL);
            shell.setPadding((int)d(18),(int)d(18),(int)d(18),(int)d(16));
            shell.setBackground(nexusSurface(Color.rgb(9,4,10),Color.rgb(150,22,48)));
            shell.addView(nexusLabel("CYBERNEXUS  /  PRIVATE AI CHANNEL",9,Color.rgb(255,75,105),true));
            TextView heading=nexusLabel("NEXUS  //  CHAT",21,Color.WHITE,true);
            heading.setPadding(0,(int)d(5),0,(int)d(3)); shell.addView(heading);
            shell.addView(nexusLabel("SECURE SESSION  ·  GROQ INTELLIGENCE",8,Color.rgb(190,105,124),true));
            TextView transcript=nexusLabel("",13,Color.rgb(238,229,233),false);
            chatTranscriptView=transcript;
            transcript.setPadding((int)d(13),(int)d(13),(int)d(13),(int)d(13));
            transcript.setBackground(nexusSurface(Color.rgb(20,8,16),Color.rgb(82,25,43)));
            StringBuilder history=new StringBuilder();
            synchronized(aiMessages){for(JSONObject item:aiMessages){history.append(item.optString("role","").equals("user")?"YOU  ›  ":"NEXUS  ›  ").append(item.optString("content","")).append("\n\n");}}
            transcript.setText(history.length()==0?"NEXUS CORE ONLINE\n\nYour secure conversation starts here, Sir.":history.toString().trim());
            ScrollView scroll=new ScrollView(MainActivity.this);scroll.setFillViewport(true);chatScrollView=scroll;
            scroll.addView(transcript,new ScrollView.LayoutParams(-1,-2));
            LinearLayout.LayoutParams scrollLp=new LinearLayout.LayoutParams(-1,0,1f);
            scrollLp.topMargin=(int)d(15);scrollLp.bottomMargin=(int)d(12);shell.addView(scroll,scrollLp);
            EditText input=new EditText(MainActivity.this);
            input.setMinLines(2);input.setMaxLines(4);input.setTextColor(Color.WHITE);
            input.setHintTextColor(Color.rgb(145,105,120));input.setHint("Transmit a message to NEXUS…");
            input.setTextSize(14);input.setPadding((int)d(13),(int)d(10),(int)d(13),(int)d(10));
            input.setBackground(nexusSurface(Color.rgb(28,10,20),Color.rgb(120,28,52)));
            shell.addView(input,new LinearLayout.LayoutParams(-1,-2));
            Button send=new Button(MainActivity.this);send.setText("TRANSMIT  ↗");
            send.setTextColor(Color.WHITE);send.setAllCaps(false);send.setTextSize(13);
            send.setBackground(nexusSurface(Color.rgb(145,12,43),Color.rgb(255,76,105)));
            LinearLayout.LayoutParams sendLp=new LinearLayout.LayoutParams(-1,(int)d(48));
            sendLp.topMargin=(int)d(10);shell.addView(send,sendLp);
            AlertDialog dialog=new AlertDialog.Builder(MainActivity.this).create();
            dialog.setView(shell,0,0,0,0);
            dialog.setOnDismissListener(v->{chatTranscriptView=null;chatScrollView=null;});
            send.setOnClickListener(v->{String message=input.getText().toString().trim();if(message.isEmpty()){input.setError("Enter a message");return;}input.setText("");sendAiMessage(message);transcript.append("\n\nYOU  ›  "+message);scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));});
            dialog.show();
            if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels*.94),(int)(getResources().getDisplayMetrics().heightPixels*.78));}
        }


        private void startVisionCapture() {
            if (visionBusy) {
                showNexusMessage("NEXUS VISION", "NEXUS is still analysing the previous image.", "UNDERSTOOD");
                return;
            }
            if (aiEndpoint == null || aiEndpoint.trim().isEmpty()) {
                new AlertDialog.Builder(MainActivity.this).setTitle("NEXUS Vision setup")
                        .setMessage("Connect your Cloudflare Worker first. Image analysis uses your existing GROQ_API_KEY; no separate API key is required.")
                        .setPositiveButton("Configure", (dialog, which) -> configureAiEndpoint())
                        .setNegativeButton("Later", null).show();
                return;
            }
            try {
                Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                if (camera.resolveActivity(getPackageManager()) == null) {
                    showNexusMessage("CAMERA UNAVAILABLE", "No camera application is available on this device.", "CLOSE");
                    return;
                }
                MainActivity.this.startActivityForResult(camera, VISION_REQUEST);
            } catch (Exception ex) {
                showNexusMessage("CAMERA ERROR", "Unable to open the camera: " + ex.getMessage(), "CLOSE");
            }
        }

        void analyseCapturedImage(Intent data) {
            if (data == null || data.getExtras() == null) {
                showNexusMessage("NO IMAGE CAPTURED", "The camera did not return an image. Please try again.", "CLOSE");
                return;
            }
            Object value = data.getExtras().get("data");
            if (!(value instanceof Bitmap)) {
                showNexusMessage("IMAGE UNAVAILABLE", "The camera returned no readable preview image.", "CLOSE");
                return;
            }
            if (aiEndpoint == null || aiEndpoint.trim().isEmpty()) return;
            Bitmap original = (Bitmap) value;
            Bitmap scaled = original;
            try {
                int maxSide = Math.max(original.getWidth(), original.getHeight());
                if (maxSide > 1280) {
                    float scale = 1280f / maxSide;
                    scaled = Bitmap.createScaledBitmap(original,
                            Math.max(1, Math.round(original.getWidth() * scale)),
                            Math.max(1, Math.round(original.getHeight() * scale)), true);
                }
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, bytes);
                String imageBase64 = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
                if (scaled != original) scaled.recycle();
                original.recycle();
                visionBusy = true;
                aiStatus = "NEXUS VISION · ANALYSING IMAGE";
                aiReply = "Examining the captured image…";
                invalidate();
                final String encodedImage = imageBase64;
                aiExecutor.execute(() -> {
                    HttpURLConnection connection = null;
                    try {
                        connection = (HttpURLConnection) new URL(aiEndpoint + "/vision").openConnection();
                        connection.setRequestMethod("POST");
                        connection.setConnectTimeout(20000);
                        connection.setReadTimeout(90000);
                        connection.setDoOutput(true);
                        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                        JSONObject payload = new JSONObject()
                                .put("image", encodedImage)
                                .put("question", "Describe the visible objects, scene and any readable text. Be specific, distinguish observations from guesses, and do not identify people.");
                        try (OutputStream out = connection.getOutputStream()) {
                            out.write(payload.toString().getBytes("UTF-8"));
                        }
                        int code = connection.getResponseCode();
                        java.io.InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                        StringBuilder response = new StringBuilder();
                        if (stream != null) {
                            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                                String line;
                                while ((line = reader.readLine()) != null) response.append(line);
                            }
                        }
                        JSONObject result = new JSONObject(response.toString());
                        if (code < 200 || code >= 300) throw new Exception(result.optString("error", "Vision service returned HTTP " + code));
                        String reply = result.optString("reply", "I could not interpret that image.");
                        runOnUiThread(() -> {
                            visionBusy = false;
                            aiStatus = "VISION ANALYSIS COMPLETE · VOICE READY";
                            aiReply = reply;
                            invalidate();
                            showNexusMessage("NEXUS VISION ANALYSIS", reply, "CONTINUE");
                            speakReply(reply);
                        });
                    } catch (Exception ex) {
                        runOnUiThread(() -> {
                            visionBusy = false;
                            aiStatus = "VISION ANALYSIS FAILED";
                            aiReply = ex.getMessage() == null ? "Unable to analyse this image." : ex.getMessage();
                            invalidate();
                            showNexusMessage("VISION LINK ERROR", aiReply, "CLOSE");
                        });
                    } finally {
                        if (connection != null) connection.disconnect();
                    }
                });
            } catch (Exception ex) {
                visionBusy = false;
                showNexusMessage("IMAGE PROCESSING ERROR", ex.getMessage() == null ? "Unable to prepare the captured image." : ex.getMessage(), "CLOSE");
            }
        }

        private void sendAiMessage(String message) {
            if(message.isEmpty()) return;
            if(message.length()>2000) {
                new AlertDialog.Builder(MainActivity.this).setMessage("Please keep messages under 2,000 characters.")
                        .setPositiveButton("OK",null).show(); return;
            }
            try {
                synchronized(aiMessages) {
                    aiMessages.add(new JSONObject().put("role","user").put("content",message));
                    while(aiMessages.size()>12) aiMessages.remove(0);
                }
            } catch(Exception ignored) {}
            aiBusy=true; aiStatus="Connecting to secure AI gateway…"; aiReply="NEXUS is preparing your response."; invalidate();
            aiExecutor.execute(() -> {
                HttpURLConnection connection=null;
                try {
                    connection=(HttpURLConnection)new URL(aiEndpoint+"/chat").openConnection();
                    connection.setRequestMethod("POST"); connection.setConnectTimeout(15000);
                    connection.setReadTimeout(45000); connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
                    JSONArray messages=new JSONArray();
                    synchronized(aiMessages) { for(JSONObject item:aiMessages) messages.put(item); }
                    JSONObject payload=new JSONObject().put("messages",messages);
                    try(OutputStream out=connection.getOutputStream()) { out.write(payload.toString().getBytes("UTF-8")); }
                    int code=connection.getResponseCode();
                    java.io.InputStream stream=code>=200 && code<300?connection.getInputStream():connection.getErrorStream();
                    StringBuilder body=new StringBuilder();
                    try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,"UTF-8"))) {
                        String line; while((line=reader.readLine())!=null) body.append(line);
                    }
                    JSONObject result=new JSONObject(body.toString());
                    if(code<200 || code>=300) throw new Exception(result.optString("error","AI service returned HTTP "+code));
                    String reply=result.optString("reply","No response was returned.");
                    synchronized(aiMessages) { aiMessages.add(new JSONObject().put("role","assistant").put("content",reply)); }
                    runOnUiThread(() -> {
                        aiBusy=false; aiStatus="CONNECTED"; aiReply=reply; invalidate();
                        if(chatTranscriptView!=null){chatTranscriptView.append("\n\nNEXUS  ›  "+reply);if(chatScrollView!=null)chatScrollView.post(()->chatScrollView.fullScroll(View.FOCUS_DOWN));}
                        else showNexusMessage("NEXUS RESPONSE", reply, "CONTINUE");
                        speakReply(reply);
                    });
                } catch(Exception ex) {
                    runOnUiThread(() -> {
                        aiBusy=false; aiStatus="Connection error";
                        aiReply=ex.getMessage()==null?"Unable to reach the AI service.":ex.getMessage();
                        invalidate();
                        if(chatTranscriptView!=null){chatTranscriptView.append("\n\nSYSTEM ALERT  ›  "+aiReply);if(chatScrollView!=null)chatScrollView.post(()->chatScrollView.fullScroll(View.FOCUS_DOWN));}
                        else showNexusMessage("CONNECTION ALERT", aiReply+"\\n\\nCheck the Worker URL, deployment and GROQ_API_KEY secret.", "DISMISS");
                    });
                } finally { if(connection!=null) connection.disconnect(); }
            });
        }

        private void speakReply(String reply) {
            if (reply == null || reply.trim().isEmpty() || aiEndpoint == null || aiEndpoint.isEmpty()) return;
            pauseListeningForSpeech();
            aiExecutor.execute(() -> {
                HttpURLConnection connection = null;
                File audioFile = null;
                try {
                    connection = (HttpURLConnection) new URL(aiEndpoint + "/speak").openConnection();
                    connection.setRequestMethod("POST");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(90000);
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    JSONObject payload = new JSONObject().put("text", reply);
                    try (OutputStream out = connection.getOutputStream()) {
                        out.write(payload.toString().getBytes("UTF-8"));
                    }
                    int code = connection.getResponseCode();
                    if (code < 200 || code >= 300) {
                        java.io.InputStream error = connection.getErrorStream();
                        StringBuilder message = new StringBuilder();
                        if (error != null) {
                            try (BufferedReader reader = new BufferedReader(new InputStreamReader(error, "UTF-8"))) {
                                String line;
                                while ((line = reader.readLine()) != null) message.append(line);
                            }
                        }
                        JSONObject detail = new JSONObject(message.toString());
                        throw new Exception(detail.optString("error", "Speech service returned HTTP " + code));
                    }
                    audioFile = File.createTempFile("nexus-voice-", ".mp3", getCacheDir());
                    try (java.io.InputStream in = connection.getInputStream();
                         FileOutputStream out = new FileOutputStream(audioFile)) {
                        byte[] buffer = new byte[8192];
                        int count;
                        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                    }
                    final File readyFile = audioFile;
                    runOnUiThread(() -> {
                        try {
                            MediaPlayer player = new MediaPlayer();
                            nexusVoicePlayer = player;
                            speechOutputActive = true;
                            player.setDataSource(readyFile.getAbsolutePath());
                            player.setOnPreparedListener(mp -> {
                                mp.start();
                                if (voiceSessionActive) {
                                    updateVoiceStatus(voiceStandby ? "STANDBY · MICROPHONE MUTED" : "NEXUS SPEAKING · MICROPHONE MUTED");
                                }
                            });
                            player.setOnCompletionListener(mp -> finishVoicePlayback(mp, readyFile));
                            player.setOnErrorListener((mp, what, extra) -> { finishVoicePlayback(mp, readyFile); return true; });
                            player.prepareAsync();
                            aiStatus = "CONNECTED · VOICE READY";
                            invalidate();
                        } catch (Exception playbackError) {
                            readyFile.delete();
                            aiStatus = "CONNECTED · VOICE PLAYBACK ERROR";
                            invalidate();
                        }
                    });
                } catch (Exception ex) {
                    if (audioFile != null) audioFile.delete();
                    android.util.Log.w("CYBERNEXUS", "NEXUS speech unavailable: " + ex.getMessage());
                    runOnUiThread(() -> {
                        speechOutputActive = false;
                        aiStatus = "CONNECTED · VOICE UNAVAILABLE";
                        invalidate();
                        if (voiceSessionActive && !listeningNow) {
                            voiceHandler.postDelayed(() -> beginVoiceRecognition(), 900);
                        }
                    });
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }


        private void pauseListeningForSpeech() {
            if (speechOutputActive) return;
            speechOutputActive = true;
            listeningNow = false;
            // Remove every pending restart before stopping recognition.
            voiceHandler.removeCallbacksAndMessages(null);
            // cancel() alone can leave Android's recognizer callbacks alive.
            // Destroy it completely; a fresh instance is created after playback.
            if (speechRecognizer != null) {
                try { speechRecognizer.cancel(); } catch (Exception ignored) {}
                try { speechRecognizer.destroy(); } catch (Exception ignored) {}
                speechRecognizer = null;
            }
            if (voiceSessionActive) {
                updateVoiceStatus(voiceStandby ? "STANDBY · MICROPHONE MUTED" : "NEXUS SPEAKING · MICROPHONE MUTED");
            }
        }

        private void finishVoicePlayback(MediaPlayer player, File audioFile) {
            try { player.release(); } catch (Exception ignored) {}
            if (nexusVoicePlayer == player) nexusVoicePlayer = null;
            if (audioFile != null && audioFile.exists()) audioFile.delete();
            speechOutputActive = false;
            if (voiceSessionActive) {
                updateVoiceStatus(voiceStandby ? "STANDBY · SAY “UNMUTE NEXUS”" : "LISTENING · READY FOR COMMANDS");
                // Give the audio output a short tail-off, then create a new recognizer.
                voiceHandler.postDelayed(() -> {
                    if (voiceSessionActive && !speechOutputActive && !listeningNow) beginVoiceRecognition();
                }, 900);
            }
        }

        private void showVoiceControl() {
            if(!SpeechRecognizer.isRecognitionAvailable(MainActivity.this)){showNexusMessage("VOICE SERVICE OFFLINE","This Android device does not currently provide a speech-recognition service.","CLOSE");return;}
            LinearLayout layout=new LinearLayout(MainActivity.this);layout.setOrientation(LinearLayout.VERTICAL);
            layout.setGravity(Gravity.CENTER_HORIZONTAL);int pad=(int)d(20);layout.setPadding(pad,pad,pad,pad);
            layout.setBackground(nexusSurface(Color.rgb(9,4,10),Color.rgb(150,22,48)));
            layout.addView(nexusLabel("CYBERNEXUS  /  AUDIO SUBSYSTEM",9,Color.rgb(255,75,105),true));
            TextView heading=nexusLabel("VOICE INTERFACE",21,Color.WHITE,true);
            heading.setPadding(0,(int)d(5),0,(int)d(3));layout.addView(heading);
            layout.addView(nexusLabel("NEURAL VOICE LINK  ·  MICROPHONE INPUT",8,Color.rgb(190,105,124),true));
            View orb=new View(MainActivity.this){
                private final Paint glow=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float cx=getWidth()/2f,cy=getHeight()/2f;float pulse=(float)(.5+.5*Math.sin(System.currentTimeMillis()/360.0));float radius=Math.min(getWidth(),getHeight())*.27f;
                    glow.setShader(new RadialGradient(cx,cy,radius*2.5f,new int[]{Color.argb(85,255,35,75),Color.TRANSPARENT},null,Shader.TileMode.CLAMP));canvas.drawCircle(cx,cy,radius*2.5f,glow);glow.setShader(null);
                    glow.setStyle(Paint.Style.STROKE);glow.setStrokeWidth(d(1.3f));glow.setColor(Color.argb(100+(int)(pulse*100),255,55,90));canvas.drawCircle(cx,cy,radius*(1.35f+pulse*.08f),glow);
                    glow.setStyle(Paint.Style.FILL);glow.setShader(new RadialGradient(cx-radius*.25f,cy-radius*.3f,radius,new int[]{Color.rgb(105,12,38),Color.rgb(22,5,15),Color.rgb(7,3,8)},null,Shader.TileMode.CLAMP));canvas.drawCircle(cx,cy,radius*.91f,glow);glow.setShader(null);
                    glow.setColor(Color.WHITE);glow.setTextAlign(Paint.Align.CENTER);glow.setTextSize(d(25));glow.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);canvas.drawText("N",cx,cy+d(9),glow);postInvalidateDelayed(70);}
            };
            LinearLayout.LayoutParams orbLp=new LinearLayout.LayoutParams((int)d(190),(int)d(170));orbLp.topMargin=(int)d(12);layout.addView(orb,orbLp);
            layout.addView(nexusLabel("VOICE COMMAND SYSTEM  /  FOREGROUND SESSION",8,Color.rgb(255,90,115),true));
            voiceStatusView=nexusLabel("INITIALISING MICROPHONE LINK…",11,Color.WHITE,true);
            voiceStatusView.setGravity(Gravity.CENTER);voiceStatusView.setPadding(0,(int)d(15),0,(int)d(15));layout.addView(voiceStatusView,new LinearLayout.LayoutParams(-1,-2));
            TextView commands=nexusLabel("SAY  “STAND BY, NEXUS”  TO PAUSE\nSAY  “WAKE UP, NEXUS”  TO RESUME",10,Color.rgb(190,155,166),true);
            commands.setGravity(Gravity.CENTER);commands.setPadding(0,(int)d(5),0,(int)d(15));layout.addView(commands);
            Button stop=new Button(MainActivity.this);stop.setText("DISCONNECT VOICE LINK");stop.setTextColor(Color.WHITE);stop.setAllCaps(false);
            stop.setBackground(nexusSurface(Color.rgb(145,12,43),Color.rgb(255,76,105)));
            layout.addView(stop,new LinearLayout.LayoutParams(-1,(int)d(48)));
            voiceDialog=new AlertDialog.Builder(MainActivity.this).create();voiceDialog.setView(layout,0,0,0,0);
            stop.setOnClickListener(v->{stopVoiceSession();if(voiceDialog!=null)voiceDialog.dismiss();});
            voiceSessionActive=true;voiceStandby=false;voiceDialog.setOnDismissListener(v->stopVoiceSession());voiceDialog.show();
            if(voiceDialog.getWindow()!=null){voiceDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);voiceDialog.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels*.92),(int)(getResources().getDisplayMetrics().heightPixels*.72));}
            if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},RECORD_AUDIO_REQUEST);else beginVoiceRecognition();
            invalidate();
        }

        private void beginVoiceRecognition() {
            if (!voiceSessionActive || speechOutputActive || listeningNow) return;
            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(MainActivity.this);
                    speechRecognizer.setRecognitionListener(new RecognitionListener() {
                        @Override public void onReadyForSpeech(Bundle params) {
                            listeningNow = true;
                            updateVoiceStatus(voiceStandby
                                    ? "STANDBY · SAY “WAKE UP NEXUS”"
                                    : "LISTENING · SPEAK A COMMAND");
                        }
                        @Override public void onBeginningOfSpeech() {
                            updateVoiceStatus(voiceStandby ? "STANDBY · HEARING WAKE PHRASE" : "HEARING YOU…");
                        }
                        @Override public void onRmsChanged(float rmsdB) {}
                        @Override public void onBufferReceived(byte[] buffer) {}
                        @Override public void onEndOfSpeech() { listeningNow = false; }
                        @Override public void onError(int error) {
                            listeningNow = false;
                            if (!voiceSessionActive) return;
                            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                                updateVoiceStatus("MICROPHONE PERMISSION REQUIRED");
                                return;
                            }
                            voiceHandler.postDelayed(() -> beginVoiceRecognition(), 650);
                        }
                        @Override public void onResults(Bundle results) {
                            listeningNow = false;
                            ArrayList<String> matches = results == null ? null :
                                    results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (matches != null && !matches.isEmpty()) processVoiceCommand(matches.get(0));
                            if (voiceSessionActive) voiceHandler.postDelayed(() -> beginVoiceRecognition(), 450);
                        }
                        @Override public void onPartialResults(Bundle partialResults) {}
                        @Override public void onEvent(int eventType, Bundle params) {}
                    });
                }
                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
                speechRecognizer.startListening(intent);
            } catch (Exception ex) {
                updateVoiceStatus("VOICE SERVICE ERROR · " + ex.getMessage());
                voiceHandler.postDelayed(() -> {
                    if (voiceSessionActive && !listeningNow) beginVoiceRecognition();
                }, 1200);
            }
        }

        private String normaliseVoice(String value) {
            return value == null ? "" : value.toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        }

        private boolean isStandbyPhrase(String phrase) {
            return phrase.equals("mute") || phrase.equals("mute nexus") || phrase.equals("nexus mute")
                    || phrase.contains("stand by nexus") || phrase.contains("nexus stand by")
                    || phrase.contains("nexus go on standby") || phrase.contains("enter standby mode")
                    || phrase.contains("take a break nexus") || phrase.contains("nexus go quiet")
                    || phrase.contains("power down your voice nexus");
        }

        private boolean isWakePhrase(String phrase) {
            return phrase.equals("unmute") || phrase.equals("unmute nexus") || phrase.equals("nexus unmute")
                    || phrase.contains("wake up nexus") || phrase.contains("nexus come back online")
                    || phrase.contains("resume operations") || phrase.contains("are you there nexus")
                    || phrase.contains("nexus report for duty") || phrase.contains("return to active mode")
                    || phrase.equals("online nexus");
        }

        private void processVoiceCommand(String spoken) {
            String phrase = normaliseVoice(spoken);
            if (phrase.isEmpty()) return;
            if (voiceStandby) {
                if (isWakePhrase(phrase)) {
                    voiceStandby = false;
                    updateVoiceStatus("ONLINE · READY FOR COMMANDS");
                    speakReply("Online and ready, Sir. At your service.");
                }
                invalidate();
                return;
            }
            if (isStandbyPhrase(phrase)) {
                voiceStandby = true;
                updateVoiceStatus("STANDBY · SAY “UNMUTE NEXUS”");
                speakReply("Understood, Sir. Entering standby mode. I'll be waiting for your return.");
                invalidate();
                return;
            }
            String command = phrase;
            String[] wakePrefixes = {"hey nexus ", "okay nexus ", "ok nexus ", "nexus "};
            for (String prefix : wakePrefixes) {
                if (command.startsWith(prefix)) {
                    command = command.substring(prefix.length()).trim();
                    break;
                }
            }
            if (!command.isEmpty()) sendAiMessage(command);
        }

        private void updateVoiceStatus(String message) {
            if (voiceStatusView != null) voiceStatusView.setText(message);
        }

        private void stopVoiceSession() {
            voiceSessionActive = false;
            voiceStandby = false;
            listeningNow = false;
            voiceHandler.removeCallbacksAndMessages(null);
            if (speechRecognizer != null) {
                try { speechRecognizer.cancel(); speechRecognizer.destroy(); }
                catch (Exception ignored) {}
                speechRecognizer = null;
            }
            updateVoiceStatus("VOICE CONTROL STOPPED");
            invalidate();
        }

        void pauseVoiceSession() {
            if (voiceSessionActive) stopVoiceSession();
        }

        void resumeVoiceSessionAfterPermission() {
            if (voiceDialog != null && voiceDialog.isShowing()) {
                voiceSessionActive = true;
                beginVoiceRecognition();
            }
        }

        @Override protected void onDetachedFromWindow() {
            stopVoiceSession();
            super.onDetachedFromWindow();
        }

        private void showAiGuide() {
            new AlertDialog.Builder(MainActivity.this).setTitle("NEXUS quick security guide")
                    .setMessage("I can provide built-in guidance while the cloud AI service is not connected.\n\nStart with: secure your accounts using unique passwords and multi-factor authentication; update your device; review app permissions; and avoid opening unexpected links or files.")
                    .setPositiveButton("Understood",null).show();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if(e.getAction()==MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();return true;}
            if(e.getAction()==MotionEvent.ACTION_UP){
                float w=getWidth()/density,h=getHeight()/density;
                if(downY/density>h-75){
                    int index=Math.min(tabs.length-1,Math.max(0,(int)((e.getX()/density)/w*tabs.length)));
                    selected=index;invalidate();return true;
                }
                if(Math.abs(e.getX()-downX)>d(70)){
                    selected=Math.min(tabs.length-1,Math.max(0,selected+(e.getX()<downX?1:-1)));
                    invalidate();return true;
                }
                float x=e.getX()/density,y=e.getY()/density;
                if(selected==0 && x>w*.36f && x<w*.64f && y>h-185){showVoiceControl();return true;}
                if(selected==0 && x>w*.28f && x<w*.72f && y>125 && y<h-185){startVisionCapture();return true;}
                if(selected==2 && y>380 && y<h-75){refreshNetwork();return true;}
                if(selected==3 && y>190 && y<275){showThreatLookup();return true;}
                if(selected==4 && y>125 && y<445){int idx=Math.min(3,Math.max(0,(int)((y-137)/76)));showLesson(idx);return true;}
                if(selected==1 && y>300 && y<370){showAiChatInput();return true;}
                if(selected==1 && y>=378 && y<435){configureAiEndpoint();return true;}
                if(selected==1 && y>=444 && y<505){showVoiceControl();return true;}
                return true;
            }
            return true;
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 732 && resultCode == RESULT_OK && nexusView != null) {
            nexusView.analyseCapturedImage(data);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 731 && nexusView != null) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                nexusView.resumeVoiceSessionAfterPermission();
            } else {
                nexusView.updateVoiceStatus("MICROPHONE PERMISSION DENIED");
            }
        }
    }

    @Override protected void onStop() {
        if (nexusView != null) nexusView.pauseVoiceSession();
        super.onStop();
    }
}
