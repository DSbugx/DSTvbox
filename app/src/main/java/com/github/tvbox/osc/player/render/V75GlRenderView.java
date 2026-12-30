package com.github.tvbox.osc.player.render;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.view.Surface;
import android.view.View;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.player.V75DolbyVisionHelper;
import com.github.tvbox.osc.player.V75VideoEnhance;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

import xyz.doikki.videoplayer.player.AbstractPlayer;
import xyz.doikki.videoplayer.render.IRenderView;
import xyz.doikki.videoplayer.render.MeasureHelper;

/**
 * 华为智慧屏 V75 高性能 OpenGL ES 2.0 渲染器（Mali-G51 专项优化版）：
 * 1. 固定 1920x1080 GL 帧缓冲（像素量较 4K 直降 75%，由鸿鹄 818 HWC 硬件无损缩放至 4K 屏），彻底消除 GPU 带宽爆表与反压转圈；
 * 2. 全量采用 mediump 半精度 + 零 sqrt/零除法极速线性锐化；真 4K 片源自动切 1-Tap 调色模式保满帧；
 * 3. 完整支持杜比视界 Profile 5 实时色彩还原；
 * 4. 线程安全 release()：先停 GL 渲染线程再释放 SurfaceTexture，彻底杜绝跨线程 EGL 死锁。
 */
public class V75GlRenderView extends GLSurfaceView implements IRenderView, GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    private static final int MAX_GL_WIDTH = 1920;
    private static final int MAX_GL_HEIGHT = 1080;

    private static volatile WeakReference<V75GlRenderView> activeRef;

    public static void requestActiveRender() {
        WeakReference<V75GlRenderView> ref = activeRef;
        V75GlRenderView view = ref != null ? ref.get() : null;
        if (view != null && !view.released) {
            try {
                view.requestRender();
            } catch (Throwable ignored) {
            }
        }
    }

    private static final String VERTEX_SHADER =
            "attribute vec4 aPosition;\n" +
            "attribute vec4 aTexCoord;\n" +
            "uniform mat4 uSTMatrix;\n" +
            "varying vec2 vTexCoord;\n" +
            "void main() {\n" +
            "  gl_Position = aPosition;\n" +
            "  vTexCoord = (uSTMatrix * aTexCoord).xy;\n" +
            "}\n";

    private static final String FRAGMENT_SHADER =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "uniform samplerExternalOES sTexture;\n" +
            "uniform vec2 uTexelSize;\n" +
            "uniform float uSharpness;\n" +
            "uniform float uContrast;\n" +
            "uniform float uSaturation;\n" +
            "uniform float uWarmth;\n" +
            "uniform float uDvProfile5;\n" +
            "varying vec2 vTexCoord;\n" +
            "\n" +
            "vec3 decodeDvProfile5(vec3 rawRgb) {\n" +
            "  float I = 0.2627 * rawRgb.r + 0.6780 * rawRgb.g + 0.0593 * rawRgb.b;\n" +
            "  float P = (rawRgb.b - I) / 1.8814;\n" +
            "  float T = (rawRgb.r - I) / 1.4746;\n" +
            "  vec3 lmsP = clamp(vec3(\n" +
            "    I + 0.097569 * P + 0.205226 * T,\n" +
            "    I - 0.113880 * P + 0.133217 * T,\n" +
            "    I + 0.032615 * P - 0.676890 * T\n" +
            "  ), 0.0, 1.0);\n" +
            "  vec3 p = pow(lmsP, vec3(0.0126833));\n" +
            "  vec3 num = max(p - vec3(0.8359375), vec3(0.0));\n" +
            "  vec3 den = max(vec3(18.8515625) - 18.6875 * p, vec3(0.0001));\n" +
            "  vec3 lms = pow(num / den, vec3(6.277395));\n" +
            "  vec3 lin2020 = vec3(\n" +
            "     3.43661 * lms.x - 2.50645 * lms.y + 0.06984 * lms.z,\n" +
            "    -0.79133 * lms.x + 1.98360 * lms.y - 0.19227 * lms.z,\n" +
            "    -0.02595 * lms.x - 0.09891 * lms.y + 1.12486 * lms.z\n" +
            "  );\n" +
            "  vec3 lin709 = max(vec3(\n" +
            "     1.6605 * lin2020.r - 0.5876 * lin2020.g - 0.0728 * lin2020.b,\n" +
            "    -0.1246 * lin2020.r + 1.1329 * lin2020.g - 0.0083 * lin2020.b,\n" +
            "    -0.0182 * lin2020.r - 0.1006 * lin2020.g + 1.1187 * lin2020.b\n" +
            "  ), vec3(0.0));\n" +
            "  vec3 x = lin709 * 36.0;\n" +
            "  vec3 mapped = clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);\n" +
            "  return pow(mapped, vec3(0.4545));\n" +
            "}\n" +
            "\n" +
            "void main() {\n" +
            "  vec3 c = texture2D(sTexture, vTexCoord).rgb;\n" +
            "  if (uDvProfile5 > 0.5) {\n" +
            "    c = decodeDvProfile5(c);\n" +
            "  } else if (uSharpness > 0.01) {\n" +
            "    vec3 blur = 0.25 * (\n" +
            "      texture2D(sTexture, vTexCoord + vec2(0.0, -uTexelSize.y)).rgb +\n" +
            "      texture2D(sTexture, vTexCoord + vec2(0.0,  uTexelSize.y)).rgb +\n" +
            "      texture2D(sTexture, vTexCoord + vec2(-uTexelSize.x, 0.0)).rgb +\n" +
            "      texture2D(sTexture, vTexCoord + vec2( uTexelSize.x, 0.0)).rgb\n" +
            "    );\n" +
            "    vec3 detail = clamp(c - blur, vec3(-0.12), vec3(0.12));\n" +
            "    c = clamp(c + detail * (uSharpness * 1.15), 0.0, 1.0);\n" +
            "  }\n" +
            "  c = clamp((c - 0.5) * uContrast + 0.5, 0.0, 1.0);\n" +
            "  float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));\n" +
            "  c = clamp(mix(vec3(luma), c, uSaturation), 0.0, 1.0);\n" +
            "  if (abs(uWarmth) > 0.001) {\n" +
            "    c.r = clamp(c.r + uWarmth * 0.5, 0.0, 1.0);\n" +
            "    c.b = clamp(c.b - uWarmth * 0.5, 0.0, 1.0);\n" +
            "  }\n" +
            "  gl_FragColor = vec4(c, 1.0);\n" +
            "}\n";

    private static final float[] QUAD_VERTICES = {
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
    };

    private final MeasureHelper mMeasureHelper = new MeasureHelper();
    private final FloatBuffer vertexBuffer;
    private final float[] stMatrix = new float[16];

    private volatile AbstractPlayer mMediaPlayer;
    private SurfaceTexture mSurfaceTexture;
    private Surface mSurface;
    private int mTextureId = -1;
    private int mProgram = 0;
    private int aPositionLoc, aTexCoordLoc, uSTMatrixLoc, uTexelSizeLoc;
    private int uSharpnessLoc, uContrastLoc, uSaturationLoc, uWarmthLoc, uDvProfile5Loc;
    private volatile int mVideoWidth = 1920;
    private volatile int mVideoHeight = 1080;
    private volatile boolean frameAvailable = false;
    private volatile boolean released = false;

    public V75GlRenderView(Context context) {
        super(context);
        vertexBuffer = ByteBuffer.allocateDirect(QUAD_VERTICES.length * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer();
        vertexBuffer.put(QUAD_VERTICES).position(0);
        Matrix.setIdentityM(stMatrix, 0);
        // 锁定 1080p GL 表面，由 V75 硬件 HWC 零开销缩放至 4K，降低 Mali-G51 75% 填充压力
        getHolder().setFixedSize(MAX_GL_WIDTH, MAX_GL_HEIGHT);
        setEGLContextClientVersion(2);
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        activeRef = new WeakReference<>(this);
    }

    @Override
    public void attachToPlayer(@NonNull AbstractPlayer player) {
        this.mMediaPlayer = player;
        V75DolbyVisionHelper.setGlRenderAttached(true);
        synchronized (this) {
            if (!released && mSurface != null && mSurface.isValid()) {
                player.setSurface(mSurface);
            }
        }
    }

    @Override
    public void setVideoSize(int videoWidth, int videoHeight) {
        if (videoWidth > 0 && videoHeight > 0) {
            mVideoWidth = videoWidth;
            mVideoHeight = videoHeight;
            mMeasureHelper.setVideoSize(videoWidth, videoHeight);
            requestLayout();
        }
    }

    @Override
    public void setVideoRotation(int degree) {
        mMeasureHelper.setVideoRotation(degree);
        setRotation(degree);
    }

    @Override
    public void setScaleType(int scaleType) {
        mMeasureHelper.setScreenScale(scaleType);
        float zoom = MeasureHelper.getUniformScaleFactor(scaleType);
        setScaleX(zoom);
        setScaleY(zoom);
        requestLayout();
    }

    @Override
    public View getView() {
        return this;
    }

    @Override
    public Bitmap doScreenShot() {
        return null;
    }

    @Override
    public void release() {
        released = true;
        AbstractPlayer p = mMediaPlayer;
        mMediaPlayer = null;
        if (p != null) {
            try {
                p.setSurface(null);
            } catch (Throwable ignored) {
            }
        }
        V75DolbyVisionHelper.setGlRenderAttached(false);
        WeakReference<V75GlRenderView> ref = activeRef;
        if (ref != null && ref.get() == this) {
            activeRef = null;
        }
        try {
            onPause();
        } catch (Throwable ignored) {
        }
        synchronized (this) {
            if (mSurfaceTexture != null) {
                try {
                    mSurfaceTexture.setOnFrameAvailableListener(null);
                } catch (Throwable ignored) {
                }
            }
            if (mSurface != null) {
                try {
                    mSurface.release();
                } catch (Throwable ignored) {
                }
                mSurface = null;
            }
            if (mSurfaceTexture != null) {
                try {
                    mSurfaceTexture.release();
                } catch (Throwable ignored) {
                }
                mSurfaceTexture = null;
            }
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int[] measuredSize = mMeasureHelper.doMeasure(widthMeasureSpec, heightMeasureSpec);
        setMeasuredDimension(measuredSize[0], measuredSize[1]);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        if (released) return;
        mProgram = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        aPositionLoc = GLES20.glGetAttribLocation(mProgram, "aPosition");
        aTexCoordLoc = GLES20.glGetAttribLocation(mProgram, "aTexCoord");
        uSTMatrixLoc = GLES20.glGetUniformLocation(mProgram, "uSTMatrix");
        uTexelSizeLoc = GLES20.glGetUniformLocation(mProgram, "uTexelSize");
        uSharpnessLoc = GLES20.glGetUniformLocation(mProgram, "uSharpness");
        uContrastLoc = GLES20.glGetUniformLocation(mProgram, "uContrast");
        uSaturationLoc = GLES20.glGetUniformLocation(mProgram, "uSaturation");
        uWarmthLoc = GLES20.glGetUniformLocation(mProgram, "uWarmth");
        uDvProfile5Loc = GLES20.glGetUniformLocation(mProgram, "uDvProfile5");

        int[] textures = new int[1];
        GLES20.glGenTextures(1, textures, 0);
        mTextureId = textures[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, mTextureId);
        GLES20.glTexParameterf(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameterf(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        synchronized (this) {
            if (released) return;
            if (mSurface != null) {
                try { mSurface.release(); } catch (Throwable ignored) {}
            }
            if (mSurfaceTexture != null) {
                try { mSurfaceTexture.release(); } catch (Throwable ignored) {}
            }
            mSurfaceTexture = new SurfaceTexture(mTextureId);
            mSurfaceTexture.setOnFrameAvailableListener(this);
            mSurface = new Surface(mSurfaceTexture);
        }

        final AbstractPlayer player = mMediaPlayer;
        if (player != null && !released) {
            post(new Runnable() {
                @Override
                public void run() {
                    if (released) return;
                    synchronized (V75GlRenderView.this) {
                        if (!released && mSurface != null && mSurface.isValid() && mMediaPlayer == player) {
                            player.setSurface(mSurface);
                        }
                    }
                }
            });
        }
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (released) return;
        synchronized (this) {
            if (released || mSurfaceTexture == null) return;
            if (frameAvailable) {
                try {
                    mSurfaceTexture.updateTexImage();
                    mSurfaceTexture.getTransformMatrix(stMatrix);
                } catch (Throwable ignored) {
                    return;
                }
                frameAvailable = false;
            }
        }
        GLES20.glClearColor(0f, 0f, 0f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        if (mProgram == 0) return;

        GLES20.glUseProgram(mProgram);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, mTextureId);

        float[] params = V75VideoEnhance.getShaderParams(V75VideoEnhance.getMode());
        boolean dv5 = V75DolbyVisionHelper.isProfile5Active();
        // 真 4K 片源自动走 1-Tap 调色（关闭 5-Tap 锐化），确保 Mali-G51 满帧不反压解码器
        float effectiveSharpness = (!dv5 && mVideoWidth < 3000) ? params[0] : 0.0f;
        GLES20.glUniformMatrix4fv(uSTMatrixLoc, 1, false, stMatrix, 0);
        GLES20.glUniform2f(uTexelSizeLoc, 1.0f / Math.max(1, Math.min(mVideoWidth, MAX_GL_WIDTH)), 1.0f / Math.max(1, Math.min(mVideoHeight, MAX_GL_HEIGHT)));
        GLES20.glUniform1f(uSharpnessLoc, effectiveSharpness);
        GLES20.glUniform1f(uContrastLoc, params[1]);
        GLES20.glUniform1f(uSaturationLoc, params[2]);
        GLES20.glUniform1f(uWarmthLoc, params[3]);
        GLES20.glUniform1f(uDvProfile5Loc, dv5 ? 1.0f : 0.0f);

        vertexBuffer.position(0);
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer);
        GLES20.glEnableVertexAttribArray(aPositionLoc);

        vertexBuffer.position(2);
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer);
        GLES20.glEnableVertexAttribArray(aTexCoordLoc);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    @Override
    public synchronized void onFrameAvailable(SurfaceTexture surfaceTexture) {
        if (released) return;
        frameAvailable = true;
        requestRender();
    }

    private static int buildProgram(String vertexSrc, String fragmentSrc) {
        int vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc);
        int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc);
        int prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, vs);
        GLES20.glAttachShader(prog, fs);
        GLES20.glLinkProgram(prog);
        return prog;
    }

    private static int compileShader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        return shader;
    }
}
