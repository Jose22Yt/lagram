package org.telegram.ui.Components;

import android.os.*;
import android.view.*;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=35, shadows={LagramTapTest.App.class, LagramTapTest.Display.class,
        LagramTapTest.Colors.class, LagramTapTest.Bind.class})
public class LagramTapTest {
    @Implements(value=ApplicationLoader.class, isInAndroidSdk=false)
    public static class App { @Implementation protected static void __staticInitializer__() {} }
    @Implements(value=AndroidUtilities.class, isInAndroidSdk=false)
    public static class Display { @Implementation protected static void __staticInitializer__() {} }
    @Implements(value=Theme.class, isInAndroidSdk=false)
    public static class Colors { @Implementation protected static void __staticInitializer__() {} }
    @Implements(value=ThemeBind.class, isInAndroidSdk=false)
    public static class Bind {
        @Implementation protected static void listGlowColor(RecyclerView v, int key, Theme.ResourcesProvider p) {}
        @Implementation protected static void listSelectorColor(RecyclerListView v, int key, Theme.ResourcesProvider p) {}
    }

    private RecyclerListView list;
    private int clicks, doubles;
    private static class Rows extends RecyclerListView.SelectionAdapter {
        Rows() { setHasStableIds(true); }
        @Override public long getItemId(int p) { return p + 10; }
        @Override public int getItemCount() { return 3; }
        @Override public boolean isEnabled(RecyclerView.ViewHolder h) { return true; }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup group, int type) {
            View row = new View(group.getContext());
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, 100));
            return new RecyclerListView.Holder(row);
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder h, int p) {}
    }

    @Before public void setup() {
        ApplicationLoader.applicationContext = RuntimeEnvironment.getApplication();
        ApplicationLoader.applicationHandler = new Handler(Looper.getMainLooper());
        AndroidUtilities.density = 1;
        list = new RecyclerListView(ApplicationLoader.applicationContext);
        list.setLayoutManager(new LinearLayoutManager(list.getContext()));
        list.setAdapter(new Rows());
        list.setOnItemClickListener((v, p) -> clicks++);
        int size = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY);
        list.measure(size, size);
        list.layout(0, 0, 300, 300);
    }

    private void tap() {
        long now = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(now, now + action, action, 40, 40, 0);
            list.dispatchTouchEvent(event);
            event.recycle();
        }
    }
    private void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }
    @Test public void instantClickDeliveredOnce() {
        list.setInstantClick(true);
        tap();
        assertEquals(1, clicks);
        idle(500);
        assertEquals(1, clicks);
    }
    @Test public void cancelDropsAllPendingClicks() {
        tap();
        idle(10);
        tap();
        list.cancelClickRunnables(true);
        idle(500);
        assertEquals(0, clicks);
        assertFalse(list.getChildAt(0).isPressed());
    }
    @Test public void adapterReplacementDropsOldClick() {
        tap();
        list.setAdapter(new Rows());
        idle(500);
        assertEquals(0, clicks);
    }
    @Test public void replacementAtSamePositionCannotReceivePendingTap() {
        long[] first = {10};
        Rows rows = new Rows() {
            @Override public long getItemId(int p) { return p == 0 ? first[0] : super.getItemId(p); }
        };
        list.setAdapter(rows);
        int size = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY);
        list.measure(size, size);
        list.layout(0, 0, 300, 300);
        tap();
        first[0] = 42;
        rows.notifyItemChanged(0);
        idle(500);
        assertEquals(0, clicks);
    }
    @Test public void delayedClickDeliveredOnce() {
        tap();
        idle(500);
        assertEquals(1, clicks);
    }
    @Test public void cancelledGestureDoesNotClick() {
        long now = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL}) {
            MotionEvent event = MotionEvent.obtain(now, now + action, action, 40, 40, 0);
            list.dispatchTouchEvent(event);
            event.recycle();
        }
        idle(500);
        assertEquals(0, clicks);
        assertFalse(list.getChildAt(0).isPressed());
    }
    @Test public void dragDoesNotClickAndNextTapWorks() {
        android.widget.FrameLayout parent = new android.widget.FrameLayout(list.getContext());
        parent.addView(list);
        list.setInstantClick(true);
        list.setAdapter(new Rows() {
            @Override public int getItemCount() { return 30; }
        });
        int size = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY);
        list.measure(size, size);
        list.layout(0, 0, 300, 300);
        long down = SystemClock.uptimeMillis();
        int[] actions = {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP};
        for (int i = 0; i < actions.length; i++) {
            MotionEvent event = MotionEvent.obtain(down, down + i * 50L, actions[i],
                    40, Math.max(40, 240 - i * 100), 0);
            list.dispatchTouchEvent(event);
            event.recycle();
        }
        list.stopScroll();
        idle(500);
        assertTrue(list.canScrollVertically(-1));
        assertEquals(0, clicks);
        tap();
        idle(500);
        assertEquals(1, clicks);
    }

    @Test public void singleTapStillWorksWithDoubleTapEnabled() {
        enableDoubleTap();
        tap();
        idle(600);
        assertEquals(1, clicks);
        assertEquals(0, doubles);
    }
    private void enableDoubleTap() {
        list.setOnItemClickListener((RecyclerListView.OnItemClickListener) null);
        list.setOnItemClickListener(new RecyclerListView.OnItemClickListenerExtended() {
            @Override public boolean hasDoubleTap(View v, int p) { return true; }
            @Override public void onItemClick(View v, int p, float x, float y) { clicks++; }
            @Override public void onDoubleTap(View v, int p, float x, float y) { doubles++; }
        });
    }
    @Test public void doubleTapDoesNotNeedALongPressListener() {
        enableDoubleTap();
        tap();
        idle(80);
        tap();
        idle(500);
        assertEquals(1, doubles);
        assertEquals(0, clicks);
    }
}
