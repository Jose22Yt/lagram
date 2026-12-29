package org.telegram.ui.lagram;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.tgnet.TLObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;

import static android.view.ViewGroup.LayoutParams.*;
import static org.telegram.messenger.AndroidUtilities.dp;

/** Settings stay in this fragment until Save, including while the chat picker is open. */
abstract class CarbonEditor extends BaseFragment {
    final Bundle defaults = new Bundle();
    Bundle draft = new Bundle();
    private final ArrayDeque<Bundle> undo = new ArrayDeque<>();
    final ArrayList<String> ids = new ArrayList<>(), names = new ArrayList<>();
    final ArrayList<Integer> icons = new ArrayList<>();
    String orderKey, selected;
    int section, surface, ink, accent, onAccent, muted;
    Context context;
    private LinearLayout root, sections, content, group;
    LinearLayout preview;
    private ScrollView scroll;
    private TextView undoButton;
    private boolean initialized;

    abstract String title();
    abstract String[] pages();
    abstract void load();
    abstract void fill();
    abstract void drawPreview();
    abstract void save();

    void option(String key, int value, int reset) {
        draft.putInt(key, value);
        defaults.putInt(key, reset);
    }
    void option(String key, boolean value, boolean reset) {
        draft.putBoolean(key, value);
        defaults.putBoolean(key, reset);
    }
    int number(String key) { return draft.getInt(key); }
    boolean flag(String key) { return draft.getBoolean(key); }
    void choice(String id, String name, int icon) {
        ids.add(id);
        names.add(name);
        icons.add(icon);
    }
    ArrayList<String> order() {
        String value = draft.getString(orderKey, "");
        return value.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(value.split(",")));
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override public void onInsets(int left, int top, int right, int bottom) {
        super.onInsets(left, top, right, bottom);
        if (root != null) root.setPadding(left, Math.max(top, AndroidUtilities.statusBarHeight), right, bottom);
    }

    @Override public View createView(Context ctx) {
        context = ctx;
        LagramConfig.ensureLoaded();
        if (!initialized) {
            load();
            initialized = true;
        }
        if (actionBar != null) actionBar.setVisibility(View.GONE);
        setHasOwnBackground(true);
        fragmentView = root = column();
        onInsets(mSystemInsets.left, mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);
        render();
        return root;
    }

    @Override public void onResume() {
        super.onResume();
        if (root != null) render();
    }

    static int linkColor(int accent, int ink, int background) {
        for (int i=0; i<10; i++) {
            int color=ColorUtils.blendARGB(accent,ink,i/10f);
            if (ColorUtils.calculateContrast(color,background)>=4.5) return color;
        }
        return ink;
    }

    private void render() {
        boolean dark = LagramGraphite.dark(getResourceProvider());
        surface = LagramGraphite.surface(dark);
        ink = LagramGraphite.ink(dark);
        muted = LagramGraphite.secondary(dark);
        accent = LagramGraphite.accent(getResourceProvider());
        onAccent = LagramGraphite.onAccent(accent);
        int backdrop = dark ? 0xff000000 : 0xffffffff;
        root.removeAllViews();
        root.setBackgroundColor(backdrop);
        LinearLayout top = line();
        top.addView(button("Cancelar", muted, () -> finishFragment()), dp(76), dp(48));
        TextView heading = text(title(), context.getResources().getConfiguration().screenWidthDp < 350 ? 16 : 18, ink, true);
        heading.setGravity(Gravity.CENTER);
        top.addView(heading, flex(48));
        int link = linkColor(accent,ink,backdrop);
        top.addView(button("Guardar", link, () -> {
            save();
            finishFragment();
        }), dp(76), dp(48));
        root.addView(top, MATCH_PARENT, dp(52));
        LinearLayout label = line();
        label.addView(text("Vista previa", 13, muted, false), flex(36));
        undoButton = button("Deshacer", link, () -> {
            if (!undo.isEmpty()) {
                draft = undo.pop();
                update();
            }
        });
        label.addView(undoButton, dp(80), dp(38));
        root.addView(label, margins(16, 0, 0));
        preview = column();
        root.addView(preview, MATCH_PARENT, WRAP_CONTENT);
        sections = line();
        sections.setBackground(round(surface, 32));
        sections.setPadding(dp(4), dp(4), dp(4), dp(4));
        root.addView(sections, margins(13, 10, 6));
        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        content = column();
        content.setPadding(dp(14), 0, dp(14), dp(22));
        scroll.addView(content, MATCH_PARENT, WRAP_CONTENT);
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        update();
    }

    void remember() {
        if (undo.size() == 48) undo.removeLast();
        undo.push(new Bundle(draft));
        undoButton.setVisibility(View.VISIBLE);
    }

    void update() {
        if (root == null) return;
        undoButton.setVisibility(undo.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        sections.removeAllViews();
        String[] pages = pages();
        for (int i = 0; i < pages.length; i++) {
            final int index = i;
            TextView v = button(pages[i], i == section ? onAccent : muted, () -> {
                section = index;
                scroll.scrollTo(0, 0);
                update();
            });
            if (i == section) v.setBackground(round(accent, 25));
            v.setSelected(i == section);
            sections.addView(v, flex(37));
        }
        content.removeAllViews();
        group = null;
        fill();
        content.addView(button("Restablecer", ink, () -> {
            remember();
            draft = new Bundle(defaults);
            update();
        }), MATCH_PARENT, dp(50));
        refreshPreview();
    }

    void refreshPreview() {
        preview.removeAllViews();
        if (orderKey != null && !order().contains(selected)) selected = order().isEmpty() ? null : order().get(0);
        drawPreview();
    }

    LinearLayout line() {
        LinearLayout v = new LinearLayout(context);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    LinearLayout column() {
        LinearLayout v = line();
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.TOP);
        return v;
    }
    LinearLayout.LayoutParams flex(int height) {
        return new LinearLayout.LayoutParams(0, dp(height), 1);
    }
    LinearLayout.LayoutParams margins(int horizontal, int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        p.setMargins(dp(horizontal), dp(top), dp(horizontal), dp(bottom));
        return p;
    }
    GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }
    TextView text(CharSequence label, int size, int color, boolean bold) {
        TextView v = new TextView(context);
        v.setText(label);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        v.setTypeface(bold ? AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD) : AndroidUtilities.bold());
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }
    TextView button(String title, int color, Runnable action) {
        TextView v = text(title, 14, color, true);
        v.setGravity(Gravity.CENTER);
        v.setOnClickListener(x -> action.run());
        return v;
    }
    ImageView icon(int res, int color) {
        ImageView v = new ImageView(context);
        v.setImageResource(res);
        v.setColorFilter(color);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return v;
    }
    BackupImageView avatar(TLObject peer, int radius) {
        BackupImageView v = new BackupImageView(context);
        AvatarDrawable a = new AvatarDrawable();
        if (peer != null) a.setInfo(peer);
        v.setForUserOrChat(peer, a);
        v.setRoundRadius(dp(radius));
        return v;
    }
    void heading(String title) {
        group = null;
        content.addView(text(title, 17, ink, true), MATCH_PARENT, dp(46));
    }
    void hint(String label) {
        TextView t = text(label, 13, muted, false);
        t.setSingleLine(false);
        content.addView(t, margins(3, 3, 9));
    }
    LinearLayout row(String label) {
        if (group == null) {
            group = column();
            group.setBackground(round(surface, 20));
            group.setClipToOutline(true);
            content.addView(group, margins(0, 3, 8));
        } else {
            View divider = new View(context);
            divider.setBackgroundColor(ColorUtils.setAlphaComponent(ink, 22));
            LinearLayout.LayoutParams p = margins(14, 0, 0);
            p.height = 1;
            group.addView(divider, p);
        }
        LinearLayout r = line();
        r.setPadding(dp(14), 0, dp(12), 0);
        group.addView(r, MATCH_PARENT, dp(53));
        if (label != null) r.addView(text(label, 15, ink, false), flex(52));
        return r;
    }
    void select(String label, String key, String... options) {
        int value = Math.max(0, Math.min(number(key), options.length - 1));
        LinearLayout r = row(label);
        TextView v = text(options[value] + "  ⌄", 14, linkColor(accent,ink,surface), false);
        v.setMaxWidth(dp(147));
        r.addView(v);
        r.setOnClickListener(x -> menu(label, options, i -> {
            remember();
            draft.putInt(key, i);
            update();
        }));
    }
    interface Pick { void pick(int i); }
    void menu(String title, String[] choices, Pick listener) {
        AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
        b.setTitle(title);
        b.setItems(choices, (dialog, which) -> listener.pick(which));
        showDialog(b.create());
    }
    void toggle(String label, String key) {
        LinearLayout r = row(label);
        Switch sw = new Switch(context);
        sw.setChecked(flag(key));
        sw.setContentDescription(label);
        sw.setTrackTintList(android.content.res.ColorStateList.valueOf(flag(key) ? accent : muted));
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(flag(key) ? onAccent : ink));
        sw.setOnCheckedChangeListener((button, value) -> {
            remember();
            draft.putBoolean(key, value);
            update();
        });
        r.addView(sw);
        r.setOnClickListener(v -> sw.toggle());
    }
    void slider(String label, String key, int min, int max) {
        LinearLayout r = row(null);
        r.addView(text(label, 14, ink, false), flex(50));
        SeekBar seek = new SeekBar(context);
        seek.setContentDescription(label);
        seek.setMax(max - min);
        seek.setProgress(number(key) - min);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(accent));
        r.addView(seek, new LinearLayout.LayoutParams(0, dp(45), 1.12f));
        TextView t = text(number(key) + " dp", 13, muted, false);
        r.addView(t, dp(42), dp(44));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            boolean recorded;
            public void onStartTrackingTouch(SeekBar v) { recorded = false; }
            public void onStopTrackingTouch(SeekBar v) { recorded = false; }
            public void onProgressChanged(SeekBar v, int progress, boolean user) {
                if (!user) return;
                if (!recorded) remember();
                recorded = true;
                draft.putInt(key, min + progress);
                t.setText((min + progress) + " dp");
                refreshPreview();
            }
        });
    }
    void presets(String[] labels, String[] keys, int[][] values) {
        LinearLayout r = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % 3 == 0) {
                r = line();
                content.addView(r, margins(0, 0, 7));
            }
            final int index = i;
            boolean active = true;
            for (int j = 0; j < keys.length; j++) active &= number(keys[j]) == values[i][j];
            LinearLayout cell = column();
            cell.setGravity(Gravity.CENTER);
            GradientDrawable bg = round(surface, 16);
            if (active) bg.setStroke(dp(2), accent);
            cell.setBackground(bg);
            cell.setSelected(active);
            cell.setOnClickListener(v -> {
                remember();
                for (int j = 0; j < keys.length; j++) draft.putInt(keys[j], values[index][j]);
                update();
            });
            cell.addView(new Miniature(context, i), dp(76), dp(29));
            TextView caption = text(labels[i], 13, active ? linkColor(accent,ink,surface) : ink, active);
            caption.setGravity(Gravity.CENTER);
            cell.addView(caption, MATCH_PARENT, dp(25));
            LinearLayout.LayoutParams p = flex(72);
            if (i % 3 != 0) p.leftMargin = dp(6);
            r.addView(cell, p);
        }
    }
    private final class Miniature extends View {
        final int index;
        final android.graphics.Paint paint = new android.graphics.Paint(1);
        Miniature(Context c, int index) { super(c); this.index = index; }
        void rect(android.graphics.Canvas c, int x, int y, int w, int h, int color) {
            paint.setColor(color);
            c.drawRoundRect(dp(x),dp(y),dp(x+w),dp(y+h),dp(h/2),dp(h/2),paint);
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            if (orderKey == null) {
                boolean right = index == 0 || index == 4;
                int bg = LagramGraphite.backdrop();
                int h = index==3 ? 13 : 17;
                int y = (29-h)/2;
                if (index!=5) rect(c,0,6,16,16,bg);
                paint.setColor(ink);
                paint.setStrokeWidth(dp(1.5f));
                c.drawLine(dp(9),dp(11),dp(6),dp(14),paint);
                c.drawLine(dp(6),dp(14),dp(9),dp(17),paint);
                rect(c,18,y,right ? 38 : 46,h,bg);
                int tx = right ? 25 : index==2 ? 21 : 36;
                rect(c,tx,10,23,3,ink);
                rect(c,tx+(right || index==5 ? 4 : 0),16,15,2,accent);
                int avatar = right ? 16 : index==3 ? 10 : 13;
                rect(c,right ? 59 : index==2 ? 49 : 20,(29-avatar)/2,avatar,avatar,accent);
                if (!right) {
                    if (index!=5) rect(c,66,6,10,16,bg);
                    for(int dot=9;dot<=17;dot+=4) rect(c,70,dot,2,2,ink);
                }
            } else {
                int width = index == 1 ? 30 : index == 3 ? 14 : 23;
                rect(c,2,6,width,16,accent);
                rect(c,width+6,6,15,16,muted);
                rect(c,width+25,6,15,16,muted);
                if (index!=2 && index!=4) rect(c,6,13,width-8,2,onAccent);
                if (index==2 || index==4) rect(c,10,10,7,7,onAccent);
            }
        }
    }

    void changeOrder(ArrayList<String> next) {
        remember();
        draft.putString(orderKey, TextUtils.join(",", next));
        update();
    }

    void orderRows(String required) {
        ArrayList<String> list = order();
        heading("Visibles");
        hint("Arrastra el tirador o toca el nombre para elegir una posición.");
        for (String id : list) {
            int index = ids.indexOf(id);
            LinearLayout r = row(null);
            r.addView(icon(icons.get(index), accent), dp(23), dp(23));
            TextView name = text("  " + names.get(index), 15, ink, false);
            r.addView(name, flex(52));
            name.setOnClickListener(v -> {
                String[] positions = new String[list.size()];
                for (int i=0; i<list.size(); i++) positions[i] = (i+1) + " · " + names.get(ids.indexOf(list.get(i)));
                menu(names.get(index), positions, i -> {
                    list.remove(id);
                    list.add(i, id);
                    changeOrder(list);
                });
            });
            if (list.size()>1 && !id.equals(required)) {
                r.addView(button("−", accent, () -> {
                    list.remove(id);
                    changeOrder(list);
                }), dp(44), dp(48));
            }
            View handle = icon(R.drawable.msg_reorder, muted);
            handle.setPadding(dp(9),dp(9),dp(9),dp(9));
            handle.setContentDescription("Mover " + names.get(index));
            r.addView(handle,dp(44),dp(44));
            handle.setOnTouchListener(new View.OnTouchListener() {
                float y;
                public boolean onTouch(View v, MotionEvent e) {
                    switch(e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            y = e.getRawY();
                            r.setElevation(dp(4));
                            r.setBackground(round(surface, 18));
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                            break;
                        case MotionEvent.ACTION_MOVE:
                            r.setTranslationY(e.getRawY()-y);
                            break;
                        case MotionEvent.ACTION_UP:
                            int from = list.indexOf(id);
                            int to = Math.max(0, Math.min(list.size()-1, from + Math.round((e.getRawY()-y)/r.getHeight())));
                            list.add(to,list.remove(from));
                            changeOrder(list);
                            break;
                        case MotionEvent.ACTION_CANCEL: update(); break;
                    }
                    return true;
                }
            });
        }
        if (ids.size()>list.size()) heading("Disponibles");
        for (String id : ids) if (!list.contains(id)) {
            LinearLayout r = row(names.get(ids.indexOf(id)));
            r.addView(text("＋", 22, accent, false));
            r.setOnClickListener(v -> {
                list.add(id);
                selected = id;
                changeOrder(list);
            });
        }
    }

    int unread(String id) {
        if ("chats".equals(id) || "0".equals(id))
            return org.telegram.messenger.MessagesStorage.getInstance(currentAccount).getMainUnreadCount();
        for (org.telegram.messenger.MessagesController.DialogFilter f : getMessagesController().getDialogFilters())
            if (CarbonFolders.key(f).equals(id)) return f.unreadCount;
        return 0;
    }

    void strip(boolean dock) {
        HorizontalScrollView host = new HorizontalScrollView(context);
        host.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = line();
        int gap = dp(number(dock ? "mainTabsItemGapDp" : "carbonFolderGap"));
        boolean vertical = !dock && number("folderTabsStyle")==3;
        int height = vertical ? number("carbonFolderIcon")+number("carbonFolderText")+16 : dock ? number("carbonTabHeight") : flag("folderTabsCompact") ? 32 : 40;
        if (dock && number("carbonDockShape")!=2) bar.setBackground(round(surface, number("carbonDockShape")==1 ? 17 : 50));
        bar.setPadding(dp(5),dp(5),dp(5),dp(5));
        host.addView(bar);
        preview.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout stage = line();
        stage.setGravity(Gravity.CENTER);
        preview.addView(stage, margins(8,0,dock ? number("mainTabsBottomMarginDp")-8 : 0));
        boolean orb = dock && flag("mainTabsSearchOrb");
        ImageView search = icon(R.drawable.msg_search, ink);
        search.setBackground(round(surface,30));
        search.setPadding(dp(10),dp(10),dp(10),dp(10));
        if (orb && flag("mainTabsSearchOrbLeft")) stage.addView(search,dp(44),dp(44));
        stage.addView(host,new LinearLayout.LayoutParams(0,dp(height+10),1));
        host.setFillViewport(dock || flag("folderTabsCentered"));
        bar.setGravity(dock || flag("folderTabsCentered") ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        if (orb && !flag("mainTabsSearchOrbLeft")) stage.addView(search,dp(44),dp(44));
        for (String id : order()) {
            int i = ids.indexOf(id);
            boolean active = id.equals(selected);
            int style = number(dock ? "mainTabsLabelMode" : "folderTabsStyle");
            int mode = number(dock ? "mainTabsPillStyle" : "folderTabsIndicator");
            boolean solid = dock ? mode!=2 && mode!=4 : mode<=1;
            int color = active ? solid ? onAccent : accent : ink;
            LinearLayout chip = line();
            chip.setGravity(Gravity.CENTER);
            if (vertical || dock && style==1) chip.setOrientation(LinearLayout.VERTICAL);
            int padding = dp(dock ? new int[]{10,6,15}[number("mainTabsWidthMode")] : new int[]{11,17,7}[number("folderTabsPillLength")]);
            chip.setPadding(padding,0,padding,0);
            GradientDrawable bg = round(active && solid ? accent : surface,
                    dock && number("carbonDockShape")==1 ? 13 : !dock && number("folderTabsPillShape")==2 ? 10 : 40);
            if (dock && !active && number("carbonDockShape")!=2) bg.setColor(0);
            if (active && mode==(dock ? 2 : 4)) bg.setStroke(dp(2),accent);
            if (!dock && mode!=1 && mode!=4) bg.setColor(0);
            chip.setBackground(bg);
            int size = dp(number(dock ? "carbonTabIcon" : "carbonFolderIcon"));
            boolean image = dock || style!=2;
            if (image) {
                View glyph = dock && ("profile".equals(id) && flag("carbonProfilePhoto") || ("settings".equals(id) && flag("mainTabsSettingsAvatar")))
                        ? avatar(getUserConfig().getCurrentUser(),30) : icon(icons.get(i), color);
                chip.addView(glyph,size,size);
            }
            if (dock ? style==1 || active && style==0 : style!=1)
                chip.addView(text((image ? " " : "") + names.get(i),dock ? 12 : number("carbonFolderText"),color,true));
            int count = unread(id);
            if (count>0 && chip.getOrientation()==LinearLayout.HORIZONTAL && (dock ? id.equals("chats") && flag("mainTabsShowBadge") : number("folderTabsCounter")!=3)) {
                String badge = !dock && number("folderTabsCounter")==2 ? "•" :
                        count>99 && flag("folderTabsAbbreviateCount") ? "99+" : Integer.toString(count);
                chip.addView(text("  "+badge,11,color,true));
            }
            if (active && !dock && (mode==2 || mode==5)) {
                int markHeight = dp(mode==2 ? 3 : 4);
                android.graphics.drawable.GradientDrawable indicator = round(accent,4);
                chip.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
                    int w = mode==2 ? v.getWidth()-dp(12) : dp(4);
                    int x = (v.getWidth()-w)/2;
                    indicator.setBounds(x,v.getHeight()-markHeight,x+w,v.getHeight());
                });
                chip.getOverlay().add(indicator);
            }
            chip.setContentDescription(names.get(i));
            chip.setOnClickListener(v -> { selected = id; refreshPreview(); });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP_CONTENT,dp(height));
            if (bar.getChildCount()>0) params.leftMargin=gap;
            bar.addView(chip,params);
            if (active) host.post(() -> host.scrollTo(chip.getLeft()-(host.getWidth()-chip.getWidth())/2,0));
        }
    }
}
