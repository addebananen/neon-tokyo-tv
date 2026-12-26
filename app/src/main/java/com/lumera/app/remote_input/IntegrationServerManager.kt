package com.lumera.app.remote_input

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.BindException

/**
 * Manages the IntegrationServer lifecycle for Stremio login.
 */
class IntegrationServerManager {

    @Volatile
    private var server: IntegrationServer? = null

    // Set once the page is gone, so a server that finishes starting after that stops right away
    @Volatile
    private var closed = false

    companion object {
        private const val PORT_START = 8080
        private const val PORT_END = 8090
    }

    /**
     * Attempts to start the server on an available port.
     * Returns ServerInfo on success, null on failure.
     */
    suspend fun startServer(
        onCredentialsReceived: (email: String, password: String) -> Unit
    ): ServerInfo? {
        closed = false
        return start(onCredentialsReceived)
    }

    private suspend fun start(
        onCredentialsReceived: (email: String, password: String) -> Unit
    ): ServerInfo? = withContext(Dispatchers.IO) {
        val ip = NetworkUtils.getLocalIpAddress()
        if (ip == null) {
            return@withContext null
        }

        for (port in PORT_START..PORT_END) {
            try {
                val integrationServer = IntegrationServer(
                    port = port,
                    onCredentialsReceived = onCredentialsReceived
                )
                integrationServer.start()
                server = integrationServer
                if (closed) {
                    stopServer()
                    return@withContext null
                }
                return@withContext ServerInfo(ip, port)
            } catch (e: BindException) {
                continue
            } catch (e: Exception) {
                if (com.lumera.app.BuildConfig.DEBUG) android.util.Log.w("IntegrationServerManager", "Port binding failed", e)
                continue
            }
        }

        null
    }

    /**
     * Stops the running server if any.
     */
    fun stopServer() {
        closed = true
        server?.stop()
        server = null
    }
}
