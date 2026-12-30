package com.lumera.app.remote_input

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.BindException

/**
 * Holds information about the running server.
 */
data class ServerInfo(
    val ip: String,
    val port: Int,
    val path: String = ""
) {
    val url: String get() = "http://$ip:$port$path"
}

/**
 * Manages the LinkServer lifecycle with port hunting.
 * Tries ports 8080-8090 until one is available.
 */
class ServerManager {

    @Volatile
    private var server: LinkServer? = null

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
    suspend fun startServer(onLinkReceived: (String) -> Unit): ServerInfo? {
        closed = false
        return start(onLinkReceived)
    }

    private suspend fun start(onLinkReceived: (String) -> Unit): ServerInfo? = withContext(Dispatchers.IO) {
        // First, get the local IP
        val ip = NetworkUtils.getLocalIpAddress()
        if (ip == null) {
            return@withContext null
        }

        // Try ports in range
        for (port in PORT_START..PORT_END) {
            try {
                val linkServer = LinkServer(port, onLinkReceived)
                linkServer.start()
                server = linkServer
                if (closed) {
                    stopServer()
                    return@withContext null
                }
                return@withContext ServerInfo(ip, port)
            } catch (e: BindException) {
                // Port in use, try next
                continue
            } catch (e: Exception) {
                if (com.lumera.app.BuildConfig.DEBUG) android.util.Log.w("ServerManager", "Port binding failed", e)
                continue
            }
        }

        // All ports failed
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
