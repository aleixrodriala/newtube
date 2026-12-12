package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.SurfaceTexture;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * #123: a released session texture must never be handed to a TextureView
 * ("Cannot setSurfaceTexture to a released SurfaceTexture" crashed the Browse card).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SessionTextureUsableTest {
    @Test
    public void aLiveTextureIsUsable() {
        SurfaceTexture texture = new SurfaceTexture(0);
        try {
            assertTrue(MiniPlayerBridge.isUsable(texture));
        } finally {
            texture.release();
        }
    }

    @Test
    public void aReleasedTextureOrNoneIsNot() {
        // Robolectric's SurfaceTexture does not track release(): stand in for a released one.
        SurfaceTexture released = new SurfaceTexture(0) {
            @Override
            public boolean isReleased() {
                return true;
            }
        };
        assertFalse(MiniPlayerBridge.isUsable(released));
        assertFalse(MiniPlayerBridge.isUsable(null));
    }

    @Test
    public void theBridgeHandsOutNoTextureWithoutASession() {
        MiniPlayerBridge.deactivate();
        assertFalse(MiniPlayerBridge.getSessionTexture() != null);
    }
}
