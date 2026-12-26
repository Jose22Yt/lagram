package org.telegram.ui.lagram.music;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Snapshot inmutable del estado de reproducción de Lagram Music.
 * Permite que Hub, Mini-reproductor y Reproductor completo observen una sola fuente de verdad.
 */
public final class LagramPlaybackState {

    public static final LagramPlaybackState EMPTY = new LagramPlaybackState(
            null, false, 0L, 0L, 0f, Collections.<LagramMusicTrack>emptyList(), -1, null, false, 0, false
    );

    public final LagramMusicTrack currentTrack;
    public final boolean playing;
    public final long positionMs;
    public final long durationMs;
    public final float bufferedProgress;
    public final List<LagramMusicTrack> queue;
    public final int currentIndex;
    public final String sourceLabel;
    public final boolean shuffle;
    public final int repeatMode;
    public final boolean externalActive;

    public LagramPlaybackState(
            LagramMusicTrack currentTrack,
            boolean playing,
            long positionMs,
            long durationMs,
            float bufferedProgress,
            List<LagramMusicTrack> queue,
            int currentIndex,
            String sourceLabel,
            boolean shuffle,
            int repeatMode,
            boolean externalActive
    ) {
        this.currentTrack = currentTrack;
        this.playing = playing;
        this.positionMs = Math.max(0L, positionMs);
        this.durationMs = Math.max(0L, durationMs);
        this.bufferedProgress = Math.max(0f, Math.min(1f, bufferedProgress));
        this.queue = queue == null || queue.isEmpty()
                ? Collections.<LagramMusicTrack>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(queue));
        this.currentIndex = currentIndex;
        this.sourceLabel = sourceLabel;
        this.shuffle = shuffle;
        this.repeatMode = repeatMode;
        this.externalActive = externalActive;
    }

    public float progress01() {
        if (durationMs <= 0L) return 0f;
        return Math.max(0f, Math.min(1f, positionMs / (float) durationMs));
    }
}
