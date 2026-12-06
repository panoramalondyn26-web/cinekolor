package pl.cinekolor;

import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.Handler;
import android.os.Looper;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Draws the live camera picture with the grade applied (3D LUT + halation) on the GPU.
 * The LUT is stored as a 2D texture: x = r + b*n, y = g.
 */
public class CameraRenderer implements GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    public interface ReadyListener { void onReady(SurfaceTexture st); }
    public interface PickListener { void onPicked(int rgb, float dispX, float dispY); }
    public interface SnapshotListener { void onSnapshot(int[] px, int w, int h); }

    private volatile SnapshotListener snapshotListener;

    /** Grabs a small un-graded copy of the current picture (for thumbnails / AUTO / colour match). */
    public void requestSnapshot(SnapshotListener l) {
        snapshotListener = l;
        view.requestRender();
    }

    private static final String VERTEX =
            "attribute vec2 aPos;\n"
            + "varying vec2 vDisp;\n"
            + "void main() {\n"
            + "  gl_Position = vec4(aPos, 0.0, 1.0);\n"
            + "  vDisp = aPos * 0.5 + 0.5;\n"
            + "}\n";

    private static final String FRAGMENT =
            "#extension GL_OES_EGL_image_external : require\n"
            + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "precision highp float;\n"
            + "#else\n"
            + "precision mediump float;\n"
            + "#endif\n"
            + "uniform samplerExternalOES uCam;\n"
            + "uniform sampler2D uLut;\n"
            + "uniform mat4 uSt;\n"
            + "uniform int uRot;\n"
            + "uniform float uMirror;\n"
            + "uniform float uN;\n"
            + "uniform float uRaw;\n"
            + "uniform float uHal;\n"
            + "uniform vec2 uRadius;\n"
            + "uniform float uGrain;\n"
            + "uniform float uTime;\n"
            + "float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }\n"
            + "varying vec2 vDisp;\n"
            + "vec2 srcCoord(vec2 d) {\n"
            + "  if (uMirror > 0.5) d.x = 1.0 - d.x;\n"
            + "  vec2 s = d;\n"
            + "  if (uRot == 90) s = vec2(1.0 - d.y, d.x);\n"
            + "  else if (uRot == 180) s = vec2(1.0 - d.x, 1.0 - d.y);\n"
            + "  else if (uRot == 270) s = vec2(d.y, 1.0 - d.x);\n"
            + "  return (uSt * vec4(s, 0.0, 1.0)).xy;\n"
            + "}\n"
            + "vec3 applyLut(vec3 c) {\n"
            + "  float n = uN;\n"
            + "  float b = clamp(c.b, 0.0, 1.0) * (n - 1.0);\n"
            + "  float b0 = floor(b);\n"
            + "  float b1 = min(b0 + 1.0, n - 1.0);\n"
            + "  float f = b - b0;\n"
            + "  float x = clamp(c.r, 0.0, 1.0) * (n - 1.0) + 0.5;\n"
            + "  float y = (clamp(c.g, 0.0, 1.0) * (n - 1.0) + 0.5) / n;\n"
            + "  vec3 c0 = texture2D(uLut, vec2((x + b0 * n) / (n * n), y)).rgb;\n"
            + "  vec3 c1 = texture2D(uLut, vec2((x + b1 * n) / (n * n), y)).rgb;\n"
            + "  return mix(c0, c1, f);\n"
            + "}\n"
            + "float bright(vec2 uv) {\n"
            + "  vec3 c = texture2D(uCam, uv).rgb;\n"
            + "  return smoothstep(" + Halation.THRESHOLD + ", " + Halation.THRESHOLD_HI + ", dot(c, vec3(0.2126, 0.7152, 0.0722)));\n"
            + "}\n"
            + "void main() {\n"
            + "  vec2 uv = srcCoord(vDisp);\n"
            + "  vec3 c = texture2D(uCam, uv).rgb;\n"
            + "  if (uRaw > 0.5) { gl_FragColor = vec4(c, 1.0); return; }\n"
            + "  vec3 g = applyLut(c);\n"
            + "  if (uHal > 0.001) {\n"
            + "    float sum = bright(uv);\n"
            + "    float wsum = 1.0;\n"
            + "    for (int ring = 1; ring <= 4; ring++) {\n"
            + "      float rr = float(ring) / 4.0;\n"
            + "      float w = exp(-rr * rr * 2.2);\n"
            + "      for (int k = 0; k < 16; k++) {\n"
            + "        float a = (float(k) + 0.5 * float(ring)) * 0.3926991;\n"
            + "        sum += bright(uv + vec2(cos(a), sin(a)) * uRadius * rr) * w;\n"
            + "        wsum += w;\n"
            + "      }\n"
            + "    }\n"
            + "    float h = clamp(sum / wsum * uHal, 0.0, 1.0);\n"
            + "    vec3 glow = h * vec3(" + Halation.COLOR[0] + ", " + Halation.COLOR[1] + ", " + Halation.COLOR[2] + ");\n"
            + "    g = g + (1.0 - g) * glow;\n"
            + "  }\n"
            + "  if (uGrain > 0.001) {\n"
            + "    vec2 q = gl_FragCoord.xy + vec2(uTime * 37.0, uTime * 17.0);\n"
            + "    float n = (hash(q) + hash(q + vec2(5.3, 9.1)) - 1.0) * 2.45;\n"
            + "    float l = dot(g, vec3(0.2126, 0.7152, 0.0722));\n"
            + "    g = clamp(g + n * uGrain * (0.35 + 2.6 * l * (1.0 - l)), 0.0, 1.0);\n"
            + "  }\n"
            + "  gl_FragColor = vec4(g, 1.0);\n"
            + "}\n";

    private final GLSurfaceView view;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ReadyListener readyListener;
    private SurfaceTexture surfaceTexture;
    private int program, oesTex, lutTex;
    private int aPos, uCam, uLut, uSt, uRot, uMirror, uN, uRaw, uHal, uRadius, uGrain, uTime;
    private volatile float grain;
    private int frameNo;
    private final float[] stMatrix = new float[16];
    private final FloatBuffer quad;

    private volatile int rotation = 90;
    private int effRotation = 0;
    private boolean effMirror = false;
    private volatile boolean mirror;
    private volatile int bufW = 1920, bufH = 1080;
    private volatile ByteBuffer pendingLut;
    private volatile int pendingN;
    private int lutN = 2;
    private volatile float halation, halationSize = 0.5f;
    private int viewW, viewH;
    private int vpX, vpY, vpW, vpH;

    private volatile boolean pickRequested;
    private volatile float pickX, pickY;   // view coords, origin top-left
    private volatile PickListener pickListener;

    public CameraRenderer(GLSurfaceView view, ReadyListener readyListener) {
        this.view = view;
        this.readyListener = readyListener;
        float[] v = {-1, -1, 1, -1, -1, 1, 1, 1};
        quad = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(v).position(0);
        // identity LUT until the first grade arrives
        lastLut = packLut(new Grade().buildLut(2), 2);
        lastN = 2;
    }

    public void setRotation(int deg) { rotation = ((deg % 360) + 360) % 360; }
    public void setMirror(boolean m) { mirror = m; }
    public void setBufferSize(int w, int h) { bufW = w; bufH = h; }

    public void setGrain(float g) {
        grain = g;
        view.requestRender();
    }

    public void setHalation(float amount, float size) {
        halation = amount;
        halationSize = size;
        view.requestRender();
    }

    /** lut in Grade layout ((r*n)+g)*n+b */
    public void setLut(float[] lut, int n) {
        ByteBuffer bb = packLut(lut, n);
        pendingN = n;
        pendingLut = bb;
        view.requestRender();
    }

    private static ByteBuffer packLut(float[] lut, int n) {
        ByteBuffer bb = ByteBuffer.allocateDirect(n * n * n * 4).order(ByteOrder.nativeOrder());
        // texture: width n*n, height n; pixel (x = r + b*n, y = g)
        for (int g = 0; g < n; g++)
            for (int b = 0; b < n; b++)
                for (int r = 0; r < n; r++) {
                    int i = ((r * n + g) * n + b) * 3;
                    bb.put((byte) Math.round(lut[i] * 255f));
                    bb.put((byte) Math.round(lut[i + 1] * 255f));
                    bb.put((byte) Math.round(lut[i + 2] * 255f));
                    bb.put((byte) 255);
                }
        bb.position(0);
        return bb;
    }

    /** Reads the un-graded camera colour at a view point. */
    public void requestPick(float x, float y, PickListener l) {
        pickX = x;
        pickY = y;
        pickListener = l;
        pickRequested = true;
        view.requestRender();
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        program = buildProgram();
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        uCam = GLES20.glGetUniformLocation(program, "uCam");
        uLut = GLES20.glGetUniformLocation(program, "uLut");
        uSt = GLES20.glGetUniformLocation(program, "uSt");
        uRot = GLES20.glGetUniformLocation(program, "uRot");
        uMirror = GLES20.glGetUniformLocation(program, "uMirror");
        uN = GLES20.glGetUniformLocation(program, "uN");
        uRaw = GLES20.glGetUniformLocation(program, "uRaw");
        uHal = GLES20.glGetUniformLocation(program, "uHal");
        uRadius = GLES20.glGetUniformLocation(program, "uRadius");
        uGrain = GLES20.glGetUniformLocation(program, "uGrain");
        uTime = GLES20.glGetUniformLocation(program, "uTime");

        int[] t = new int[2];
        GLES20.glGenTextures(2, t, 0);
        oesTex = t[0];
        lutTex = t[1];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        needUpload = true;

        surfaceTexture = new SurfaceTexture(oesTex);
        surfaceTexture.setOnFrameAvailableListener(this);
        final SurfaceTexture st = surfaceTexture;
        main.post(() -> readyListener.onReady(st));
    }

    private ByteBuffer lastLut;
    private int lastN;
    private boolean needUpload = true;

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        viewW = w;
        viewH = h;
        GLES20.glViewport(0, 0, w, h);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        GLES20.glClearColor(0, 0, 0, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        if (surfaceTexture == null) return;
        try {
            surfaceTexture.updateTexImage();
        } catch (Exception e) {
            return;
        }
        surfaceTexture.getTransformMatrix(stMatrix);

        ByteBuffer lut = pendingLut;
        if (lut != null) {
            pendingLut = null;
            lastLut = lut;
            lastN = pendingN;
            needUpload = true;
        }
        if (needUpload) {
            needUpload = false;
            lastLut.position(0);
            uploadLut(lastLut, lastN);
        }

        // Many phones already put the camera's rotation (and front-camera mirror) into the
        // SurfaceTexture matrix. If so, we must not rotate again, or the picture ends up
        // sideways and seems to "float" when the phone moves.
        boolean matrixRotates = Math.abs(stMatrix[0]) < Math.abs(stMatrix[4]);
        effRotation = matrixRotates ? 0 : rotation;
        effMirror = !matrixRotates && mirror;

        // fit the picture inside the view
        boolean side = matrixRotates || rotation == 90 || rotation == 270;
        float dw = side ? bufH : bufW, dh = side ? bufW : bufH;
        float scale = Math.min(viewW / dw, viewH / dh);
        vpW = Math.round(dw * scale);
        vpH = Math.round(dh * scale);
        vpX = (viewW - vpW) / 2;
        vpY = (viewH - vpH) / 2;

        if (pickRequested) {
            pickRequested = false;
            draw(true);
            int px = Math.round(pickX), py = viewH - Math.round(pickY);
            PickListener l = pickListener;
            if (px >= vpX && px < vpX + vpW && py >= vpY && py < vpY + vpH && l != null) {
                int rad = 3;
                int x0 = Math.max(vpX, px - rad), y0 = Math.max(vpY, py - rad);
                int w = Math.min(vpX + vpW, px + rad + 1) - x0, h = Math.min(vpY + vpH, py + rad + 1) - y0;
                ByteBuffer pix = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
                GLES20.glReadPixels(x0, y0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pix);
                long sr = 0, sg = 0, sb = 0;
                for (int i = 0; i < w * h; i++) {
                    sr += pix.get(i * 4) & 255;
                    sg += pix.get(i * 4 + 1) & 255;
                    sb += pix.get(i * 4 + 2) & 255;
                }
                int n = w * h;
                final int rgb = 0xFF000000 | ((int) (sr / n) << 16) | ((int) (sg / n) << 8) | (int) (sb / n);
                final float nx = (px - vpX) / (float) vpW, ny = 1f - (py - vpY) / (float) vpH;
                main.post(() -> l.onPicked(rgb, nx, ny));
            }
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        }
        SnapshotListener sl = snapshotListener;
        if (sl != null && vpW > 0 && vpH > 0) {
            snapshotListener = null;
            draw(true);
            ByteBuffer pix = ByteBuffer.allocateDirect(vpW * vpH * 4).order(ByteOrder.nativeOrder());
            GLES20.glReadPixels(vpX, vpY, vpW, vpH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pix);
            int step = Math.max(1, Math.max(vpW, vpH) / 240);
            final int sw = vpW / step, sh = vpH / step;
            final int[] out = new int[sw * sh];
            for (int y = 0; y < sh; y++) {
                int srcRow = (vpH - 1 - y * step);           // GL rows go bottom-up
                for (int x = 0; x < sw; x++) {
                    int i = (srcRow * vpW + x * step) * 4;
                    out[y * sw + x] = 0xFF000000 | ((pix.get(i) & 255) << 16)
                            | ((pix.get(i + 1) & 255) << 8) | (pix.get(i + 2) & 255);
                }
            }
            main.post(() -> sl.onSnapshot(out, sw, sh));
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        }
        draw(false);
    }

    private void uploadLut(ByteBuffer lut, int n) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, n * n, n, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, lut);
        lutN = n;
    }

    private void draw(boolean raw) {
        GLES20.glViewport(vpX, vpY, vpW, vpH);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
        GLES20.glUniform1i(uCam, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex);
        GLES20.glUniform1i(uLut, 1);
        GLES20.glUniformMatrix4fv(uSt, 1, false, stMatrix, 0);
        GLES20.glUniform1i(uRot, effRotation);
        GLES20.glUniform1f(uMirror, effMirror ? 1f : 0f);
        GLES20.glUniform1f(uN, lutN);
        GLES20.glUniform1f(uRaw, raw ? 1f : 0f);
        GLES20.glUniform1f(uHal, halation * Halation.GAIN);
        GLES20.glUniform1f(uGrain, raw ? 0f : grain * Grade.GRAIN_AMP);
        GLES20.glUniform1f(uTime, (float) ((frameNo++) % 997));
        float rPx = Halation.radiusPx(Math.min(bufW, bufH), halationSize) * 1.25f;
        if (effRotation == 0 && Math.abs(stMatrix[0]) < Math.abs(stMatrix[4])) {
            GLES20.glUniform2f(uRadius, rPx / bufH, rPx / bufW);   // round glow on rotated buffers
        } else {
            GLES20.glUniform2f(uRadius, rPx / bufW, rPx / bufH);
        }
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPos);
    }

    @Override
    public void onFrameAvailable(SurfaceTexture st) {
        view.requestRender();
    }

    public void release() {
        if (surfaceTexture != null) {
            surfaceTexture.release();
            surfaceTexture = null;
        }
    }

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetShaderInfoLog(s);
            GLES20.glDeleteShader(s);
            throw new RuntimeException("Shader: " + log);
        }
        return s;
    }

    private static int buildProgram() {
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, VERTEX));
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT));
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("Program: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }
}
