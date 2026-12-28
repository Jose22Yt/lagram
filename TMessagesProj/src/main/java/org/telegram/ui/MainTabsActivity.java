package org.telegram.ui;

import org.telegram.ui.lagram.LagramGraphite;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.Components.Premium.LimitReachedBottomSheet.TYPE_ACCOUNTS;

import org.telegram.messenger.FileLog;
import android.animation.Animator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ShapeDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextPaint;
import android.text.style.ReplacementSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.math.MathUtils;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.EdgeToEdgeSupportMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.FolderDrawable;
import org.telegram.ui.Components.HintsController;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Premium.LimitReachedBottomSheet;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.BlurredBackgroundWithFadeDrawable;
import org.telegram.ui.Components.blur3.RenderNodeWithHash;
import org.telegram.ui.Components.blur3.capture.IBlur3Hash;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.Components.glass.GlassTabView;
import org.telegram.ui.Stories.recorder.HintView2;
import org.telegram.ui.Wallet.WalletActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Collections;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

public class MainTabsActivity extends ViewPagerActivity implements NotificationCenter.NotificationCenterDelegate, FactorAnimator.Target {

    public static final int TABS_COUNT = 4;
    private static final int MAX_TABS_COUNT = 5;
    /**
     * The first two pages follow the news_feed app config: News, Chats when it lets this user have News; Chats, Contacts
     * when it doesn't. The app starts at Chats either way ({@link #getStartPosition}).
     */
    private int positionChats() {
        return newsTabShown ? 1 : 0;
    }
    private int positionNewsOrContacts() {
        return newsTabShown ? 0 : 1;
    }
    /** Settings, or Calls when the user asked for that tab; with News there is no Calls tab. */
    private static final int POSITION_CALLS_OR_SETTINGS = 2;
    private static final int POSITION_MUSIC = 3;
    private int positionMusic() {
        return musicTabShown ? POSITION_MUSIC : -1;
    }
    private int positionProfile() {
        return musicTabShown ? 4 : 3;
    }

    private static final int INDEX_CHATS = 0;
    private static final int INDEX_NEWS = 1;
    private static final int INDEX_CONTACTS = 2;
    private static final int INDEX_SETTINGS = 3;
    private static final int INDEX_CALLS = 4;
    private static final int INDEX_PROFILE = 5;
    private static final int INDEX_MUSIC = 6;

    private GlassTabView savedTabView;
    private GlassTabView lagramTabView;

    /** The tabs left to right: News before Chats, Contacts after it (only one of the two is shown). */
    private static final int[] TABS_ORDER = {INDEX_NEWS, INDEX_CHATS, INDEX_CONTACTS, INDEX_SETTINGS, INDEX_CALLS, INDEX_MUSIC, INDEX_PROFILE};

    private boolean isTabMappedToPager(int index, int position) {
        switch (index) {
            case INDEX_CHATS: return position == positionChats();
            case INDEX_NEWS: return newsTabShown && position == positionNewsOrContacts();
            case INDEX_CONTACTS: return !newsTabShown && position == positionNewsOrContacts();
            case INDEX_CALLS: return callsTabShown && position == POSITION_CALLS_OR_SETTINGS;
            case INDEX_SETTINGS: return !callsTabShown && position == POSITION_CALLS_OR_SETTINGS;
            case INDEX_MUSIC: return musicTabShown && position == POSITION_MUSIC;
            case INDEX_PROFILE: return position == positionProfile();
            default: return false;
        }
    }

    private int indexToPosition(int index) {
        switch (index) {
            case INDEX_CHATS: return positionChats();
            case INDEX_NEWS:
            case INDEX_CONTACTS: return positionNewsOrContacts();
            case INDEX_SETTINGS:
            case INDEX_CALLS: return POSITION_CALLS_OR_SETTINGS;
            case INDEX_MUSIC: return positionMusic();
            default: return positionProfile();
        }
    }

    /**
     * What the first two pages and the page at {@link #POSITION_CALLS_OR_SETTINGS} are now. Known from the constructor on:
     * {@link #prepareDialogsActivity} places Chats before the fragment is created.
     */
    private boolean newsTabShown, callsTabShown, musicTabShown;
    /** A News change came while the pager moved: it is applied at the scroll's end. */
    private boolean optionalTabsPending;
    /** Pages of a kind that is no longer theirs: each is dropped once the pager rests on another page, see {@link #checkReplacedFragments}. */
    private final boolean[] replaceFragmentAtPosition = new boolean[MAX_TABS_COUNT];

    private static final int ANIMATOR_ID_TABS_VISIBLE = 0;
    private final BoolAnimator animatorTabsVisible = new BoolAnimator(ANIMATOR_ID_TABS_VISIBLE,
        this, CubicBezierInterpolator.EASE_OUT_QUINT, 380, true);


    private IUpdateLayout updateLayout;

    private UpdateLayoutWrapper updateLayoutWrapper;
    private FrameLayout tabsViewWrapper;
    private ViewGroup tabsDockRow;
    private MainTabsLayout tabsView;
    private BlurredBackgroundDrawable tabsViewBackground;
    private FrameLayout searchOrbButton;
    private android.widget.ImageView searchOrbIcon;
    private BlurredBackgroundDrawable searchOrbGlassBackground;
    private android.graphics.drawable.Drawable searchOrbSolidBackground;
    private int lastSearchOrbBgColor;
    private int lastSearchOrbStrokeColor;
    private int lastSearchOrbIconColor;
    private boolean lastSearchOrbDark;
    private View fadeView;

    public MainTabsActivity() {
        super();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            iBlur3SourceTabGlass = createTabSource(false);
            iBlur3SourceTabFrosted = createTabSource(true);
        } else {
            iBlur3SourceTabGlass = null;
            iBlur3SourceTabFrosted = null;
        }

        iBlur3SourceColor = new GlassSourceColor();

        // the pages are made by these two, and checkOptionalTabs() keeps them, the tabs and the pages together
        newsTabShown = getMessagesController().newsFeedAllowed();
        callsTabShown = getMessagesController().callsTabShown();
        org.telegram.messenger.LagramConfig.ensureLoaded();
        musicTabShown = org.telegram.messenger.LagramConfig.mainTabsShowMusic;

        Bulletin.Delegate delegate = new Bulletin.Delegate() {
            @Override
            public int getBottomOffset(int tag) {
                return navigationBarHeight + dp(DialogsActivity.MAIN_TABS_HEIGHT + DialogsActivity.MAIN_TABS_MARGIN);
            }
        };

        Bulletin.addDelegate(this, delegate);
        Bulletin.addDelegate(contentView, delegate);
    }

    /** The pages under the tabs: an intermediate node over one or two of them, their glass or their frosted glass. */
    @RequiresApi(api = Build.VERSION_CODES.S)
    private GlassSourceRenderNode createTabSource(boolean frosted) {
        final GlassSourceRenderNode source = new GlassSourceRenderNode(null);
        source.setupRenderer(new RenderNodeWithHash.Renderer() {
            @Override
            public void renderNodeCalculateHash(IBlur3Hash hash) {
                hash.add(getThemedColor(Theme.key_windowBackgroundWhite));
                hash.add(SharedConfig.chatBlurEnabled());

                for (int a = 0, N = fragmentsArr.size(); a < N; a++) {
                    final FragmentState state = fragmentsArr.valueAt(a);
                    final BaseFragment fragment = state.fragment;
                    if (fragment.fragmentView == null) {
                        continue;
                    }
                    if (!ViewPositionWatcher.computeRectInParent(fragment.fragmentView, contentView, fragmentPosition)) {
                        continue;
                    }
                    if (fragmentPosition.right <= 0 || fragmentPosition.left >= fragmentView.getMeasuredWidth()) {
                        continue;
                    }

                    if (fragment instanceof TabFragmentDelegate) {
                        TabFragmentDelegate delegate = (TabFragmentDelegate) fragment;
                        final GlassSourceRenderNode pageSource = frosted ? delegate.getFrostedGlassSource() : delegate.getGlassSource();
                        if (pageSource != null) {
                            hash.addF(fragmentPosition.left);
                            hash.addF(fragmentPosition.top);
                            hash.add(fragment.getClassGuid());
                            hash.add(pageSource.getReusableStructureVersion());
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                final org.telegram.utils.glass.GlassCaptureSourceCanvas.Source cs = pageSource.getReusableCanvasSource();
                                if (cs != null) {
                                    hash.add(cs.getChildNodeLayoutVersion());
                                } else if (pageSource.isReusableNoiseSuppressorSource()) {
                                    hash.add(pageSource.getNoiseSuppressorReuseVersion());
                                }
                            }
                        }
                    }
                }
            }

            @Override
            public void renderNodeUpdateDisplayList(Canvas canvas) {
                final int width = fragmentView.getMeasuredWidth();
                final int height = fragmentView.getMeasuredHeight();

                canvas.drawColor(getThemedColor(Theme.key_windowBackgroundWhite));

                for (int a = 0, N = fragmentsArr.size(); a < N; a++) {
                    final FragmentState state = fragmentsArr.valueAt(a);
                    final BaseFragment fragment = state.fragment;
                    if (fragment.fragmentView == null) {
                        continue;
                    }
                    if (!ViewPositionWatcher.computeRectInParent(fragment.fragmentView, contentView, fragmentPosition)) {
                        continue;
                    }
                    if (fragmentPosition.right <= 0 || fragmentPosition.left >= fragmentView.getMeasuredWidth()) {
                        continue;
                    }

                    if (fragment instanceof TabFragmentDelegate) {
                        TabFragmentDelegate delegate = (TabFragmentDelegate) fragment;
                        final GlassSourceRenderNode pageSource = frosted ? delegate.getFrostedGlassSource() : delegate.getGlassSource();
                        if (pageSource != null) {
                            canvas.save();
                            canvas.translate(fragmentPosition.left, fragmentPosition.top);
                            if (!frosted && org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
                                pageSource.drawReference(canvas, 0, 0, width, height);
                            } else {
                                pageSource.draw(canvas, 0, 0, width, height);
                            }
                            canvas.restore();
                        }
                    }
                }
            }
        });
        return source;
    }

    @Override
    protected FrameLayout createContentView(Context context) {
        return new FrameLayout(context) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                checkUi_tabsPosition();
                checkUi_fadeView();
                blur3_updateFragmentsGlass();
            }

            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                final int color = getEstBackgroundColor();
                if (insetLeft != 0) {
                    canvas.drawRect(0, 0, insetLeft, getHeight(), Theme.fillingPaint(color));
                }
                if (insetRight != 0) {
                    canvas.drawRect(getWidth() - insetRight, 0, getWidth(), getHeight(), Theme.fillingPaint(color));
                }

                super.dispatchDraw(canvas);
                blur3_invalidateBlur();
                blur3_updateFadeColors();
            }
        };
    }

    private int getEstBackgroundColor() {
        return ColorUtils.blendARGB(
                getThemedColor(Theme.key_windowBackgroundGray),
                getThemedColor(Theme.key_windowBackgroundWhite),
                viewPager != null ? viewPager.getPositionVisibility(positionChats()) : 1);
    }

    /** The fade over the content behind the tabs; a menu's item lifted out of the content passes under it too. */
    private static class FadeView extends View implements ItemOptions.ScrimOverlay {
        FadeView(Context context) {
            super(context);
        }
    }

    private boolean tabletLayout;
    public void updateLayout() {
//        if (tabletLayout == AndroidUtilities.isTablet()) return;
//        tabletLayout = AndroidUtilities.isTablet();
//
//        final boolean isUpdateLayoutVisible = updateLayoutWrapper.isUpdateLayoutVisible();
//        final int updateLayoutHeight = isUpdateLayoutVisible ? dp(UpdateLayoutWrapper.HEIGHT) : 0;
//        int bottomMargin = isUpdateLayoutVisible ? (navigationBarHeight + updateLayoutHeight) : 0;
//        if (tabletLayout) {
//            bottomMargin = Math.max(bottomMargin, navigationBarHeight + dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS));
//        }
//        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL);
//        if (tabletLayout) {
//            lp.leftMargin = dp(6);
//            lp.rightMargin = dp(6);
//            lp.topMargin = dp(6);
//        }
//        lp.bottomMargin = bottomMargin;
//
//        viewPager.setLayoutParams(lp);
//        viewPager.setTabletLayout(tabletLayout);
//        checkUi_fadeView();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateLayout();
    }

    private int lastResumeGlassGen = Integer.MIN_VALUE;
    private int lastResumeTuningVer = Integer.MIN_VALUE;
    private int lastResumeThemeSig = Integer.MIN_VALUE;

    private int computeResumeThemeSig() {
        return (Theme.isCurrentThemeDark() ? 1 : 0)
                ^ (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() ? 0x10000 : 0)
                ^ (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle() ? 0x20000 : 0)
                ^ (Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider) * 31)
                ^ (Theme.getColor(Theme.key_featuredStickers_addButton, resourceProvider) * 131);
    }

    @Override
    public void onResume() {
        super.onResume();
        final int glassGen = GlassEngine.getGlassSettingsGenerationId();
        final int tuningVer = org.telegram.messenger.LagramConfig.liquidGlassTuningVersion;
        final int themeSig = computeResumeThemeSig();
        final boolean glassOrThemeChanged = (lastResumeGlassGen != glassGen)
                || (lastResumeTuningVer != tuningVer)
                || (lastResumeThemeSig != themeSig);
        if (glassOrThemeChanged) {
            lastResumeGlassGen = glassGen;
            lastResumeTuningVer = tuningVer;
            lastResumeThemeSig = themeSig;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && iBlur3SourceTabGlass != null) {
                iBlur3SourceTabGlass.invalidateRenderer();
                if (iBlur3SourceTabFrosted != null) {
                    iBlur3SourceTabFrosted.invalidateRenderer();
                }
            }
            if (tabsViewBackground != null) {
                tabsViewBackground.invalidateDisplayList();
            }
            blur3_updateColors();
        } else if (wasPaused && GlassEngine.getCurrentGlassSettings().isBlurEnabled && tabsViewBackground != null) {
            tabsViewBackground.invalidateDisplayList();
        }
        wasPaused = false;
        checkOptionalTabs();
        checkReplacedFragments(false);
        applyLagramBottomBarConfig(true);
        checkContactsTabBadge();
        checkUnreadCount(true);
        checkUi_fadeView();

        showAccountChangeHint();
    }

    private void checkContactsTabBadge() {
        if (tabsView == null || tabs[INDEX_CONTACTS] == null) {
            return;
        }
        org.telegram.messenger.LagramConfig.ensureLoaded();
        if (newsTabShown || !org.telegram.messenger.LagramConfig.mainTabsShowBadge) {
            tabs[INDEX_CONTACTS].setCounter(null, true, false);
            return;
        }
        final boolean hasPermission = ContactsController.hasContactsPermission();
        final android.content.SharedPreferences notifPrefs = MessagesController.getGlobalNotificationsSettings();
        if (hasPermission) {
            if (!notifPrefs.getBoolean("askAboutContacts2", false)) {
                notifPrefs.edit().putBoolean("askAboutContacts2", true).apply();
            }
        }
        if (UserConfig.getInstance(currentAccount).syncContacts && !hasPermission && notifPrefs.getBoolean("askAboutContacts2", true)) {
            tabs[INDEX_CONTACTS].setCounter("!", true, true);
        } else {
            tabs[INDEX_CONTACTS].setCounter(null, true, true);
        }
    }

    private boolean wasPaused;

    @Override
    public void onPause() {
        super.onPause();
        wasPaused = true;
        if (accountSwitchHint != null) {
            accountSwitchHint.hide();
        }
    }

    @Override
    public View createView(Context context) {
        super.createView(context);
        tabletLayout = false;

        tabsView = new MainTabsLayout(context, resourceProvider);
        lastAppliedBottomBarHash = Integer.MIN_VALUE;
        tabsView.setClipChildren(false);
        tabsView.setPadding(dp(DialogsActivity.MAIN_TABS_MARGIN + 4), dp(DialogsActivity.MAIN_TABS_MARGIN + 4), dp(DialogsActivity.MAIN_TABS_MARGIN + 4), dp(DialogsActivity.MAIN_TABS_MARGIN + 4));
        tabsView.setMaxWidth(dp(328 + DialogsActivity.MAIN_TABS_MARGIN * 2));

        tabs = new GlassTabView[INDEX_MUSIC + 1];
        tabs[INDEX_CHATS] = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.CHATS, R.string.MainTabsChats);
        tabs[INDEX_NEWS] = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.NEWS, R.string.NewsTitle);
        tabs[INDEX_CONTACTS] = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.CONTACTS, R.string.MainTabsContacts);
        tabs[INDEX_SETTINGS] = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.SETTINGS, R.string.Settings);
        tabs[INDEX_CALLS] = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.CALLS, R.string.MainTabsCalls);
        tabs[INDEX_PROFILE] = GlassTabView.createAvatar(context, resourceProvider, currentAccount, R.string.MainTabsProfile);
        tabs[INDEX_MUSIC] = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.MUSIC, R.string.LagramTabMusic);
        tabs[INDEX_CHATS].setOnLongClickListener(this::openFoldersSelector);
        tabs[INDEX_NEWS].setOnLongClickListener(this::openNewsSettings);
        tabs[INDEX_CONTACTS].setOnLongClickListener(this::openContactsSelector);
        tabs[INDEX_CALLS].setOnLongClickListener(this::openCallsSelector);
        tabs[INDEX_PROFILE].setOnLongClickListener(this::openAccountSelector);

        tabsView.addTabToIgnoreClick(tabs[INDEX_CHATS]);
        tabsView.addTabToIgnoreClick(tabs[INDEX_NEWS]);
        tabsView.addTabToIgnoreClick(tabs[INDEX_CONTACTS]);
        tabsView.addTabToIgnoreClick(tabs[INDEX_SETTINGS]);
        tabsView.addTabToIgnoreClick(tabs[INDEX_CALLS]);
        tabsView.addTabToIgnoreClick(tabs[INDEX_PROFILE]);
        tabsView.addTabToIgnoreClick(tabs[INDEX_MUSIC]);
        // Keep long presses on the child views. Only pager destinations accept a swipe.
        tabsView.setDragFilter(tab -> {
            if (viewPager == null || viewPager.isManualScrolling() || viewPager.isTouch()) return false;
            for (int i : TABS_ORDER) {
                if (tabs[i] == tab) {
                    int page = indexToPosition(i);
                    return page >= 0 && isTabMappedToPager(i, page);
                }
            }
            return false;
        });

        for (final int index : TABS_ORDER) {
            final GlassTabView view = tabs[index];

            final int tabIndex = index;
            tabs[index].setOnClickListener(v -> {
                if (viewPager.isManualScrolling() || viewPager.isTouch()) {
                    return;
                }

                if (tabIndex == INDEX_CONTACTS && newsTabShown) {
                    presentFragment(new ContactsActivity(null));
                    return;
                }
                if (tabIndex == INDEX_CALLS && !callsTabShown) {
                    Bundle args = new Bundle();
                    args.putBoolean("needFinishFragment", false);
                    presentFragment(new CallLogActivity(args));
                    return;
                }
                if (tabIndex == INDEX_SETTINGS && callsTabShown) {
                    presentFragment(new SettingsActivity());
                    return;
                }
                final int position = indexToPosition(index); // News moves Chats: the position is the one now
                if (position < 0) {
                    return;
                }

                if (viewPager.getCurrentPosition() == position) {
                    final BaseFragment fragment = getCurrentVisibleFragment();
                    if (fragment instanceof MainTabsActivity.TabFragmentDelegate) {
                        ((MainTabsActivity.TabFragmentDelegate) fragment).onParentScrollToTop();
                    }
                    return;
                }

                selectTab(position, true);
                viewPager.scrollToPosition(position);
            });

        }
        savedTabView = null;
        lagramTabView = null;

        applyLagramBottomBarConfig(false);

        selectTab(viewPager.getCurrentPosition(), false);

        iBlur3SourceColor.setColor(getThemedColor(Theme.key_windowBackgroundWhite));

        final ViewPositionWatcher viewPositionWatcher = new ViewPositionWatcher(contentView);

        BlurredBackgroundDrawableViewFactory iBlur3FactoryGlass = new BlurredBackgroundDrawableViewFactory(
            iBlur3SourceTabGlass != null ? iBlur3SourceTabGlass : iBlur3SourceColor,
            iBlur3SourceTabFrosted != null ? iBlur3SourceTabFrosted : iBlur3SourceColor,
            iBlur3SourceColor);
        iBlur3FactoryGlass.setSourceRootView(viewPositionWatcher, contentView);
        iBlur3FactoryGlass.setLiquidGlassEffectAllowed(true);

        tabsViewBackground = iBlur3FactoryGlass.create(tabsView, BlurredBackgroundProviderImpl.mainTabs(resourceProvider));
        tabsViewBackground.setReferencePanel();
        tabsViewBackground.setRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
        tabsViewBackground.setPadding(dp(DialogsActivity.MAIN_TABS_MARGIN - 0.334f));
        tabsViewBackground.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, resourceProvider);
        updateTabsBarBackground();

        BlurredBackgroundDrawableViewFactory iBlur3FactoryFade = new BlurredBackgroundDrawableViewFactory(iBlur3SourceColor);
        iBlur3FactoryFade.setSourceRootView(viewPositionWatcher, contentView);

        fadeView = new FadeView(context);
        BlurredBackgroundWithFadeDrawable fadeDrawable = new BlurredBackgroundWithFadeDrawable(iBlur3FactoryFade.create(fadeView, null));
        fadeDrawable.setFadeHeight(dp(60), true);
        fadeView.setBackground(fadeDrawable);

        contentView.addView(fadeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.BOTTOM));

        searchOrbButton = new FrameLayout(context);
        searchOrbButton.setContentDescription(LocaleController.getString(R.string.Search));
        searchOrbButton.setClickable(true);
        searchOrbButton.setFocusable(true);
        searchOrbButton.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        searchOrbButton.setClipToOutline(true);
        searchOrbIcon = new android.widget.ImageView(context);
        searchOrbIcon.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        searchOrbIcon.setImageResource(R.drawable.outline_header_search);
        searchOrbButton.addView(searchOrbIcon, LayoutHelper.createFrame(24, 24, Gravity.CENTER));
        searchOrbButton.setOnTouchListener((v, event) -> {
            final int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.animateTabPress(v, true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.animateTabPress(v, false);
            }
            return false;
        });
        searchOrbButton.setOnClickListener(v -> {
            if (viewPager == null) {
                return;
            }
            if (dialogsActivity == null) {
                prepareDialogsActivity(null);
            }
            if (viewPager.getCurrentPosition() != positionChats()) {
                selectTab(positionChats(), true);
                viewPager.scrollToPosition(positionChats());
                AndroidUtilities.runOnUIThread(() -> {
                    if (dialogsActivity != null && !isFinished) {
                        dialogsActivity.openLagramSearchFromBottomOrb();
                    }
                }, 120);
            } else if (dialogsActivity != null) {
                dialogsActivity.openLagramSearchFromBottomOrb();
            }
        });
        searchOrbGlassBackground = iBlur3FactoryGlass.create(searchOrbButton, BlurredBackgroundProviderImpl.mainTabs(resourceProvider));
        searchOrbGlassBackground.setReferencePanel();
        searchOrbGlassBackground.setRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
        searchOrbGlassBackground.setPadding(0);
        searchOrbGlassBackground.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, resourceProvider);

        tabsDockRow = new ViewGroup(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                final int parentW = MeasureSpec.getSize(widthMeasureSpec);
                final int dockH = dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
                final boolean connected = org.telegram.messenger.LagramConfig.usesConnectedPearlTabs(
                        org.telegram.messenger.LagramConfig.mainTabsPillStyle,
                        org.telegram.messenger.LagramConfig.mainTabsLabelMode);
                final boolean segmented = org.telegram.ui.Components.glass.LagramBottomBarStyle.isSegmentedSquircle();
                final boolean compactDock = connected || segmented;
                final int edgeInset = compactDock
                        ? (tabsView.getPaddingLeft() + Math.round(AndroidUtilities.dpf2(org.telegram.messenger.LagramConfig.mainTabsItemGapDp * 0.5f)))
                        : dp(DialogsActivity.MAIN_TABS_MARGIN);
                final int sideSafe = dp(MainTabsLayout.getConnectedOuterSideMarginDp());
                final boolean showOrb = searchOrbButton != null && searchOrbButton.getVisibility() != View.GONE;
                if (showOrb) {
                    final int orbSize = dp(compactDock ? MainTabsLayout.CONNECTED_BAR_HEIGHT_DP : DialogsActivity.MAIN_TABS_HEIGHT);
                    final int visualGap = dp(compactDock ? Math.max(4, org.telegram.messenger.LagramConfig.mainTabsItemGapDp + 2) : 10);
                    searchOrbButton.measure(
                            MeasureSpec.makeMeasureSpec(orbSize, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(orbSize, MeasureSpec.EXACTLY)
                    );
                    final int maxVisibleBarW = Math.max(dp(120), parentW - sideSafe * 2 - orbSize - visualGap);
                    final int maxOuterBarW = maxVisibleBarW + edgeInset * 2;
                    tabsView.measure(
                            MeasureSpec.makeMeasureSpec(maxOuterBarW, MeasureSpec.AT_MOST),
                            MeasureSpec.makeMeasureSpec(dockH, MeasureSpec.EXACTLY)
                    );
                } else {
                    final int maxVisibleBarW = Math.max(dp(120), parentW - sideSafe * 2);
                    final int maxOuterBarW = Math.min(parentW, maxVisibleBarW + edgeInset * 2);
                    tabsView.measure(
                            MeasureSpec.makeMeasureSpec(maxOuterBarW, MeasureSpec.AT_MOST),
                            MeasureSpec.makeMeasureSpec(dockH, MeasureSpec.EXACTLY)
                    );
                }
                setMeasuredDimension(parentW, dockH);
            }

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                final int parentW = r - l;
                final int dockH = b - t;
                final boolean connected = org.telegram.messenger.LagramConfig.usesConnectedPearlTabs(
                        org.telegram.messenger.LagramConfig.mainTabsPillStyle,
                        org.telegram.messenger.LagramConfig.mainTabsLabelMode);
                final boolean segmented = org.telegram.ui.Components.glass.LagramBottomBarStyle.isSegmentedSquircle();
                final boolean compactDock = connected || segmented;
                final int edgeInset = compactDock
                        ? (tabsView.getPaddingLeft() + Math.round(AndroidUtilities.dpf2(org.telegram.messenger.LagramConfig.mainTabsItemGapDp * 0.5f)))
                        : dp(DialogsActivity.MAIN_TABS_MARGIN);
                final int barOuterW = tabsView.getMeasuredWidth();
                final boolean showOrb = searchOrbButton != null && searchOrbButton.getVisibility() != View.GONE;
                if (!showOrb) {
                    final int barLeft = (parentW - barOuterW) / 2;
                    tabsView.layout(barLeft, 0, barLeft + barOuterW, dockH);
                    return;
                }
                final int orbSize = searchOrbButton.getMeasuredWidth();
                final int visualGap = dp(compactDock ? Math.max(4, org.telegram.messenger.LagramConfig.mainTabsItemGapDp + 2) : 10);
                final int sideSafe = dp(MainTabsLayout.getConnectedOuterSideMarginDp());
                final int barVisibleW = Math.max(0, barOuterW - edgeInset * 2);
                final int totalVisibleW = barVisibleW + visualGap + orbSize;
                final int startVisX = Math.max(sideSafe, (parentW - totalVisibleW) / 2);
                final boolean orbLeft = org.telegram.messenger.LagramConfig.mainTabsSearchOrbLeft;
                final int barVisLeft = orbLeft ? (startVisX + orbSize + visualGap) : startVisX;
                final int orbVisLeft = orbLeft ? startVisX : (barVisLeft + barVisibleW + visualGap);
                tabsView.layout(barVisLeft - edgeInset, 0, barVisLeft - edgeInset + barOuterW, dockH);
                final int orbTop = compactDock ? dp(MainTabsLayout.CONNECTED_BAR_PAD_TOP_DP) : (dockH - orbSize) / 2;
                searchOrbButton.layout(orbVisLeft, orbTop, orbVisLeft + orbSize, orbTop + orbSize);
            }
        };
        tabsDockRow.setClipChildren(false);
        tabsDockRow.setClipToPadding(false);
        tabsDockRow.addView(tabsView);
        tabsDockRow.addView(searchOrbButton);

        tabsViewWrapper = new FrameLayout(context);
        tabsViewWrapper.setOnClickListener(v -> {});
        tabsViewWrapper.addView(tabsDockRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        tabsViewWrapper.setClipChildren(false);
        tabsViewWrapper.setClipToPadding(false);
        contentView.addView(tabsViewWrapper, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        updateTabsBarBackground();
        applyLagramSearchOrbVisibility();

        updateLayoutWrapper = new UpdateLayoutWrapper(context);
        contentView.addView(updateLayoutWrapper, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        updateLayout = ApplicationLoader.applicationLoaderInstance.takeUpdateLayout(getParentActivity(), updateLayoutWrapper);
        if (updateLayout != null) {
            updateLayout.updateAppUpdateViews(currentAccount, false);
        }

        updateLayout();
        checkUnreadCount(false);
        lastResumeGlassGen = GlassEngine.getGlassSettingsGenerationId();
        lastResumeTuningVer = org.telegram.messenger.LagramConfig.liquidGlassTuningVersion;
        lastResumeThemeSig = computeResumeThemeSig();
        return contentView;
    }

    private int lastDisplayedUnreadCount = Integer.MIN_VALUE;

    private void checkUnreadCount(boolean animated) {
        if (tabsView == null || tabs == null || tabs[INDEX_CHATS] == null) {
            return;
        }
        org.telegram.messenger.LagramConfig.ensureLoaded();
        if (!org.telegram.messenger.LagramConfig.mainTabsShowBadge) {
            if (lastDisplayedUnreadCount != -1) {
                lastDisplayedUnreadCount = -1;
                tabs[INDEX_CHATS].setCounter(null, false, animated);
            }
            return;
        }

        final int unreadCount = MessagesStorage.getInstance(currentAccount).getMainUnreadCount();
        if (unreadCount == lastDisplayedUnreadCount) {
            return;
        }
        lastDisplayedUnreadCount = unreadCount;
        if (unreadCount > 0) {
            final String unreadCountFmt = LocaleController.formatNumber(unreadCount, ',');
            tabs[INDEX_CHATS].setCounter(unreadCountFmt, false, animated);
        } else {
            tabs[INDEX_CHATS].setCounter(null, false, animated);
        }
    }

    public boolean openContactsSelector(View anchor) {
        if (getContext() == null || getParentActivity() == null) return false;
        final ItemOptions o = ItemOptions.makeOptions(this, anchor);
        o.add(R.drawable.msg_contact_add, getString(R.string.NewContact), () -> {
            new NewContactBottomSheet(this, getContext()).show();
        });
        o.add(R.drawable.msg_calls, getString(R.string.VoipChatRecentCalls), () -> {
            Bundle args = new Bundle();
            args.putBoolean("needFinishFragment", false);
            presentFragment(new CallLogActivity(args));
        });
        o.setBlur(true);
        o.translate(0, -dp(4));
        o.setGravity(Gravity.LEFT);
        final ShapeDrawable bg = Theme.createRoundRectDrawable(dp(28), getThemedColor(Theme.key_windowBackgroundWhite));
        bg.getPaint().setShadowLayer(dp(6), 0, dp(1), Theme.multAlpha(0xFF000000, 0.15f));
        o.setScrimViewBackground(bg);
        o.show();
        return true;
    }

    /** [NEWS-SETTINGS] A long press on News opens its settings, through the feed when it is open (it follows a change). */
    private boolean openNewsSettings(View anchor) {
        if (getContext() == null || getParentActivity() == null || !newsTabShown) return false;
        anchor.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS, android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        for (int a = 0, N = fragmentsArr.size(); a < N; a++) {
            final BaseFragment fragment = fragmentsArr.valueAt(a).fragment;
            if (fragment instanceof NewsActivity) {
                ((NewsActivity) fragment).openNewsSettings();
                return true;
            }
        }
        presentFragment(new NewsSettingsActivity(null));
        return true;
    }

    public boolean openCallsSelector(View anchor) {
        if (getContext() == null || getParentActivity() == null) return false;
        final ItemOptions o = ItemOptions.makeOptions(this, anchor);
        o.add(R.drawable.menu_call_create, getString(R.string.GroupCallCreate2), () -> CallLogActivity.openCreateCall(this));
        o.add(R.drawable.msg_archive_hide, getString(R.string.HideCallTab), () -> {
            getUserConfig().setShowCallsTab(false);
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.callTabsVisibleToggled);
        });
        o.setBlur(true);
        o.translate(0, -dp(4));
        final ShapeDrawable bg = Theme.createRoundRectDrawable(dp(28), getThemedColor(Theme.key_windowBackgroundWhite));
        bg.getPaint().setShadowLayer(dp(6), 0, dp(1), Theme.multAlpha(0xFF000000, 0.15f));
        o.setScrimViewBackground(bg);
        o.show();
        return true;
    }

    private Integer pendingFolderId;

    private boolean openFoldersSelector(View anchor) {
        if (getContext() == null || getParentActivity() == null) return false;
        final ArrayList<MessagesController.DialogFilter> filters = getMessagesController().getDialogFilters();
        if (filters == null || filters.size() <= 1) return false;

        final ItemOptions o = ItemOptions.makeOptions(this, anchor);
        for (int i = 0; i < filters.size(); i++) {
            final MessagesController.DialogFilter folder = filters.get(i);
            final ActionBarMenuSubItem folderItem = new ActionBarMenuSubItem(getParentActivity(), 2, false, false, getResourceProvider());
            folderItem.setPadding(dp(18), 0, dp(18), 0);
            CharSequence title = folder.isDefault() ? getString(R.string.FilterAllChats) : folder.name;
            title = Emoji.replaceEmoji(title, folderItem.getTextView().getPaint().getFontMetricsInt(), false);
            if (!folder.isDefault()) {
                title = MessageObject.replaceAnimatedEmoji(title, folder.entities, folderItem.getTextView().getPaint().getFontMetricsInt());
            }
            final int unreadCount = folder.isDefault()
                    ? MessagesStorage.getInstance(currentAccount).getMainUnreadCount()
                    : folder.unreadCount;
            if (unreadCount > 0) {
                final SpannableStringBuilder titleWithCounter = new SpannableStringBuilder(title);
                final int counterStart = titleWithCounter.length();
                titleWithCounter.append(String.valueOf(unreadCount));
                titleWithCounter.setSpan(
                        new FolderCounterSpan(unreadCount, hasUnmutedUnreadDialogs(folder)),
                        counterStart,
                        titleWithCounter.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                );
                title = titleWithCounter;
                folderItem.setContentDescription(
                        TextUtils.concat(
                                folder.isDefault() ? getString(R.string.FilterAllChats) : folder.name,
                                "\n",
                                LocaleController.formatPluralString("AccDescrUnreadCount", unreadCount)
                        )
                );
            }
            folderItem.setEmojiCacheType(folder.title_noanimate ? AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER : AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES);
            final int color = getMessagesController().folderTags ? folder.color : -1;
            folderItem.setTextAndIcon(title, 0, new FolderDrawable(getContext(), R.drawable.msg_folders, color));
            folderItem.getTextView().setEmojiColor(getThemedColor(Theme.key_featuredStickers_addButton));
            folderItem.setMinimumWidth(160);
            folderItem.setOnClickListener(e -> {
                o.dismiss();
                openFolder(folder.id);
            });
            o.addView(folderItem, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
//        o.setBlur(true);
        o.translate(-dp(8), -dp(4));
        o.setMaxHeight(dp(400));
        final ShapeDrawable bg = Theme.createRoundRectDrawable(dp(28), getThemedColor(Theme.key_windowBackgroundWhite));
        bg.getPaint().setShadowLayer(dp(6), 0, dp(1), Theme.multAlpha(0xFF000000, 0.15f));
        o.setScrimViewBackground(bg);
        o.setGravity(Gravity.LEFT);
        o.show();

        return true;
    }

    private boolean hasUnmutedUnreadDialogs(MessagesController.DialogFilter folder) {
        final MessagesController messagesController = getMessagesController();
        final ArrayList<TLRPC.Dialog> dialogs = folder.isDefault()
                ? messagesController.getDialogs(0)
                : messagesController.getAllDialogs();
        for (int i = 0; i < dialogs.size(); i++) {
            final TLRPC.Dialog dialog = dialogs.get(i);
            if (!folder.isDefault()) {
                long dialogId = dialog.id;
                if (DialogObject.isEncryptedDialog(dialogId)) {
                    final TLRPC.EncryptedChat encryptedChat = messagesController.getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
                    if (encryptedChat != null) {
                        dialogId = encryptedChat.user_id;
                    }
                }
                if (!folder.includesDialog(getAccountInstance(), dialogId, dialog)) {
                    continue;
                }
            }
            if ((messagesController.getDialogUnreadCount(dialog) > 0 || dialog.unread_mark)
                    && !messagesController.isDialogMuted(dialog.id, 0)) {
                return true;
            }
        }
        return false;
    }

    private class FolderCounterSpan extends ReplacementSpan {

        private static final float HEIGHT_DP = 17.333f;
        private final String count;
        private final boolean hasUnmutedUnreadDialogs;
        private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float counterWidth;

        FolderCounterSpan(int count, boolean hasUnmutedUnreadDialogs) {
            this.count = String.valueOf(count);
            this.hasUnmutedUnreadDialogs = hasUnmutedUnreadDialogs;
            textPaint.setTextSize(AndroidUtilities.dpf2(11));
            textPaint.setTypeface(AndroidUtilities.bold());
            counterWidth = Math.max(dp(HEIGHT_DP - 10), textPaint.measureText(this.count)) + dp(10);
        }

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, @Nullable Paint.FontMetricsInt fm) {
            return (int) Math.ceil(dp(5) + counterWidth);
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, @NonNull Paint paint) {
            final float left = x + dp(5);
            final float centerY = (top + bottom) / 2f + dp(1);
            final float halfHeight = dp(HEIGHT_DP) / 2f;
            backgroundPaint.setColor(getThemedColor(
                hasUnmutedUnreadDialogs ?
                    Theme.key_featuredStickers_addButton :
                    Theme.key_chats_tabUnreadUnactiveBackground
            ));
            textPaint.setColor(hasUnmutedUnreadDialogs ? android.graphics.Color.WHITE : getThemedColor(Theme.key_chats_unreadCounterText));
            AndroidUtilities.rectTmp.set(left, centerY - halfHeight, left + counterWidth, centerY + halfHeight);
            canvas.drawRoundRect(AndroidUtilities.rectTmp, halfHeight, halfHeight, backgroundPaint);
            final Paint.FontMetrics fontMetrics = textPaint.getFontMetrics();
            final float baseline = centerY - (fontMetrics.ascent + fontMetrics.descent) / 2f;
            canvas.drawText(count, left + (counterWidth - textPaint.measureText(count)) / 2f, baseline, textPaint);
        }
    }

    private void openFolder(int folderId) {
        if (viewPager.getCurrentPosition() == positionChats() && dialogsActivity != null) {
            dialogsActivity.scrollToFolder(folderId);
        } else {
            if (dialogsActivity == null) {
                prepareDialogsActivity(null);
            }
            pendingFolderId = folderId;
            selectTab(positionChats(), true);
            viewPager.scrollToPosition(positionChats());
        }
    }

    public boolean openAccountSelector(View button) {
        final ArrayList<Integer> accountNumbers = new ArrayList<>();

        accountNumbers.clear();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                accountNumbers.add(a);
            }
        }
        Collections.sort(accountNumbers, (o1, o2) -> {
            long l1 = UserConfig.getInstance(o1).loginTime;
            long l2 = UserConfig.getInstance(o2).loginTime;
            if (l1 > l2) {
                return 1;
            } else if (l1 < l2) {
                return -1;
            }
            return 0;
        });

        ItemOptions o = ItemOptions.makeOptions(this, button);
        if (UserConfig.getActivatedAccountsCount() < UserConfig.MAX_ACCOUNT_COUNT) {
            o.add(R.drawable.msg_addbot, getString(R.string.AddAccount), () -> {
                int freeAccounts = 0;
                Integer availableAccount = null;
                for (int a = UserConfig.MAX_ACCOUNT_COUNT - 1; a >= 0; a--) {
                    if (!UserConfig.getInstance(a).isClientActivated()) {
                        freeAccounts++;
                        if (availableAccount == null) {
                            availableAccount = a;
                        }
                    }
                }
                if (!UserConfig.hasPremiumOnAccounts()) {
                    freeAccounts -= (UserConfig.MAX_ACCOUNT_COUNT - UserConfig.MAX_ACCOUNT_DEFAULT_COUNT);
                }
                if (freeAccounts > 0 && availableAccount != null) {
                    presentFragment(new LoginActivity(availableAccount));
                } else if (!UserConfig.hasPremiumOnAccounts()) {
                    showDialog(new LimitReachedBottomSheet(this, getContext(), TYPE_ACCOUNTS, currentAccount, null));
                }
            });
        }

        if (BuildConfig.DEBUG_PRIVATE_VERSION) {
            o.add(R.drawable.menu_download_round, "Dump Canvas", () -> AndroidUtilities.runOnUIThread(this::dumpCanvas, 1000));
            o.add(R.drawable.menu_feature_paid, "Test", () -> presentFragment(new NestedRecyclerCoordinatorTestActivity()));
        }

        if (accountNumbers.size() > 0) {
            if (o.getItemsCount() > 0) o.addGap();
            for (int acc : accountNumbers) {
                final int account = acc;
                final View btn = accountView(acc, currentAccount == acc);
                btn.setOnClickListener(v -> {
                    if (currentAccount == account) return;
                    o.dismiss();
                    if (LaunchActivity.instance != null) {
                        LaunchActivity.instance.switchToAccount(account, true);
                    }
                });
                o.addView(btn, LayoutHelper.createLinear(230, 48));
            }
        }

        o.setBlur(true);
        o.translate(0, -dp(4));
        final ShapeDrawable bg = Theme.createRoundRectDrawable(dp(28), getThemedColor(Theme.key_windowBackgroundWhite));
        bg.getPaint().setShadowLayer(dp(6), 0, dp(1), Theme.multAlpha(0xFF000000, 0.15f));
        o.setScrimViewBackground(bg);
        o.show();

        HintsController.Hint.AccountSwitchHint.doNotShowAgain();

        return true;
    }

    public LinearLayout accountView(int account, boolean selected) {
        final LinearLayout btn = new LinearLayout(getContext());
        btn.setOrientation(LinearLayout.HORIZONTAL);
        ThemeBind.selectorBackground(btn, Theme.createRadSelectorDrawable(getThemedColor(Theme.key_listSelector), 0, 0), null, ThemeBind.of(Theme.key_listSelector), getResourceProvider());

        final TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();

        final AvatarDrawable avatarDrawable = new AvatarDrawable();
        avatarDrawable.setInfo(user);

        final FrameLayout avatarContainer = new FrameLayout(getContext()) {
            private final Paint selectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                if (selected) {
                    selectedPaint.setStyle(Paint.Style.STROKE);
                    selectedPaint.setStrokeWidth(dp(1.33f));
                    selectedPaint.setColor(getThemedColor(Theme.key_featuredStickers_addButton));
                    canvas.drawCircle(getWidth() / 2.0f, getHeight() / 2.0f, dp(16), selectedPaint);
                }
                super.dispatchDraw(canvas);
            }
        };
        btn.addView(avatarContainer, LayoutHelper.createLinear(34, 34, Gravity.CENTER_VERTICAL, 12, 0, 0, 0));

        final BackupImageView avatarView = new BackupImageView(getContext());
        if (selected) {
            avatarView.setScaleX(0.833f);
            avatarView.setScaleY(0.833f);
        }
        avatarView.setRoundRadius(dp(16));
        avatarView.getImageReceiver().setCurrentAccount(account);
        avatarView.setForUserOrChat(user, avatarDrawable);
        avatarContainer.addView(avatarView, LayoutHelper.createLinear(32, 32, Gravity.CENTER, 1, 1, 1, 1));

        final TextView textView = new TextView(getContext());
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        ThemeBind.textColor(textView, Theme.key_dialogTextBlack, getResourceProvider());
        textView.setText(UserObject.getUserName(user));
        textView.setMaxLines(2);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        btn.addView(textView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 13, 0, 14, 0));

        return btn;
    }

    @Override
    protected void onViewPagerScrollEnd() {
        if (tabsView != null) {
            selectTab(viewPager.getCurrentPosition(), true);
            setGestureSelectedOverride(0, false);
        }
        blur3_invalidateBlur();

        if (viewPager != null) {
            final int currentPosition = viewPager.getCurrentPosition();
            checkReplacedFragments(true);
            if (currentPosition != positionProfile()) {
                dropFragmentAtPosition(positionProfile());
            }
            if (pendingFolderId != null && currentPosition == positionChats() && dialogsActivity != null) {
                dialogsActivity.scrollToFolder(pendingFolderId);
                pendingFolderId = null;
            }
        }
        if (optionalTabsPending) {
            // the pager is still ending its scroll: the pages swap after that
            optionalTabsPending = false;
            AndroidUtilities.runOnUIThread(this::checkOptionalTabs);
        }
    }

    @Override
    protected void onViewPagerTabAnimationUpdate(boolean manual) {
        final boolean isDragByGesture = !manual;

        if (tabsView != null) {
            final float position = viewPager.getPositionAnimated();
            setGestureSelectedOverride(position, isDragByGesture);
            if (isDragByGesture) {
                selectTab(Math.round(position), true);
            }
        }

        checkUi_fadeView();
        blur3_invalidateBlur();
        contentView.invalidate();
    }


    @Override
    protected int getFragmentsCount() {
        return musicTabShown ? MAX_TABS_COUNT : TABS_COUNT;
    }

    @Override
    protected int getStartPosition() {
        return positionChats();
    }

    private DialogsActivity dialogsActivity;

    @Override
    public boolean onBackPressed(boolean invoked) {
        final boolean result = super.onBackPressed(invoked);
        if (result) {
            final int startPosition = getStartPosition();
            if (viewPager.getCurrentPosition() != startPosition) {
                if (invoked) {
                    viewPager.scrollToPosition(startPosition);
                }
                return false;
            }
        }
        return result;
    }

    public DialogsActivity prepareDialogsActivity(Bundle bundle) {
        if (bundle == null) {
            bundle = new Bundle();
        }

        bundle.putBoolean("hasMainTabs", true);
        dialogsActivity = new DialogsActivity(bundle);
        dialogsActivity.setMainTabsActivityController(new MainTabsActivityControllerImpl());
        putFragmentAtPosition(positionChats(), dialogsActivity);
        return dialogsActivity;
    }

    @Override
    protected BaseFragment createBaseFragmentAt(int position) {
        if (position == positionNewsOrContacts()) {
            if (newsTabShown) {
                return new NewsActivity();
            }
            Bundle args = new Bundle();
            args.putBoolean("needPhonebook", true);
            args.putBoolean("needFinishFragment", false);
            args.putBoolean("hasMainTabs", true);
            return new ContactsActivity(args);
        } else if (position == POSITION_CALLS_OR_SETTINGS) {
            if (callsTabShown) {
                Bundle args = new Bundle();
                args.putBoolean("needFinishFragment", false);
                args.putBoolean("hasMainTabs", true);
                return new CallLogActivity(args);
            }
            Bundle args = new Bundle();
            args.putBoolean("hasMainTabs", true);
            return new SettingsActivity(args);
        } else if (position == positionChats()) {
            Bundle args = new Bundle();
            args.putBoolean("hasMainTabs", true);
            dialogsActivity = new DialogsActivity(args);
            dialogsActivity.setMainTabsActivityController(new MainTabsActivityControllerImpl());
            return dialogsActivity;
        } else if (musicTabShown && position == POSITION_MUSIC) {
            return new org.telegram.ui.lagram.LagramMusicTabFragment();
        } else if (position == positionProfile()) {
            Bundle args = new Bundle();
            args.putLong("user_id", UserConfig.getInstance(currentAccount).getClientUserId());
            args.putBoolean("my_profile", true);
            // args.putBoolean("expandPhoto", true);
            args.putBoolean("hasMainTabs", true);
            return new ProfileActivity(args);
        }
        return null;
    }

    /** [NEWS-PREVIEW] A tab (News) hides the tab bar while its preview stands over the blurred screen. */
    public void setTabsVisibleByTab(boolean visible) {
        animatorTabsVisible.setValue(visible, true);
    }

    public DialogsActivity getDialogsActivity() {
        return dialogsActivity;
    }

    /* */

    public GlassTabView[] tabs;

    public void selectTab(int position, boolean animated) {
        boolean selectionChanged = false;
        for (int a = 0; a < tabs.length; a++) {
            GlassTabView tab = tabs[a];
            boolean target = isTabMappedToPager(a, position);
            if (tab.isTabSelected() != target) {
                selectionChanged = true;
            }
            tab.setSelected(target, animated);
        }
        if (selectionChanged && tabsView != null && org.telegram.messenger.LagramConfig.mainTabsLabelMode == org.telegram.messenger.LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY) {
            tabsView.requestLayout();
            if (tabsDockRow != null) {
                tabsDockRow.requestLayout();
            }
        } else if (selectionChanged && tabsView != null) {
            tabsView.updateM3SpringTargets(animated);
        }
    }

    public void setGestureSelectedOverride(float animatedPosition, boolean allow) {
        for (int index = 0; index < tabs.length; index++) {
            final int position = indexToPosition(index);
            final boolean mapped = position >= 0 && isTabMappedToPager(index, position);
            final float visibility = mapped ? Math.max(0, 1f - Math.abs(position - animatedPosition)) : 0f;
            tabs[index].setGestureSelectedOverride(visibility, allow && mapped);
        }
        if (allow) tabsView.applyGestureWidths();
        else tabsView.updateM3SpringTargets(true);
        tabsView.invalidate();
    }


    /* * */

    public interface TabFragmentDelegate {
        default boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
            return false;
        }

        default void onParentScrollToTop() {

        }

        default void onParentTabAppear() {

        }

        default GlassSourceRenderNode getGlassSource() {
            return null;
        }

        default GlassSourceRenderNode getFrostedGlassSource() {
            return null;
        }
    }

    @Override
    protected boolean canScrollForward(MotionEvent ev) {
        return canScrollInternal(ev, true);
    }

    @Override
    protected boolean canScrollBackward(MotionEvent ev) {
        return canScrollInternal(ev, false);
    }

    private boolean canScrollInternal(MotionEvent ev, boolean forward) {
        final BaseFragment fragment = getCurrentVisibleFragment();
        if (fragment instanceof TabFragmentDelegate) {
            final TabFragmentDelegate delegate = (TabFragmentDelegate) fragment;
            return delegate.canParentTabsSlide(ev, forward);

        }

        return false;
    }


    /* * */

    private int navigationBarHeight;
    private int insetLeft;
    private int insetRight;

    @NonNull
    @Override
    protected WindowInsetsCompat onApplyWindowInsets(@NonNull View v, @NonNull WindowInsetsCompat insets) {
        final Insets systemInsets = AndroidUtilities.getDefaultWindowInsets(insets, false);

        insetLeft = systemInsets.left;
        insetRight = systemInsets.right;

        navigationBarHeight = systemInsets.bottom;
        final boolean isUpdateLayoutVisible = updateLayoutWrapper.isUpdateLayoutVisible();
        final int updateLayoutHeight = isUpdateLayoutVisible ? dp(UpdateLayoutWrapper.HEIGHT) : 0;
        updateLayoutWrapper.setPadding(0, 0, 0, navigationBarHeight);

        ViewGroup.MarginLayoutParams lp;
        {
            final int height = navigationBarHeight + updateLayoutHeight + dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
            lp = (ViewGroup.MarginLayoutParams) fadeView.getLayoutParams();
            if (lp.height != height) {
                lp.height = height;
                fadeView.setLayoutParams(lp);
            }
        }
        {
            int bottomMargin = isUpdateLayoutVisible ? (navigationBarHeight + updateLayoutHeight) : 0;
            if (tabletLayout) {
                bottomMargin = Math.max(bottomMargin, navigationBarHeight + dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS));
            }
            lp = (ViewGroup.MarginLayoutParams) viewPager.getLayoutParams();
            if (lp.bottomMargin != bottomMargin || lp.leftMargin != systemInsets.left || lp.rightMargin != systemInsets.right) {
                lp.leftMargin = systemInsets.left;
                lp.rightMargin = systemInsets.right;
                lp.bottomMargin = bottomMargin;
                viewPager.setLayoutParams(lp);
            }
        }

        tabsViewWrapper.setPadding(systemInsets.left, 0, systemInsets.right, navigationBarHeight);

        final WindowInsetsCompat consumed = isUpdateLayoutVisible ?
            insets.inset(0, 0, 0, navigationBarHeight) : insets;

        checkUi_tabsPosition();
        checkUi_fadeView();

        return super.onApplyWindowInsets(v, consumed);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.notificationsCountUpdated) {
            checkUnreadCount(fragmentView != null && fragmentView.isAttachedToWindow());
        } else if (id == NotificationCenter.updateInterfaces) {
            final int mask = (args != null && args.length > 0 && args[0] instanceof Integer) ? (Integer) args[0] : 0;
            if ((mask & (MessagesController.UPDATE_MASK_READ_DIALOG_MESSAGE
                    | MessagesController.UPDATE_MASK_NEW_MESSAGE
                    | MessagesController.UPDATE_MASK_CHAT
                    | MessagesController.UPDATE_MASK_REACTIONS_READ)) != 0) {
                checkUnreadCount(fragmentView != null && fragmentView.isAttachedToWindow());
            }
        } else if (id == NotificationCenter.appUpdateLoading) {
            if (updateLayout != null) {
                updateLayout.updateFileProgress(null);
                updateLayout.updateAppUpdateViews(currentAccount, true);
            }
        } else if (id == NotificationCenter.fileLoaded) {
            String path = (String) args[0];
            if (SharedConfig.isAppUpdateAvailable()) {
                String name = FileLoader.getAttachFileName(SharedConfig.pendingAppUpdate.document);
                if (name.equals(path) && updateLayout != null) {
                    updateLayout.updateAppUpdateViews(currentAccount, true);
                }
            }
        } else if (id == NotificationCenter.fileLoadFailed) {
            String path = (String) args[0];
            if (SharedConfig.isAppUpdateAvailable()) {
                String name = FileLoader.getAttachFileName(SharedConfig.pendingAppUpdate.document);
                if (name.equals(path) && updateLayout != null) {
                    updateLayout.updateAppUpdateViews(currentAccount, true);
                }
            }
        } else if (id == NotificationCenter.fileLoadProgressChanged) {
            if (updateLayout != null) {
                updateLayout.updateFileProgress(args);
            }
        } else if (id == NotificationCenter.appUpdateAvailable) {
            if (updateLayout != null && LaunchActivity.instance != null) {
                updateLayout.updateAppUpdateViews(currentAccount, LaunchActivity.instance.getMainFragmentsStackSize() == 1);
            }
        } else if (id == NotificationCenter.needSetDayNightTheme) {
            clearAllHiddenFragments();
        } else if (id == NotificationCenter.mainUserInfoChanged) {
            if (tabs != null) {
                if (tabs[INDEX_PROFILE] != null) {
                    tabs[INDEX_PROFILE].updateUserAvatar(currentAccount);
                }
                if (tabs[INDEX_SETTINGS] != null) {
                    tabs[INDEX_SETTINGS].updateUserAvatar(currentAccount);
                }
            }
        } else if (id == NotificationCenter.contactsPermissionBadgeCheck) {
            checkContactsTabBadge();
        } else if (id == NotificationCenter.appConfigUpdated || id == NotificationCenter.currentUserPremiumStatusChanged || id == NotificationCenter.callTabsVisibleToggled) {
            checkOptionalTabs(); // news_feed changed (or Premium, for "premium"), or the user's Calls tab
            if (id == NotificationCenter.callTabsVisibleToggled) {
                applyLagramBottomBarConfig(true);
                checkContactsTabBadge();
                checkUnreadCount(true);
            }
        }
    }

    /** News or Contacts, Calls or Settings: the tabs and their pages follow the news_feed app config and the user's Calls tab setting. */
    private void checkOptionalTabs() {
        org.telegram.messenger.LagramConfig.ensureLoaded();
        final boolean news = getMessagesController().newsFeedAllowed();
        final boolean calls = getMessagesController().callsTabShown();
        final boolean music = org.telegram.messenger.LagramConfig.mainTabsShowMusic;
        final boolean newsChanged = news != newsTabShown, callsChanged = calls != callsTabShown, musicChanged = music != musicTabShown;
        if (!newsChanged && !callsChanged && !musicChanged) {
            return;
        }
        if (destroyed) {
            return; // a deferred check after the tabs were closed
        }
        if ((newsChanged || musicChanged) && fragmentView != null && viewPager != null && (viewPager.isTouch() || viewPager.isManualScrolling() || viewPager.getViewPages()[1] != null)) {
            // News moves Chats and Music shifts Profile: the pages swap only while the pager rests.
            optionalTabsPending = true;
            return;
        }
        newsTabShown = news;
        callsTabShown = calls;
        if (newsChanged) {
            // Chats and the page that was News or Contacts change places, each with its fragment (Chats keeps its state
            // and stays on screen if it was); then that page, of the wrong kind now, is replaced as Calls or Settings is.
            swapFragmentPositions(0, 1);
            final boolean replaceFirst = replaceFragmentAtPosition[0];
            replaceFragmentAtPosition[0] = replaceFragmentAtPosition[1];
            replaceFragmentAtPosition[1] = replaceFirst;
            replaceFragmentAtPosition[positionNewsOrContacts()] = true;
        }
        if (callsChanged) replaceFragmentAtPosition[POSITION_CALLS_OR_SETTINGS] = true;
        if (musicChanged) {
            if (music) {
                musicTabShown = true;
                swapFragmentPositions(POSITION_MUSIC, 4);
                replaceFragmentAtPosition[4] = replaceFragmentAtPosition[POSITION_MUSIC];
                replaceFragmentAtPosition[POSITION_MUSIC] = false;
            } else {
                if (viewPager != null && viewPager.getCurrentPosition() == POSITION_MUSIC) {
                    viewPager.setPosition(positionChats());
                }
                dropFragmentAtPosition(POSITION_MUSIC);
                musicTabShown = false;
                swapFragmentPositions(POSITION_MUSIC, 4);
                replaceFragmentAtPosition[POSITION_MUSIC] = replaceFragmentAtPosition[4];
                replaceFragmentAtPosition[4] = false;
            }
        }
        if (fragmentView != null && tabsView != null) {
            checkUi_optionalTabsVisible(fragmentView.isAttachedToWindow());
            checkContactsTabBadge();
            if (newsChanged || musicChanged) selectTab(viewPager.getCurrentPosition(), false);
        }
        checkReplacedFragments(false);
    }

    /**
     * Drops the pages marked in {@link #replaceFragmentAtPosition}: each is made anew, of its new kind, when it is next opened.
     * A page is never dropped while the pager shows it: the one the pager rests on first gives way to Chats, and while the pager
     * moves (a swipe, or a scroll to a tab, may hold the page as one of its two) the scroll's end comes back here.
     */
    private void checkReplacedFragments(boolean fromScrollEnd) {
        if (fragmentView == null || viewPager == null) {
            // no views: the pager made with them binds the new page
            for (int position = 0; position < replaceFragmentAtPosition.length; position++) {
                if (replaceFragmentAtPosition[position]) {
                    dropFragmentAtPosition(position);
                    replaceFragmentAtPosition[position] = false;
                }
            }
            return;
        }
        if (viewPager.isTouch() || viewPager.isManualScrolling() || viewPager.getViewPages()[1] != null) {
            return;
        }
        final int currentPosition = viewPager.getCurrentPosition();
        for (int position = 0; position < replaceFragmentAtPosition.length; position++) {
            if (!replaceFragmentAtPosition[position]) {
                continue;
            }
            if (currentPosition != position) {
                dropFragmentAtPosition(position);
                replaceFragmentAtPosition[position] = false;
            } else if (fromScrollEnd) {
                // the pager is still ending its scroll: it starts the next one after that
                AndroidUtilities.runOnUIThread(() -> checkReplacedFragments(false));
            } else {
                viewPager.scrollToPosition(positionChats());
                selectTab(positionChats(), true);
            }
        }
    }

    private void checkUi_optionalTabsVisible(boolean animated) {
        applyLagramBottomBarConfig(animated);
    }

    private NotificationCenter.ObserversGroup observersGroup;

    @Override
    public boolean onFragmentCreate() {
        observersGroup = NotificationCenter.getInstance(currentAccount)
            .createObserversGroup(this)
            .add(NotificationCenter.fileLoaded)
            .add(NotificationCenter.fileLoadProgressChanged)
            .add(NotificationCenter.fileLoadFailed)
            .add(NotificationCenter.notificationsCountUpdated)
            .add(NotificationCenter.updateInterfaces)
            .add(NotificationCenter.mainUserInfoChanged)
            .add(NotificationCenter.contactsPermissionBadgeCheck)
            .add(NotificationCenter.appConfigUpdated)
            .add(NotificationCenter.currentUserPremiumStatusChanged)
            .add(NotificationCenter.callTabsVisibleToggled)
            .addGlobal(NotificationCenter.appUpdateAvailable)
            .addGlobal(NotificationCenter.appUpdateLoading)
            .addGlobal(NotificationCenter.needSetDayNightTheme);

        // newsTabShown and callsTabShown are set in the constructor (Chats may already be placed); a change since then
        // goes through checkOptionalTabs(), which moves the pages with them
        checkOptionalTabs();

        return super.onFragmentCreate();
    }

    private boolean destroyed;

    @Override
    public void onFragmentDestroy() {
        destroyed = true;
        Bulletin.removeDelegate(this);
        Bulletin.removeDelegate(contentView);

        if (observersGroup != null) {
            observersGroup.removeAllObservers();
            observersGroup = null;
        }

        super.onFragmentDestroy();
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_TABS_VISIBLE) {
            checkUi_tabsPosition();
            checkUi_fadeView();
        }
    }

    private void checkUi_fadeView() {
        if (viewPager == null || fadeView == null) {
            return;
        }

        final float animatedPosition = viewPager.getPositionAnimated();
        final float isProfile = 1f - MathUtils.clamp(Math.abs(positionProfile() - animatedPosition), 0, 1);
        final float hide = 1f - AndroidUtilities.getNavigationBarThirdButtonsFactor(0, 1f, navigationBarHeight);
        float alpha = (1f - isProfile * hide) * animatorTabsVisible.getFloatValue();
        org.telegram.messenger.LagramConfig.ensureLoaded();
        if (tabletLayout || !org.telegram.messenger.LagramConfig.mainTabsShowBottomFade) {
            alpha = 0.0f;
        }

        fadeView.setAlpha(alpha);
        fadeView.setTranslationY(isProfile * dp(48));
        fadeView.setVisibility(alpha > 0 ? View.VISIBLE : View.GONE);
    }

    private void checkUi_tabsPosition() {
        final boolean isUpdateLayoutVisible = updateLayoutWrapper.isUpdateLayoutVisible();
        final int updateLayoutHeight = isUpdateLayoutVisible ? dp(UpdateLayoutWrapper.HEIGHT) : 0;
        final int normalY = -(updateLayoutHeight);
        final int hiddenY = normalY + dp(40);

        final float factor = animatorTabsVisible.getFloatValue();
        final float scale = lerp(0.85f, 1f, factor);

        tabsViewWrapper.setTranslationY(lerp(hiddenY, normalY, factor));
        final boolean interactive = factor > 0.5f;
        tabsView.setClickable(interactive);
        tabsView.setEnabled(interactive);
        tabsView.setAlpha(factor);
        tabsView.setVisibility(factor > 0 ? View.VISIBLE : View.GONE);
        if (searchOrbButton != null) {
            org.telegram.messenger.LagramConfig.ensureLoaded();
            final boolean orbEnabled = org.telegram.messenger.LagramConfig.mainTabsSearchOrb;
            searchOrbButton.setClickable(orbEnabled && interactive);
            searchOrbButton.setEnabled(orbEnabled && interactive);
            searchOrbButton.setAlpha(orbEnabled ? factor : 0f);
            searchOrbButton.setVisibility(orbEnabled && factor > 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void applyLagramSearchOrbVisibility() {
        if (searchOrbButton == null) {
            return;
        }
        org.telegram.messenger.LagramConfig.ensureLoaded();
        final boolean orbEnabled = org.telegram.messenger.LagramConfig.mainTabsSearchOrb;
        final float factor = animatorTabsVisible.getFloatValue();
        final boolean interactive = orbEnabled && factor > 0.5f;
        searchOrbButton.setClickable(interactive);
        searchOrbButton.setEnabled(interactive);
        searchOrbButton.setAlpha(orbEnabled ? factor : 0f);
        final int targetVis = (orbEnabled && factor > 0) ? View.VISIBLE : View.GONE;
        if (searchOrbButton.getVisibility() != targetVis) {
            searchOrbButton.setVisibility(targetVis);
        }
        if (tabsDockRow != null) {
            tabsDockRow.requestLayout();
        }
    }

    private int lastAppliedBottomBarHash = Integer.MIN_VALUE;
    private android.graphics.drawable.Drawable solidTabsBackground;
    private int lastSolidTabsBgColor;
    private int lastSolidTabsStrokeColor;
    private boolean lastSolidTabsDark;

    private boolean useTabsGlass() {
        return org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()
                && !org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive();
    }

    private void updateTabsBarBackground() {
        if (tabsView == null) {
            return;
        }
        org.telegram.messenger.LagramConfig.ensureLoaded();
        if (org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive()) {
            final boolean isDark = resourceProvider != null ? resourceProvider.isDark() : Theme.isCurrentThemeDark();
            final int accent = Theme.getColor(Theme.key_glass_tabSelected, resourceProvider);
            final org.telegram.ui.Components.glass.LagramBottomBarStyle.Palette pal =
                    org.telegram.ui.Components.glass.LagramBottomBarStyle.resolvePalette(
                            org.telegram.messenger.LagramConfig.mainTabsDockStyle,
                            org.telegram.messenger.LagramConfig.mainTabsDockPalette,
                            accent,
                            isDark
                    );
            final android.graphics.drawable.Drawable customDockBg =
                    org.telegram.ui.Components.glass.LagramBottomBarStyle.createDockBackground(
                            org.telegram.messenger.LagramConfig.mainTabsDockStyle,
                            pal,
                            DialogsActivity.MAIN_TABS_HEIGHT,
                            dp(DialogsActivity.MAIN_TABS_MARGIN)
                    );
            solidTabsBackground = customDockBg;
            lastSolidTabsBgColor = pal.barBg;
            lastSolidTabsStrokeColor = pal.barRim;
            lastSolidTabsDark = isDark;
            tabsView.setBackground(customDockBg);
            updateSearchOrbBackground();
            return;
        }
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            final boolean isDarkM3 = resourceProvider != null ? resourceProvider.isDark() : Theme.isCurrentThemeDark();
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final int m3Bg = m3.surfaceContainerHigh(isDarkM3);
            final int m3GlowTop = androidx.core.graphics.ColorUtils.blendARGB(m3Bg, m3.m3Accent(isDarkM3), isDarkM3 ? 0.14f : 0.10f);
            final int m3Stroke = 0;
            if (solidTabsBackground == null || lastSolidTabsBgColor != m3Bg || lastSolidTabsStrokeColor != m3Stroke || lastSolidTabsDark != isDarkM3) {
                lastSolidTabsBgColor = m3Bg;
                lastSolidTabsStrokeColor = m3Stroke;
                lastSolidTabsDark = isDarkM3;
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{m3GlowTop, m3Bg}
                );
                gd.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                gd.setCornerRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
                int inset = dp(DialogsActivity.MAIN_TABS_MARGIN);
                solidTabsBackground = new android.graphics.drawable.InsetDrawable(gd, inset, inset, inset, inset);
            }
            if (tabsView.getBackground() != solidTabsBackground) {
                tabsView.setBackground(solidTabsBackground);
            }
            updateSearchOrbBackground();
            return;
        }
        if (org.telegram.messenger.LagramConfig.usesConnectedPearlTabs(
                org.telegram.messenger.LagramConfig.mainTabsPillStyle, org.telegram.messenger.LagramConfig.mainTabsLabelMode)) {
            // GlassTabView already paints a complete capsule for each destination.
            if (tabsView.getBackground() != null) tabsView.setBackground(null);
            updateSearchOrbBackground();
            return;
        }
        if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle() && tabsViewBackground != null) {
            if (tabsView.getBackground() != tabsViewBackground) {
                tabsView.setBackground(tabsViewBackground);
            }
            updateSearchOrbBackground();
            return;
        }
        final boolean isDark = resourceProvider != null ? resourceProvider.isDark() : Theme.isCurrentThemeDark();
        final int bg = LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF1C1C1C : Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider));
        final int solidStroke = 0;
        if (solidTabsBackground == null || lastSolidTabsBgColor != bg || lastSolidTabsStrokeColor != solidStroke || lastSolidTabsDark != isDark) {
            lastSolidTabsBgColor = bg;
            lastSolidTabsStrokeColor = solidStroke;
            lastSolidTabsDark = isDark;
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            gd.setCornerRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
            gd.setColor(bg);
            int inset = dp(DialogsActivity.MAIN_TABS_MARGIN);
            solidTabsBackground = new android.graphics.drawable.InsetDrawable(gd, inset, inset, inset, inset);
        }
        if (tabsView.getBackground() != solidTabsBackground) {
            tabsView.setBackground(solidTabsBackground);
        }
        updateSearchOrbBackground();
    }

    private void updateSearchOrbBackground() {
        if (searchOrbButton == null) {
            return;
        }
        org.telegram.messenger.LagramConfig.ensureLoaded();
        final boolean isDark = resourceProvider != null ? resourceProvider.isDark() : Theme.isCurrentThemeDark();
        final int iconColor;
        if (org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive()) {
            final int accent = Theme.getColor(Theme.key_glass_tabSelected, resourceProvider);
            final org.telegram.ui.Components.glass.LagramBottomBarStyle.Palette pal =
                    org.telegram.ui.Components.glass.LagramBottomBarStyle.resolvePalette(
                            org.telegram.messenger.LagramConfig.mainTabsDockStyle,
                            org.telegram.messenger.LagramConfig.mainTabsDockPalette,
                            accent,
                            isDark
                    );
            iconColor = pal.orbInk;
            searchOrbSolidBackground = org.telegram.ui.Components.glass.LagramBottomBarStyle.createSearchOrbBackground(
                    org.telegram.messenger.LagramConfig.mainTabsDockStyle,
                    pal
            );
            lastSearchOrbBgColor = pal.orbBg;
            lastSearchOrbStrokeColor = pal.orbRim;
            lastSearchOrbDark = isDark;
            searchOrbButton.setBackground(searchOrbSolidBackground);
        } else if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                    org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
            final int m3Bg = m3.surfaceContainerHigh(isDark);
            final int m3GlowTop = androidx.core.graphics.ColorUtils.blendARGB(m3Bg, m3.m3Accent(isDark), isDark ? 0.16f : 0.12f);
            final int m3Stroke = 0;
            iconColor = m3.onSurfaceVariant(isDark);
            if (searchOrbSolidBackground == null || lastSearchOrbBgColor != m3Bg || lastSearchOrbStrokeColor != m3Stroke || lastSearchOrbDark != isDark) {
                lastSearchOrbBgColor = m3Bg;
                lastSearchOrbStrokeColor = m3Stroke;
                lastSearchOrbDark = isDark;
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{m3GlowTop, m3Bg}
                );
                gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                searchOrbSolidBackground = gd;
            }
            if (searchOrbButton.getBackground() != searchOrbSolidBackground) {
                searchOrbButton.setBackground(searchOrbSolidBackground);
            }
        } else if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle() && searchOrbGlassBackground != null) {
            iconColor = isDark ? 0xFFF1F5F9 : 0xFF1E293B;
            final boolean compactOrb = org.telegram.messenger.LagramConfig.usesConnectedPearlTabs(
                    org.telegram.messenger.LagramConfig.mainTabsPillStyle,
                    org.telegram.messenger.LagramConfig.mainTabsLabelMode)
                    || org.telegram.ui.Components.glass.LagramBottomBarStyle.isSegmentedSquircle();
            searchOrbGlassBackground.setRadius(dp(compactOrb ? MainTabsLayout.CONNECTED_BAR_HEIGHT_DP / 2f : DialogsActivity.MAIN_TABS_HEIGHT / 2f));
            if (searchOrbButton.getBackground() != searchOrbGlassBackground) {
                searchOrbButton.setBackground(searchOrbGlassBackground);
            }
        } else {
            final int bg = LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF1C1C1C : Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider));
            final int stroke = 0;
            iconColor = LagramGraphite.enabled() ? LagramGraphite.ink(isDark)
                    : (isDark ? 0xFFFFFFFF : Theme.getColor(Theme.key_glass_tabUnselected, resourceProvider));
            if (searchOrbSolidBackground == null || lastSearchOrbBgColor != bg || lastSearchOrbStrokeColor != stroke || lastSearchOrbDark != isDark) {
                lastSearchOrbBgColor = bg;
                lastSearchOrbStrokeColor = stroke;
                lastSearchOrbDark = isDark;
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                gd.setColor(bg);
                searchOrbSolidBackground = gd;
            }
            if (searchOrbButton.getBackground() != searchOrbSolidBackground) {
                searchOrbButton.setBackground(searchOrbSolidBackground);
            }
        }
        if (searchOrbIcon != null && lastSearchOrbIconColor != iconColor) {
            lastSearchOrbIconColor = iconColor;
            searchOrbIcon.setColorFilter(new android.graphics.PorterDuffColorFilter(iconColor, android.graphics.PorterDuff.Mode.SRC_IN));
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            final boolean isSquircle = org.telegram.ui.Components.glass.LagramBottomBarStyle.isSegmentedSquircle();
            final int squircleR = org.telegram.messenger.LagramConfig.mainTabsInnerCornerDp + 5;
            final Object expectedTag = isSquircle ? ("squircle_" + squircleR) : "circle";
            if (searchOrbButton.getForeground() == null || !expectedTag.equals(searchOrbButton.getTag())) {
                searchOrbButton.setTag(expectedTag);
                searchOrbButton.setForeground(isSquircle
                        ? Theme.createRadSelectorDrawable(getThemedColor(Theme.key_listSelector), squircleR, squircleR)
                        : Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_CIRCLE_AUTO)
                );
            }
        }
    }

    private void applyLagramBottomBarConfig(boolean animated) {
        if (tabsView == null || tabs == null) {
            return;
        }
        org.telegram.messenger.LagramConfig.ensureLoaded();
        final boolean showContacts = org.telegram.messenger.LagramConfig.mainTabsShowContacts;
        final boolean showCalls = org.telegram.messenger.LagramConfig.mainTabsShowCalls;
        final boolean showSettings = org.telegram.messenger.LagramConfig.mainTabsShowSettings;
        final boolean showMusic = org.telegram.messenger.LagramConfig.mainTabsShowMusic;
        final boolean showProfile = org.telegram.messenger.LagramConfig.mainTabsShowProfile;
        final boolean showSaved = org.telegram.messenger.LagramConfig.mainTabsShowSaved;
        final boolean showLagram = org.telegram.messenger.LagramConfig.mainTabsShowLagram;
        final int labelMode = org.telegram.messenger.LagramConfig.mainTabsLabelMode;
        final int widthMode = org.telegram.messenger.LagramConfig.mainTabsWidthMode;
        final boolean barGlass = useTabsGlass();
        final int pillStyle = org.telegram.messenger.LagramConfig.mainTabsPillStyle;
        final boolean pillGlass = org.telegram.messenger.LagramConfig.mainTabsPillGlass;
        final boolean pillAccentTint = org.telegram.messenger.LagramConfig.mainTabsPillAccentTint;
        final boolean showSearchOrb = org.telegram.messenger.LagramConfig.mainTabsSearchOrb;
        final boolean searchOrbLeft = org.telegram.messenger.LagramConfig.mainTabsSearchOrbLeft;
        final boolean isDark = resourceProvider != null ? resourceProvider.isDark() : Theme.isCurrentThemeDark();

        final int baseConfigHash = (showContacts ? 1 : 0)
                | (showCalls ? 2 : 0)
                | (showSettings ? 4 : 0)
                | (showProfile ? 8 : 0)
                | (showSaved ? 16 : 0)
                | (showLagram ? 32 : 0)
                | (newsTabShown ? 64 : 0)
                | (callsTabShown ? 128 : 0)
                | (org.telegram.messenger.LagramConfig.mainTabsShowBottomFade ? 256 : 0)
                | (barGlass ? 512 : 0)
                | (pillGlass ? 1024 : 0)
                | (pillAccentTint ? 2048 : 0)
                | (isDark ? 4096 : 0)
                | (labelMode << 13)
                | (widthMode << 16)
                | (pillStyle << 19)
                | (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() ? (1 << 23) : 0)
                | (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle() ? (1 << 24) : 0)
                | (showMusic ? (1 << 25) : 0)
                | (musicTabShown ? (1 << 26) : 0)
                | (org.telegram.messenger.LagramConfig.useMaterialWallpaperPalette() ? (1 << 27) : 0)
                | (showSearchOrb ? (1 << 28) : 0)
                | (searchOrbLeft ? (1 << 29) : 0);
        final int configHash = baseConfigHash
                ^ (org.telegram.messenger.LagramConfig.liquidGlassTuningVersion * 1009)
                ^ (org.telegram.messenger.LagramConfig.mainTabsOrder != null ? org.telegram.messenger.LagramConfig.mainTabsOrder.hashCode() * 17 : 0)
                ^ (Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider) * 31)
                ^ (Theme.getColor(Theme.key_glass_tabSelected, resourceProvider) * 131)
                ^ (Theme.getColor(Theme.key_chats_actionBackground, resourceProvider) * 193)
                ^ (org.telegram.messenger.LagramConfig.mainTabsDockStyle * 199)
                ^ (org.telegram.messenger.LagramConfig.mainTabsDockPalette * 257)
                ^ (org.telegram.messenger.LagramConfig.mainTabsSettingsAvatar ? 521 : 0)
                ^ (org.telegram.messenger.LagramConfig.mainTabsInnerCornerDp * 709)
                ^ (org.telegram.messenger.LagramConfig.mainTabsItemGapDp * 911)
                ^ (org.telegram.messenger.LagramConfig.mainTabsBottomMarginDp * 1031)
                ^ (org.telegram.messenger.LagramConfig.homeChatMosaicSideMarginDp * 1151);
        if (configHash == lastAppliedBottomBarHash) {
            return;
        }
        lastAppliedBottomBarHash = configHash;

        if (showSaved) {
            ensureSavedTabView();
        }
        if (showLagram) {
            ensureLagramTabView();
        }
        final boolean orderChanged = applyMainTabsOrderToLayout();
        final boolean anim = !orderChanged && animated && fragmentView != null && fragmentView.isAttachedToWindow();
        setBottomTabVisible(tabs[INDEX_CHATS], true, anim);
        setBottomTabVisible(tabs[INDEX_NEWS], newsTabShown && showContacts, anim);
        setBottomTabVisible(tabs[INDEX_CONTACTS], !newsTabShown && showContacts, anim);
        setBottomTabVisible(tabs[INDEX_SETTINGS], showSettings, anim);
        setBottomTabVisible(tabs[INDEX_CALLS], showCalls, anim);
        setBottomTabVisible(tabs[INDEX_MUSIC], musicTabShown && showMusic, anim);
        setBottomTabVisible(tabs[INDEX_PROFILE], showProfile, anim);
        setBottomTabVisible(savedTabView, showSaved, anim);
        setBottomTabVisible(lagramTabView, showLagram, anim);

        final int visibleCount = 1
                + (showContacts ? 1 : 0)
                + (showSettings ? 1 : 0)
                + (showCalls ? 1 : 0)
                + ((musicTabShown && showMusic) ? 1 : 0)
                + (showProfile ? 1 : 0)
                + (showSaved ? 1 : 0)
                + (showLagram ? 1 : 0);
        final boolean dense = visibleCount >= 6 || (showSearchOrb && visibleCount >= 5);
        for (GlassTabView tab : tabs) {
            if (tab != null) {
                tab.applyLagramStyle(labelMode, pillStyle, pillGlass, pillAccentTint, dense);
            }
        }
        if (tabs[INDEX_SETTINGS] != null) {
            tabs[INDEX_SETTINGS].setLagramSettingsAvatarMode(
                    org.telegram.messenger.LagramConfig.mainTabsSettingsAvatar
                            && org.telegram.ui.Components.glass.LagramBottomBarStyle.isCustomDockActive(),
                    currentAccount
            );
        }
        if (savedTabView != null) {
            savedTabView.applyLagramStyle(labelMode, pillStyle, pillGlass, pillAccentTint, dense);
        }
        if (lagramTabView != null) {
            lagramTabView.applyLagramStyle(labelMode, pillStyle, pillGlass, pillAccentTint, dense);
        }

        updateTabsBarBackground();
        applyLagramSearchOrbVisibility();
        blur3_updateFragmentsGlass();
        tabsView.applyLagramConfig(labelMode, widthMode, pillStyle, pillGlass, pillAccentTint, showSearchOrb);
        tabsView.setMaxWidth(MainTabsLayout.getLagramMaxWidth(visibleCount, labelMode, widthMode, showSearchOrb));
        tabsView.requestLayout();
        if (tabsDockRow != null) {
            tabsDockRow.requestLayout();
        }

        if (viewPager != null) {
            final int curPos = viewPager.getCurrentPosition();
            final boolean callsOrSettingsHidden = callsTabShown ? !showCalls : !showSettings;
            if ((curPos == positionNewsOrContacts() && !showContacts)
                    || (curPos == positionProfile() && !showProfile)
                    || (musicTabShown && curPos == POSITION_MUSIC && !showMusic)
                    || (curPos == POSITION_CALLS_OR_SETTINGS && callsOrSettingsHidden)) {
                selectTab(positionChats(), anim);
                viewPager.scrollToPosition(positionChats());
            } else {
                selectTab(curPos, false);
            }
        }
        checkUi_fadeView();
    }

    private void ensureSavedTabView() {
        if (savedTabView != null || tabsView == null) {
            return;
        }
        final Context context = tabsView.getContext();
        savedTabView = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.SAVED, R.string.SavedMessages);
        String savedLabel = LocaleController.getString(R.string.SavedMessages);
        if (savedLabel != null && savedLabel.length() > 11) {
            savedTabView.setText(savedLabel.toLowerCase().contains("guardad") ? "Guardados" : "Saved");
        }
        savedTabView.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putLong("user_id", getUserConfig().getClientUserId());
            presentFragment(new ChatActivity(args));
        });
        tabsView.addTabToIgnoreClick(savedTabView);
    }

    private void ensureLagramTabView() {
        if (lagramTabView != null || tabsView == null) {
            return;
        }
        final Context context = tabsView.getContext();
        lagramTabView = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.LAGRAM, R.string.LagramSettings);
        lagramTabView.setText("Lagram");
        lagramTabView.setOnClickListener(v -> presentFragment(new LagramSettingsActivity()));
        tabsView.addTabToIgnoreClick(lagramTabView);
    }

    private boolean applyMainTabsOrderToLayout() {
        if (tabsView == null || tabs == null) {
            return false;
        }
        String[] order = org.telegram.messenger.LagramConfig.getMainTabsOrderList();
        java.util.ArrayList<View> desired = new java.util.ArrayList<>(9);
        for (String key : order) {
            if ("contacts".equals(key)) {
                if (tabs[INDEX_NEWS] != null) desired.add(tabs[INDEX_NEWS]);
                if (tabs[INDEX_CONTACTS] != null) desired.add(tabs[INDEX_CONTACTS]);
            } else if ("chats".equals(key)) {
                if (tabs[INDEX_CHATS] != null) desired.add(tabs[INDEX_CHATS]);
            } else if ("settings".equals(key)) {
                if (tabs[INDEX_SETTINGS] != null) desired.add(tabs[INDEX_SETTINGS]);
            } else if ("calls".equals(key)) {
                if (tabs[INDEX_CALLS] != null) desired.add(tabs[INDEX_CALLS]);
            } else if ("music".equals(key)) {
                if (tabs[INDEX_MUSIC] != null) desired.add(tabs[INDEX_MUSIC]);
            } else if ("profile".equals(key)) {
                if (tabs[INDEX_PROFILE] != null) desired.add(tabs[INDEX_PROFILE]);
            } else if ("saved".equals(key)) {
                if (savedTabView != null) desired.add(savedTabView);
            } else if ("lagram".equals(key)) {
                if (lagramTabView != null) desired.add(lagramTabView);
            }
        }
        boolean matches = desired.size() == tabsView.getChildCount();
        if (matches) {
            for (int i = 0; i < desired.size(); i++) {
                if (tabsView.getChildAt(i) != desired.get(i)) {
                    matches = false;
                    break;
                }
            }
        }
        if (matches) {
            return false;
        }
        if (tabsView.getChildCount() > 0) {
            tabsView.removeAllViews();
        }
        for (int i = 0; i < desired.size(); i++) {
            tabsView.addView(desired.get(i));
        }
        return true;
    }

    private void setBottomTabVisible(View tab, boolean visible, boolean animated) {
        if (tabsView == null || tab == null) {
            return;
        }
        tabsView.setViewVisible(tab, visible, animated);
        if (!animated) {
            tab.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }
    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> themeDescriptions = super.getThemeDescriptions();

        ThemeDescription.ThemeDescriptionDelegate cellDelegate = this::blur3_updateColors;

        return themeDescriptions;
    }

    /* * */

    private class MainTabsActivityControllerImpl implements MainTabsActivityController {
        @Override
        public void setTabsVisible(boolean visible) {
            animatorTabsVisible.setValue(visible, true);
        }
    }


    /* Slide */

    @Override
    public boolean canBeginSlide() {
        final BaseFragment fragment = getCurrentVisibleFragment();
        return fragment != null && fragment.canBeginSlide();
    }

    @Override
    public void onBeginSlide() {
        super.onBeginSlide();
        final BaseFragment fragment = getCurrentVisibleFragment();
        if (fragment != null) {
            fragment.onBeginSlide();
        }
    }

    @Override
    public void onSlideProgress(boolean isOpen, float progress) {
        final BaseFragment fragment = getCurrentVisibleFragment();
        if (fragment != null) {
            fragment.onSlideProgress(isOpen, progress);
        }
    }

    @Override
    public Animator getCustomSlideTransition(boolean topFragment, boolean backAnimation, float distanceToMove) {
        final BaseFragment fragment = getCurrentVisibleFragment();
        return fragment != null ? fragment.getCustomSlideTransition(topFragment, backAnimation, distanceToMove) : null;
    }

    @Override
    public void prepareFragmentToSlide(boolean topFragment, boolean beginSlide) {
        final BaseFragment fragment = getCurrentVisibleFragment();
        if (fragment != null) {
            fragment.prepareFragmentToSlide(topFragment, beginSlide);
        }
    }


    private HintView2 accountSwitchHint;
    private boolean accountSwitchHintShown;

    private void showAccountChangeHint() {
        if (accountSwitchHintShown) return;

        if (accountSwitchHint == null && HintsController.Hint.AccountSwitchHint.show()) {
            AndroidUtilities.runOnUIThread(() -> {
                if (getContext() == null || contentView == null || tabsView == null || tabs == null || isFinished) return;

                final View v = tabs[INDEX_PROFILE];
                if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() <= 0) return;
                final float translate = (contentView.getWidth() - ((tabsView.getX() + v.getX()) + v.getWidth()) + v.getWidth() / 2f) / AndroidUtilities.density;

                accountSwitchHint = new HintView2(getContext(), HintView2.DIRECTION_BOTTOM);
                accountSwitchHint.setTranslationY(-navigationBarHeight + dp(4));
                accountSwitchHint.setPadding(dp(7.33f), 0, dp(7.33f), 0);
                accountSwitchHint.setMultilineText(false);
                accountSwitchHint.setCloseButton(true);
                accountSwitchHint.setText(getString(R.string.SwitchAccountHint));
                accountSwitchHint.setJoint(1, -translate + 7.33f);
                contentView.addView(accountSwitchHint, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 100, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL, 0, 0, 0, DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS));
                accountSwitchHint.setOnHiddenListener(() -> AndroidUtilities.removeFromParent(accountSwitchHint));
                accountSwitchHint.setDuration(8000);
                accountSwitchHint.show();

                HintsController.Hint.AccountSwitchHint.increment();
            }, 1500);
        }

        accountSwitchHintShown = true;
    }


    /* * */

    private final @NonNull GlassSourceColor iBlur3SourceColor;
    private final @Nullable GlassSourceRenderNode iBlur3SourceTabGlass;
    private final @Nullable GlassSourceRenderNode iBlur3SourceTabFrosted;

    /** The one the tabs draw now; null with the blur off, they are on the color then. */
    @Nullable
    private GlassSourceRenderNode getActiveTabSource() {
        final GlassSettings settings = GlassEngine.getCurrentGlassSettings();
        if (!settings.isBlurEnabled) {
            return null;
        }
        // The fixed renderer blurs the raw node itself, even when refraction is disabled.
        if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) return iBlur3SourceTabGlass;
        return settings.isLiquidGlassEnabled && Build.VERSION.SDK_INT >= 33 ? iBlur3SourceTabGlass : iBlur3SourceTabFrosted;
    }

    private final RectF fragmentPosition = new RectF();
    private final RectF tabsCapturePosition = new RectF();
    private final Runnable onFragmentGlassCaptured = this::blur3_onFragmentGlassCaptured;

    private void blur3_onFragmentGlassCaptured() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && useTabsGlass()) {
            final GlassSourceRenderNode activeSource = getActiveTabSource();
            if (activeSource != null) {
                blur3_invalidateBlur();
                if (tabsView != null) {
                    tabsView.invalidate();
                }
                if (searchOrbButton != null && searchOrbButton.getVisibility() == View.VISIBLE) {
                    searchOrbButton.invalidate();
                }
            }
        }
    }

    private int lastCaptureTop = Integer.MIN_VALUE;
    private int lastCaptureBottom = Integer.MIN_VALUE;
    private int lastCaptureWidth = Integer.MIN_VALUE;
    private int lastCaptureFragHash = Integer.MIN_VALUE;
    private boolean lastCaptureEnabled;
    private boolean lastCapturePearl;

    /** The tabs go to the capture of the page under them: the full width, the place of the shown tabs whatever they do. */
    private void blur3_updateFragmentsGlass() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || iBlur3SourceTabGlass == null || contentView == null) {
            return;
        }

        org.telegram.messenger.LagramConfig.ensureLoaded();
        final boolean captureEnabled = useTabsGlass()
                && GlassEngine.getCurrentGlassSettings().isBlurEnabled;
        final int updateLayoutHeight = updateLayoutWrapper != null && updateLayoutWrapper.isUpdateLayoutVisible() ? dp(UpdateLayoutWrapper.HEIGHT) : 0;
        final int bottom = contentView.getHeight() - navigationBarHeight - updateLayoutHeight - dp(DialogsActivity.MAIN_TABS_MARGIN);
        final int top = bottom - dp(DialogsActivity.MAIN_TABS_HEIGHT);
        final int cw = contentView.getWidth();
        final int fragCount = fragmentsArr.size();
        int readyHash = 1;
        for (int a = 0; a < fragCount; a++) {
            final BaseFragment fragment = fragmentsArr.valueAt(a).fragment;
            final View view = fragment.fragmentView;
            if (view != null && view.getWidth() > 0 && fragment instanceof TabFragmentDelegate) {
                readyHash = 31 * readyHash + System.identityHashCode(fragment);
            }
        }

        final boolean isPearlCapture = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
        if (captureEnabled == lastCaptureEnabled
                && isPearlCapture == lastCapturePearl
                && (!captureEnabled || (top == lastCaptureTop && bottom == lastCaptureBottom && cw == lastCaptureWidth))
                && readyHash == lastCaptureFragHash) {
            return;
        }
        lastCaptureEnabled = captureEnabled;
        lastCapturePearl = isPearlCapture;
        lastCaptureTop = top;
        lastCaptureBottom = bottom;
        lastCaptureWidth = cw;
        lastCaptureFragHash = readyHash;

        for (int a = 0; a < fragCount; a++) {
            final BaseFragment fragment = fragmentsArr.valueAt(a).fragment;
            final View view = fragment.fragmentView;
            if (view == null || view.getWidth() <= 0 || !(fragment instanceof TabFragmentDelegate)) {
                continue;
            }
            if (!captureEnabled || top >= view.getHeight()) {
                fragment.setParentGlass(null, null);
            } else {
                // Include three sigma of content for the 5.3dp reference blur.
                final int pad = dp(org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle() ? 16 : 1);
                tabsCapturePosition.set(0, top - pad, view.getWidth(), bottom + pad);
                fragment.setParentGlass(tabsCapturePosition, onFragmentGlassCaptured);
            }
        }
    }

    private void blur3_invalidateBlur() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || iBlur3SourceTabGlass == null || fragmentView == null) {
            return;
        }

        blur3_updateFragmentsGlass();
        if (!useTabsGlass()) {
            return;
        }
        final int width = fragmentView.getMeasuredWidth();
        final int height = fragmentView.getMeasuredHeight();
        final GlassSourceRenderNode source = getActiveTabSource();
        if (source != null) {
            final boolean neededUpdate = source.needUpdateDisplayList(width, height);
            source.setSize(width, height);
            source.updateDisplayListIfNeeded();
            if (neededUpdate) {
                if (tabsViewBackground != null) {
                    tabsViewBackground.invalidateDisplayList();
                }
                if (searchOrbGlassBackground != null) {
                    searchOrbGlassBackground.invalidateDisplayList();
                }
                if (tabsView != null) {
                    tabsView.invalidate();
                }
                if (searchOrbButton != null && searchOrbButton.getVisibility() == View.VISIBLE) {
                    searchOrbButton.invalidate();
                }
            }
        }
    }

    private int lastFadeBgColor = Integer.MIN_VALUE;

    private void blur3_updateFadeColors() {
        final int color = getEstBackgroundColor();
        if (color != lastFadeBgColor) {
            lastFadeBgColor = color;
            iBlur3SourceColor.setColor(color);
            if (fadeView != null) {
                fadeView.invalidate();
            }
        }
    }

    private void blur3_updateColors() {
        blur3_updateFadeColors();
        if (tabsViewBackground != null) {
            tabsViewBackground.updateColors();
        }
        if (searchOrbGlassBackground != null) {
            searchOrbGlassBackground.updateColors();
        }
        updateTabsBarBackground();
        blur3_invalidateBlur();
        if (fadeView != null) {
            fadeView.invalidate();
        }
        if (tabsView != null) {
            tabsView.invalidate();
        }
        if (tabs != null) {
            for (GlassTabView tabView : tabs) {
                tabView.updateColorsLottie();
            }
        }
        if (savedTabView != null) {
            savedTabView.updateColorsLottie();
        }
        if (lagramTabView != null) {
            lagramTabView.updateColorsLottie();
        }
    }

    @Override
    public EdgeToEdgeSupportMode getEdgeToEdgeSupportMode() {
        return EdgeToEdgeSupportMode.FULL;
    }

    @Override
    public void onThemeColorsChanged() {
        try {
            super.onThemeColorsChanged();
            blur3_updateColors();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    /** theme editor: colors this page shows (former ThemeDescription keys) */
    @Override
    public void addThemeColorKeys(HashSet<Integer> keys) {
        super.addThemeColorKeys(keys);
        keys.add(Theme.key_dialogBackground);
        keys.add(Theme.key_windowBackgroundWhite);
    }
}
