package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.R;
import org.telegram.utils.glass.source.GlassSource;

/** V33 in chat coordinates. Inputs stay on the render thread; no bitmap readback. */
@RequiresApi(33)
final class ChatGlassV33 {
    private static volatile String code;
    private final RuntimeShader shader;
    private final RenderNode layers = new RenderNode("V33 chat and illumination");
    private int lastW, lastH, lastVersion;
    private float lastDensity;
    private boolean lastDark, lastHeader;
    private int pad, pitch;

    ChatGlassV33() {
        if (code == null) code = AndroidUtilities.readRes(R.raw.lagram_chat_glass_v33);
        shader = new RuntimeShader(code);
    }

    private void configure(int w, int h, boolean dark, boolean header) {
        float density = AndroidUtilities.density;
        int version = LagramConfig.liquidGlassTuningVersion;
        if (w == lastW && h == lastH && density == lastDensity && version == lastVersion
                && dark == lastDark && header == lastHeader) return;
        // The mirror path reaches 0.43 radii outside the body.
        pad = (int) Math.ceil(h * .215f + density);
        pitch = h + pad * 2;
        layers.setPosition(0, 0, w + 2 * pad, 2 * pitch);
        shader.setFloatUniform("size", w / density, h / density);
        shader.setFloatUniform("density", density);
        shader.setFloatUniform("insetDp", pad / density, pad / density);
        shader.setFloatUniform("pitch", (float) pitch);
        shader.setFloatUniform("night", dark ? 1f : 0f);
        shader.setFloatUniform("head", header ? 1f : 0f);
        shader.setFloatUniform("tuning", LagramConfig.glassSideBlackRim / 72f,
                LagramConfig.glassTopBottomWhiteRim / 94f, LagramConfig.glassInteriorFill / 100f);
        shader.setFloatUniform("warp", LagramConfig.glassSpatialCoreWarp / 135f,
                LagramConfig.glassSpatialTwist / 95f);
        layers.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "img"));
        lastW = w;
        lastH = h;
        lastDark = dark;
        lastHeader = header;
        lastDensity = density;
        lastVersion = version;
    }

    void record(Rect bounds, float dx, float dy, boolean dark, GlassSource chat, GlassSource light) {
        configure(bounds.width(), bounds.height(), dark, bounds.centerY() + dy < AndroidUtilities.displaySize.y * .5f);
        float x = bounds.left + dx - pad, y = bounds.top + dy - pad;
        Canvas canvas = layers.beginRecording();
        try {
            band(canvas, chat, x, y, 0);
            band(canvas, light, x, y, pitch);
        } finally {
            layers.endRecording();
        }
    }

    private void band(Canvas canvas, GlassSource source, float x, float y, int top) {
        canvas.save();
        canvas.clipRect(0, top, layers.getWidth(), top + pitch);
        canvas.translate(-x, top - y);
        source.draw(canvas, x, y, x + layers.getWidth(), y + pitch);
        canvas.restore();
    }

    void draw(Canvas canvas, Rect bounds, float alpha) {
        layers.setAlpha(alpha);
        canvas.save();
        canvas.translate(bounds.left - pad, bounds.top - pad);
        canvas.drawRenderNode(layers);
        canvas.restore();
    }

    boolean recorded() { return layers.hasDisplayList(); }
    void discard() { layers.discardDisplayList(); }
}
