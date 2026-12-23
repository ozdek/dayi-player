package app.dayiplayer.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.util.Clock
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererConfiguration
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy

/** Reports #41, #55, #56, #57, #62, #65: Android 9 Amlogic decoders throw when their picture has to move to another surface. */
@RunWith(AndroidJUnit4::class)
class RefusedSurfaceTest {
    private val format = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(1920).setHeight(1080).build()

    /** The surfaces decoders were opened on, how many were closed, and how often one was asked to move. */
    private val opened = mutableListOf<Surface?>()
    private var closed = 0
    private var moves = 0

    private val codecs = MediaCodecAdapter.Factory { configuration ->
        opened += configuration.surface
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MediaCodecAdapter::class.java)) { _, method, _ ->
            when (method.name) {
                "setOutputSurface" -> { moves++; throw IllegalArgumentException() }
                "release" -> { closed++; null }
                "dequeueInputBufferIndex", "dequeueOutputBufferIndex" -> -1
                else -> if (method.returnType == Boolean::class.javaPrimitiveType) false else null
            }
        } as MediaCodecAdapter
    }

    private val stream = object : SampleStream {
        private var told = false
        override fun isReady() = true
        override fun maybeThrowError() = Unit
        override fun skipData(positionUs: Long) = 0
        override fun readData(holder: FormatHolder, buffer: DecoderInputBuffer, readFlags: Int): Int {
            if (told && readFlags and SampleStream.FLAG_REQUIRE_FORMAT == 0) return C.RESULT_NOTHING_READ
            told = true
            holder.format = format
            return C.RESULT_FORMAT_READ
        }
    }

    private fun renderer(decoder: String): Renderer {
        val info = MediaCodecInfo.newInstance(decoder, MimeTypes.VIDEO_H264, MimeTypes.VIDEO_H264, null, true, false, true, false, false)
        val r = freshDecoderRenderer(
            ApplicationProvider.getApplicationContext<Context>(), codecs, MediaCodecSelector { _, _, _ -> listOf(info) }, false,
            Handler(Looper.getMainLooper()), object : VideoRendererEventListener {}, 0,
        )!!
        r.init(0, PlayerId.UNSET, Clock.DEFAULT)
        r.setTimeline(Timeline.EMPTY)
        return r
    }

    private fun surface() = Surface(SurfaceTexture(0))

    @Test
    fun aDecoderThatRefusesAnotherSurfaceIsOpenedAnewInsteadOfFailing() {
        val screen = surface()
        val r = renderer("OMX.amlogic.avc.decoder.awesome")
        r.handleMessage(Renderer.MSG_SET_VIDEO_OUTPUT, screen)
        r.enable(RendererConfiguration.DEFAULT, arrayOf(format), stream, 0, false, true, 0, 0, MediaSource.MediaPeriodId(Any()))
        r.render(0, 0)
        assertEquals(listOf<Surface?>(screen), opened)

        // The video leaves the screen: this call threw, and the main thread waited 8 s for it.
        r.handleMessage(Renderer.MSG_SET_VIDEO_OUTPUT, null)
        assertEquals(1, moves)
        assertEquals("the decoder that refused is closed", 1, closed)
        r.render(0, 0)
        assertEquals("and none is opened while there is no screen", 1, opened.size)

        val back = surface()
        r.handleMessage(Renderer.MSG_SET_VIDEO_OUTPUT, back)
        r.render(0, 0)
        assertEquals(2, opened.size)
        assertSame(back, opened.last())

        r.handleMessage(Renderer.MSG_SET_VIDEO_OUTPUT, null)
        assertEquals("not asked to move again", 1, moves)
        assertEquals(2, closed)
    }
}
