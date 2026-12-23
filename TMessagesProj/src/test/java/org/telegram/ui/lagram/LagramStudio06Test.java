package org.telegram.ui.lagram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import org.json.JSONObject;
import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.Implementation;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass;
import static org.telegram.ui.Components.blur3.drawable.Studio06.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=35,shadows=LagramStudio06Test.Bootstrap.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LagramStudio06Test {
    @Implements(value=ApplicationLoader.class,isInAndroidSdk=false)
    public static class Bootstrap {
        @Implementation protected static void __staticInitializer__() {}
    }

    @Test public void legacyProfilesAndInvalidImport() throws Exception {
        String backup=exportJson();
        try {
            JSONObject legacy=new JSONObject(backup);
            JSONObject pill=legacy.getJSONArray("data").getJSONObject(0);
            pill.remove("zoom");
            pill.put("blur",36);
            restore(legacy.toString());
            assertEquals(100,get(true,false,ZOOM));
            assertEquals(36,get(true,false,BLUR));
            String current=exportJson();
            pill.put("upcolor",0x1000000);
            try { restore(legacy.toString()); fail(); } catch(JSONException expected) {}
            assertEquals(current,exportJson());
        } finally {restore(backup);}
    }

    @Test public void independentRimsAndClipping() throws Exception {
        String backup=exportJson();
        try {
            LagramReferenceGlass glass=new LagramReferenceGlass();
            Rect bounds=new Rect(4,4,382,66);
            Bitmap b=Bitmap.createBitmap(386,70,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(b);
            glass.drawMatte(canvas,bounds,1.5f,true,255);
            int top=b.getPixel(193,4), bottom=b.getPixel(193,65);
            set(true,false,UPCOLOR,0x00bbee);
            assertEquals(0xffffff,get(true,true,UPCOLOR));
            assertEquals(0xffffff,get(false,false,UPCOLOR));
            assertEquals(0xffffff,get(true,false,DOWNCOLOR));
            b.eraseColor(0);
            glass.drawMatte(canvas,bounds,1.5f,true,255);
            assertNotEquals(top,b.getPixel(193,4));
            assertEquals(bottom,b.getPixel(193,65));
            for(int k=UPSTRENGTH;k<=ADAPT;k++)set(true,false,k,max(k));
            b.eraseColor(0);
            glass.drawMatte(canvas,bounds,1.5f,true,255);
            assertEquals(0,b.getPixel(4,4));
            assertEquals(0,b.getPixel(193,66));
        } finally {restore(backup);}
    }
}
