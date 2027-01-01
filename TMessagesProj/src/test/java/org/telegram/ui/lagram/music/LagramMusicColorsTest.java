package org.telegram.ui.lagram.music;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class LagramMusicColorsTest {
    private static final int DEFAULT = 0xff4870cd;

    @Test public void ignoreTransparentOrMonochromeArtwork() {
        int[] pixels = new int[576];
        for (int value : new int[]{0x00ff0000, 0x55ff0044, 0xff000000, 0xff898989, 0xffffffff}) {
            Arrays.fill(pixels, value);
            assertEquals(DEFAULT, LagramMusicColors.dominant(pixels, DEFAULT));
        }
    }

    @Test public void tinySaturatedLogoDoesNotOverrideCover() {
        int[] pixels = new int[576];
        Arrays.fill(pixels, 0xff52708f);
        Arrays.fill(pixels, 0, 8, 0xffff0000);
        assertEquals(0xff52708f, LagramMusicColors.dominant(pixels, DEFAULT));
        Arrays.fill(pixels, 0xff999999);
        pixels[0] = 0xff00ff00;
        assertEquals(DEFAULT, LagramMusicColors.dominant(pixels, DEFAULT));
    }

    @Test public void hueWrapsAcrossRed() {
        int[] pixels = {0xffff0006, 0xffff0600, 0xff00ff00};
        assertEquals(0xffff0303, LagramMusicColors.dominant(pixels, DEFAULT));
    }

    @Test public void legibleOnBothGradientEndsAndPlaybackButton() {
        for (int rgb = 0; rgb <= 0xffffff; rgb += 4093) {
            int raw = 0xff000000 | rgb;
            for (boolean dark : new boolean[]{true, false}) {
                int accent = LagramMusicColors.readable(raw, dark);
                int base = dark ? 0xff0b0d12 : 0xfff4f6fa;
                int tint = 0xff000000;
                for (int shift = 0; shift <= 16; shift += 8) {
                    int a = base >> shift & 255, b = raw >> shift & 255;
                    tint |= Math.round(a + (b - a) * (dark ? .18f : .12f)) << shift;
                }
                for (int bg : new int[]{base, tint, dark ? 0xff0e1117 : 0xffffffff}) {
                    double ratio = (LagramMusicColors.luminance(accent) + .05)
                            / (LagramMusicColors.luminance(bg) + .05);
                    assertTrue(Math.max(ratio, 1 / ratio) >= 4.5);
                }
            }
        }
    }
}
