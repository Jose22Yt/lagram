package org.telegram.ui.lagram.music;

import static org.junit.Assert.*;
import org.junit.Test;

public class LagramMusicTrackTest {
    @Test public void sameMessageNumbersCannotCrossAccountsOrChats() {
        LagramMusicTrack track = LagramMusicTrack.fromTelegram(1, -887766554433L, 9, 52L, "", "", 30);
        assertTrue(track.matchesTelegram(1, -887766554433L, 9));
        assertFalse(track.matchesTelegram(2, -887766554433L, 9));
        assertFalse(track.matchesTelegram(1, -887766554432L, 9));
        assertFalse(track.matchesTelegram(1, -887766554433L, 10));
    }

    @Test public void externalTrackCannotMatchDefaultIds() {
        assertFalse(LagramMusicTrack.fromExternal("ext", "1", "", "", 0, null, null)
                .matchesTelegram(0, 0L, 0));
    }
}
