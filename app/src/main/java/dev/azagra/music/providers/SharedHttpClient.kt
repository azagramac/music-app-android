package dev.azagra.music.providers

import dev.azagra.music.security.CleartextGuardInterceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttpClient singleton reused across all remote provider clients and scrobbling
 * to share connection pools, HTTP/2 multiplexing, and thread pools cleanly.
 */
object SharedHttpClient {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(CleartextGuardInterceptor())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
