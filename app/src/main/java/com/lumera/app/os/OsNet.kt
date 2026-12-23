package com.lumera.app.os

import okhttp3.OkHttpClient

/**
 * Neon Tokyo OS: one HTTP client underneath the app's many. Each `OkHttpClient.Builder()` made a
 * client with its own dispatcher threads and its own pool of connections. The box ran 17 of
 * them, and each kept its own threads and its own TLS connections to the same hosts. The health
 * pass counted OkHttp's threads among the 90 a settled Home had (the speed critic, round 9).
 * Clients built from [builder] share one dispatcher and one connection pool. Each keeps its own
 * timeouts, redirects and interceptors. Outside the OS it is a client of its own, as before.
 */
object OsNet {
    private val shared: OkHttpClient by lazy { OkHttpClient() }

    /** A builder for a client of the app's: the shared one's in the OS, a new one outside it. */
    fun builder(): OkHttpClient.Builder = if (NeonOs.active) shared.newBuilder() else OkHttpClient.Builder()
}
