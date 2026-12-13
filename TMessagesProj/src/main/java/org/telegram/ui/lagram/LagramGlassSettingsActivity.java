package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.DialogsActivity;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.source.GlassSourceColor;

import java.util.ArrayList;

/**
 * Dedicated Glass & Blur settings screen with a live native Lagram preview
 * (real ActionBar, ChatAvatarContainer, pill/circle buttons, and real AGSL shader).
 */
public class LagramGlassSettingsActivity extends LagramUniversalSettingsFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int PICK_CHAT = 1;
    private static final int CYCLE_BACKDROP = 2;
    private static final int SWITCH_BLUR = 3;
    private static final int SWITCH_LIQUID_GLASS = 4;
    private static final int SLIDER_BLACK_RIM = 5;
    private static final int SLIDER_WHITE_RIM = 6;
    private static final int SLIDER_FILL = 7;
    private static final int RESET_GLASS = 8;
    private static final int SWITCH_HARMONY_IN_BLUR = 9;
    private static final int SLIDER_CORE_WARP = 10;
    private static final int SLIDER_SPATIAL_TWIST = 11;

    private static final String[] BACKDROP_NAMES = {
            "Chat Verde", "Perfil Coral", "Perfil Morado", "Noche Oscura"
    };

    private LiveGlassPreview preview;
    private long previewDialogId;
    private int backdropIndex = 0;
    private boolean tuningRefreshPending = false;
    private final Runnable tuningRefreshRunnable = () -> {
        tuningRefreshPending = false;
        if (preview != null) {
            preview.refreshShaderTuningOnly();
        }
        if (simpleActionBar != null) {
            simpleActionBar.invalidate();
        } else if (actionBar != null) {
            actionBar.invalidate();
        }
    };

    @Override
    protected CharSequence getTitle() {
        return "Glass y Desenfoque";
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        backdropIndex = Theme.isCurrentThemeDark() ? 3 : 0;
        View result = super.createView(context);
        listView.setSegmentedSections();
        return result;
    }

    @Override
    public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        getNotificationCenter().addObserver(this, NotificationCenter.dialogsUnreadCounterChanged);
        getNotificationCenter().addObserver(this, NotificationCenter.updateInterfaces);
        return true;
    }

    @Override
    public void onPause() {
        super.onPause();
        LagramConfig.flushLiquidGlassTuning();
    }

    @Override
    public void onFragmentDestroy() {
        LagramConfig.flushLiquidGlassTuning();
        if (preview != null) {
            preview.removeCallbacks(tuningRefreshRunnable);
            preview.releaseGpuResources();
        }
        tuningRefreshPending = false;
        getNotificationCenter().removeObserver(this, NotificationCenter.dialogsUnreadCounterChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.updateInterfaces);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (preview != null) preview.bind();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (preview != null) preview.bind();
    }

    private void notifyGlassChanged() {
        GlassEngine.getGlassSettingsGenerationId();
        if (preview != null) {
            preview.refreshGlass();
        }
        if (simpleActionBar != null) {
            simpleActionBar.updateColors();
            simpleActionBar.invalidate();
        } else if (actionBar != null) {
            actionBar.updateColors();
            actionBar.invalidate();
        }
        glassEngine.invalidate();
        if (fragmentView != null) {
            fragmentView.invalidate();
        }
    }

    /** Coalesces rapid 120Hz/240Hz slider drags to at most one lightweight GPU uniform refresh per vsync frame. */
    private void notifyGlassTuningChanged() {
        if (preview == null) return;
        if (!tuningRefreshPending) {
            tuningRefreshPending = true;
            preview.postOnAnimation(tuningRefreshRunnable);
        }
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (preview == null) {
            preview = new LiveGlassPreview(getContext());
        }
        items.add(UItem.asHeader("Vista previa en vivo"));
        items.add(UItem.asCustom(preview, 174));
        items.add(UItem.asButton(PICK_CHAT, R.drawable.msg_discussion, getString(R.string.LagramChatHeaderSelectChat)));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                CYCLE_BACKDROP,
                R.drawable.msg_theme,
                "Fondo de prueba",
                BACKDROP_NAMES,
                backdropIndex,
                which -> {
                    backdropIndex = which;
                    if (preview != null) preview.setBackdropIndex(backdropIndex);
                }
        ));
        items.add(UItem.asShadow(null));

        final boolean blurEnabled = LiteMode.isEnabled(LiteMode.FLAG_CHAT_BLUR);
        final boolean liquidEnabled = Build.VERSION.SDK_INT >= 33 && blurEnabled && LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS);
        final boolean harmonyInBlurEnabled = Build.VERSION.SDK_INT >= 33 && blurEnabled && !liquidEnabled && LagramConfig.harmonyLightInBlurMode;

        items.add(UItem.asHeader("Motor visual"));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                SWITCH_BLUR,
                R.drawable.msg_photo_blur,
                "Desenfoque (Blur fuerte)",
                "Desenfoque de fondo con el mismo acabado y bordes de Glass",
                blurEnabled
        ));
        if (Build.VERSION.SDK_INT >= 33 && blurEnabled && !liquidEnabled) {
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    SWITCH_HARMONY_IN_BLUR,
                    R.drawable.msg_theme,
                    "Glass Espacial en Desenfoque",
                    "Activa la lente espacial invertida sobre el blur fuerte",
                    LagramConfig.harmonyLightInBlurMode
            ));
        }
        if (Build.VERSION.SDK_INT >= 33) {
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    SWITCH_LIQUID_GLASS,
                    R.drawable.msg_theme,
                    "Glass Espacial Invertido",
                    "Borde suave que intensifica y tuerce la refracción hacia el centro con blur progresivo",
                    liquidEnabled
            ));
        }
        items.add(UItem.asShadow(null));

        if (Build.VERSION.SDK_INT >= 33 && blurEnabled) {
            items.add(UItem.asHeader("Ajuste fino de Glass Espacial"));
            items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                    SLIDER_CORE_WARP,
                    "Refracción en el centro",
                    0, 220, LagramConfig.glassSpatialCoreWarp, 135, "%",
                    value -> {
                        if (value == LagramConfig.glassSpatialCoreWarp) return;
                        LagramConfig.setGlassSpatialCoreWarp(value);
                        notifyGlassTuningChanged();
                    }
            ));
            items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                    SLIDER_SPATIAL_TWIST,
                    "Torcedura espacial (onda/vórtice)",
                    0, 180, LagramConfig.glassSpatialTwist, 95, "%",
                    value -> {
                        if (value == LagramConfig.glassSpatialTwist) return;
                        LagramConfig.setGlassSpatialTwist(value);
                        notifyGlassTuningChanged();
                    }
            ));
            items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                    SLIDER_WHITE_RIM,
                    "Brillo blanco (12h / 6h)",
                    0, 100, LagramConfig.glassTopBottomWhiteRim, 94, "%",
                    value -> {
                        if (value == LagramConfig.glassTopBottomWhiteRim) return;
                        LagramConfig.setGlassTopBottomWhiteRim(value);
                        notifyGlassTuningChanged();
                    }
            ));
            items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                    SLIDER_BLACK_RIM,
                    "Contorno lateral negro (3h / 9h)",
                    0, 100, LagramConfig.glassSideBlackRim, 72, "%",
                    value -> {
                        if (value == LagramConfig.glassSideBlackRim) return;
                        LagramConfig.setGlassSideBlackRim(value);
                        notifyGlassTuningChanged();
                    }
            ));
            items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                    SLIDER_FILL,
                    "Relleno interior del cristal",
                    0, 100, LagramConfig.glassInteriorFill, 24, "%",
                    value -> {
                        if (value == LagramConfig.glassInteriorFill) return;
                        LagramConfig.setGlassInteriorFill(value);
                        notifyGlassTuningChanged();
                    }
            ));
            items.add(UItem.asButton(RESET_GLASS, R.drawable.msg_reset, "Restablecer Glass Espacial"));
            items.add(UItem.asShadow(null));
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == PICK_CHAT) {
            Bundle args = new Bundle();
            args.putBoolean("onlySelect", true);
            args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_DEFAULT);
            DialogsActivity picker = new DialogsActivity(args);
            picker.setDelegate((fragment, dids, message, param, notify, scheduleDate, repeat, topics) -> {
                if (!dids.isEmpty()) previewDialogId = dids.get(0).dialogId;
                fragment.finishFragment();
                if (preview != null) preview.bind();
                return true;
            });
            presentFragment(picker);
            return;
        } else if (item.id == SWITCH_BLUR) {
            final boolean nextBlur = !LiteMode.isEnabled(LiteMode.FLAG_CHAT_BLUR);
            LiteMode.toggleFlag(LiteMode.FLAG_CHAT_BLUR, nextBlur);
            if (!nextBlur && LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS)) {
                LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, false);
            }
            LiteMode.savePreference();
            notifyGlassChanged();
            if (listView != null && listView.adapter != null) listView.adapter.update(true);
            return;
        } else if (item.id == SWITCH_HARMONY_IN_BLUR) {
            LagramConfig.setHarmonyLightInBlurMode(!LagramConfig.harmonyLightInBlurMode);
            notifyGlassChanged();
            if (listView != null && listView.adapter != null) listView.adapter.update(true);
            return;
        } else if (item.id == SWITCH_LIQUID_GLASS) {
            final boolean currentlyOn = LiteMode.isEnabled(LiteMode.FLAG_CHAT_BLUR) && LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS);
            final boolean nextGlass = !currentlyOn;
            if (nextGlass && !LiteMode.isEnabled(LiteMode.FLAG_CHAT_BLUR)) {
                LiteMode.toggleFlag(LiteMode.FLAG_CHAT_BLUR, true);
            }
            LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, nextGlass);
            LiteMode.savePreference();
            notifyGlassChanged();
            if (listView != null && listView.adapter != null) listView.adapter.update(true);
            return;
        } else if (item.id == RESET_GLASS) {
            LagramConfig.resetLiquidGlassTuning();
            notifyGlassChanged();
            if (listView != null && listView.adapter != null) listView.adapter.update(true);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    private void openPreviewChat() {
        if (previewDialogId == 0) return;
        Bundle args = new Bundle();
        if (DialogObject.isUserDialog(previewDialogId)) args.putLong("user_id", previewDialogId);
        else if (DialogObject.isChatDialog(previewDialogId)) args.putLong("chat_id", -previewDialogId);
        else if (DialogObject.isEncryptedDialog(previewDialogId)) args.putInt("enc_id", DialogObject.getEncryptedChatId(previewDialogId));
        else return;
        presentFragment(new ChatActivity(args));
    }

    /**
     * Real native Lagram preview stage: paints a rich colorful backdrop into the stage canvas
     * and feeds three dedicated GlassSources (AGSL Liquid Glass, hardware Blur-only, and clean static)
     * so all three modes and live slider adjustments render identically to the real app.
     */
    private final class LiveGlassPreview extends FrameLayout implements Theme.Colorable {
        private final ActionBar bar;
        private final ChatAvatarContainer avatar;
        private final ActionBarMenuItem more;
        private final BlurredBackgroundDrawable attachBg;
        private final BlurredBackgroundDrawable pillBg;
        private final BlurredBackgroundDrawable micBg;
        private final TextView pillLabel;
        private final ImageView attachIcon;
        private final ImageView emojiIcon;
        private final ImageView micIcon;
        private final PreviewBackdropSource backdropSource;
        private final PreviewFrostedBackdropSource glassBlurSource;
        private final PreviewFrostedBackdropSource frostedSource;
        private final GlassSourceColor staticSource;
        private final RectF stageRect = new RectF();

        LiveGlassPreview(Context context) {
            super(context);
            setWillNotDraw(false);
            setMinimumHeight(dp(174));
            setPadding(dp(10), dp(10), dp(10), dp(10));
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(dp(6), dp(6), view.getWidth() - dp(6), view.getHeight() - dp(6), dp(22));
                }
            });
            setClipToOutline(true);

            backdropSource = new PreviewBackdropSource();
            backdropSource.setStyle(backdropIndex);
            glassBlurSource = new PreviewFrostedBackdropSource(backdropSource, 1.6f);
            frostedSource = new PreviewFrostedBackdropSource(backdropSource, 20f);
            staticSource = new GlassSourceColor();
            staticSource.setColor(Theme.getColor(Theme.key_windowBackgroundWhite, getResourceProvider()));

            BlurredBackgroundDrawableViewFactory factory = new BlurredBackgroundDrawableViewFactory(glassBlurSource, frostedSource, staticSource);
            factory.setSourceRootView(new ViewPositionWatcher(this), this);
            factory.setLiquidGlassEffectAllowed(true);

            // 1) Real Lagram Chat Header (Back circle + Contact pill + Call/More pill)
            bar = new ActionBar(context, getResourceProvider());
            bar.setOccupyStatusBar(false);
            bar.setBackButtonDrawable(new BackDrawable(false));
            bar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon, getResourceProvider()), false);
            bar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
                @Override
                public void onItemClick(int id) {
                    openPreviewChat();
                }
            });
            bar.createMenu().addItem(1, R.drawable.msg_calls);
            more = bar.createMenu().addItem(2, R.drawable.ic_ab_other);
            more.setContentDescription(getString(R.string.AccDescrMoreOptions));
            avatar = new ChatAvatarContainer(context, LagramGlassSettingsActivity.this, false, getResourceProvider());
            avatar.setOccupyStatusBar(false);
            avatar.setGlassMode();
            avatar.setOnClickListener(v -> openPreviewChat());
            bar.addView(avatar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT, 52, 0, 52, 0));
            bar.createMenu().bringToFront();
            addView(bar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 4, 8, 4, 0));
            bar.setupGlass(factory, BlurredBackgroundProviderImpl.topPanelChatActivity(getResourceProvider()));
            bar.setChatAvatarContainer(avatar);
            avatar.setActionBar(bar);

            // 2) Real V33 Chat Bottom Interface (40dp attach circle + 40dp Mensaje/emoji pill + 40dp mic circle, 6dp gap)
            LinearLayout bottomRow = new LinearLayout(context);
            bottomRow.setOrientation(LinearLayout.HORIZONTAL);
            bottomRow.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout attachCircle = new FrameLayout(context);
            attachBg = factory.create(attachCircle, BlurredBackgroundProviderImpl.bottomPanelChatActivity(getResourceProvider()));
            attachBg.setRadius(dp(20));
            attachCircle.setBackground(attachBg);

            attachIcon = new ImageView(context);
            attachIcon.setImageResource(R.drawable.msg_input_attach2);
            attachIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            attachCircle.addView(attachIcon, LayoutHelper.createFrame(24, 24, Gravity.CENTER));
            bottomRow.addView(attachCircle, LayoutHelper.createLinear(40, 40, Gravity.CENTER_VERTICAL, 0, 0, 6, 0));

            LinearLayout msgPill = new LinearLayout(context);
            msgPill.setOrientation(LinearLayout.HORIZONTAL);
            msgPill.setGravity(Gravity.CENTER_VERTICAL);
            msgPill.setPadding(dp(14), 0, dp(9), 0);
            pillBg = factory.create(msgPill, BlurredBackgroundProviderImpl.bottomPanelChatActivity(getResourceProvider()));
            pillBg.setRadius(dp(20));
            msgPill.setBackground(pillBg);

            pillLabel = new TextView(context);
            pillLabel.setText("Mensaje");
            pillLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
            msgPill.addView(pillLabel, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));

            emojiIcon = new ImageView(context);
            emojiIcon.setImageResource(R.drawable.ic_lagram_ios27_sticker);
            emojiIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            msgPill.addView(emojiIcon, LayoutHelper.createLinear(22, 22, Gravity.CENTER_VERTICAL));
            bottomRow.addView(msgPill, LayoutHelper.createLinear(0, 40, 1f, Gravity.CENTER_VERTICAL, 0, 0, 6, 0));

            FrameLayout micCircle = new FrameLayout(context);
            micBg = factory.create(micCircle, BlurredBackgroundProviderImpl.bottomPanelChatActivity(getResourceProvider()));
            micBg.setRadius(dp(20));
            micCircle.setBackground(micBg);

            micIcon = new ImageView(context);
            micIcon.setImageResource(R.drawable.input_mic);
            micIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            micCircle.addView(micIcon, LayoutHelper.createFrame(24, 24, Gravity.CENTER));
            bottomRow.addView(micCircle, LayoutHelper.createLinear(40, 40, Gravity.CENTER_VERTICAL));

            addView(bottomRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.BOTTOM, 16, 0, 16, 12));

            bind();
            updateColors();
        }

        void setBackdropIndex(int index) {
            backdropSource.setStyle(index);
            glassBlurSource.invalidateCache();
            frostedSource.invalidateCache();
            refreshGlass();
        }

        void refreshGlass() {
            bar.updateColors();
            attachBg.updateColors();
            attachBg.invalidateDisplayList();
            attachBg.invalidateSelf();
            pillBg.updateColors();
            pillBg.invalidateDisplayList();
            pillBg.invalidateSelf();
            micBg.updateColors();
            micBg.invalidateDisplayList();
            micBg.invalidateSelf();
            bar.invalidate();
            invalidate();
        }

        void refreshShaderTuningOnly() {
            attachBg.invalidateSelf();
            pillBg.invalidateSelf();
            micBg.invalidateSelf();
            avatar.invalidate();
            for (int i = 0, n = bar.getChildCount(); i < n; i++) {
                bar.getChildAt(i).invalidate();
            }
            bar.invalidate();
            invalidate();
        }

        void releaseGpuResources() {
            attachBg.discardDisplayList();
            pillBg.discardDisplayList();
            micBg.discardDisplayList();
            glassBlurSource.discard();
            frostedSource.discard();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            stageRect.set(dp(6), dp(6), w - dp(6), h - dp(6));
            backdropSource.setStageBounds(stageRect.left, stageRect.top, stageRect.right, stageRect.bottom);
            glassBlurSource.invalidateCache();
            frostedSource.invalidateCache();
            invalidateOutline();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            backdropSource.draw(canvas, stageRect.left, stageRect.top, stageRect.right, stageRect.bottom);
        }

        void bind() {
            if (previewDialogId == 0) {
                for (TLRPC.Dialog dialog : getMessagesController().getDialogs(0)) {
                    if (DialogObject.isUserDialog(dialog.id) || DialogObject.isChatDialog(dialog.id)) {
                        previewDialogId = dialog.id;
                        break;
                    }
                }
                if (previewDialogId == 0) previewDialogId = getUserConfig().getClientUserId();
            }
            boolean separated = LagramConfig.chatHeaderStyle == 1;
            avatar.setSeparatedAvatar(separated, more);
            more.getIconView().setVisibility(separated ? GONE : VISIBLE);
            bar.createMenu().setCompactChatHeaderItem(separated ? more : null);
            if (DialogObject.isUserDialog(previewDialogId) || DialogObject.isEncryptedDialog(previewDialogId)) {
                long userId = previewDialogId;
                if (DialogObject.isEncryptedDialog(previewDialogId)) {
                    TLRPC.EncryptedChat encryptedChat = getMessagesController().getEncryptedChat(DialogObject.getEncryptedChatId(previewDialogId));
                    userId = encryptedChat != null ? encryptedChat.user_id : 0;
                }
                TLRPC.User user = getMessagesController().getUser(userId);
                if (user != null) {
                    avatar.setUserAvatar(user);
                    avatar.setTitle(UserObject.getUserName(user));
                    avatar.setSubtitle(LocaleController.formatUserStatus(currentAccount, user));
                }
            } else if (DialogObject.isChatDialog(previewDialogId)) {
                TLRPC.Chat chat = getMessagesController().getChat(-previewDialogId);
                if (chat != null) {
                    avatar.setChatAvatar(chat);
                    avatar.setTitle(chat.title);
                    avatar.setSubtitle(LocaleController.formatPluralString(
                            ChatObject.isChannelAndNotMegaGroup(chat) ? "Subscribers" : "Members",
                            Math.max(1, chat.participants_count)));
                }
            }
            bar.setSeparatedChatHeader(separated, LagramConfig.chatHeaderUnreadCounter ? LagramChatHeaderCounter.get(currentAccount, 0, 0) : 0);
            updateColors();
        }

        @Override
        public void updateColors() {
            staticSource.setColor(Theme.getColor(Theme.key_windowBackgroundWhite, getResourceProvider()));
            int iconColor = Theme.getColor(Theme.key_actionBarDefaultIcon, getResourceProvider());
            bar.setItemsColor(iconColor, false);
            avatar.updateColors();
            pillLabel.setTextColor(Theme.multAlpha(iconColor, 0.58f));
            attachIcon.setColorFilter(iconColor);
            emojiIcon.setColorFilter(Theme.multAlpha(iconColor, 0.62f));
            micIcon.setColorFilter(iconColor);
            refreshGlass();
        }
    }

    /**
     * Procedural colorful wallpaper GlassSource implementing DrawableOwner so BlurredBackgroundDrawable
     * uses its RenderNode + real AGSL LiquidGlassEffect pipeline on GPU.
     * Anchored to stageBounds so all pills/circles refract the exact pixel-aligned backdrop with zero allocations.
     */
    private static final class PreviewBackdropSource implements GlassSource, BlurredBackgroundDrawableViewFactory.DrawableOwner {
        private final Paint gradPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int style = 0;
        private float stageL, stageT, stageR, stageB;
        private float cachedL = Float.NaN, cachedT = Float.NaN, cachedR = Float.NaN, cachedB = Float.NaN;
        private int cachedStyle = -1;

        PreviewBackdropSource() {
            dotPaint.setStyle(Paint.Style.STROKE);
            dotPaint.setStrokeWidth(dp(2));
        }

        void setStyle(int style) {
            this.style = style;
        }

        void setStageBounds(float left, float top, float right, float bottom) {
            stageL = left;
            stageT = top;
            stageR = right;
            stageB = bottom;
        }

        private void ensureShader(float l, float t, float r, float b) {
            if (cachedStyle == style && cachedL == l && cachedT == t && cachedR == r && cachedB == b) {
                return;
            }
            cachedStyle = style;
            cachedL = l;
            cachedT = t;
            cachedR = r;
            cachedB = b;
            int c0, c1, c2;
            switch (style) {
                case 1: // Perfil Coral
                    c0 = 0xFFD66F68; c1 = 0xFFBF5B57; c2 = 0xFFA64B49;
                    dotPaint.setColor(0x28000000);
                    break;
                case 2: // Perfil Morado
                    c0 = 0xFF956AD8; c1 = 0xFF7D53C2; c2 = 0xFF6741A8;
                    dotPaint.setColor(0x28000000);
                    break;
                case 3: // Noche Oscura
                    c0 = 0xFF0E172A; c1 = 0xFF1A2540; c2 = 0xFF121826;
                    dotPaint.setColor(0x2638BDF8);
                    break;
                case 0: // Chat Verde Lagram
                default:
                    c0 = 0xFFC8EAB3; c1 = 0xFFA2D498; c2 = 0xFFB8E1A8;
                    dotPaint.setColor(0x222A6430);
                    break;
            }
            gradPaint.setShader(new LinearGradient(
                    l, t, r, b,
                    new int[]{c0, c1, c2},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        public BlurredBackgroundDrawable createDrawable() {
            return new BlurredBackgroundDrawable(this);
        }

        @Override
        public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
            float l = stageR > stageL ? stageL : left;
            float t = stageB > stageT ? stageT : top;
            float r = stageR > stageL ? stageR : right;
            float b = stageB > stageT ? stageB : bottom;
            if (r <= l || b <= t) return;
            ensureShader(l, t, r, b);
            canvas.drawRect(left, top, right, bottom, gradPaint);
            float step = dp(44);
            float radius = dp(9);
            for (float y = t + dp(18); y < b; y += step) {
                if (y + radius < top || y - radius > bottom) continue;
                for (float x = l + dp(20); x < r; x += step) {
                    if (x + radius < left || x - radius > right) continue;
                    canvas.drawCircle(x, y, radius, dotPaint);
                }
            }
        }
    }

    /**
     * Hardware-blurred wrapper around PreviewBackdropSource for Blur-only mode (Liquid Glass OFF).
     * Records the full stage into a single cached blurred RenderNode once per style/size change so
     * all preview pills and circles sample it with zero per-frame re-recording.
     */
    private static final class PreviewFrostedBackdropSource implements GlassSource, BlurredBackgroundDrawableViewFactory.DrawableOwner {
        private final PreviewBackdropSource rawSource;
        private RenderNode blurNode;
        private boolean dirty = true;
        private int cachedW = -1, cachedH = -1;

        PreviewFrostedBackdropSource(PreviewBackdropSource rawSource, float radiusDp) {
            this.rawSource = rawSource;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                blurNode = new RenderNode("PreviewFrostedBackdrop");
                float radius = dp(radiusDp);
                blurNode.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
            }
        }

        void invalidateCache() {
            dirty = true;
        }

        void discard() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && blurNode != null) {
                blurNode.discardDisplayList();
            }
            dirty = true;
        }

        @Override
        public BlurredBackgroundDrawable createDrawable() {
            return new BlurredBackgroundDrawable(this);
        }

        @Override
        public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurNode != null && canvas.isHardwareAccelerated()) {
                float sl = rawSource.stageR > rawSource.stageL ? rawSource.stageL : left;
                float st = rawSource.stageB > rawSource.stageT ? rawSource.stageT : top;
                float sr = rawSource.stageR > rawSource.stageL ? rawSource.stageR : right;
                float sb = rawSource.stageB > rawSource.stageT ? rawSource.stageB : bottom;
                int w = Math.max(1, Math.round(sr - sl));
                int h = Math.max(1, Math.round(sb - st));
                if (dirty || !blurNode.hasDisplayList() || cachedW != w || cachedH != h) {
                    dirty = false;
                    cachedW = w;
                    cachedH = h;
                    blurNode.setPosition(0, 0, w, h);
                    Canvas c = blurNode.beginRecording();
                    c.translate(-sl, -st);
                    rawSource.draw(c, sl, st, sr, sb);
                    blurNode.endRecording();
                }
                canvas.save();
                canvas.translate(sl, st);
                canvas.drawRenderNode(blurNode);
                canvas.restore();
            } else {
                rawSource.draw(canvas, left, top, right, bottom);
            }
        }
    }
}
