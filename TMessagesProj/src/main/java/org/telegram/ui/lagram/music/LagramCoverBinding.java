package org.telegram.ui.lagram.music;

import android.graphics.Bitmap;
import android.view.View;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.ui.Components.BackupImageView;

/** Only for the two player artwork views, which never request a blurred copy. */
final class LagramCoverBinding implements View.OnAttachStateChangeListener {
    private final BackupImageView image;
    private final LagramArtworkPipeline.PaletteCallback listener;
    private String key;
    private boolean dark, waitingForEmbedded;
    private int fallback, generation;
    private final Runnable sample = this::readCover;

    LagramCoverBinding(BackupImageView view, LagramArtworkPipeline.PaletteCallback listener) {
        image = view;
        this.listener = listener;
        image.addOnAttachStateChangeListener(this);
        image.getImageReceiver().setDelegate((receiver, set, thumb, cached) -> {
            if (set) schedule();
        });
    }

    void bind(LagramMusicTrack track, int size, int radius, boolean night, int themeAccent) {
        generation++;
        dark = night;
        fallback = themeAccent;
        key = track.key() + "|" + track.coverUrl;
        waitingForEmbedded = !track.isExternal() && android.text.TextUtils.isEmpty(track.coverUrl);
        LagramArtworkPipeline.bindCover(image, track, null, size, radius, night, themeAccent);
        refreshEmbedded(track);
        schedule();
    }

    // Streaming may expose embedded artwork only after the file finishes downloading.
    void refreshEmbedded(LagramMusicTrack track) {
        if (!waitingForEmbedded) return;
        MediaController controller = MediaController.getInstance();
        AudioInfo info = controller.getAudioInfo();
        if (info == null) return;
        MessageObject playing = controller.getPlayingMessageObject();
        if (playing == null || !track.matchesTelegram(playing.currentAccount,
                playing.getDialogId(), playing.getId())) return;
        Bitmap cover = info.getCover();
        if (cover == null || cover.isRecycled()) cover = info.getSmallCover();
        if (cover == null || cover.isRecycled()) return;
        waitingForEmbedded = false;
        key += "|embedded";
        if (image.getImageReceiver().getBitmap() != cover) {
            image.clearImage();
            image.setImageBitmap(cover);
            schedule();
        }
    }

    void clear() {
        waitingForEmbedded = false;
        key = null;
        generation++;
        image.removeCallbacks(sample);
        LagramArtworkPipeline.clearBinding(image);
    }

    private void schedule() {
        if (key == null || !image.isAttachedToWindow()) return;
        generation++;
        image.removeCallbacks(sample);
        image.post(sample);
    }

    private void readCover() {
        if (key == null || !image.isAttachedToWindow()) return;
        final int request = generation;
        Bitmap bitmap = image.getImageReceiver().getBitmap();
        LagramArtworkPipeline.extractPaletteAsync(bitmap, key, dark, fallback, result -> {
            if (generation == request && image.isAttachedToWindow()) listener.onPaletteReady(result);
        });
    }

    @Override public void onViewAttachedToWindow(View view) { schedule(); }

    @Override public void onViewDetachedFromWindow(View view) {
        generation++;
        image.removeCallbacks(sample);
    }
}
