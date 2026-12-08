package org.telegram.ui.lagram;

import org.junit.Test;
import static org.junit.Assert.*;

public class LagramGlassPolicyTest {
    @Test public void platformAndBothTelegramSwitchesSelectOnlySupportedSurfaceModes() {
        for (int sdk = 23; sdk <= 36; sdk++) {
            for (boolean blur : new boolean[]{false, true}) {
                for (boolean liquid : new boolean[]{false, true}) {
                    assertEquals(sdk >= 31 && blur, LagramGlassPolicy.blurEnabled(sdk, blur));
                    assertEquals(sdk >= 33 && blur && liquid, LagramGlassPolicy.liquidEnabled(sdk, blur, liquid));
                }
            }
        }
    }
}
