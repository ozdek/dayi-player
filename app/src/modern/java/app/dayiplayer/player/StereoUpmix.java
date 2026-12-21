package app.dayiplayer.player;

import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import java.util.function.IntPredicate;
import java.util.function.IntSupplier;

/** Stereo to 5.1 upmix; this part is the one place where media3 1.9 declares onFlush. */
@UnstableApi
final class StereoUpmix extends StereoUpmixBase {
    StereoUpmix(boolean fullStereo, IntSupplier rearPercent, IntPredicate supports51) {
        super(fullStereo, rearPercent, supports51);
    }

    @Override protected void onFlush(AudioProcessor.StreamMetadata metadata) {
        flushState();
    }
}
