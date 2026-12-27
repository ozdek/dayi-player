package app.dayiplayer.ui.images

import android.content.Context
import android.os.Build
import app.dayiplayer.data.PictureLog
import coil3.EventListener
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.Path.Companion.toOkioPath

/** Some logo/CDN hosts reject non-browser clients, so images are fetched with a browser-like User-Agent. */
val IMAGE_USER_AGENT = "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

/**
 * Shares the app's connection pool but always presents a browser User-Agent. Short timeouts so a
 * dead logo URL falls through to the next candidate quickly instead of leaving a tile empty. Its own
 * dispatcher keeps slow logo hosts from taking the per-host request slots the stream needs.
 */
fun imageHttpClient(http: OkHttpClient): OkHttpClient = http.newBuilder()
    .dispatcher(Dispatcher())
    .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
    .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
    .addInterceptor(::fetchImage)
    .build()

/**
 * Asks for a picture as a browser; a server that refuses that (an error, or a web page instead of the picture) is asked
 * once more as the app itself. Some providers' logo servers turn away anything that only claims to be a browser.
 */
private fun fetchImage(chain: Interceptor.Chain): Response {
    val asApp = chain.request()
    var response = chain.proceed(asApp.newBuilder().header("User-Agent", IMAGE_USER_AGENT).build())
    if (refused(response)) {
        response.close()
        response = chain.proceed(asApp)
    }
    return response
}

/** Missing (404, 410) and "too many requests" answers would be the same for anyone. */
private fun refused(response: Response): Boolean =
    isWebPage(response) || (response.code >= 400 && response.code !in setOf(404, 410, 429))

private fun isWebPage(response: Response): Boolean =
    response.isSuccessful && response.body.contentType()?.subtype == "html"

/** A device that gives apps 256 MB or less (most TV sticks and boxes). */
fun lowMemory(context: Context): Boolean {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
    return am.isLowRamDevice || am.memoryClass <= 256
}

fun buildImageLoader(context: Context, http: OkHttpClient): ImageLoader {
    val imageHttp = imageHttpClient(http)
    return ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { imageHttp }))
            add(SvgDecoder.Factory())
        }
        // Report 433 (224 MB for apps, out of memory): a quarter of that in pictures left too little on small TVs.
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, if (lowMemory(context)) 0.12 else 0.25).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("images").toOkioPath())
                .maxSizeBytes(250L * 1024 * 1024)
                .build()
        }
        .crossfade(false)
        .eventListener(PictureCounts)
        .apply { if (app.dayiplayer.BuildConfig.DEBUG) logger(coil3.util.DebugLogger()) }
        .build()
}

/** What loaded and what didn't, for "Send logs". */
private object PictureCounts : EventListener() {
    override fun onSuccess(request: ImageRequest, result: SuccessResult) = PictureLog.loaded(request.data.toString())

    override fun onError(request: ImageRequest, result: ErrorResult) {
        val e = result.throwable
        PictureLog.failed(request.data.toString(), if (e is HttpException) "answered ${e.response.code}" else e.javaClass.simpleName)
    }
}
