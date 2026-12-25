package org.telegram.ui.lagram;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONException;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.blur3.drawable.Studio06;
import org.telegram.ui.DialogsActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.Components.blur3.drawable.Studio06.*;

/** The chat and the three tool rows stay outside the parameter ScrollView. */
public final class Studio06Activity extends BaseFragment {
    private static final int IMPORT_JSON=906, EXPORT_JSON=907;
    private final int[] names={
        R.string.Studio06Blur,R.string.Studio06Tone,R.string.Studio06Opacity,R.string.Studio06Sat,
        R.string.Studio06Brightness,R.string.Studio06Contrast,R.string.Studio06Gradient,R.string.Studio06Grain,
        R.string.Studio06Height,R.string.Studio06Size,R.string.Studio06Round,R.string.Studio06Curve,
        R.string.Studio06Gap,R.string.Studio06Depth,R.string.Studio06Position,R.string.Studio06Length,
        R.string.Studio06Position,R.string.Studio06Length,
        R.string.Studio06Strength,R.string.Studio06Width,R.string.Studio06Fade,R.string.Studio06Inset,R.string.Studio06Color,R.string.Studio06Arc,R.string.Studio06Soft,
        R.string.Studio06Strength,R.string.Studio06Width,R.string.Studio06Fade,R.string.Studio06Inset,R.string.Studio06Color,R.string.Studio06Arc,R.string.Studio06Soft,
        R.string.Studio06Bend,R.string.Studio06Zoom,R.string.Studio06Warp,R.string.Studio06Inner,R.string.Studio06Lateral,R.string.Studio06Adapt,
        R.string.Studio06GraphiteTemp,R.string.Studio06BodyDepth,R.string.Studio06EdgeTone,R.string.Studio06TintMix,R.string.Studio06TintColor
    };
    private final int[][] groups={{TONE,GRAPHITE_TEMP,BODY_DEPTH,EDGE_TONE,TINT_MIX,TINT_COLOR,ALPHA,BLUR,SAT,LUM,CONTRAST,GRAD,GRAIN},
            {HEIGHT,ROUND,CURVE,GAP,DEPTH},{TOP,LENGTH,UPSTRENGTH,UPWIDTH,UPFADE,UPINSET,UPCOLOR,UPARC,UPSOFT},
            {BEND,ZOOM,WARP,INNER,LATERAL,ADAPT},
            {BOTTOM,LOW,DOWNSTRENGTH,DOWNWIDTH,DOWNFADE,DOWNINSET,DOWNCOLOR,DOWNARC,DOWNSOFT}};
    private final int[] tabs={R.string.Studio06Material,R.string.Studio06Shape,R.string.Studio06Rim,R.string.Studio06Optics};
    private final Runnable flush=Studio06::save;
    private boolean lower,dark,ball,before,changed,dead,applyBoth;
    private int tab,ink,accent,muted;
    private long chatId;
    private LinearLayout root,toolbar,controls;
    private ScrollView scroll;
    private FrameLayout stage;
    private StudioChatPreview chat;
    private SharedPreferences profiles;
    private String pendingExport;
    private SeekBar tintMixBar;

    @Override public boolean onFragmentCreate(){
        if(!super.onFragmentCreate())return false;
        LagramConfig.ensureLoaded();
        dark=Theme.isCurrentThemeDark();
        chatId=getUserConfig().getClientUserId();
        return true;
    }
    @Override public View createView(Context context) {
        profiles=context.getSharedPreferences("lagram_studio_profiles_"+currentAccount,Context.MODE_PRIVATE);
        ink=getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        muted=getThemedColor(Theme.key_windowBackgroundWhiteGrayText);
        accent=getThemedColor(Theme.key_featuredStickers_addButton);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(getString(R.string.Studio06Title));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){
            @Override public void onItemClick(int id){if(id==-1)finishFragment();}
        });
        root=new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        fragmentView=root;
        stage=new FrameLayout(context);
        root.addView(stage,new LinearLayout.LayoutParams(-1,0,.44f));
        toolbar=column();
        toolbar.setPadding(dp(7),dp(4),dp(7),dp(4));
        root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
        scroll=new ScrollView(context);
        scroll.setFillViewport(true);
        controls=column();
        controls.setPadding(dp(16),dp(6),dp(16),dp(40));
        scroll.addView(controls,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,.56f));
        // Compact landscape uses two independent columns, keeping the preview pinned.
        if(context.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE){
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.removeView(toolbar);
            root.removeView(scroll);
            stage.setLayoutParams(new LinearLayout.LayoutParams(0,-1,1));
            LinearLayout right=column();
            right.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
            right.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            root.addView(right,new LinearLayout.LayoutParams(0,-1,1));
        }
        rebuildChat();
        rebuild();
        return root;
    }
    private void rebuildChat(){
        if(chat!=null)chat.dispose();
        stage.removeAllViews();
        chat=new StudioChatPreview(root.getContext(),this,chatId,dark,this::choose);
        stage.addView(chat,new FrameLayout.LayoutParams(-1,-1));
        chat.refresh(before);
    }
    private void choose(){
        Bundle args=new Bundle();
        args.putBoolean("onlySelect",true);
        args.putInt("dialogsType",DialogsActivity.DIALOGS_TYPE_DEFAULT);
        DialogsActivity picker=new DialogsActivity(args);
        picker.setDelegate((fragment,dids,message,param,notify,scheduleDate,repeat,topics)->{
            if(!dids.isEmpty()){
                chatId=dids.get(0).dialogId;
                if(!dead && chat!=null)rebuildChat();
            }
            fragment.finishFragment();
            return true;
        });
        presentFragment(picker);
    }
    private LinearLayout column(){
        LinearLayout v=new LinearLayout(root.getContext());
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }
    private LinearLayout row(LinearLayout parent) {
        LinearLayout line=new LinearLayout(root.getContext());
        line.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(line,new LinearLayout.LayoutParams(-1,-2));
        return line;
    }
    private TextView text(String label,int color,int size){
        TextView t=new TextView(root.getContext());
        t.setText(label);t.setTextSize(size);t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    private void button(LinearLayout line,String label,boolean selected,Runnable action){
        TextView v=text(label,selected?accent:ink,13);
        v.setGravity(Gravity.CENTER);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setMinHeight(dp(40));
        v.setPadding(dp(2),dp(4),dp(2),dp(4));
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(20));
        bg.setColor((selected?0x30000000:0x0e000000)|((selected?accent:ink)&0xffffff));
        v.setBackground(bg);v.setSelected(selected);
        v.setOnClickListener(view->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
        lp.setMargins(dp(2),dp(2),dp(2),dp(2));
        line.addView(v,lp);
    }
    private void tools(){
        toolbar.removeAllViews();
        LinearLayout first=row(toolbar);
        button(first,getString(R.string.Studio06Pick),false,this::choose);
        button(first,getString(dark?R.string.Studio06Night:R.string.Studio06Day),true,()->{
            dark=!dark;rebuildChat();rebuild();
        });
        button(first,getString(before?R.string.Studio06After:R.string.Studio06Compare),before,()->{
            before=!before;chat.refresh(before);tools();
        });
        LinearLayout shape=row(toolbar);
        button(shape,getString(R.string.Studio06Pills),!ball && tab!=4,()->{ball=false;if(tab==4)tab=2;rebuild();});
        button(shape,getString(R.string.Studio06Orbs),ball && tab!=4,()->{ball=true;if(tab==4)tab=2;rebuild();});
        button(shape,getString(R.string.Studio06Profiles),tab==4,()->{tab=4;rebuild();});
        LinearLayout pages=row(toolbar);
        for(int i=0;i<tabs.length;i++){
            int index=i;
            button(pages,getString(tabs[i]),i==tab,()->{tab=index;rebuild();});
        }
    }
    private void rebuild(){
        tools();
        controls.removeAllViews();
        tintMixBar=null;
        scroll.scrollTo(0,0);
        if(LagramConfig.materialExpressiveStyleEnabled){
            button(row(controls),getString(R.string.Studio06Active),true,()->{
                LagramConfig.setMaterialExpressiveStyleEnabled(false);
                changed=true;rebuildChat();rebuild();
            });
        }
        if(tab==4){profileControls();return;}
        if(tab==0) graphitePalette();
        if(tab==2){
            LinearLayout sides=row(controls);
            button(sides,getString(R.string.Studio06Upper),!lower,()->{lower=false;rebuild();});
            button(sides,getString(R.string.Studio06Lower),lower,()->{lower=true;rebuild();});
        }
        if(tab==3) controls.addView(text(getString(R.string.Studio06Gpu),muted,13));
        int[] keys=tab==1&&ball?new int[]{SIZE,DEPTH}:groups[tab==2&&lower?4:tab];
        for(int k:keys){
            if(k==UPCOLOR || k==DOWNCOLOR || k==TINT_COLOR) reflectionColor(k);
            else slider(k);
        }
    }
    private static final int[][] GRAPHITE_PRESETS_NIGHT = {
        {R.string.Studio06PresetOriginal,  68, 72, 100,   0,   0,   0,  0, 0x6b7280},
        {R.string.Studio06PresetObsidian,  24, 82, 112,  -8, -16, -10,  8, 0x1f242d},
        {R.string.Studio06PresetAnthracite,44, 76, 106,  -4,  -8,  -6,  6, 0x373c44},
        {R.string.Studio06PresetCarbon,    56, 74, 104,   8,  -6,  -2, 10, 0x4a4744},
        {R.string.Studio06PresetSlate,     62, 72, 106, -30,  -2,   4, 22, 0x475569},
        {R.string.Studio06PresetTitanium,  86, 68, 108, -10,   4,  10, 14, 0x717985},
        {R.string.Studio06PresetMineral,   82, 70, 102,  24,   2,   4, 18, 0x78716c},
        {R.string.Studio06PresetAsh,      114, 58,  98,  -6,  10,  12, 10, 0x9ca3af}
    };
    private static final int[][] GRAPHITE_PRESETS_DAY = {
        {R.string.Studio06PresetOriginal, 237, 75, 100,   0,   0,   0,  0, 0x9ca3af},
        {R.string.Studio06PresetObsidian, 176, 78, 108,  -8, -14,  -8, 10, 0x4b5563},
        {R.string.Studio06PresetAnthracite,204,76, 104,  -4,  -8,  -4,  8, 0x6b7280},
        {R.string.Studio06PresetCarbon,   214, 75, 103,   8,  -4,   0, 10, 0x78716c},
        {R.string.Studio06PresetSlate,    216, 74, 104, -26,  -2,   4, 18, 0x64748b},
        {R.string.Studio06PresetTitanium, 224, 72, 106, -10,   2,   8, 12, 0x94a3b8},
        {R.string.Studio06PresetMineral,  228, 74, 102,  20,   0,   2, 14, 0xa8a29e},
        {R.string.Studio06PresetAsh,      242, 64,  98,  -4,   6,   8,  8, 0xd1d5db}
    };

    private void applyGraphitePreset(int[] p) {
        boolean[] targets = applyBoth ? new boolean[]{false, true} : new boolean[]{ball};
        for (boolean isOrb : targets) {
            Studio06.set(dark, isOrb, TONE, p[1]);
            Studio06.set(dark, isOrb, ALPHA, p[2]);
            Studio06.set(dark, isOrb, CONTRAST, p[3]);
            Studio06.set(dark, isOrb, GRAPHITE_TEMP, p[4]);
            Studio06.set(dark, isOrb, BODY_DEPTH, p[5]);
            Studio06.set(dark, isOrb, EDGE_TONE, p[6]);
            Studio06.set(dark, isOrb, TINT_MIX, p[7]);
            Studio06.set(dark, isOrb, TINT_COLOR, p[8]);
        }
        modified();
        saveNow();
        rebuild();
    }

    private void graphitePalette() {
        TextView hdr = text(getString(R.string.Studio06GraphitePalette), muted, 13);
        hdr.setTypeface(Typeface.DEFAULT_BOLD);
        hdr.setPadding(0, dp(4), 0, dp(4));
        controls.addView(hdr);
        LinearLayout scopeRow = row(controls);
        button(scopeRow, getString(R.string.Studio06ScopeSlot), !applyBoth, () -> { applyBoth = false; rebuild(); });
        button(scopeRow, getString(R.string.Studio06ScopeBoth), applyBoth, () -> { applyBoth = true; rebuild(); });
        button(scopeRow, getString(R.string.Studio06NeutralGraphite), false, () -> {
            boolean[] targets = applyBoth ? new boolean[]{false, true} : new boolean[]{ball};
            for (boolean isOrb : targets) {
                Studio06.set(dark, isOrb, GRAPHITE_TEMP, 0);
                Studio06.set(dark, isOrb, BODY_DEPTH, 0);
                Studio06.set(dark, isOrb, EDGE_TONE, 0);
                Studio06.set(dark, isOrb, TINT_MIX, 0);
                Studio06.set(dark, isOrb, TINT_COLOR, initial(dark, TINT_COLOR));
            }
            modified();
            saveNow();
            rebuild();
        });
        int[][] presets = dark ? GRAPHITE_PRESETS_NIGHT : GRAPHITE_PRESETS_DAY;
        for (int r = 0; r < presets.length; r += 2) {
            LinearLayout line = row(controls);
            for (int c = 0; c < 2 && r + c < presets.length; c++) {
                int[] preset = presets[r + c];
                boolean active = get(dark, ball, TONE) == preset[1]
                        && get(dark, ball, GRAPHITE_TEMP) == preset[4]
                        && get(dark, ball, BODY_DEPTH) == preset[5]
                        && get(dark, ball, EDGE_TONE) == preset[6]
                        && get(dark, ball, TINT_MIX) == preset[7];
                button(line, getString(preset[0]), active, () -> applyGraphitePreset(preset));
            }
        }
    }

    private void reflectionColor(int key){
        LinearLayout line=row(controls);
        TextView label=text(getString(names[key]),ink,15);
        line.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        TextView sample=text("",ink,14);
        sample.setGravity(Gravity.CENTER);
        line.addView(sample,new LinearLayout.LayoutParams(dp(88),dp(32)));
        Runnable show=()->{
            int rgb=get(dark,ball,key);
            sample.setText(String.format(java.util.Locale.ROOT,"#%06X",rgb));
            sample.setBackgroundColor(0xff000000|rgb);
            int luma=(rgb>>16)*299+((rgb>>8)&255)*587+(rgb&255)*114;
            sample.setTextColor(luma>145000?0xff000000:0xffffffff);
        };
        show.run();
        int[] labels={R.string.Studio06Red,R.string.Studio06Green,R.string.Studio06Blue};
        SeekBar[] bars=new SeekBar[3];
        for(int i=0;i<3;i++){
            int shift=16-8*i;
            LinearLayout channel=row(controls);
            String name=getString(labels[i]);
            channel.addView(text(name,muted,14),new LinearLayout.LayoutParams(dp(65),-2));
            SeekBar bar=bars[i]=new SeekBar(root.getContext());
            bar.setContentDescription(name);
            bar.setMax(255);
            bar.setProgress((get(dark,ball,key)>>shift)&255);
            bar.setProgressTintList(ColorStateList.valueOf(accent));
            bar.setThumbTintList(ColorStateList.valueOf(accent));
            channel.addView(bar,new LinearLayout.LayoutParams(0,dp(40),1));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int pos,boolean user){
                    int color=(get(dark,ball,key)&~(255<<shift))|(pos<<shift);
                    Studio06.set(dark,ball,key,color);
                    if(tab==0 && applyBoth) Studio06.set(dark,!ball,key,color);
                    if(user && key==TINT_COLOR && get(dark,ball,TINT_MIX)==0){
                        if(tintMixBar!=null) tintMixBar.setProgress(20-min(TINT_MIX));
                        else {
                            Studio06.set(dark,ball,TINT_MIX,20);
                            if(applyBoth) Studio06.set(dark,!ball,TINT_MIX,20);
                        }
                    }
                    show.run();
                    modified();
                }
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){saveNow();}
            });
        }
        TextView reset=text("↺",muted,24);
        reset.setGravity(Gravity.CENTER);
        reset.setContentDescription(getString(R.string.Studio06Reset)+" "+label.getText());
        line.addView(reset,new LinearLayout.LayoutParams(dp(44),dp(40)));
        reset.setOnClickListener(v->{
            int init=initial(dark,key);
            if(tab==0 && applyBoth && get(dark,!ball,key)!=init){
                Studio06.set(dark,!ball,key,init);
                modified();
            }
            for(int i=0;i<3;i++) bars[i].setProgress((init>>(16-8*i))&255);
        });
    }
    private void slider(int k){
        LinearLayout line=row(controls);
        String name=getString(names[k]);
        line.addView(text(name,ink,15),new LinearLayout.LayoutParams(0,-2,1));
        String suffix=k==TOP||k==BOTTOM?"°":k==TONE||k==GRAPHITE_TEMP||k==BODY_DEPTH||k==EDGE_TONE?"":k==HEIGHT||k==SIZE||k==GAP||k==UPINSET||k==DOWNINSET?" px":"%";
        TextView value=text(get(dark,ball,k)+suffix,accent,14);
        line.addView(value);
        SeekBar bar=new SeekBar(root.getContext());
        if(k==TINT_MIX) tintMixBar=bar;
        bar.setContentDescription(name);
        bar.setMax(max(k)-min(k));bar.setProgress(get(dark,ball,k)-min(k));
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setThumbTintList(ColorStateList.valueOf(accent));
        controls.addView(bar,new LinearLayout.LayoutParams(-1,dp(40)));
        TextView reset=text("↺",muted,24);
        reset.setGravity(Gravity.CENTER);
        reset.setContentDescription(getString(R.string.Studio06Reset)+" "+name);
        line.addView(reset,new LinearLayout.LayoutParams(dp(44),dp(40)));
        reset.setOnClickListener(v->{
            int init=initial(dark,k);
            if(tab==0 && applyBoth && get(dark,!ball,k)!=init){
                Studio06.set(dark,!ball,k,init);
                modified();
            }
            bar.setProgress(init-min(k));
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar b,int pos,boolean user){
                int number=pos+min(k);
                if(number==get(dark,ball,k) && !(tab==0 && applyBoth && number!=get(dark,!ball,k)))return;
                Studio06.set(dark,ball,k,number);
                if(tab==0 && applyBoth) Studio06.set(dark,!ball,k,number);
                value.setText(number+suffix);
                modified();
            }
            @Override public void onStartTrackingTouch(SeekBar bar){}
            @Override public void onStopTrackingTouch(SeekBar bar){saveNow();}
        });
    }
    private void modified(){
        if(before){before=false;tools();}
        changed=true;
        chat.refresh(false);
        root.removeCallbacks(flush);
        root.postDelayed(flush,250);
    }
    private void saveNow(){root.removeCallbacks(flush);if(changed)Studio06.save();}
    @Override public void onPause(){if(root!=null)saveNow();super.onPause();}
    @Override public void onFragmentDestroy(){
        dead=true;
        if(chat!=null)chat.dispose();
        if(root!=null)saveNow();
        if(changed){
            PearlV4.clearCache();
            LagramHomeMosaicDecoration.invalidateColorCache();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.didSetNewTheme,Theme.isCurrentThemeDark(),true);
        }
        super.onFragmentDestroy();
    }

    private void toast(int id){Toast.makeText(ApplicationLoader.applicationContext,getString(id),Toast.LENGTH_SHORT).show();}
    private void profileControls(){
        controls.addView(text(getString(R.string.Studio06Info),muted,14));
        button(row(controls),getString(R.string.Studio06Save),true,this::nameProfile);
        LinearLayout files=row(controls);
        button(files,getString(R.string.Studio06Export),false,()->document(true));
        button(files,getString(R.string.Studio06Import),false,()->document(false));
        for(String name:new TreeSet<>(profiles.getAll().keySet())){
            LinearLayout line=row(controls);
            button(line,name,false,()->load(profiles.getString(name,"")));
            TextView delete=text("×",muted,24);
            delete.setContentDescription(getString(R.string.Delete)+" "+name);
            delete.setGravity(Gravity.CENTER);
            delete.setOnClickListener(v->showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(name).setNegativeButton(getString(R.string.Cancel),null)
                .setPositiveButton(getString(R.string.Delete),(dialog,id)->{profiles.edit().remove(name).apply();rebuild();}).create()));
            line.addView(delete,new LinearLayout.LayoutParams(dp(44),dp(44)));
        }
    }
    private void nameProfile(){
        EditText name=new EditText(root.getContext());
        name.setSingleLine(true);name.setTextColor(ink);name.setHintTextColor(muted);
        name.setHint(getString(R.string.Studio06Name));
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(38)});
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(getString(R.string.Studio06Save))
                .setView(name).setNegativeButton(getString(R.string.Cancel),null)
                .setPositiveButton(getString(R.string.Save),(dialog,id)->{
                    String key=name.getText().toString().trim();
                    if(key.isEmpty()||profiles.contains(key)){toast(R.string.Studio06Exists);return;}
                    profiles.edit().putString(key,Studio06.exportJson()).apply();
                    rebuild();toast(R.string.Studio06Done);
                }).create());
    }
    private void load(String json){
        try {Studio06.restore(json);modified();rebuild();toast(R.string.Studio06Done);}
        catch(JSONException e){toast(R.string.Studio06Invalid);}
    }
    private void document(boolean export){
        Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(export?"application/json":"*/*");
        if(export){pendingExport=Studio06.exportJson();intent.putExtra(Intent.EXTRA_TITLE,"Lagram-06-v3.json");}
        try {startActivityForResult(intent,export?EXPORT_JSON:IMPORT_JSON);}
        catch(Exception e){toast(R.string.Studio06Invalid);}
    }
    @Override public void onActivityResultFragment(int code,int result,Intent data){
        super.onActivityResultFragment(code,result,data);
        if((code!=EXPORT_JSON&&code!=IMPORT_JSON)||result!=Activity.RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){toast(R.string.Studio06Invalid);return;}
        String export=pendingExport;
        Utilities.globalQueue.postRunnable(()->{
            try {
                android.content.ContentResolver resolver=ApplicationLoader.applicationContext.getContentResolver();
                if(code==EXPORT_JSON){
                    try(OutputStream out=resolver.openOutputStream(uri,"wt")){
                        out.write(export.getBytes(StandardCharsets.UTF_8));
                    }
                    AndroidUtilities.runOnUIThread(()->toast(R.string.Studio06Done));
                }else{
                    try(InputStream in=resolver.openInputStream(uri)){
                        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                        byte[] buf=new byte[4096];int n;
                        while((n=in.read(buf))!=-1){
                            if(bytes.size()+n>64000)throw new java.io.IOException();
                            bytes.write(buf,0,n);
                        }
                        String json=bytes.toString("UTF-8");
                        AndroidUtilities.runOnUIThread(()->{if(!dead)load(json);});
                    }
                }
            }catch(Exception e){AndroidUtilities.runOnUIThread(()->toast(R.string.Studio06Invalid));}
        });
    }
}
