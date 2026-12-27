package com.cybernexus.app;

import android.content.Context;
import android.graphics.PixelFormat;
import android.opengl.GLSurfaceView;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.view.SurfaceHolder;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * Lightweight real-time 3D armour character rendered with OpenGL ES 2.0.
 * The transparent surface is layered over the existing HUD; all HUD controls
 * remain owned by MainActivity.NexusView.
 */
public final class Nexus3DView extends GLSurfaceView {
    public Nexus3DView(Context context) {
        super(context);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        setZOrderOnTop(true);
        setRenderer(new ArmorRenderer());
        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        setClickable(true);
        setFocusable(false);
    }

    private static final class Mesh {
        final FloatBuffer vertices;
        final ShortBuffer indices;
        final int indexCount;

        Mesh(float[] v, short[] i) {
            vertices = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder())
                    .asFloatBuffer();
            vertices.put(v).position(0);
            indices = ByteBuffer.allocateDirect(i.length * 2).order(ByteOrder.nativeOrder())
                    .asShortBuffer();
            indices.put(i).position(0);
            indexCount = i.length;
        }
    }

    private static final class ArmorRenderer implements Renderer {
        private static final String VERTEX =
                "attribute vec3 aPosition; attribute vec3 aNormal; " +
                "uniform mat4 uMvp; uniform mat4 uModel; " +
                "varying vec3 vNormal; varying vec3 vPosition; " +
                "void main(){ vec4 world=uModel*vec4(aPosition,1.0); " +
                "vPosition=world.xyz; vNormal=normalize(mat3(uModel)*aNormal); " +
                "gl_Position=uMvp*vec4(aPosition,1.0); }";

        private static final String FRAGMENT =
                "precision mediump float; uniform vec4 uColor; uniform float uGlow; " +
                "varying vec3 vNormal; varying vec3 vPosition; " +
                "void main(){ vec3 n=normalize(vNormal); " +
                "vec3 l=normalize(vec3(-0.35,0.55,1.0)); " +
                "vec3 v=normalize(vec3(0.0,0.0,3.2)-vPosition); " +
                "float diff=max(dot(n,l),0.0); " +
                "float spec=pow(max(dot(reflect(-l,n),v),0.0),30.0); " +
                "vec3 base=uColor.rgb*(0.34+0.66*diff); " +
                "vec3 lit=base+vec3(0.72)*spec*(1.0-uGlow)+uColor.rgb*uGlow*1.8; " +
                "gl_FragColor=vec4(lit,uColor.a); }";

        private final float[] projection = new float[16];
        private final float[] model = new float[16];
        private final float[] mvp = new float[16];
        private int program, aPosition, aNormal, uMvp, uModel, uColor, uGlow;
        private Mesh sphere, torus;
        private int width = 1, height = 1;
        private long startNanos;

        @Override public void onSurfaceCreated(javax.microedition.khronos.opengles.GL10 gl,
                                               javax.microedition.khronos.egl.EGLConfig config) {
            GLES20.glClearColor(0f, 0f, 0f, 0f);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glDepthFunc(GLES20.GL_LEQUAL);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            program = link(VERTEX, FRAGMENT);
            aPosition = GLES20.glGetAttribLocation(program, "aPosition");
            aNormal = GLES20.glGetAttribLocation(program, "aNormal");
            uMvp = GLES20.glGetUniformLocation(program, "uMvp");
            uModel = GLES20.glGetUniformLocation(program, "uModel");
            uColor = GLES20.glGetUniformLocation(program, "uColor");
            uGlow = GLES20.glGetUniformLocation(program, "uGlow");
            sphere = makeSphere(28, 36);
            torus = makeTorus(0.78f, 0.18f, 48, 12);
            startNanos = System.nanoTime();
        }

        @Override public void onSurfaceChanged(javax.microedition.khronos.opengles.GL10 gl,
                                               int w, int h) {
            width = Math.max(1, w);
            height = Math.max(1, h);
            GLES20.glViewport(0, 0, width, height);
            float aspect = (float) width / (float) height;
            Matrix.orthoM(projection, 0, -aspect, aspect, -1f, 1f, -5f, 5f);
        }

        @Override public void onDrawFrame(javax.microedition.khronos.opengles.GL10 gl) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            if (program == 0 || sphere == null) return;
            GLES20.glUseProgram(program);
            float t = (System.nanoTime() - startNanos) / 1_000_000_000f;
            float breathe = (float) Math.sin(t * 1.4f) * 0.008f;
            float turn = (float) Math.sin(t * 0.55f) * 3.2f;

            // Red helmet shell with rounded crown and sculpted metallic cheek volume.
            draw(sphere, 0f, 0.245f, 0f, 0.305f, 0.365f, 0.165f,
                    turn, 0.68f, 0.045f, 0.055f, 0f);
            // Gold faceplate, raised forward from the red shell.
            draw(sphere, 0f, 0.205f, 0.145f, 0.246f, 0.292f, 0.072f,
                    0f, 0.96f, 0.57f, 0.19f, 0.06f);
            // Red brow and side temple armour.
            draw(sphere, 0f, 0.465f, 0.177f, 0.205f, 0.095f, 0.035f,
                    0f, 0.72f, 0.055f, 0.055f, 0.02f);
            for (int side = -1; side <= 1; side += 2) {
                draw(sphere, side * 0.245f, 0.19f, 0.16f, 0.052f, 0.205f, 0.085f,
                        side * -8f, 0.72f, 0.055f, 0.045f, 0.03f);
                // Dark eye sockets and brilliant cyan optical emitters.
                draw(sphere, side * 0.112f, 0.245f, 0.215f, 0.105f, 0.031f, 0.018f,
                        side * -5f, 0.012f, 0.018f, 0.027f, 0f);
                draw(sphere, side * 0.112f, 0.249f, 0.238f, 0.088f, 0.014f, 0.012f,
                        side * -5f, 0.12f, 0.88f, 1f, 1.0f);
                // Gold cheek bevels catch the key light.
                draw(sphere, side * 0.174f, 0.045f, 0.19f, 0.062f, 0.13f, 0.035f,
                        side * 13f, 1.0f, 0.60f, 0.20f, 0.08f);
            }
            // Nose bridge, chin guard and dark mouth vents.
            draw(sphere, 0f, 0.105f, 0.235f, 0.044f, 0.105f, 0.04f,
                    0f, 0.98f, 0.65f, 0.23f, 0.05f);
            draw(sphere, 0f, -0.025f, 0.207f, 0.16f, 0.072f, 0.045f,
                    0f, 0.88f, 0.43f, 0.12f, 0.04f);
            draw(sphere, 0f, 0.005f, 0.252f, 0.09f, 0.022f, 0.012f,
                    0f, 0.018f, 0.025f, 0.035f, 0f);

            // Neck and red/gold upper-body armour.
            draw(sphere, 0f, -0.155f, -0.015f, 0.17f, 0.13f, 0.14f,
                    0f, 0.25f, 0.035f, 0.045f, 0.02f);
            draw(sphere, 0f, -0.405f + breathe, -0.025f, 0.405f, 0.315f, 0.17f,
                    0f, 0.62f, 0.035f, 0.045f, 0.02f);
            for (int side = -1; side <= 1; side += 2) {
                draw(sphere, side * 0.315f, -0.285f, -0.015f, 0.17f, 0.205f, 0.16f,
                        side * 12f, 0.69f, 0.045f, 0.05f, 0.04f);
                draw(sphere, side * 0.265f, -0.49f, 0.105f, 0.12f, 0.19f, 0.065f,
                        side * -14f, 0.93f, 0.48f, 0.15f, 0.05f);
            }
            // Gold central breastplate and layered bevels.
            draw(sphere, 0f, -0.405f, 0.125f, 0.245f, 0.235f, 0.075f,
                    0f, 0.95f, 0.55f, 0.18f, 0.07f);
            draw(sphere, 0f, -0.22f, 0.145f, 0.23f, 0.055f, 0.045f,
                    0f, 0.96f, 0.65f, 0.22f, 0.04f);

            // Glowing cyan arc reactor: toroidal rings plus a luminous central lens.
            float pulse = 0.86f + 0.14f * (float) Math.sin(t * 3.2f);
            draw(torus, 0f, -0.365f, 0.235f, 0.145f, 0.145f, 0.024f,
                    0f, 0.05f, 0.72f, 1f, 0.72f);
            draw(torus, 0f, -0.365f, 0.255f, 0.112f, 0.112f, 0.016f,
                    0f, 0.10f, 0.88f, 1f, 0.9f);
            draw(sphere, 0f, -0.365f, 0.265f, 0.073f, 0.073f, 0.035f,
                    0f, 0.55f, 0.94f, 1f, pulse);
            draw(sphere, 0f, -0.365f, 0.297f, 0.036f, 0.036f, 0.018f,
                    0f, 0.92f, 0.98f, 1f, 1f);
        }

        private void draw(Mesh mesh, float x, float y, float z, float sx, float sy, float sz,
                          float rotationY, float r, float g, float b, float glow) {
            Matrix.setIdentityM(model, 0);
            Matrix.translateM(model, 0, x, y, z);
            if (rotationY != 0f) Matrix.rotateM(model, 0, rotationY, 0f, 1f, 0f);
            Matrix.scaleM(model, 0, sx, sy, sz);
            Matrix.multiplyMM(mvp, 0, projection, 0, model, 0);
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
            GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0);
            GLES20.glUniform4f(uColor, r, g, b, 1f);
            GLES20.glUniform1f(uGlow, glow);
            mesh.vertices.position(0);
            GLES20.glEnableVertexAttribArray(aPosition);
            GLES20.glVertexAttribPointer(aPosition, 3, GLES20.GL_FLOAT, false, 24, mesh.vertices);
            mesh.vertices.position(3);
            GLES20.glEnableVertexAttribArray(aNormal);
            GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, mesh.vertices);
            mesh.indices.position(0);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, mesh.indexCount,
                    GLES20.GL_UNSIGNED_SHORT, mesh.indices);
        }

        private static Mesh makeSphere(int stacks, int slices) {
            float[] v = new float[(stacks + 1) * (slices + 1) * 6];
            short[] ix = new short[stacks * slices * 6];
            int p = 0;
            for (int i = 0; i <= stacks; i++) {
                float phi = (float) Math.PI * i / stacks;
                for (int j = 0; j <= slices; j++) {
                    float theta = (float) (2.0 * Math.PI * j / slices);
                    float x = (float) (Math.sin(phi) * Math.cos(theta));
                    float y = (float) Math.cos(phi);
                    float z = (float) (Math.sin(phi) * Math.sin(theta));
                    v[p++] = x; v[p++] = y; v[p++] = z;
                    v[p++] = x; v[p++] = y; v[p++] = z;
                }
            }
            int k = 0;
            for (int i = 0; i < stacks; i++) for (int j = 0; j < slices; j++) {
                short a = (short) (i * (slices + 1) + j);
                short b = (short) (a + slices + 1);
                ix[k++] = a; ix[k++] = b; ix[k++] = (short) (a + 1);
                ix[k++] = (short) (a + 1); ix[k++] = b; ix[k++] = (short) (b + 1);
            }
            return new Mesh(v, ix);
        }

        private static Mesh makeTorus(float major, float minor, int rings, int sides) {
            float[] v = new float[(rings + 1) * (sides + 1) * 6];
            short[] ix = new short[rings * sides * 6];
            int p = 0;
            for (int i = 0; i <= rings; i++) {
                float u = (float) (2.0 * Math.PI * i / rings);
                for (int j = 0; j <= sides; j++) {
                    float w = (float) (2.0 * Math.PI * j / sides);
                    float c = (float) Math.cos(u), s = (float) Math.sin(u);
                    float nx = c * (float) Math.cos(w);
                    float ny = s * (float) Math.cos(w);
                    float nz = (float) Math.sin(w);
                    v[p++] = (major + minor * (float) Math.cos(w)) * c;
                    v[p++] = (major + minor * (float) Math.cos(w)) * s;
                    v[p++] = minor * (float) Math.sin(w);
                    v[p++] = nx; v[p++] = ny; v[p++] = nz;
                }
            }
            int k = 0;
            for (int i = 0; i < rings; i++) for (int j = 0; j < sides; j++) {
                short a = (short) (i * (sides + 1) + j);
                short b = (short) (a + sides + 1);
                ix[k++] = a; ix[k++] = (short) (a + 1); ix[k++] = b;
                ix[k++] = (short) (a + 1); ix[k++] = (short) (b + 1); ix[k++] = b;
            }
            return new Mesh(v, ix);
        }

        private static int link(String vertex, String fragment) {
            int vs = compile(GLES20.GL_VERTEX_SHADER, vertex);
            int fs = compile(GLES20.GL_FRAGMENT_SHADER, fragment);
            int p = GLES20.glCreateProgram();
            GLES20.glAttachShader(p, vs);
            GLES20.glAttachShader(p, fs);
            GLES20.glBindAttribLocation(p, 0, "aPosition");
            GLES20.glBindAttribLocation(p, 1, "aNormal");
            GLES20.glLinkProgram(p);
            int[] status = new int[1];
            GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0);
            if (status[0] == 0) {
                String log = GLES20.glGetProgramInfoLog(p);
                GLES20.glDeleteProgram(p);
                throw new RuntimeException("NEXUS 3D shader link failed: " + log);
            }
            GLES20.glDeleteShader(vs);
            GLES20.glDeleteShader(fs);
            return p;
        }

        private static int compile(int type, String source) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] status = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
            if (status[0] == 0) {
                String log = GLES20.glGetShaderInfoLog(shader);
                GLES20.glDeleteShader(shader);
                throw new RuntimeException("NEXUS 3D shader compile failed: " + log);
            }
            return shader;
        }
    }
}
