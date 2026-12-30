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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

import xyz.doikki.videoplayer.player.AbstractPlayer;
import xyz.doikki.videoplayer.render.IRenderView;
import xyz.doikki.videoplayer.render.MeasureHelper;

/**
 * 华为智慧屏 V75 轻量级 OpenGL ES 2.0 单 Pass 渲染器：
 * 1. 内置杜比视界 Profile 5 (SMPTE ST 2128 IPT-PQ-C2 -> LMS -> PQ EOTF -> BT.2020 -> BT.709 ACES 色调映射) 实时色彩还原，
 *    彻底解决 V75 无杜比视界硬件授权导致的绿/紫偏色；
 * 2. 内置 AMD FidelityFX CAS 对比度自适应锐化 + 微对比度/饱和度/影院色温调色；
 * 默认非 DV5 且「原画直出」时仍走零拷贝 SurfaceRenderView 保护 4K HDR10。
 */
public class V75GlRenderView extends GLSurfaceView implements IRenderView, GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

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
            "precision highp float;\n" +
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
            "  // 1. 逆转 Mali OES 按 BT.2020 YCbCr 采样导致的错色，还原 IPT-PQ-C2 三通道 (I, P, T)\n" +
            "  float I = 0.2627 * rawRgb.r + 0.6780 * rawRgb.g + 0.0593 * rawRgb.b;\n" +
            "  float P = (rawRgb.b - I) / 1.8814;\n" +
            "  float T = (rawRgb.r - I) / 1.4746;\n" +
            "  // 2. Dolby 标准 Q13 逆 IPT 矩阵 -> PQ-encoded LMS'\n" +
            "  vec3 lmsP = clamp(vec3(\n" +
            "    I + 0.097569 * P + 0.205226 * T,\n" +
            "    I - 0.113880 * P + 0.133217 * T,\n" +
            "    I + 0.032615 * P - 0.676890 * T\n" +
            "  ), 0.0, 1.0);\n" +
            "  // 3. SMPTE ST 2084 PQ EOTF -> 线性光 LMS (0..1 = 0..10000 nits)\n" +
            "  vec3 p = pow(lmsP, vec3(0.0126833135));\n" +
            "  vec3 num = max(p - vec3(0.8359375), vec3(0.0));\n" +
            "  vec3 den = max(vec3(18.8515625) - 18.6875 * p, vec3(0.0001));\n" +
            "  vec3 lms = pow(num / den, vec3(6.277394636));\n" +
            "  // 4. 逆 HPE-C2 矩阵 -> 线性 BT.2020 RGB\n" +
            "  vec3 lin2020 = vec3(\n" +
            "     3.43661 * lms.x - 2.50645 * lms.y + 0.06984 * lms.z,\n" +
            "    -0.79133 * lms.x + 1.98360 * lms.y - 0.19227 * lms.z,\n" +
            "    -0.02595 * lms.x - 0.09891 * lms.y + 1.12486 * lms.z\n" +
            "  );\n" +
            "  // 5. BT.2020 -> BT.709 线性色域转换\n" +
            "  vec3 lin709 = max(vec3(\n" +
            "     1.6605 * lin2020.r - 0.5876 * lin2020.g - 0.0728 * lin2020.b,\n" +
            "    -0.1246 * lin2020.r + 1.1329 * lin2020.g - 0.0083 * lin2020.b,\n" +
            "    -0.0182 * lin2020.r - 0.1006 * lin2020.g + 1.1187 * lin2020.b\n" +
            "  ), vec3(0.0));\n" +
            "  // 6. 203-nit 漫反射白缩放 + ACES Filmic 高光柔和压缩 -> sRGB Gamma 2.2\n" +
            "  vec3 x = lin709 * 36.0;\n" +
            "  vec3 mapped = clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);\n" +
            "  return pow(mapped, vec3(1.0 / 2.2));\n" +
            "}\n" +
            "\n" +
            "void main() {\n" +
            "  vec3 c = texture2D(sTexture, vTexCoord).rgb;\n" +
            "  if (uDvProfile5 > 0.5) {\n" +
            "    c = decodeDvProfile5(c);\n" +
            "  } else if (uSharpness > 0.01) {\n" +
            "    vec3 n = texture2D(sTexture, vTexCoord + vec2(0.0, -uTexelSize.y)).rgb;\n" +
            "    vec3 s = texture2D(sTexture, vTexCoord + vec2(0.0,  uTexelSize.y)).rgb;\n" +
            "    vec3 w = texture2D(sTexture, vTexCoord + vec2(-uTexelSize.x, 0.0)).rgb;\n" +
            "    vec3 e = texture2D(sTexture, vTexCoord + vec2( uTexelSize.x, 0.0)).rgb;\n" +
            "    vec3 minRGB = min(c, min(min(n, s), min(w, e)));\n" +
            "    vec3 maxRGB = max(c, max(max(n, s), max(w, e)));\n" +
            "    vec3 amp = clamp(min(minRGB, 1.0 - maxRGB) / max(maxRGB, vec3(0.001)), 0.0, 1.0);\n" +
            "    vec3 weight = -sqrt(amp) * (uSharpness * 0.22);\n" +
            "    c = clamp((c + (n + s + w + e) * weight) / (1.0 + 4.0 * weight), 0.0, 1.0);\n" +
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

    private AbstractPlayer mMediaPlayer;
    private SurfaceTexture mSurfaceTexture;
    private Surface mSurface;
    private int mTextureId = -1;
    private int mProgram = 0;
    private int aPositionLoc, aTexCoordLoc, uSTMatrixLoc, uTexelSizeLoc;
    private int uSharpnessLoc, uContrastLoc, uSaturationLoc, uWarmthLoc, uDvProfile5Loc;
    private int mVideoWidth = 1920;
    private int mVideoHeight = 1080;
    private volatile boolean frameAvailable = false;

    public V75GlRenderView(Context context) {
        super(context);
        vertexBuffer = ByteBuffer.allocateDirect(QUAD_VERTICES.length * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer();
        vertexBuffer.put(QUAD_VERTICES).position(0);
        Matrix.setIdentityM(stMatrix, 0);
        setEGLContextClientVersion(2);
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }

    @Override
    public void attachToPlayer(@NonNull AbstractPlayer player) {
        this.mMediaPlayer = player;
        V75DolbyVisionHelper.setGlRenderAttached(true);
        if (mSurface != null && mSurface.isValid()) {
            player.setSurface(mSurface);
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
        V75DolbyVisionHelper.setGlRenderAttached(false);
        if (mSurface != null) {
            mSurface.release();
            mSurface = null;
        }
        if (mSurfaceTexture != null) {
            mSurfaceTexture.release();
            mSurfaceTexture = null;
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int[] measuredSize = mMeasureHelper.doMeasure(widthMeasureSpec, heightMeasureSpec);
        setMeasuredDimension(measuredSize[0], measuredSize[1]);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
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

        mSurfaceTexture = new SurfaceTexture(mTextureId);
        mSurfaceTexture.setOnFrameAvailableListener(this);
        mSurface = new Surface(mSurfaceTexture);

        final AbstractPlayer player = mMediaPlayer;
        if (player != null) {
            post(new Runnable() {
                @Override
                public void run() {
                    if (mSurface != null && mSurface.isValid()) {
                        player.setSurface(mSurface);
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
        synchronized (this) {
            if (frameAvailable && mSurfaceTexture != null) {
                mSurfaceTexture.updateTexImage();
                mSurfaceTexture.getTransformMatrix(stMatrix);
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
        GLES20.glUniformMatrix4fv(uSTMatrixLoc, 1, false, stMatrix, 0);
        GLES20.glUniform2f(uTexelSizeLoc, 1.0f / Math.max(1, mVideoWidth), 1.0f / Math.max(1, mVideoHeight));
        GLES20.glUniform1f(uSharpnessLoc, params[0]);
        GLES20.glUniform1f(uContrastLoc, params[1]);
        GLES20.glUniform1f(uSaturationLoc, params[2]);
        GLES20.glUniform1f(uWarmthLoc, params[3]);
        GLES20.glUniform1f(uDvProfile5Loc, V75DolbyVisionHelper.isProfile5Active() ? 1.0f : 0.0f);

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
