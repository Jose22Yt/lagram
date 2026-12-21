package org.telegram.ui.Stars;

import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Region;
import android.os.Build;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.util.LongSparseArray;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.ActionBar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Native Java implementation of the floating 3D liquid-glass gift bubbles renderer
 * for Lagram profiles: organic wobbling glass bubbles with real gift backdrop gradients
 * and pattern emblems, 2-substep elastic drag/throw/wall-bounce spring physics,
 * tap-to-open with expanding ripple, and iOS-style proximity avatar rim glow.
 */
final class LagramProfileGiftBubblesRenderer {

    private static final float BASE_BUBBLE_RADIUS_DP = 23f;
    private static final float ORBIT_RX_DP = 98f;
    private static final float ORBIT_RY_DP = 48f;
    private static final float STRETCH_MUL = 1.0f;
    private static final float WALL_BOUNCE = 0.68f;
    private static final float WRAP_LIMIT = 628.3185f;
    private static final float POP_DURATION_MS = 460f;
    private static final int BLOB_POINTS = 40;

    private static final float[] COS_TAB = new float[BLOB_POINTS];
    private static final float[] SIN_TAB = new float[BLOB_POINTS];
    private static final float[] COS2_TAB = new float[BLOB_POINTS];
    private static final float[] SIN2_TAB = new float[BLOB_POINTS];
    private static final float[] COS3_TAB = new float[BLOB_POINTS];
    private static final float[] SIN3_TAB = new float[BLOB_POINTS];
    private static final float[] COS4_TAB = new float[BLOB_POINTS];
    private static final float[] SIN4_TAB = new float[BLOB_POINTS];

    private static final float[][] BUBBLE_PATTERN_SLOTS = new float[][]{
            {-0.54f, -0.34f, 0.42f, -16.0f, 0.72f},
            { 0.55f, -0.26f, 0.40f,  18.0f, 0.68f},
            {-0.52f,  0.34f, 0.40f,  14.0f, 0.66f},
            { 0.50f,  0.38f, 0.42f, -14.0f, 0.70f},
            { 0.02f, -0.60f, 0.38f,   6.0f, 0.60f}
    };

    private static final float[] AURA_STOPS = new float[]{0.44f, 0.78f, 1.0f};
    private static final float[] SHELL_STOPS = new float[]{0.0f, 0.58f, 0.86f, 1.0f};

    private static final int[] PROX_GRAD_COLORS = new int[]{
            0xF4FFFFFF, 0xB0FFFFFF, 0x30FFFFFF, 0x00FFFFFF,
            0x00FFFFFF, 0x30FFFFFF, 0xB0FFFFFF, 0xF4FFFFFF
    };
    private static final float[] PROX_GRAD_STOPS = new float[]{
            0.0f, 0.055f, 0.115f, 0.16f, 0.84f, 0.885f, 0.945f, 1.0f
    };

    private static final Comparator<DrawItem> DEPTH_CMP = (a, b) -> Float.compare(a.depth, b.depth);

    static {
        for (int i = 0; i < BLOB_POINTS; i++) {
            double ang = (Math.PI * 2.0 * i) / BLOB_POINTS;
            COS_TAB[i] = (float) Math.cos(ang);
            SIN_TAB[i] = (float) Math.sin(ang);
            COS2_TAB[i] = (float) Math.cos(2.0 * ang);
            SIN2_TAB[i] = (float) Math.sin(2.0 * ang);
            COS3_TAB[i] = (float) Math.cos(3.0 * ang);
            SIN3_TAB[i] = (float) Math.sin(3.0 * ang);
            COS4_TAB[i] = (float) Math.cos(4.0 * ang);
            SIN4_TAB[i] = (float) Math.sin(4.0 * ang);
        }
    }

    static final class BubblePhysics {
        boolean initialized;
        float angle;
        float angVel;
        float orbitTilt;
        float rxScale = 1f;
        float ryScale = 1f;

        float freeX, freeY;
        float freeVx, freeVy;
        float dragVx, dragVy;
        float grabTargetX, grabTargetY;

        float stretchX, stretchY;
        float stretchVx, stretchVy;
        float tugStretch;
        float tugAngleRad;

        float swell = 1f;
        float targetSwell = 1f;
        float swellVel;

        long popTimestamp;
        boolean isFront;

        float lastAnchorX, lastAnchorY;
        float lastScreenX, lastScreenY;
        float lastRadius;
        float lastDepth;
        boolean lastIsFront;
    }

    static final class DrawItem {
        ProfileGiftsView.Gift gift;
        BubblePhysics phys;
        float gx, gy;
        float radius;
        float scale;
        float alpha;
        float rotateDeg;
        float depth;
        float worldAngle;
        float morphPhase;
        int centerColor;
        int edgeColor;
        int patternColor;
        boolean grabbed;
        boolean isFront;
    }

    private final ProfileGiftsView host;

    private final LongSparseArray<BubblePhysics> bubblesById = new LongSparseArray<>();
    private final ArrayList<BubblePhysics> reusableActive = new ArrayList<>(12);
    private final ArrayList<DrawItem> reusableBack = new ArrayList<>(12);
    private final ArrayList<DrawItem> reusableFront = new ArrayList<>(12);
    private final ArrayList<DrawItem> itemPool = new ArrayList<>(16);

    private final LongSparseArray<RadialGradient> auraCache = new LongSparseArray<>();
    private final LongSparseArray<RadialGradient> shellCache = new LongSparseArray<>();
    private final SparseArray<PorterDuffColorFilter> proxFilterCache = new SparseArray<>();

    private final Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crescentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint proxGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint proxCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path bubblePath = new Path();
    private final Path shiftedPath = new Path();
    private final float[] blobX = new float[BLOB_POINTS];
    private final float[] blobY = new float[BLOB_POINTS];
    private final float[] tempAnchor = new float[2];
    private final float[] hsvTmp = new float[3];

    private final Matrix shaderMatrix = new Matrix();
    private final Matrix proxMatrix = new Matrix();
    private final RectF proxRingRect = new RectF();
    private SweepGradient proxArcGrad;

    // Frame state shared between back layer (ProfileGiftsView) and front layer (frontLayer)
    private long lastTickMs;
    private long lastFrameNowMs;
    private float swayPhase;
    private float lastAvatarCX, lastAvatarCY;
    private float lastOccCX, lastOccCY, lastOccR;
    private float lastAvatarW, lastAvatarH, lastAvatarCornerR;
    private float lastMinY, lastMaxY;
    private float lastExpandY;
    private float lastExpandProgress;
    private float lastCollapseProgress;
    private boolean hasFrameToDraw;

    // Interactive touch state
    private long grabbedGiftId;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private boolean isDragging;
    private float lastTouchX, lastTouchY;
    private float grabOffsetX, grabOffsetY;
    private float totalDragPx;
    private long downTimeMs;
    private long lastMoveMs;

    LagramProfileGiftBubblesRenderer(@NonNull ProfileGiftsView host) {
        this.host = host;
        ripplePaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStyle(Paint.Style.STROKE);
        proxGlowPaint.setStyle(Paint.Style.STROKE);
        proxCorePaint.setStyle(Paint.Style.STROKE);
        crescentPaint.setStyle(Paint.Style.FILL);
        specPaint.setStyle(Paint.Style.FILL);
        auraPaint.setStyle(Paint.Style.FILL);
        shellPaint.setStyle(Paint.Style.FILL);
    }

    boolean isGrabbing() {
        return grabbedGiftId != 0;
    }

    boolean hasFrameToDraw() {
        return hasFrameToDraw;
    }

    void cancelActiveGrab() {
        if (grabbedGiftId != 0) {
            BubblePhysics phys = bubblesById.get(grabbedGiftId);
            if (phys != null) {
                phys.targetSwell = 1f;
            }
            grabbedGiftId = 0;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            isDragging = false;
            setParentDisallowIntercept(false);
        }
    }

    void onWindowHidden() {
        cancelActiveGrab();
        lastTickMs = 0;
    }

    void onGiftRemoved(long giftId) {
        if (grabbedGiftId == giftId) {
            cancelActiveGrab();
        }
        bubblesById.remove(giftId);
    }

    void onDetached() {
        cancelActiveGrab();
        lastTickMs = 0;
        hasFrameToDraw = false;
        reusableBack.clear();
        reusableFront.clear();
        reusableActive.clear();
        for (int i = 0; i < itemPool.size(); i++) {
            DrawItem item = itemPool.get(i);
            item.gift = null;
            item.phys = null;
        }
    }

    private BubblePhysics getOrCreateBubble(long id) {
        BubblePhysics p = bubblesById.get(id);
        if (p == null) {
            p = new BubblePhysics();
            bubblesById.put(id, p);
        }
        return p;
    }

    private DrawItem obtainDrawItem(int index) {
        while (itemPool.size() <= index) {
            itemPool.add(new DrawItem());
        }
        return itemPool.get(index);
    }

    private void clearHitState(List<ProfileGiftsView.Gift> gifts) {
        if (gifts != null) {
            for (int i = 0; i < gifts.size(); i++) {
                ProfileGiftsView.Gift g = gifts.get(i);
                if (g != null) {
                    g.bounds.setEmpty();
                }
            }
        }
        for (int i = 0; i < bubblesById.size(); i++) {
            BubblePhysics p = bubblesById.valueAt(i);
            if (p != null) {
                p.lastRadius = 0f;
            }
        }
    }

    /**
     * Updates physics for all pinned gifts and draws the back-layer bubbles (behind the avatar).
     */
    void stepAndDrawBack(
            @NonNull Canvas canvas,
            @NonNull List<ProfileGiftsView.Gift> gifts,
            @Nullable View avatarContainer,
            float avatarCornerRadiusPx,
            float expandProgress,
            float collapseProgress,
            float actionBarProgress,
            float expandY,
            float maxExpandY,
            boolean isOpening
    ) {
        reusableBack.clear();
        reusableFront.clear();
        hasFrameToDraw = false;

        int viewW = host.getWidth();
        int viewH = host.getHeight();
        if (gifts.isEmpty() || viewW <= 0 || viewH <= 0 || host.getAlpha() <= 0.01f) {
            lastTickMs = 0;
            clearHitState(gifts);
            return;
        }
        if (expandProgress >= 0.98f || collapseProgress <= 0.02f || avatarContainer == null) {
            lastTickMs = 0;
            clearHitState(gifts);
            return;
        }

        final float realX = avatarContainer.getX();
        final float realY = avatarContainer.getY();
        final float realW = avatarContainer.getWidth() * avatarContainer.getScaleX();
        final float realH = avatarContainer.getHeight() * avatarContainer.getScaleY();

        final float sz = dpf2(96f);
        final float maxEY = Math.max(1f, maxExpandY > 0f ? maxExpandY : viewH);
        final float ax = Math.min(realX, (viewW - sz) * 0.5f);
        final float ay = Math.max(realY, (maxEY - sz) * 0.5f);
        final float aw = Math.max(realW, sz);
        final float ah = Math.max(realH, sz);

        final float acx = ax + aw * 0.5f;
        final float acy = ay + ah * 0.5f;
        final float realCX = realX + realW * 0.5f;
        final float realCY = realY + realH * 0.5f;

        final float occCX = realCX;
        final float occCY = realCY;
        final float avW = realW;
        final float avH = realH;
        final float avHalfW = avW * 0.5f;
        final float avHalfH = avH * 0.5f;
        final float minHalf = Math.min(avHalfW, avHalfH);
        final float pad2 = dpf2(2f);
        final float occR = minHalf + pad2;
        final float avCornerR = avatarCornerRadiusPx > 0.5f ? Math.min(minHalf, avatarCornerRadiusPx) : minHalf;

        final float minY = Math.max(dpf2(42f), AndroidUtilities.statusBarHeight + dpf2(18f));
        final float maxY = Math.max(acy + dpf2(110f), Math.min(viewH - dpf2(24f), expandY + dpf2(46f)));

        lastAvatarCX = acx;
        lastAvatarCY = acy;
        lastOccCX = occCX;
        lastOccCY = occCY;
        lastOccR = occR;
        lastAvatarW = avW;
        lastAvatarH = avH;
        lastAvatarCornerR = avCornerR;
        lastMinY = minY;
        lastMaxY = maxY;
        lastExpandY = expandY;
        lastExpandProgress = expandProgress;
        lastCollapseProgress = collapseProgress;

        final long now = SystemClock.uptimeMillis();
        final float dt;
        if (lastTickMs == 0) {
            dt = 0.016f;
        } else {
            dt = Math.min(0.035f, Math.max(0.001f, (now - lastTickMs) / 1000f));
        }
        lastTickMs = now;
        lastFrameNowMs = now;

        swayPhase += dt * 0.8f;
        if (swayPhase > WRAP_LIMIT) {
            swayPhase -= WRAP_LIMIT;
        }
        final double timeSec = (now % 600000L) / 1000.0;

        final float expandScale = expandY / maxEY;
        final float abTotalH = AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight();
        final float closedAlpha = clamp01((expandY - abTotalH) / dpf2(50f));

        final float radScale = Math.min(1.10f, Math.max(0.86f, expandScale));
        final float orbitRx = dpf2(ORBIT_RX_DP) * radScale;
        final float orbitRy = dpf2(ORBIT_RY_DP) * radScale;

        final int count = gifts.size();
        final float baseStart = (count <= 2) ? 0.68f : -1.22f;

        reusableActive.clear();
        for (int i = 0; i < count; i++) {
            ProfileGiftsView.Gift gift = gifts.get(i);
            if (gift == null) continue;
            BubblePhysics phys = getOrCreateBubble(gift.id);
            if (!phys.initialized) {
                phys.initialized = true;
                int slot = i;
                int denom = Math.max(1, count);
                phys.angle = (float) (baseStart + (slot * Math.PI * 2.0) / denom);
                phys.orbitTilt = ((slot % 3) - 1) * 0.16f;
                phys.rxScale = (slot % 2 == 0) ? 0.94f : 1.09f;
                phys.ryScale = (slot % 2 == 0) ? 0.92f : 1.11f;
                phys.isFront = Math.sin(phys.angle) >= 0.0;
            }
            sanitizeBubble(phys);
            reusableActive.add(phys);
        }

        // Same-layer angular repulsion so bubbles stay neatly spaced
        BubblePhysics grabbedPhys = grabbedGiftId != 0 ? bubblesById.get(grabbedGiftId) : null;
        final float nearOrbitThreshold = dpf2(22f);
        for (int i = 0; i < reusableActive.size(); i++) {
            BubblePhysics a = reusableActive.get(i);
            if (a == grabbedPhys || Math.hypot(a.freeX, a.freeY) > nearOrbitThreshold) continue;
            for (int j = i + 1; j < reusableActive.size(); j++) {
                BubblePhysics b = reusableActive.get(j);
                if (b == grabbedPhys || Math.hypot(b.freeX, b.freeY) > nearOrbitThreshold) continue;
                if (a.isFront != b.isFront) continue;
                float diff = wrapPi(a.angle - b.angle);
                float absDiff = Math.abs(diff);
                if (absDiff < 0.56f) {
                    float sign = diff >= 0f ? 1f : -1f;
                    float push = (0.56f - absDiff) * 1.45f * dt * sign;
                    a.angle += push;
                    b.angle -= push;
                }
            }
        }

        int poolIdx = 0;
        final float baseRadius = dpf2(BASE_BUBBLE_RADIUS_DP);
        final float wallLeft = baseRadius + dpf2(6f);
        final float wallRight = Math.max(wallLeft + 4f, viewW - baseRadius - dpf2(6f));
        final float wallTop = Math.max(minY, baseRadius + dpf2(6f));
        final float wallBottom = Math.max(wallTop + 4f, maxY - baseRadius);

        for (int i = 0; i < count; i++) {
            ProfileGiftsView.Gift gift = gifts.get(i);
            if (gift == null) continue;

            final float enter = gift.animatedFloat != null ? gift.animatedFloat.set(1.0f) : 1.0f;
            final float baseAlpha = enter * (1.0f - expandProgress) * (1.0f - actionBarProgress) * closedAlpha;
            if (baseAlpha <= 0.01f) continue;

            final BubblePhysics phys = getOrCreateBubble(gift.id);
            final boolean isGrabbed = (gift.id != 0 && gift.id == grabbedGiftId);

            final double phase = ((gift.id ^ (gift.id >>> 16)) & 1023L) * 0.0613;
            final float swayX = (float) (Math.cos(0.8 * swayPhase + phase) * dpf2(1.8f));
            final float swayY = (float) (Math.sin(1.05 * swayPhase + phase) * dpf2(2.2f));

            computeOrbitAnchor(phys, acx, acy, orbitRx, orbitRy, swayX, swayY, tempAnchor);
            tempAnchor[0] = Math.max(wallLeft, Math.min(wallRight, tempAnchor[0]));
            tempAnchor[1] = Math.max(wallTop, Math.min(wallBottom, tempAnchor[1]));

            float curX = tempAnchor[0] + phys.freeX;
            float curY = tempAnchor[1] + phys.freeY;

            if (!isGrabbed) {
                if (Math.abs(phys.angVel) > 0.008f) {
                    phys.angle += phys.angVel * dt;
                    phys.angVel *= (float) Math.exp(-1.05 * dt);
                    if (Math.abs(phys.angVel) < 0.01f) {
                        phys.angVel = 0f;
                    }
                }
                if ((float) Math.hypot(phys.freeX, phys.freeY) > dpf2(16f)) {
                    float targetAng = projectWorldToOrbitAngle(phys, curX, curY, acx, acy, orbitRx, orbitRy);
                    float angDiff = wrapPi(targetAng - phys.angle);
                    phys.angle += angDiff * Math.min(1f, 3.6f * dt);
                }
                if (phys.angle > WRAP_LIMIT) phys.angle -= WRAP_LIMIT;
                if (phys.angle < -WRAP_LIMIT) phys.angle += WRAP_LIMIT;

                computeOrbitAnchor(phys, acx, acy, orbitRx, orbitRy, swayX, swayY, tempAnchor);
                tempAnchor[0] = Math.max(wallLeft, Math.min(wallRight, tempAnchor[0]));
                tempAnchor[1] = Math.max(wallTop, Math.min(wallBottom, tempAnchor[1]));
                final float anchorX = tempAnchor[0];
                final float anchorY = tempAnchor[1];
                phys.lastAnchorX = anchorX;
                phys.lastAnchorY = anchorY;

                final float subDt = dt * 0.5f;
                final float stretchNorm = dpf2(820f);
                for (int step = 0; step < 2; step++) {
                    float speed = (float) Math.hypot(phys.freeVx, phys.freeVy);
                    float fastT = clamp01((speed - dpf2(90f)) / dpf2(260f));
                    float k = lerp(18f, 5.2f, fastT);
                    float damp = lerp(5.8f, 1.3f, fastT);

                    float axF = (anchorX - curX) * k - phys.freeVx * damp;
                    float ayF = (anchorY - curY) * k - phys.freeVy * damp;
                    phys.freeVx += axF * subDt;
                    phys.freeVy += ayF * subDt;
                    curX += phys.freeVx * subDt;
                    curY += phys.freeVy * subDt;

                    if (curX < wallLeft) {
                        phys.freeVx = Math.abs(phys.freeVx) * WALL_BOUNCE;
                        applyBounceImpulse(phys, wallLeft, curY, acx, acy, true);
                        curX = wallLeft;
                    } else if (curX > wallRight) {
                        phys.freeVx = -Math.abs(phys.freeVx) * WALL_BOUNCE;
                        applyBounceImpulse(phys, wallRight, curY, acx, acy, true);
                        curX = wallRight;
                    }
                    if (curY < wallTop) {
                        phys.freeVy = Math.abs(phys.freeVy) * WALL_BOUNCE;
                        applyBounceImpulse(phys, curX, wallTop, acx, acy, false);
                        curY = wallTop;
                    } else if (curY > wallBottom) {
                        phys.freeVy = -Math.abs(phys.freeVy) * WALL_BOUNCE;
                        applyBounceImpulse(phys, curX, wallBottom, acx, acy, false);
                        curY = wallBottom;
                    }

                    float targetSx = phys.freeVx / stretchNorm;
                    float targetSy = phys.freeVy / stretchNorm;
                    phys.stretchVx += ((targetSx - phys.stretchX) * 340f - phys.stretchVx * 13.5f) * subDt;
                    phys.stretchVy += ((targetSy - phys.stretchY) * 340f - phys.stretchVy * 13.5f) * subDt;
                    phys.stretchX += phys.stretchVx * subDt;
                    phys.stretchY += phys.stretchVy * subDt;
                }

                phys.freeX = curX - anchorX;
                phys.freeY = curY - anchorY;
                if (Math.hypot(phys.freeX, phys.freeY) < 0.4 && Math.hypot(phys.freeVx, phys.freeVy) < 2.5) {
                    phys.freeX = 0f;
                    phys.freeY = 0f;
                    phys.freeVx = 0f;
                    phys.freeVy = 0f;
                }

                float sMag = (float) Math.hypot(phys.stretchX, phys.stretchY) * STRETCH_MUL;
                if (sMag > 0.015f) {
                    phys.tugStretch = rubberband(sMag, 1.30f);
                    phys.tugAngleRad = (float) Math.atan2(phys.stretchY, phys.stretchX);
                } else {
                    phys.tugStretch = 0f;
                }

                float freeDist = (float) Math.hypot(phys.freeX, phys.freeY);
                float distToOcc = (float) Math.hypot(curX - occCX, curY - occCY);
                if (freeDist < dpf2(18f)) {
                    phys.isFront = Math.sin(phys.angle) >= 0.0;
                } else if (distToOcc > occR * 0.92f || Math.abs(curY - occCY) > occR * 0.62f) {
                    phys.isFront = curY >= occCY;
                }
            } else {
                // Grabbed by finger
                final float subDt = dt * 0.5f;
                if (now - lastMoveMs > 36L) {
                    float decay = (float) Math.exp(-14.0 * dt);
                    phys.dragVx *= decay;
                    phys.dragVy *= decay;
                }
                final float pullNorm = dpf2(15f);
                final float dragNorm = dpf2(540f);
                for (int step = 0; step < 2; step++) {
                    float dx = phys.grabTargetX - curX;
                    float dy = phys.grabTargetY - curY;
                    phys.freeVx += (720f * dx - 30f * phys.freeVx) * subDt;
                    phys.freeVy += (720f * dy - 30f * phys.freeVy) * subDt;
                    curX += phys.freeVx * subDt;
                    curY += phys.freeVy * subDt;

                    float targetSx = dx / pullNorm + phys.dragVx / dragNorm;
                    float targetSy = dy / pullNorm + phys.dragVy / dragNorm;
                    phys.stretchVx += ((targetSx - phys.stretchX) * 460f - phys.stretchVx * 14.5f) * subDt;
                    phys.stretchVy += ((targetSy - phys.stretchY) * 460f - phys.stretchVy * 14.5f) * subDt;
                    phys.stretchX += phys.stretchVx * subDt;
                    phys.stretchY += phys.stretchVy * subDt;
                }

                float targetAng = projectWorldToOrbitAngle(phys, curX, curY, acx, acy, orbitRx, orbitRy);
                float angDiff = wrapPi(targetAng - phys.angle);
                phys.angle += angDiff * Math.min(1f, 6.5f * dt);
                if (phys.angle > WRAP_LIMIT) phys.angle -= WRAP_LIMIT;
                if (phys.angle < -WRAP_LIMIT) phys.angle += WRAP_LIMIT;

                computeOrbitAnchor(phys, acx, acy, orbitRx, orbitRy, swayX, swayY, tempAnchor);
                tempAnchor[0] = Math.max(wallLeft, Math.min(wallRight, tempAnchor[0]));
                tempAnchor[1] = Math.max(wallTop, Math.min(wallBottom, tempAnchor[1]));
                phys.lastAnchorX = tempAnchor[0];
                phys.lastAnchorY = tempAnchor[1];
                phys.freeX = curX - tempAnchor[0];
                phys.freeY = curY - tempAnchor[1];

                float sMag = (float) Math.hypot(phys.stretchX, phys.stretchY) * STRETCH_MUL;
                if (sMag > 0.015f) {
                    phys.tugStretch = rubberband(sMag, 1.38f);
                    phys.tugAngleRad = (float) Math.atan2(phys.stretchY, phys.stretchX);
                } else {
                    phys.tugStretch = 0f;
                }
            }

            sanitizeBubble(phys);

            // Swell spring (2 substeps)
            final float swellDt = dt * 0.5f;
            for (int step = 0; step < 2; step++) {
                phys.swellVel += ((phys.targetSwell - phys.swell) * 360f - phys.swellVel * 14.5f) * swellDt;
                phys.swell += phys.swellVel * swellDt;
            }
            phys.swell = Math.max(0.76f, Math.min(1.42f, phys.swell));

            // Depth, radius, and staggered collapse interpolation
            float freeT = clamp01((float) Math.hypot(phys.freeX, phys.freeY) / dpf2(36f));
            float sinAng = (float) Math.sin(phys.angle);
            float zVal = lerp(sinAng, phys.isFront ? 0.72f : -0.68f, freeT);
            float depth = zVal * 0.5f + 0.5f;
            float depthScale = lerp(0.82f, 1.12f, depth);
            float depthAlpha = lerp(0.90f, 1.0f, depth);
            float finalAlpha = baseAlpha * depthAlpha;
            float radius = baseRadius * depthScale;

            float collapseP = (!isOpening && enter < 1.0f) ? Math.min(enter, collapseProgress) : collapseProgress;
            float stagger = ((gift.id & 3L) * 0.35f) * 0.16f;
            float animP = collapseP >= (1.0f - stagger)
                    ? 1.0f
                    : clamp01((collapseP - 0.168f + stagger) / 0.832f);

            float scale = lerp(0.5f, 1.0f, enter);
            if (animP < 1.0f) {
                float decel = 1.0f - (1.0f - animP) * (1.0f - animP);
                curX = lerp(realCX, curX, decel);
                curY = lerp(realCY, curY, animP);
                scale = lerp(scale * 0.45f, scale, animP);
            }

            float popBoost = 0f;
            if (phys.popTimestamp > 0L) {
                long elapsed = now - phys.popTimestamp;
                if (elapsed < (long) POP_DURATION_MS) {
                    popBoost = (float) (Math.sin((elapsed / POP_DURATION_MS) * Math.PI) * 0.30);
                } else {
                    phys.popTimestamp = 0L;
                }
            }
            scale = scale * phys.swell * (1.0f + popBoost);

            float rotateDeg = (float) (Math.sin(0.85 * swayPhase + phase) * 2.6);

            phys.lastScreenX = curX;
            phys.lastScreenY = curY;
            phys.lastRadius = radius * scale;
            phys.lastDepth = isGrabbed ? (phys.isFront ? 2.0f : 0.49f) : depth;
            phys.lastIsFront = phys.isFront;

            float hitR = phys.lastRadius * 1.15f;
            gift.bounds.set(curX - hitR, curY - hitR, curX + hitR, curY + hitR);

            DrawItem item = obtainDrawItem(poolIdx++);
            item.gift = gift;
            item.phys = phys;
            item.gx = curX;
            item.gy = curY;
            item.radius = radius;
            item.scale = scale;
            item.alpha = finalAlpha;
            item.rotateDeg = rotateDeg;
            item.depth = phys.lastDepth;
            item.worldAngle = phys.angle;
            item.morphPhase = (float) (timeSec * 1.1 + phase);
            item.centerColor = gift.color | 0xFF000000;
            item.edgeColor = gift.edgeColor != 0 ? (gift.edgeColor | 0xFF000000) : darken(item.centerColor, 0.22f);
            item.patternColor = gift.patternColor != 0 ? (gift.patternColor | 0xFF000000) : darken(item.centerColor, 0.42f);
            item.grabbed = isGrabbed;
            item.isFront = phys.isFront;

            if (phys.isFront) {
                reusableFront.add(item);
            } else {
                reusableBack.add(item);
            }
        }

        for (int i = poolIdx; i < itemPool.size(); i++) {
            DrawItem unused = itemPool.get(i);
            unused.gift = null;
            unused.phys = null;
        }

        Collections.sort(reusableBack, DEPTH_CMP);
        Collections.sort(reusableFront, DEPTH_CMP);
        hasFrameToDraw = !reusableBack.isEmpty() || !reusableFront.isEmpty();

        if (!reusableBack.isEmpty()) {
            canvas.save();
            applyClip(canvas);
            for (int i = 0; i < reusableBack.size(); i++) {
                drawSingleBubble(canvas, reusableBack.get(i), now);
            }
            canvas.restore();
        }

        if (hasFrameToDraw
                && host.isActiveForBubbles()
                && host.isAttachedToWindow()
                && host.isShown()
                && host.getAlpha() > 0.02f
                && host.getWindowVisibility() == View.VISIBLE
                && collapseProgress > 0.05f
                && expandProgress < 0.95f) {
            host.postInvalidateOnAnimation();
        }
    }

    /**
     * Draws the proximity avatar rim glow + front-layer bubbles (above the avatar).
     */
    void drawFrontAndAvatarGlow(@NonNull Canvas canvas) {
        if (!hasFrameToDraw) {
            return;
        }
        canvas.save();
        applyClip(canvas);

        // Proximity avatar rim glow (iOS style: Near gifts only, Gift color)
        final float minHalf = Math.min(lastAvatarW, lastAvatarH) * 0.5f;
        if (minHalf > dpf2(22f) && lastExpandProgress < 0.25f && lastCollapseProgress > 0.25f) {
            float rimAlpha = (1.0f - 4.0f * lastExpandProgress) * clamp01((lastCollapseProgress - 0.25f) / 0.75f);
            if (rimAlpha > 0.02f) {
                drawProximityAvatarRimGlow(
                        canvas,
                        lastOccCX, lastOccCY,
                        lastAvatarW * 0.5f, lastAvatarH * 0.5f,
                        lastAvatarCornerR,
                        rimAlpha
                );
            }
        }

        for (int i = 0; i < reusableFront.size(); i++) {
            drawSingleBubble(canvas, reusableFront.get(i), lastFrameNowMs);
        }

        canvas.restore();
    }

    private void applyClip(Canvas canvas) {
        if (grabbedGiftId == 0 && lastExpandY > 0f && lastExpandY < host.getHeight()) {
            canvas.clipRect(0f, 0f, host.getWidth(), lastExpandY + dpf2(72f));
        }
    }

    private void drawSingleBubble(Canvas canvas, DrawItem item, long now) {
        canvas.save();
        canvas.translate(item.gx, item.gy);
        canvas.scale(item.scale, item.scale);

        // Tap pop ripple ring
        if (item.phys.popTimestamp > 0L) {
            float t = clamp01((now - item.phys.popTimestamp) / POP_DURATION_MS);
            float rippleR = item.radius * (1.0f + 1.18f * t);
            float rippleAlpha = (1.0f - t) * item.alpha;
            ripplePaint.setStrokeWidth(dpf2((1.0f - 0.6f * t) * 2.2f));
            ripplePaint.setColor(withAlpha(lighten(item.centerColor, 0.38f), Math.round(rippleAlpha * 195f)));
            canvas.drawCircle(0f, 0f, rippleR, ripplePaint);
        }

        drawOrganicGiftBubble(canvas, item);
        drawGiftEmoji(canvas, item);

        canvas.restore();
    }

    private void drawOrganicGiftBubble(Canvas canvas, DrawItem item) {
        final float radius = item.radius;
        final float alpha = item.alpha;
        if (radius <= 1f || alpha <= 0.01f) return;

        final int centerCol = item.centerColor | 0xFF000000;
        final int edgeCol = item.edgeColor != 0 ? (item.edgeColor | 0xFF000000) : darken(centerCol, 0.22f);

        buildBlobPath(
                bubblePath, blobX, blobY,
                radius, item.morphPhase,
                item.phys.tugStretch, item.phys.tugAngleRad,
                item.grabbed
        );

        final long colorKey = (((long) (centerCol & 0x00FFFFFF)) << 24) | (edgeCol & 0x00FFFFFFL);

        // 1. Soft colored aura behind bubble
        float auraR = (1.28f + (item.grabbed ? 0.12f : 0f)) * radius;
        RadialGradient auraGrad = auraCache.get(colorKey);
        if (auraGrad == null) {
            if (auraCache.size() > 40) auraCache.clear();
            int c1 = lighten(centerCol, 0.14f) & 0x00FFFFFF;
            int c2 = lighten(edgeCol, 0.08f) & 0x00FFFFFF;
            auraGrad = new RadialGradient(
                    0f, 0f, 1f,
                    new int[]{c1 | 0x58000000, c2 | 0x1E000000, c2},
                    AURA_STOPS,
                    Shader.TileMode.CLAMP
            );
            auraCache.put(colorKey, auraGrad);
        }
        shaderMatrix.reset();
        shaderMatrix.setScale(auraR, auraR);
        auraGrad.setLocalMatrix(shaderMatrix);
        auraPaint.setShader(auraGrad);
        int auraAlpha = Math.min(255, Math.round((78f + (item.grabbed ? 38f : 0f)) * alpha));
        auraPaint.setAlpha(auraAlpha);
        canvas.drawCircle(0f, 0f, auraR, auraPaint);

        // 2. Translucent liquid-glass shell tinted with the gift's real backdrop colors
        RadialGradient shellGrad = shellCache.get(colorKey);
        if (shellGrad == null) {
            if (shellCache.size() > 64) shellCache.clear();
            int mid = blendColor(centerCol, edgeCol, 0.5f) & 0x00FFFFFF;
            int outer = blendColor(edgeCol, 0xFFFFFFFF, 0.24f) & 0x00FFFFFF;
            int rim = blendColor(centerCol, 0xFFFFFFFF, 0.56f) & 0x00FFFFFF;
            int baseRgb = centerCol & 0x00FFFFFF;
            shellGrad = new RadialGradient(
                    -0.10f, -0.14f, 1.05f,
                    new int[]{
                            baseRgb | (54 << 24),
                            mid     | (98 << 24),
                            outer   | (168 << 24),
                            rim     | (186 << 24)
                    },
                    SHELL_STOPS,
                    Shader.TileMode.CLAMP
            );
            shellCache.put(colorKey, shellGrad);
        }
        shaderMatrix.reset();
        float shellScale = 1.04f * radius;
        shaderMatrix.setScale(shellScale, shellScale);
        shellGrad.setLocalMatrix(shaderMatrix);
        shellPaint.setShader(shellGrad);
        shellPaint.setAlpha(Math.min(255, Math.round(215f * alpha)));
        canvas.drawPath(bubblePath, shellPaint);

        // 3. Clipped interior: real gift pattern emblems + specular highlight dot
        canvas.save();
        canvas.clipPath(bubblePath);

        if (item.gift.patternDrawable != null) {
            int patternTint = item.patternColor != 0
                    ? (item.patternColor | 0xFF000000)
                    : darken(centerCol, 0.35f);
            if (item.gift.lastPatternTint != patternTint) {
                item.gift.lastPatternTint = patternTint;
                item.gift.patternDrawable.setColor(patternTint);
            }

            canvas.save();
            if (item.phys.tugStretch > 0.01f) {
                float deg = (float) Math.toDegrees(item.phys.tugAngleRad);
                canvas.rotate(deg);
                canvas.scale(1.0f + 0.26f * item.phys.tugStretch, Math.max(0.62f, 1.0f - 0.16f * item.phys.tugStretch));
                canvas.rotate(-deg);
            }
            canvas.rotate((float) (Math.sin(item.morphPhase * 0.5) * 6.0));

            for (int s = 0; s < BUBBLE_PATTERN_SLOTS.length; s++) {
                float[] slot = BUBBLE_PATTERN_SLOTS[s];
                float px = slot[0] * radius;
                float py = slot[1] * radius;
                float halfSz = slot[2] * radius * 0.5f;
                int pAlpha = Math.min(255, Math.round(slot[4] * 255f * 0.90f * alpha));
                if (pAlpha <= 4) continue;

                canvas.save();
                canvas.translate(px, py);
                canvas.rotate(slot[3]);
                canvas.scale(0.94f, 0.96f);
                int l = Math.round(-halfSz);
                int r = Math.round(halfSz);
                item.gift.patternDrawable.setBounds(l, l, r, r);
                item.gift.patternDrawable.setAlpha(pAlpha);
                item.gift.patternDrawable.draw(canvas);
                canvas.restore();
            }
            canvas.restore();
        }

        // Subtle iOS specular highlight dot
        double specRad = Math.toRadians(235.0 + Math.sin(item.worldAngle) * 8.0);
        specPaint.setShader(null);
        specPaint.setColor(withAlpha(0xFFFFFFFF, Math.round(170f * alpha)));
        float specDist = radius * 0.72f;
        canvas.drawCircle(
                (float) Math.cos(specRad) * specDist,
                (float) Math.sin(specRad) * specDist,
                radius * 0.045f,
                specPaint
        );

        canvas.restore();

        // 4. Native iOS 3-layer liquid-glass rim (top crescent, bottom tint crescent, hairline)
        int topAlpha = Math.min(185, Math.round(118f + (item.grabbed ? 30f : 0f)));
        int botAlpha = Math.min(92, Math.round(50f + (item.grabbed ? 16f : 0f)));
        int botTint = blendColor(centerCol, 0xFFFFFFFF, 0.72f);

        drawNativeGlassRim(
                canvas,
                bubblePath,
                dpf2(1.25f), withAlpha(0xFFFFFFFF, topAlpha),
                dpf2(0.80f), withAlpha(botTint, botAlpha),
                dpf2(0.65f), withAlpha(0xFFFFFFFF, 46),
                alpha
        );
    }

    private void drawNativeGlassRim(
            Canvas canvas,
            Path path,
            float topOffset, int topColor,
            float bottomOffset, int bottomColor,
            float strokeWidth, int strokeColor,
            float alpha
    ) {
        if (alpha <= 0.01f) return;

        int ta = Math.round(Color.alpha(topColor) * alpha);
        if (topOffset > 0.05f && ta > 0) {
            shiftedPath.set(path);
            shiftedPath.offset(0f, topOffset);
            crescentPaint.setColor(withAlpha(topColor, ta));
            canvas.save();
            clipOutPathCompat(canvas, shiftedPath);
            canvas.drawPath(path, crescentPaint);
            canvas.restore();
        }

        int ba = Math.round(Color.alpha(bottomColor) * alpha);
        if (bottomOffset > 0.05f && ba > 0) {
            shiftedPath.set(path);
            shiftedPath.offset(0f, -bottomOffset);
            crescentPaint.setColor(withAlpha(bottomColor, ba));
            canvas.save();
            clipOutPathCompat(canvas, shiftedPath);
            canvas.drawPath(path, crescentPaint);
            canvas.restore();
        }

        int sa = Math.round(Color.alpha(strokeColor) * alpha);
        if (strokeWidth > 0.05f && sa > 0) {
            rimPaint.setShader(null);
            rimPaint.setStrokeWidth(strokeWidth);
            rimPaint.setColor(withAlpha(strokeColor, sa));
            canvas.drawPath(path, rimPaint);
        }
    }

    @SuppressWarnings("deprecation")
    private static void clipOutPathCompat(Canvas canvas, Path path) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutPath(path);
        } else {
            canvas.clipPath(path, Region.Op.DIFFERENCE);
        }
    }

    private void drawGiftEmoji(Canvas canvas, DrawItem item) {
        if (item.gift.emojiDrawable == null) return;
        int half = Math.round(item.radius * 1.02f) / 2;
        canvas.save();
        if (item.phys.tugStretch > 0.02f) {
            float deg = (float) Math.toDegrees(item.phys.tugAngleRad);
            canvas.rotate(deg);
            canvas.scale(1.0f + 0.22f * item.phys.tugStretch, Math.max(0.72f, 1.0f - 0.14f * item.phys.tugStretch));
            canvas.rotate(-deg);
        }
        float tilt = item.rotateDeg + item.phys.tugStretch * 7.5f * (float) Math.cos(item.phys.tugAngleRad);
        canvas.rotate(tilt);
        item.gift.emojiDrawable.setBounds(-half, -half, half, half);
        item.gift.emojiDrawable.setAlpha(Math.round(255f * item.alpha));
        item.gift.emojiDrawable.draw(canvas);
        canvas.restore();
    }

    private void drawProximityAvatarRimGlow(
            Canvas canvas,
            float cx, float cy,
            float halfW, float halfH,
            float cornerR,
            float rimAlpha
    ) {
        SweepGradient grad = ensureProxGrad();
        float pad = dpf2(0.9f);
        float rx = halfW + pad;
        float ry = halfH + pad;
        float rCorner = cornerR > 0.5f ? Math.min(Math.min(rx, ry), cornerR + pad) : 0f;
        proxRingRect.set(cx - rx, cy - ry, cx + rx, cy + ry);

        final float maxDist = dpf2(64f);
        final float minCenterDist = dpf2(4f);
        final float minCenterDistSq = minCenterDist * minCenterDist;

        for (int pass = 0; pass < 2; pass++) {
            ArrayList<DrawItem> list = (pass == 0) ? reusableBack : reusableFront;
            for (int i = 0; i < list.size(); i++) {
                DrawItem item = list.get(i);
                float dx = item.gx - cx;
                float dy = item.gy - cy;
                if (dx * dx + dy * dy < minCenterDistSq) continue;

                float dist = roundedBoxSdf(item.gx, item.gy, cx, cy, halfW, halfH, cornerR) - item.radius * item.scale;
                if (dist >= maxDist) continue;

                float t = clamp01(1.0f - dist / maxDist);
                float prox = t * t * (3.0f - 2.0f * t);
                if (item.grabbed) {
                    prox = Math.min(1.0f, prox * 1.18f);
                }
                float totalAlpha = prox * rimAlpha * item.alpha;
                if (totalAlpha <= 0.02f) continue;

                float angleDeg = (float) Math.toDegrees(Math.atan2(dy, dx));
                proxMatrix.reset();
                proxMatrix.postRotate(angleDeg);
                proxMatrix.postTranslate(cx, cy);
                grad.setLocalMatrix(proxMatrix);

                int vivid = computeVividRimColor(item.centerColor, 0.74f, 0.50f);
                int coreCol = blendColor(vivid, 0xFFFFFFFF, 0.30f) | 0xFF000000;

                proxGlowPaint.setShader(grad);
                proxGlowPaint.setColorFilter(getProxColorFilter(vivid));
                proxGlowPaint.setStrokeWidth(dpf2(5.2f) * (0.85f + 0.32f * prox));
                proxGlowPaint.setAlpha(Math.min(255, Math.round(138f * totalAlpha)));
                canvas.drawRoundRect(proxRingRect, rCorner, rCorner, proxGlowPaint);

                proxCorePaint.setShader(grad);
                proxCorePaint.setColorFilter(getProxColorFilter(coreCol));
                proxCorePaint.setStrokeWidth(dpf2(2.5f) * (0.84f + 0.36f * prox));
                proxCorePaint.setAlpha(Math.min(255, Math.round(240f * totalAlpha)));
                canvas.drawRoundRect(proxRingRect, rCorner, rCorner, proxCorePaint);
            }
        }
    }

    private SweepGradient ensureProxGrad() {
        if (proxArcGrad == null) {
            proxArcGrad = new SweepGradient(0f, 0f, PROX_GRAD_COLORS, PROX_GRAD_STOPS);
        }
        return proxArcGrad;
    }

    private PorterDuffColorFilter getProxColorFilter(int color) {
        PorterDuffColorFilter f = proxFilterCache.get(color);
        if (f == null) {
            if (proxFilterCache.size() > 64) proxFilterCache.clear();
            f = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN);
            proxFilterCache.put(color, f);
        }
        return f;
    }

    @Nullable
    ProfileGiftsView.Gift hitTestBubble(@NonNull List<ProfileGiftsView.Gift> gifts, float x, float y) {
        final float pad = dpf2(10f);
        final boolean insideAvatar = isPointInsideAvatarShape(x, y);
        float bestDepth = -1f;
        ProfileGiftsView.Gift best = null;

        for (int i = 0; i < gifts.size(); i++) {
            ProfileGiftsView.Gift g = gifts.get(i);
            if (g == null) continue;
            BubblePhysics phys = bubblesById.get(g.id);
            if (phys != null && phys.lastRadius > 1f) {
                if (!phys.lastIsFront && insideAvatar) continue;
                float dx = x - phys.lastScreenX;
                float dy = y - phys.lastScreenY;
                float r = phys.lastRadius + pad;
                if (dx * dx + dy * dy <= r * r && phys.lastDepth >= bestDepth) {
                    bestDepth = phys.lastDepth;
                    best = g;
                }
            } else if (!insideAvatar && g.bounds.contains(x, y)) {
                best = g;
            }
        }
        return best;
    }

    boolean handleTouchEvent(@NonNull MotionEvent event, float x, float y, @NonNull List<ProfileGiftsView.Gift> gifts) {
        if (!host.isVisibleForTouch()) {
            cancelActiveGrab();
            return false;
        }
        final int action = event.getActionMasked();
        final long now = SystemClock.uptimeMillis();

        if (action == MotionEvent.ACTION_DOWN) {
            float abBottom = AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight();
            float cornerGuard = dpf2(52f);
            if (y < abBottom && (x < cornerGuard || x > host.getWidth() - cornerGuard)) {
                return false;
            }
            ProfileGiftsView.Gift hit = hitTestBubble(gifts, x, y);
            if (hit == null) {
                return false;
            }
            BubblePhysics phys = getOrCreateBubble(hit.id);
            grabbedGiftId = hit.id;
            activePointerId = event.getPointerId(0);
            lastTouchX = x;
            lastTouchY = y;
            grabOffsetX = phys.lastRadius > 1f ? (phys.lastScreenX - x) : 0f;
            grabOffsetY = phys.lastRadius > 1f ? (phys.lastScreenY - y) : 0f;
            downTimeMs = now;
            lastMoveMs = now;
            totalDragPx = 0f;
            isDragging = false;

            phys.freeVx = 0f;
            phys.freeVy = 0f;
            phys.dragVx = 0f;
            phys.dragVy = 0f;
            phys.angVel = 0f;
            phys.grabTargetX = phys.lastRadius > 1f ? phys.lastScreenX : x;
            phys.grabTargetY = phys.lastRadius > 1f ? phys.lastScreenY : y;
            phys.targetSwell = 1.22f;
            phys.swellVel += 1.25f;

            setParentDisallowIntercept(true);
            try {
                host.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            } catch (Throwable ignore) {
            }
            host.postInvalidateOnAnimation();
            return true;
        }

        if (grabbedGiftId == 0) {
            return false;
        }

        if (action == MotionEvent.ACTION_MOVE) {
            if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                int idx = event.findPointerIndex(activePointerId);
                if (idx < 0) {
                    return true;
                }
                if (idx != 0) {
                    x += event.getX(idx) - event.getX(0);
                    y += event.getY(idx) - event.getY(0);
                }
            }
            float dx = x - lastTouchX;
            float dy = y - lastTouchY;
            totalDragPx += (float) Math.hypot(dx, dy);
            if (totalDragPx > dpf2(6f)) {
                isDragging = true;
            }

            BubblePhysics phys = getOrCreateBubble(grabbedGiftId);
            float dt = Math.max(0.006f, (now - lastMoveMs) / 1000f);
            float maxVel = dpf2(2600f);
            float vx = Math.max(-maxVel, Math.min(maxVel, dx / dt));
            float vy = Math.max(-maxVel, Math.min(maxVel, dy / dt));

            float prevVx = phys.dragVx;
            float prevVy = phys.dragVy;
            phys.dragVx = lerp(phys.dragVx, vx, 0.62f);
            phys.dragVy = lerp(phys.dragVy, vy, 0.62f);

            float accelNorm = dpf2(180f);
            phys.stretchVx += (vx - prevVx) / accelNorm;
            phys.stretchVy += (vy - prevVy) / accelNorm;

            float padX = Math.max(dpf2(18f), phys.lastRadius * 0.55f);
            float minY = lastMinY > 0f ? lastMinY : dpf2(36f);
            float maxY = lastMaxY > minY ? lastMaxY : Math.max(minY + dpf2(160f), host.getHeight() - dpf2(24f));
            float maxX = Math.max(padX, host.getWidth() - padX);

            float targetX = Math.max(padX, Math.min(maxX, x + grabOffsetX));
            float targetY = Math.max(minY, Math.min(maxY, y + grabOffsetY));
            phys.grabTargetX = targetX;
            phys.grabTargetY = targetY;

            float occMargin = dpf2(10f);
            if (targetY < lastOccCY - occMargin) {
                phys.isFront = false;
            } else if (targetY > lastOccCY + occMargin) {
                phys.isFront = true;
            }

            lastTouchX = x;
            lastTouchY = y;
            lastMoveMs = now;
            host.postInvalidateOnAnimation();
            return true;
        }

        final boolean activePointerUp = action == MotionEvent.ACTION_POINTER_UP
                && activePointerId != MotionEvent.INVALID_POINTER_ID
                && event.getPointerId(event.getActionIndex()) == activePointerId;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || activePointerUp) {
            setParentDisallowIntercept(false);
            long releasedId = grabbedGiftId;
            BubblePhysics phys = getOrCreateBubble(releasedId);
            phys.targetSwell = 1f;

            boolean isTap = (action == MotionEvent.ACTION_UP || activePointerUp) && !isDragging && (now - downTimeMs < 340L);
            grabbedGiftId = 0;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            isDragging = false;

            if (isTap) {
                phys.freeVx = 0f;
                phys.freeVy = 0f;
                phys.angVel = 0f;
                phys.tugStretch = 0f;
                phys.popTimestamp = now;
                phys.swellVel += 2.15f;
                for (int i = 0; i < gifts.size(); i++) {
                    ProfileGiftsView.Gift g = gifts.get(i);
                    if (g != null && g.id == releasedId) {
                        host.onGiftClick(g);
                        break;
                    }
                }
            } else {
                float velMul = (now - lastMoveMs > 95L) ? 0.25f : 1.0f;
                phys.freeVx = phys.dragVx * velMul;
                phys.freeVy = phys.dragVy * velMul;

                float rx = phys.lastScreenX - lastAvatarCX;
                float ry = phys.lastScreenY - lastAvatarCY;
                float minR2 = dpf2(60f) * dpf2(60f);
                float r2 = Math.max(minR2, rx * rx + ry * ry);
                float angImpulse = ((rx * phys.freeVy - ry * phys.freeVx) / r2) * 0.55f;
                phys.angVel = Math.max(-6.5f, Math.min(6.5f, angImpulse));

                float fastY = dpf2(260f);
                float flipBand = dpf2(24f);
                if (phys.freeVy < -fastY && phys.lastScreenY <= lastOccCY + flipBand) {
                    phys.isFront = false;
                } else if (phys.freeVy > fastY && phys.lastScreenY >= lastOccCY - flipBand) {
                    phys.isFront = true;
                }
                phys.swellVel += 0.9f;
            }
            host.postInvalidateOnAnimation();
            return true;
        }

        return true;
    }

    private void setParentDisallowIntercept(boolean disallow) {
        ViewParent p = host.getParent();
        if (p != null) {
            p.requestDisallowInterceptTouchEvent(disallow);
        }
    }

    private boolean isPointInsideAvatarShape(float x, float y) {
        float inset = dpf2(3f);
        float halfW = (lastAvatarW > 2f ? lastAvatarW * 0.5f : lastOccR) - inset;
        float halfH = (lastAvatarH > 2f ? lastAvatarH * 0.5f : lastOccR) - inset;
        if (halfW <= 2f || halfH <= 2f) return false;
        float cornerR = Math.max(0f, lastAvatarCornerR - inset);
        return roundedBoxSdf(x, y, lastOccCX, lastOccCY, halfW, halfH, cornerR) <= 0f;
    }

    private static void computeOrbitAnchor(
            BubblePhysics phys,
            float cx, float cy,
            float rx, float ry,
            float swayX, float swayY,
            float[] out
    ) {
        float ex = (float) Math.cos(phys.angle) * (rx * phys.rxScale);
        float ey = (float) Math.sin(phys.angle) * (ry * phys.ryScale);
        float ct = (float) Math.cos(phys.orbitTilt);
        float st = (float) Math.sin(phys.orbitTilt);
        out[0] = cx + ex * ct - ey * st + swayX;
        out[1] = cy + ex * st + ey * ct + swayY;
    }

    private static float projectWorldToOrbitAngle(
            BubblePhysics phys,
            float x, float y,
            float cx, float cy,
            float rx, float ry
    ) {
        float dx = x - cx;
        float dy = y - cy;
        float ct = (float) Math.cos(-phys.orbitTilt);
        float st = (float) Math.sin(-phys.orbitTilt);
        float lx = dx * ct - dy * st;
        float ly = dx * st + dy * ct;
        float sx = Math.max(1f, rx * phys.rxScale);
        float sy = Math.max(1f, ry * phys.ryScale);
        return (float) Math.atan2(ly / sy, lx / sx);
    }

    private static void applyBounceImpulse(
            BubblePhysics phys,
            float x, float y,
            float cx, float cy,
            boolean isHorizontalWall
    ) {
        phys.swellVel -= 1.45f;
        if (isHorizontalWall) {
            phys.stretchVx += (phys.freeVx >= 0f ? 4.5f : -4.5f);
            phys.stretchVy += 2.2f;
        } else {
            phys.stretchVy += (phys.freeVy >= 0f ? 4.5f : -4.5f);
            phys.stretchVx += 2.2f;
        }
        float rx = x - cx;
        float ry = y - cy;
        float minR2 = dpf2(60f) * dpf2(60f);
        float r2 = Math.max(minR2, rx * rx + ry * ry);
        float targetAng = ((rx * phys.freeVy - ry * phys.freeVx) / r2) * 0.58f;
        phys.angVel = Math.max(-6.2f, Math.min(6.2f, lerp(phys.angVel, targetAng, 0.5f)));
    }

    private static void buildBlobPath(
            Path path,
            float[] xs, float[] ys,
            float radius,
            float morphPhase,
            float tugStretch,
            float tugAngleRad,
            boolean grabbed
    ) {
        final float a2 = 0.044f + (grabbed ? 0.028f : 0f);
        final float a3 = 0.030f;
        final float a4 = 0.012f + 0.010f * tugStretch;
        final float p2 = 0.85f * morphPhase;
        final float p3 = -0.62f * morphPhase + 1.15f;
        final float p4 = 1.30f * morphPhase + 2.10f;

        final float cp2 = (float) Math.cos(p2);
        final float sp2 = (float) Math.sin(p2);
        final float cp3 = (float) Math.cos(p3);
        final float sp3 = (float) Math.sin(p3);
        final float cp4 = (float) Math.cos(p4);
        final float sp4 = (float) Math.sin(p4);
        final boolean hasTug = tugStretch > 0.005f;
        final float cTug1 = hasTug ? (float) Math.cos(tugAngleRad) : 0f;
        final float sTug1 = hasTug ? (float) Math.sin(tugAngleRad) : 0f;
        final float cTug2 = hasTug ? (cTug1 * cTug1 - sTug1 * sTug1) : 0f;
        final float sTug2 = hasTug ? (2f * sTug1 * cTug1) : 0f;
        final float tugW2 = 0.36f * tugStretch;
        final float tugW1 = 0.14f * tugStretch;

        for (int i = 0; i < BLOB_POINTS; i++) {
            float r = 1.0f
                    + a2 * (COS2_TAB[i] * cp2 + SIN2_TAB[i] * sp2)
                    + a3 * (COS3_TAB[i] * cp3 + SIN3_TAB[i] * sp3)
                    + a4 * (COS4_TAB[i] * cp4 + SIN4_TAB[i] * sp4)
                    + 0.022f * SIN_TAB[i];
            if (hasTug) {
                r += tugW2 * (COS2_TAB[i] * cTug2 + SIN2_TAB[i] * sTug2)
                        + tugW1 * (COS_TAB[i] * cTug1 + SIN_TAB[i] * sTug1);
            }
            float rr = Math.max(0.42f, r) * radius;
            xs[i] = COS_TAB[i] * rr;
            ys[i] = SIN_TAB[i] * rr;
        }

        path.rewind();
        float startX = (xs[BLOB_POINTS - 1] + xs[0]) * 0.5f;
        float startY = (ys[BLOB_POINTS - 1] + ys[0]) * 0.5f;
        path.moveTo(startX, startY);
        for (int i = 0; i < BLOB_POINTS; i++) {
            int next = (i + 1) % BLOB_POINTS;
            path.quadTo(xs[i], ys[i], (xs[i] + xs[next]) * 0.5f, (ys[i] + ys[next]) * 0.5f);
        }
        path.close();
    }

    private static float roundedBoxSdf(float px, float py, float cx, float cy, float halfW, float halfH, float r) {
        float cr = Math.max(0f, Math.min(r, Math.min(halfW, halfH)));
        float qx = Math.abs(px - cx) - (halfW - cr);
        float qy = Math.abs(py - cy) - (halfH - cr);
        float outside = (float) Math.hypot(Math.max(qx, 0f), Math.max(qy, 0f));
        float inside = Math.min(Math.max(qx, qy), 0f);
        return outside + inside - cr;
    }

    private static float rubberband(float x, float limit) {
        if (limit <= 0.001f || x == 0f) return 0f;
        float abs = Math.abs(x);
        float sign = x < 0f ? -1f : 1f;
        return sign * limit * (1.0f - 1.0f / (1.0f + abs / (1.42f * limit)));
    }

    private static float wrapPi(float a) {
        float pi = (float) Math.PI;
        float twoPi = (float) (Math.PI * 2.0);
        while (a > pi) a -= twoPi;
        while (a < -pi) a += twoPi;
        return a;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static void sanitizeBubble(BubblePhysics p) {
        if (!Float.isFinite(p.angle)) p.angle = 0f;
        if (!Float.isFinite(p.angVel)) p.angVel = 0f;
        if (!Float.isFinite(p.freeX)) p.freeX = 0f;
        if (!Float.isFinite(p.freeY)) p.freeY = 0f;
        if (!Float.isFinite(p.freeVx)) p.freeVx = 0f;
        if (!Float.isFinite(p.freeVy)) p.freeVy = 0f;
        if (!Float.isFinite(p.dragVx)) p.dragVx = 0f;
        if (!Float.isFinite(p.dragVy)) p.dragVy = 0f;
        if (!Float.isFinite(p.stretchX)) p.stretchX = 0f;
        if (!Float.isFinite(p.stretchY)) p.stretchY = 0f;
        if (!Float.isFinite(p.stretchVx)) p.stretchVx = 0f;
        if (!Float.isFinite(p.stretchVy)) p.stretchVy = 0f;
        if (!Float.isFinite(p.swell) || p.swell <= 0f) p.swell = 1f;
        if (!Float.isFinite(p.swellVel)) p.swellVel = 0f;
    }

    private int computeVividRimColor(int color, float minVal, float minSat) {
        Color.colorToHSV(color | 0xFF000000, hsvTmp);
        if (hsvTmp[1] > 0.12f) {
            hsvTmp[1] = Math.min(0.95f, Math.max(minSat, hsvTmp[1] * 1.18f));
        }
        hsvTmp[2] = Math.min(1.0f, Math.max(minVal, hsvTmp[2] * 1.28f));
        return Color.HSVToColor(255, hsvTmp);
    }

    private static int darken(int color, float amount) {
        float k = 1.0f - clamp01(amount);
        int r = Math.round(Color.red(color) * k);
        int g = Math.round(Color.green(color) * k);
        int b = Math.round(Color.blue(color) * k);
        return Color.argb(Color.alpha(color), r, g, b);
    }

    private static int lighten(int color, float amount) {
        float t = clamp01(amount);
        int r = Math.round(Color.red(color) + (255 - Color.red(color)) * t);
        int g = Math.round(Color.green(color) + (255 - Color.green(color)) * t);
        int b = Math.round(Color.blue(color) + (255 - Color.blue(color)) * t);
        return Color.argb(Color.alpha(color), r, g, b);
    }

    private static int blendColor(int c1, int c2, float ratio) {
        float t = clamp01(ratio);
        float inv = 1.0f - t;
        int a = Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * t);
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * t);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * t);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * t);
        return Color.argb(a, r, g, b);
    }

    private static int withAlpha(int color, int alpha) {
        int a = alpha < 0 ? 0 : (alpha > 255 ? 255 : alpha);
        return (color & 0x00FFFFFF) | (a << 24);
    }
}
