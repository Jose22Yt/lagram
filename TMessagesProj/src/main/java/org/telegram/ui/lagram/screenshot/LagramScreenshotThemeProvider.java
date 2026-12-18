package org.telegram.ui.lagram.screenshot;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.SparseIntArray;

import androidx.core.graphics.ColorUtils;

import org.telegram.ui.ActionBar.EmojiThemes;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Isolated Theme.ResourcesProvider for Lagram's native Customize Screenshot editor.
 * Allows previewing and rendering real ChatMessageCell bubbles under the user's current chat
 * theme or any Telegram EmojiTheme in both Day and Night modes without mutating the live chat.
 */
public class LagramScreenshotThemeProvider implements Theme.ResourcesProvider {

    public static final class ThemeOption {
        public final String id;
        public final EmojiThemes emojiTheme; // null for "current chat" or built-in fallback preset
        public final int[] lightBg;
        public final int[] darkBg;
        public final int lightOutBubble;
        public final int darkOutBubble;
        public final int lightInBubble;
        public final int darkInBubble;
        public final int lightAccent;
        public final int darkAccent;
        public final boolean isCurrentChat;

        public ThemeOption(
                String id,
                EmojiThemes emojiTheme,
                boolean isCurrentChat,
                int[] lightBg,
                int[] darkBg,
                int lightOutBubble,
                int darkOutBubble,
                int lightInBubble,
                int darkInBubble,
                int lightAccent,
                int darkAccent) {
            this.id = id;
            this.emojiTheme = emojiTheme;
            this.isCurrentChat = isCurrentChat;
            this.lightBg = lightBg;
            this.darkBg = darkBg;
            this.lightOutBubble = lightOutBubble;
            this.darkOutBubble = darkOutBubble;
            this.lightInBubble = lightInBubble;
            this.darkInBubble = darkInBubble;
            this.lightAccent = lightAccent;
            this.darkAccent = darkAccent;
        }

        public int[] getBgColors(boolean dark) {
            return dark ? darkBg : lightBg;
        }

        public int getInBubble(boolean dark) {
            return dark ? darkInBubble : lightInBubble;
        }

        public int getOutBubble(boolean dark) {
            return dark ? darkOutBubble : lightOutBubble;
        }

        public int getAccent(boolean dark) {
            return dark ? darkAccent : lightAccent;
        }
    }

    private final int currentAccount;
    private final Theme.ResourcesProvider baseProvider;
    private final boolean initialChatDark;
    private final Drawable currentChatWallpaper;
    private final SparseIntArray currentColors = new SparseIntArray();
    private final HashMap<String, Drawable> currentDrawables = new HashMap<>();
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint patternPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect savedWallpaperBounds = new Rect();

    private ThemeOption activeOption;
    private boolean darkMode;
    private LinearGradient cachedBgGrad;
    private int cachedBgW;
    private int cachedBgH;
    private boolean cachedBgDark;
    private ThemeOption cachedBgOption;

    public LagramScreenshotThemeProvider(int currentAccount, Theme.ResourcesProvider baseProvider, boolean initialDark, Drawable currentChatWallpaper) {
        this.currentAccount = currentAccount;
        this.baseProvider = baseProvider;
        this.initialChatDark = initialDark;
        this.currentChatWallpaper = currentChatWallpaper;
        this.darkMode = initialDark;
        this.activeOption = createCurrentChatOption(baseProvider, initialDark);
        rebuildPalette();
    }

    public static ThemeOption createCurrentChatOption(Theme.ResourcesProvider baseProvider) {
        return createCurrentChatOption(baseProvider, baseProvider != null ? baseProvider.isDark() : Theme.isCurrentThemeDark());
    }

    public static ThemeOption createCurrentChatOption(Theme.ResourcesProvider baseProvider, boolean isDark) {
        int curOut = baseProvider != null ? baseProvider.getColor(Theme.key_chat_outBubble) : Theme.getColor(Theme.key_chat_outBubble);
        int curIn = baseProvider != null ? baseProvider.getColor(Theme.key_chat_inBubble) : Theme.getColor(Theme.key_chat_inBubble);
        int curBtnAccent = baseProvider != null
                ? baseProvider.getColor(Theme.key_featuredStickers_addButton)
                : Theme.getColor(Theme.key_featuredStickers_addButton);
        if (Color.alpha(curBtnAccent) == 0) {
            curBtnAccent = 0xFF8ED462;
        }
        int curBg = baseProvider != null ? baseProvider.getColor(Theme.key_chat_wallpaper) : Theme.getColor(Theme.key_chat_wallpaper);
        if (Color.alpha(curBg) == 0) {
            curBg = isDark ? 0xFF000000 : 0xFFE6EBF2;
        }
        int curBg2 = ColorUtils.blendARGB(curBg, curBtnAccent, isDark ? 0.08f : 0.12f);
        return new ThemeOption(
                "current",
                null,
                true,
                isDark ? new int[]{0xFFD9E8D2, 0xFFC5DFCA, 0xFFE9F2D9} : new int[]{curBg, curBg2},
                isDark ? new int[]{curBg, curBg2} : new int[]{0xFF000000, 0xFF0B0E11},
                isDark ? 0xFFE3FCD4 : curOut,
                isDark ? curOut : 0xFF2B5278,
                0xFFFFFFFF,
                isDark ? curIn : 0xFF1C1E22,
                curBtnAccent,
                curBtnAccent
        );
    }

    public static List<ThemeOption> buildDefaultPresets(Theme.ResourcesProvider baseProvider) {
        ArrayList<ThemeOption> list = new ArrayList<>();
        list.add(createCurrentChatOption(baseProvider));
        // Curated Telegram-style gradient presets (always available immediately, even offline)
        list.add(new ThemeOption(
                "frost_blue", null, false,
                new int[]{0xFFB7E4DC, 0xFFBCCEF8, 0xFFD2C7F6},
                new int[]{0xFF152536, 0xFF1D2440, 0xFF111B2B},
                0xFFDFF4FF, 0xFF28558A,
                0xFFFFFFFF, 0xFF1A2029,
                0xFF2481CC, 0xFF66B2FF
        ));
        list.add(new ThemeOption(
                "meadow_green", null, false,
                new int[]{0xFFDBEDB4, 0xFFAEDF9C, 0xFF9CD4B6},
                new int[]{0xFF112419, 0xFF172D22, 0xFF0D1B14},
                0xFFE7FFD9, 0xFF2C6639,
                0xFFFFFFFF, 0xFF18201B,
                0xFF3A9B44, 0xFF8ED462
        ));
        list.add(new ThemeOption(
                "sunset_peach", null, false,
                new int[]{0xFFFAD3A8, 0xFFF7B5B8, 0xFFE5B3EA},
                new int[]{0xFF2D1924, 0xFF381E2B, 0xFF1F1423},
                0xFFFFE4D6, 0xFF7D354F,
                0xFFFFFFFF, 0xFF241B22,
                0xFFD45B47, 0xFFFF8F7A
        ));
        list.add(new ThemeOption(
                "lavender_mist", null, false,
                new int[]{0xFFD9C7FA, 0xFFC0D4FA, 0xFFF2C9E8},
                new int[]{0xFF1E1734, 0xFF2A1D45, 0xFF161326},
                0xFFEDE2FF, 0xFF563B99,
                0xFFFFFFFF, 0xFF1F1C2A,
                0xFF7A52CC, 0xFFB394FF
        ));
        list.add(new ThemeOption(
                "ocean_teal", null, false,
                new int[]{0xFFA5E2E6, 0xFF92C8E8, 0xFFB8E8D4},
                new int[]{0xFF0F262C, 0xFF13333D, 0xFF0B1C22},
                0xFFD9F7F8, 0xFF1D6270,
                0xFFFFFFFF, 0xFF152226,
                0xFF198A9C, 0xFF5CD6E6
        ));
        list.add(new ThemeOption(
                "rose_berry", null, false,
                new int[]{0xFFFAC2D6, 0xFFF3B5E8, 0xFFD4B5F7},
                new int[]{0xFF2D1426, 0xFF3A1A33, 0xFF1F101E},
                0xFFFFE0EE, 0xFF7D2E62,
                0xFFFFFFFF, 0xFF241922,
                0xFFC9447A, 0xFFFF82B4
        ));
        list.add(new ThemeOption(
                "amber_gold", null, false,
                new int[]{0xFFFAE2A5, 0xFFF5C689, 0xFFE9D8A6},
                new int[]{0xFF2A2112, 0xFF362714, 0xFF1D160C},
                0xFFFFF0C9, 0xFF7A561E,
                0xFFFFFFFF, 0xFF231E17,
                0xFFC7831A, 0xFFFFC15E
        ));
        return list;
    }

    public static ThemeOption fromEmojiTheme(int currentAccount, EmojiThemes emojiTheme) {
        if (emojiTheme == null || emojiTheme.showAsDefaultStub) {
            return null;
        }
        emojiTheme.initColors();
        EmojiThemes.ThemeItem dayItem = emojiTheme.getThemeItem(0);
        EmojiThemes.ThemeItem nightItem = emojiTheme.getThemeItem(1);
        if (dayItem == null && nightItem == null) {
            return null;
        }
        int[] lBg = extractBg(dayItem, new int[]{0xFFC7E2FA, 0xFFD9C9FA});
        int[] dBg = extractBg(nightItem, new int[]{0xFF162030, 0xFF201A33});
        int lOut = dayItem != null && dayItem.outBubbleColor != 0 ? dayItem.outBubbleColor : 0xFFE1F5FE;
        int dOut = nightItem != null && nightItem.outBubbleColor != 0 ? nightItem.outBubbleColor : 0xFF2C5682;
        int lIn = dayItem != null && dayItem.inBubbleColor != 0 ? dayItem.inBubbleColor : 0xFFFFFFFF;
        int dIn = nightItem != null && nightItem.inBubbleColor != 0 ? nightItem.inBubbleColor : 0xFF1C1E22;
        int lAcc = dayItem != null && dayItem.outLineColor != 0 ? dayItem.outLineColor : 0xFF2481CC;
        int dAcc = nightItem != null && nightItem.outLineColor != 0 ? nightItem.outLineColor : 0xFF66B2FF;
        return new ThemeOption(
                "emoji_" + emojiTheme.getEmoticon(),
                emojiTheme,
                false,
                lBg, dBg, lOut, dOut, lIn, dIn, lAcc, dAcc
        );
    }

    private static int[] extractBg(EmojiThemes.ThemeItem item, int[] fallback) {
        if (item == null) return fallback;
        ArrayList<Integer> cols = new ArrayList<>(4);
        if (item.patternBgColor != 0) cols.add(item.patternBgColor | 0xFF000000);
        if (item.patternBgGradientColor1 != 0) cols.add(item.patternBgGradientColor1 | 0xFF000000);
        if (item.patternBgGradientColor2 != 0) cols.add(item.patternBgGradientColor2 | 0xFF000000);
        if (item.patternBgGradientColor3 != 0) cols.add(item.patternBgGradientColor3 | 0xFF000000);
        if (cols.isEmpty()) return fallback;
        if (cols.size() == 1) cols.add(ColorUtils.blendARGB(cols.get(0), 0xFF000000, 0.14f));
        int[] res = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) res[i] = cols.get(i);
        return res;
    }

    public void setThemeOption(ThemeOption option) {
        if (option == null) return;
        this.activeOption = option;
        rebuildPalette();
    }

    public void setDarkMode(boolean dark) {
        if (this.darkMode == dark) return;
        this.darkMode = dark;
        rebuildPalette();
    }

    public boolean isDarkMode() {
        return darkMode;
    }

    public ThemeOption getActiveOption() {
        return activeOption;
    }

    public int getFooterTintColor() {
        // Matches reference PostShareImageScreen: footer takes the theme's incoming bubble color.
        int inBubble = getColor(Theme.key_chat_inBubble);
        if (Color.alpha(inBubble) == 0) {
            inBubble = activeOption.getInBubble(darkMode);
        }
        return inBubble | 0xFF000000;
    }

    public int getFadeTintColor() {
        // Matches reference PostShareImageScreen: top/bottom scroll fades take the outgoing bubble color.
        int outBubble = getColor(Theme.key_chat_outBubble);
        if (Color.alpha(outBubble) == 0) {
            outBubble = activeOption.getOutBubble(darkMode);
        }
        return outBubble | 0xFF000000;
    }

    public int getDatePillBgColor() {
        return darkMode ? 0x66000000 : 0x4D000000;
    }

    public int getAccentColor() {
        return activeOption.getAccent(darkMode);
    }

    public void drawWallpaper(Canvas canvas, int width, int height) {
        if (width <= 0 || height <= 0) return;
        // When using the user's own chat look in its matching Day/Night mode, draw the real Lagram chat wallpaper
        if (activeOption.isCurrentChat && darkMode == initialChatDark && currentChatWallpaper != null) {
            savedWallpaperBounds.set(currentChatWallpaper.getBounds());
            int dw = currentChatWallpaper.getIntrinsicWidth();
            int dh = currentChatWallpaper.getIntrinsicHeight();
            if (dw > 0 && dh > 0) {
                float scale = Math.max(width / (float) dw, height / (float) dh);
                int sw = Math.round(dw * scale);
                int sh = Math.round(dh * scale);
                int left = (width - sw) / 2;
                int top = (height - sh) / 2;
                currentChatWallpaper.setBounds(left, top, left + sw, top + sh);
            } else {
                currentChatWallpaper.setBounds(0, 0, width, height);
            }
            canvas.save();
            canvas.clipRect(0, 0, width, height);
            currentChatWallpaper.draw(canvas);
            canvas.restore();
            currentChatWallpaper.setBounds(savedWallpaperBounds);
            return;
        }
        if (cachedBgGrad == null || cachedBgW != width || cachedBgH != height
                || cachedBgDark != darkMode || cachedBgOption != activeOption) {
            int[] colors = activeOption.getBgColors(darkMode);
            cachedBgGrad = new LinearGradient(
                    0f, 0f, width, height,
                    colors,
                    null,
                    Shader.TileMode.CLAMP
            );
            cachedBgW = width;
            cachedBgH = height;
            cachedBgDark = darkMode;
            cachedBgOption = activeOption;
        }
        bgPaint.setShader(cachedBgGrad);
        canvas.drawRect(0, 0, width, height, bgPaint);

        // Subtle organic pattern dots matching Telegram chat wallpapers
        int dotColor = darkMode ? 0x10FFFFFF : 0x14000000;
        patternPaint.setColor(dotColor);
        patternPaint.setStyle(Paint.Style.STROKE);
        patternPaint.setStrokeWidth(Math.max(1f, width * 0.0022f));
        int step = Math.max(48, width / 6);
        float radius = step * 0.19f;
        for (int y = step / 2; y < height + step; y += step) {
            int rowShift = ((y / step) % 2 == 0) ? 0 : step / 2;
            for (int x = rowShift; x < width + step; x += step) {
                canvas.drawCircle(x, y, radius, patternPaint);
                canvas.drawCircle(x + step * 0.35f, y + step * 0.28f, radius * 0.45f, patternPaint);
            }
        }
    }

    private void rebuildPalette() {
        currentColors.clear();

        // When previewing the user's current chat look in its active Day/Night mode,
        // delegate 100% to baseProvider (ChatActivity.ThemeDelegate) for exact Lagram fidelity.
        if (activeOption.isCurrentChat && darkMode == initialChatDark && baseProvider != null) {
            rebuildDrawables();
            return;
        }

        // Pull EmojiThemes preview colors if available
        if (activeOption.emojiTheme != null) {
            SparseIntArray preview = activeOption.emojiTheme.getPreviewColors(currentAccount, darkMode ? 1 : 0);
            if (preview != null) {
                for (int i = 0; i < preview.size(); i++) {
                    currentColors.put(preview.keyAt(i), preview.valueAt(i));
                }
            }
        }

        int inBubble = activeOption.getInBubble(darkMode);
        int outBubble = activeOption.getOutBubble(darkMode);
        int accent = activeOption.getAccent(darkMode);

        int inText = darkMode ? 0xFFFFFFFF : 0xFF000000;
        int outText = ColorUtils.calculateLuminance(outBubble) < 0.42 ? 0xFFFFFFFF : 0xFF000000;
        int inTime = darkMode ? 0x99FFFFFF : 0xFF8E939A;
        int outTime = ColorUtils.calculateLuminance(outBubble) < 0.42 ? 0xB3FFFFFF : ColorUtils.blendARGB(accent, 0xFF000000, 0.25f);

        putIfAbsent(Theme.key_chat_inBubble, inBubble);
        putIfAbsent(Theme.key_chat_inBubbleSelected, ColorUtils.blendARGB(inBubble, accent, 0.18f));
        putIfAbsent(Theme.key_chat_inBubbleShadow, darkMode ? 0x44000000 : 0x22000000);
        putIfAbsent(Theme.key_chat_outBubble, outBubble);
        putIfAbsent(Theme.key_chat_outBubbleGradient1, outBubble);
        putIfAbsent(Theme.key_chat_outBubbleGradient2, ColorUtils.blendARGB(outBubble, accent, darkMode ? 0.14f : 0.06f));
        putIfAbsent(Theme.key_chat_outBubbleGradient3, outBubble);
        putIfAbsent(Theme.key_chat_outBubbleSelected, ColorUtils.blendARGB(outBubble, accent, 0.22f));
        putIfAbsent(Theme.key_chat_outBubbleShadow, darkMode ? 0x44000000 : 0x22000000);

        putIfAbsent(Theme.key_chat_messageTextIn, inText);
        putIfAbsent(Theme.key_chat_messageTextOut, outText);
        putIfAbsent(Theme.key_chat_inTimeText, inTime);
        putIfAbsent(Theme.key_chat_inTimeSelectedText, inTime);
        putIfAbsent(Theme.key_chat_outTimeText, outTime);
        putIfAbsent(Theme.key_chat_outTimeSelectedText, outTime);
        putIfAbsent(Theme.key_chat_outSentCheck, outTime);
        putIfAbsent(Theme.key_chat_outSentCheckRead, accent);
        putIfAbsent(Theme.key_chat_outSentCheckSelected, outTime);
        putIfAbsent(Theme.key_chat_outSentCheckReadSelected, accent);
        putIfAbsent(Theme.key_chat_messageLinkIn, accent);
        putIfAbsent(Theme.key_chat_messageLinkOut, ColorUtils.calculateLuminance(outBubble) < 0.42 ? 0xFFFFFFFF : accent);
        putIfAbsent(Theme.key_chat_inReplyLine, accent);
        putIfAbsent(Theme.key_chat_outReplyLine, ColorUtils.calculateLuminance(outBubble) < 0.42 ? 0xCCFFFFFF : accent);
        putIfAbsent(Theme.key_chat_inReplyNameText, accent);
        putIfAbsent(Theme.key_chat_outReplyNameText, outText);
        putIfAbsent(Theme.key_chat_inReplyMessageText, inText);
        putIfAbsent(Theme.key_chat_outReplyMessageText, outText);
        putIfAbsent(Theme.key_chat_serviceBackground, getDatePillBgColor());
        putIfAbsent(Theme.key_chat_serviceText, 0xFFFFFFFF);
        putIfAbsent(Theme.key_chat_wallpaper, activeOption.getBgColors(darkMode)[0]);

        rebuildDrawables();
    }

    private void putIfAbsent(int key, int color) {
        if (currentColors.indexOfKey(key) < 0) {
            currentColors.put(key, color);
        }
    }

    private void rebuildDrawables() {
        currentDrawables.clear();
        Map<String, Drawable> map = Theme.getThemeDrawablesMap();
        for (Map.Entry<String, Drawable> entry : map.entrySet()) {
            Drawable drawable;
            switch (entry.getKey()) {
                case Theme.key_drawable_msgIn:
                    drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, false, false, this);
                    break;
                case Theme.key_drawable_msgInSelected:
                    drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, false, true, this);
                    break;
                case Theme.key_drawable_msgInMedia:
                    drawable = new MessageDrawable(MessageDrawable.TYPE_MEDIA, false, false, this);
                    break;
                case Theme.key_drawable_msgInMediaSelected:
                    drawable = new MessageDrawable(MessageDrawable.TYPE_MEDIA, false, true, this);
                    break;
                case Theme.key_drawable_msgOut:
                    drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, true, false, this);
                    break;
                case Theme.key_drawable_msgOutSelected:
                    drawable = new MessageDrawable(MessageDrawable.TYPE_TEXT, true, true, this);
                    break;
                case Theme.key_drawable_msgOutMedia:
                    drawable = new MessageDrawable(MessageDrawable.TYPE_MEDIA, true, false, this);
                    break;
                case Theme.key_drawable_msgOutMediaSelected:
                    drawable = new MessageDrawable(MessageDrawable.TYPE_MEDIA, true, true, this);
                    break;
                default:
                    Drawable orig = entry.getValue();
                    Drawable.ConstantState cs = orig != null ? orig.getConstantState() : null;
                    drawable = cs != null ? cs.newDrawable().mutate() : null;
                    if (drawable != null) {
                        int colorKey = Theme.getThemeDrawableColorKey(entry.getKey());
                        if (colorKey >= 0) {
                            Theme.setDrawableColor(drawable, getColor(colorKey));
                        }
                    }
                    break;
            }
            if (drawable != null) {
                currentDrawables.put(entry.getKey(), drawable);
            }
        }
    }

    @Override
    public int getColor(int key) {
        int idx = currentColors.indexOfKey(key);
        if (idx >= 0) {
            return currentColors.valueAt(idx);
        }
        if (baseProvider != null) {
            return baseProvider.getColor(key);
        }
        return Theme.getColor(key);
    }

    @Override
    public Drawable getDrawable(String drawableKey) {
        Drawable d = currentDrawables.get(drawableKey);
        if (d != null) {
            return d;
        }
        return Theme.getThemeDrawable(drawableKey);
    }

    @Override
    public boolean isDark() {
        return darkMode;
    }
}
