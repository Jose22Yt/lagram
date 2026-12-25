package org.telegram.ui.Components.blur3.drawable;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;

/** Studio 06 v3. Exact Studio 06 v2 engine plus per-slot graphite & gray tone customization. */
public final class Studio06 {
    private Studio06() {}

    public interface Preview {
        boolean original();
    }
    public static int value(boolean dark,boolean circle,int key,boolean original) {
        return read(dark,circle,original)[key];
    }
    public static boolean lightInk(boolean dark,boolean circle,boolean original) {
        int[] v=read(dark,circle,original);
        double eff=v[TONE]+v[LUM]+v[BODY_DEPTH]*1.15;
        int mix=v[TINT_MIX];
        if(mix>0) {
            int tc=v[TINT_COLOR];
            double tintLuma=(((tc>>16)&255)*299+((tc>>8)&255)*587+(tc&255)*114)/1000.0;
            double mw=mix/100.0;
            eff=eff*(1-mw)+tintLuma*mw;
        }
        return eff<=148;
    }
    /** Representative ARGB body color for the active graphite slot (used for seamless liquid transitions). */
    public static int bodyColor(boolean dark,boolean circle) {
        int[] v=read(dark,circle,false);
        double tone=v[TONE]+v[LUM]+v[BODY_DEPTH]*1.15;
        double r=tone, g=tone+(dark?0:1), b=tone+(dark?2:-1);
        int gTemp=v[GRAPHITE_TEMP];
        if(gTemp!=0) {
            r+=gTemp*.38; g+=gTemp*.08; b-=gTemp*.44;
        }
        int mix=v[TINT_MIX];
        if(mix>0) {
            int tc=v[TINT_COLOR];
            double mw=mix/100.0;
            r=r*(1-mw)+((tc>>16)&255)*mw;
            g=g*(1-mw)+((tc>>8)&255)*mw;
            b=b*(1-mw)+(tc&255)*mw;
        }
        int a=Math.max(0,Math.min(255,(int)Math.rint(v[ALPHA]*2.55)));
        int cr=Math.max(0,Math.min(255,(int)Math.rint(r)));
        int cg=Math.max(0,Math.min(255,(int)Math.rint(g)));
        int cb=Math.max(0,Math.min(255,(int)Math.rint(b)));
        return (a<<24)|(cr<<16)|(cg<<8)|cb;
    }
    public static float fieldInset(boolean dark,boolean original) {
        return 20 + value(dark,true,SIZE,original)/3f + value(dark,false,GAP,original)/1.5f;
    }
    /** Proportional icon scale when orbs (SIZE) or pills (HEIGHT) are resized so icons never clip or overflow. */
    public static float iconScale(boolean dark,boolean circle,boolean original) {
        float ratio=circle?value(dark,true,SIZE,original)/60f:value(dark,false,HEIGHT,original)/62f;
        return Math.max(0.75f,Math.min(1.12f,ratio));
    }
    /** Keep touch targets unchanged. A host's padding is the maximum safe expansion. */
    public static void fit(android.graphics.Rect box,float density,boolean dark,boolean original,int pad) {
        int h=box.height(), w=box.width();
        if(h<density*22 || h>density*72 || w<h-density*2)return;
        boolean ball=Math.abs(w-h)<=density*1.34f;
        float factor=ball?value(dark,true,SIZE,original)/60f:value(dark,false,HEIGHT,original)/62f;
        int inset=Math.max(-pad,Math.round(h*(1-factor)*.5f));
        box.inset(ball?inset:0,inset);
    }
    public static final int BLUR=0, TONE=1, ALPHA=2, SAT=3, LUM=4, CONTRAST=5, GRAD=6, GRAIN=7,
            HEIGHT=8, SIZE=9, ROUND=10, CURVE=11, GAP=12, DEPTH=13, TOP=14, LENGTH=15, BOTTOM=16, LOW=17,
            UPSTRENGTH=18, UPWIDTH=19, UPFADE=20, UPINSET=21, UPCOLOR=22, UPARC=23, UPSOFT=24,
            DOWNSTRENGTH=25, DOWNWIDTH=26, DOWNFADE=27, DOWNINSET=28, DOWNCOLOR=29, DOWNARC=30, DOWNSOFT=31,
            BEND=32, ZOOM=33, WARP=34, INNER=35, LATERAL=36, ADAPT=37,
            GRAPHITE_TEMP=38, BODY_DEPTH=39, EDGE_TONE=40, TINT_MIX=41, TINT_COLOR=42;
    private static final String[] KEYS = {"blur","tone","alpha","sat","lum","contrast","grad","grain",
            "height","size","round","curve","gap","depth","top","len","bottom","low",
            "upstrength","upwidth","upfade","upinset","upcolor","uparc","upsoft",
            "downstrength","downwidth","downfade","downinset","downcolor","downarc","downsoft",
            "bend","zoom","warp","inner","lateral","adapt",
            "graphitetemp","bodydepth","edgetone","tintmix","tintcolor"};
    private static final int[] MIN={0,12,35,0,-35,50,-100,0,54,50,35,0,4,0,-180,0,-180,0,
            0,15,0,0,0,-100,0,0,15,0,0,0,-100,0,0,100,0,0,0,0,
            -50,-40,-40,0,0};
    private static final int[] MAX={100,250,100,200,35,160,100,100,76,74,85,100,20,200,180,100,180,100,
            200,350,100,12,16777215,100,100,200,350,100,12,16777215,100,100,100,190,100,100,100,100,
            50,40,40,65,16777215};
    private static final int[] NIGHT={53,68,72,57,0,100,0,0,62,60,53,100,7,100,0,50,0,50,
            100,100,50,0,16777215,0,50,100,100,50,0,16777215,0,50,0,100,0,0,0,0,
            0,0,0,0,0x6b7280};
    private static final int[] DAY={53,237,75,92,0,100,0,0,62,60,53,100,7,100,0,50,0,50,
            100,100,50,0,16777215,0,50,100,100,50,0,16777215,0,50,0,100,0,0,0,0,
            0,0,0,0,0x9ca3af};
    private static volatile int[][] values={NIGHT,NIGHT,DAY,DAY};
    private static volatile boolean initialized;
    private static SharedPreferences prefs;
    public static int min(int k) { return MIN[k]; }
    public static int max(int k) { return MAX[k]; }
    public static int initial(boolean dark,int k) { return (dark?NIGHT:DAY)[k]; }
    private static int index(boolean dark,boolean circle) { return (dark?0:2)+(circle?1:0); }
    public static int get(boolean dark,boolean circle,int k) { return read(dark,circle,false)[k]; }
    static int[] read(boolean dark,boolean circle,boolean original) {
        if (original) return dark?NIGHT:DAY;
        if (!initialized) init();
        return values[index(dark,circle)];
    }
    private static synchronized void init() {
        Context ctx=ApplicationLoader.applicationContext;
        if (initialized || ctx==null) return;
        prefs=ctx.getSharedPreferences("lagram_studio06", Context.MODE_PRIVATE);
        try { values=decode(prefs.getString("current","{}")); } catch (JSONException ignored) {}
        initialized=true;
    }
    public static void set(boolean dark,boolean circle,int k,int value) {
        int[] slot=read(dark,circle,false).clone();
        slot[k]=Math.max(MIN[k],Math.min(value,MAX[k]));
        int[][] next=values.clone();
        next[index(dark,circle)]=slot;
        values=next;
    }
    public static String exportJson() {
        init();
        try {
            JSONArray data=new JSONArray();
            for(int[] slot:values) {
                JSONObject obj=new JSONObject();
                for(int i=0;i<KEYS.length;i++) obj.put(KEYS[i],slot[i]);
                data.put(obj);
            }
            return new JSONObject().put("studio",3).put("data",data).toString();
        } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    static int[][] decode(String json) throws JSONException {
        JSONObject root=new JSONObject(json);
        JSONArray data=root.getJSONArray("data");
        Object ver=root.get("studio");
        if ((!Integer.valueOf(2).equals(ver) && !Integer.valueOf(3).equals(ver)) || data.length()!=4) throw new JSONException("studio");
        int[][] next=new int[4][KEYS.length];
        for(int i=0;i<4;i++) {
            JSONObject slot=data.getJSONObject(i);
            for(int k=0;k<KEYS.length;k++) {
                // Backward-compatible with Studio 06 v2 profiles (which end at LOW or ADAPT).
                if (k>LOW && !slot.has(KEYS[k])) {
                    next[i][k]=initial(i<2,k);
                    continue;
                }
                Object raw=slot.get(KEYS[k]);
                if (!(raw instanceof Integer) || (int)raw<MIN[k] || (int)raw>MAX[k]) throw new JSONException(KEYS[k]);
                next[i][k]=(int)raw;
            }
        }
        return next;
    }
    public static void restore(String json) throws JSONException {
        init();
        values=decode(json);
        save();
    }
    public static void save() {
        String json=exportJson();
        if(prefs!=null) prefs.edit().putString("current",json).apply();
    }
}
