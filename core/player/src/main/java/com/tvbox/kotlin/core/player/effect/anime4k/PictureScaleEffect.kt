package com.tvbox.kotlin.core.player.effect.anime4k

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.tvbox.kotlin.core.player.PictureScaleMode
import com.tvbox.kotlin.core.player.PictureScaleSettings

/**
 * 画面比例效果：位于效果链末端，决定固定输出帧尺寸与逐帧取样区域。
 *
 * 输出帧尺寸取固定渲染画布以保持管线稳定；取样区域按画面层显示矩形逐帧计算，
 * 合成器把输出帧缩放到显示矩形后即可得到正确的裁切、拉伸或 1:1 几何。
 */
internal class PictureScaleEffect : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        PictureScaleProgram(useHdr)

    /** 适应模式输出帧与显示矩形同比例，末端等比缩放即可，无需额外 pass */
    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean =
        PictureScaleSettings.current() == PictureScaleMode.Fit
}

internal class PictureScaleProgram(hdr: Boolean) : BaseGlShaderProgram(hdr, 1) {

    private var inputWidth = 1
    private var inputHeight = 1
    private var outputWidth = 1
    private var outputHeight = 1

    /** 逐帧复用的 uniform 缓冲，避免每帧分配数组 */
    private val uv = FloatArray(4)
    private val uvScale = FloatArray(2)
    private val uvOffset = FloatArray(2)
    private val texel = FloatArray(2)
    private val flagValue = FloatArray(1)

    private val program = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
        setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
        )
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        this.inputWidth = inputWidth.coerceAtLeast(1)
        this.inputHeight = inputHeight.coerceAtLeast(1)
        // 非适应模式使用与宿主无关的固定渲染画布，避免窗口尺寸变化触发重配
        val canvas = if (PictureScaleSettings.current() == PictureScaleMode.Fit) {
            null
        } else {
            EffectCanvas.get()
        }
        if (canvas == null || canvas[0] <= 0 || canvas[1] <= 0) {
            outputWidth = this.inputWidth
            outputHeight = this.inputHeight
        } else {
            outputWidth = canvas[0]
            outputHeight = canvas[1]
        }
        return Size(outputWidth, outputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val displayWidth = PictureScaleSettings.displayWidth()
        val displayHeight = PictureScaleSettings.displayHeight()
        val geometryWidth = if (displayWidth > 0 && displayHeight > 0) displayWidth else outputWidth
        val geometryHeight = if (displayWidth > 0 && displayHeight > 0) displayHeight else outputHeight
        PictureScaleSettings.uvTransform(uv, geometryWidth, geometryHeight, inputWidth, inputHeight)
        uvScale[0] = uv[0]
        uvScale[1] = uv[1]
        uvOffset[0] = uv[2]
        uvOffset[1] = uv[3]
        program.use()
        program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        program.setFloatsUniformIfPresent("uUvScale", uvScale)
        program.setFloatsUniformIfPresent("uUvOffset", uvOffset)
        // 每个输出像素对应的源纹理步长，供 4 点盒式下采样使用
        texel[0] = uv[0] / inputWidth
        texel[1] = uv[1] / inputHeight
        program.setFloatsUniformIfPresent("uTexel", texel)
        flagValue[0] = if (inputWidth > outputWidth * BOX_DOWNSCALE_RATIO ||
            inputHeight > outputHeight * BOX_DOWNSCALE_RATIO
        ) 1f else 0f
        program.setFloatsUniformIfPresent("uBox", flagValue)
        // 原始比例在片源小于输出时按 1:1 居中，超出的取样区域填黑，避免放大变形
        flagValue[0] = if (PictureScaleSettings.current() == PictureScaleMode.Original &&
            (uv[0] > 1.001f || uv[1] > 1.001f)
        ) 1f else 0f
        program.setFloatsUniformIfPresent("uPad", flagValue)
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    override fun release() {
        super.release()
        try {
            program.delete()
        } catch (_: GlUtil.GlException) {
            // ignore: 释放阶段无补救手段
        }
    }

    private companion object {

        const val BOX_DOWNSCALE_RATIO = 1.25f

        const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexCoord;
            void main() {
              gl_Position = aFramePosition;
              vTexCoord = aFramePosition.xy * 0.5 + 0.5;
            }
            """

        const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec2 uUvScale;
            uniform vec2 uUvOffset;
            uniform vec2 uTexel;
            uniform float uBox;
            uniform float uPad;
            varying vec2 vTexCoord;

            void main() {
              vec2 uv = vTexCoord * uUvScale + uUvOffset;
              if (uPad > 0.5 && (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0)) {
                gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                return;
              }
              if (uBox > 0.5) {
                vec4 color = texture2D(uTexSampler, uv + vec2(-0.5, -0.5) * uTexel)
                    + texture2D(uTexSampler, uv + vec2(0.5, -0.5) * uTexel)
                    + texture2D(uTexSampler, uv + vec2(-0.5, 0.5) * uTexel)
                    + texture2D(uTexSampler, uv + vec2(0.5, 0.5) * uTexel);
                gl_FragColor = color * 0.25;
                return;
              }
              gl_FragColor = texture2D(uTexSampler, uv);
            }
            """
    }
}
