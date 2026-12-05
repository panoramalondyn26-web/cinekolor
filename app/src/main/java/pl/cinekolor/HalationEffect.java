package pl.cinekolor;

import android.content.Context;
import android.opengl.GLES20;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

/** Halation for video: red-orange glow around bright parts, done on the GPU. */
@UnstableApi
public final class HalationEffect implements GlEffect {

    private final float amount;
    private final float size;

    public HalationEffect(float amount, float size) {
        this.amount = amount;
        this.size = size;
    }

    @Override
    public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr)
            throws VideoFrameProcessingException {
        return new Program(useHdr, amount, size);
    }

    private static final String VERTEX =
            "attribute vec4 aFramePosition;\n"
            + "varying vec2 vTexSamplingCoord;\n"
            + "void main() {\n"
            + "  gl_Position = aFramePosition;\n"
            + "  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);\n"
            + "}\n";

    // 1 centre + 3 rings x 12 taps, weighted like a gaussian
    private static final String FRAGMENT =
            "precision mediump float;\n"
            + "uniform sampler2D uTexSampler;\n"
            + "uniform vec2 uRadius;\n"      // glow radius in texture coords (x, y)
            + "uniform float uAmount;\n"
            + "varying vec2 vTexSamplingCoord;\n"
            + "float bright(vec2 uv) {\n"
            + "  vec3 c = texture2D(uTexSampler, uv).rgb;\n"
            + "  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));\n"
            + "  return smoothstep(" + Halation.THRESHOLD + ", " + Halation.THRESHOLD_HI + ", l);\n"
            + "}\n"
            + "void main() {\n"
            + "  vec4 base = texture2D(uTexSampler, vTexSamplingCoord);\n"
            + "  float sum = bright(vTexSamplingCoord);\n"
            + "  float wsum = 1.0;\n"
            + "  for (int ring = 1; ring <= 4; ring++) {\n"
            + "    float rr = float(ring) / 4.0;\n"
            + "    float w = exp(-rr * rr * 2.2);\n"
            + "    for (int k = 0; k < 16; k++) {\n"
            + "      float a = (float(k) + 0.5 * float(ring)) * 0.3926991;\n"
            + "      vec2 off = vec2(cos(a), sin(a)) * uRadius * rr;\n"
            + "      sum += bright(vTexSamplingCoord + off) * w;\n"
            + "      wsum += w;\n"
            + "    }\n"
            + "  }\n"
            + "  float g = clamp(sum / wsum * uAmount, 0.0, 1.0);\n"
            + "  vec3 glow = g * vec3(" + Halation.COLOR[0] + ", " + Halation.COLOR[1] + ", " + Halation.COLOR[2] + ");\n"
            + "  vec3 outc = base.rgb + (1.0 - base.rgb) * glow;\n"
            + "  gl_FragColor = vec4(outc, base.a);\n"
            + "}\n";

    private static final class Program extends BaseGlShaderProgram {
        private final GlProgram glProgram;
        private final float amount;
        private final float size;

        Program(boolean useHdr, float amount, float size) throws VideoFrameProcessingException {
            super(/* useHighPrecisionColorComponents= */ useHdr, /* texturePoolCapacity= */ 1);
            this.amount = amount;
            this.size = size;
            try {
                glProgram = new GlProgram(VERTEX, FRAGMENT);
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
            glProgram.setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE);
        }

        @Override
        public Size configure(int inputWidth, int inputHeight) {
            // a 3x wider sampling radius than the photo blur: the photo uses ~3 box passes
            float rPx = Halation.radiusPx(Math.min(inputWidth, inputHeight), size) * 1.25f;
            glProgram.setFloatsUniform("uRadius", new float[] {rPx / inputWidth, rPx / inputHeight});
            // photo version averages over a larger area, so boost a bit here
            glProgram.setFloatUniform("uAmount", amount * Halation.GAIN);
            return new Size(inputWidth, inputHeight);
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs)
                throws VideoFrameProcessingException {
            try {
                glProgram.use();
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex= */ 0);
                glProgram.bindAttributesAndUniforms();
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first= */ 0, /* count= */ 4);
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e, presentationTimeUs);
            }
        }

        @Override
        public void release() throws VideoFrameProcessingException {
            super.release();
            try {
                glProgram.delete();
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }
    }
}
