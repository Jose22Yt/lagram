package org.telegram.ui.lagram;

/** Shared native QR Glass edge recipe for cached QR painting and general path/older-platform painting. */
public final class LagramGlassEdgeStyle {
    private LagramGlassEdgeStyle() {}

    public static final Rim CONTROLS = new Rim(.45f, 46, .40f, 38, .45f, 22, 2, 3);
    public static final Rim SMALL = new Rim(.40f, 40, .35f, 34, .40f, 22, 2, 3);
    public static final Rim SHEETS = new Rim(.45f, 40, .40f, 34, .45f, 14, 2, 3);
    public static final Rim SWATCHES = new Rim(.35f, 20, .30f, 18, .35f, 12, 1, 1.5f);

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
