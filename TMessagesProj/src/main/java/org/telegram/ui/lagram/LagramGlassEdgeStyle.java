package org.telegram.ui.lagram;

/** Shared native QR Glass edge recipe for cached QR painting and general path/older-platform painting. */
public final class LagramGlassEdgeStyle {
    private LagramGlassEdgeStyle() {}

    // Keep one attached edge: bright inner crests, dark outer sides, and a faint
    // top/bottom outline so white-on-white controls retain a readable silhouette.
    public static final Rim CONTROLS = new Rim(.90f, 64, .80f, 56, .90f, 36, 8, 12);
    public static final Rim SMALL = new Rim(.75f, 58, .65f, 52, .80f, 34, 8, 11);
    public static final Rim SHEETS = new Rim(.90f, 58, .80f, 52, .85f, 30, 8, 11);
    public static final Rim SWATCHES = new Rim(.55f, 38, .50f, 32, .60f, 22, 6, 8);

    public static final class Rim {
        public final float topWidthDp, topWhitePercent, bottomWidthDp, bottomWhitePercent;
        public final float ringWidthDp, sideDarkPercent, topDarkPercent, bottomDarkPercent;

        private Rim(float topWidthDp, float topWhitePercent, float bottomWidthDp, float bottomWhitePercent,
                    float ringWidthDp, float sideDarkPercent, float topDarkPercent, float bottomDarkPercent) {
            this.topWidthDp = topWidthDp;
            this.topWhitePercent = topWhitePercent;
            this.bottomWidthDp = bottomWidthDp;
            this.bottomWhitePercent = bottomWhitePercent;
            this.ringWidthDp = ringWidthDp;
            this.sideDarkPercent = sideDarkPercent;
            this.topDarkPercent = topDarkPercent;
            this.bottomDarkPercent = bottomDarkPercent;
        }
    }
}
