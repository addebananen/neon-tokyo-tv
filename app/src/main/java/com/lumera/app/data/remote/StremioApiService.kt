package com.lumera.app.data.remote

import com.lumera.app.data.model.stremio.CatalogResponse
import com.lumera.app.data.model.stremio.Manifest
import com.lumera.app.data.model.stremio.MetaResponse
import com.lumera.app.data.model.stremio.SubtitleResponse
import com.lumera.app.data.model.stremio.StreamResponse
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Url

interface StremioApiService {

    @GET
    suspend fun getManifest(@Url url: String): Manifest

    @GET
    suspend fun getCatalog(@Url url: String): CatalogResponse

    // Metadata, streams and subtitles are always checked with the addon (max-age=0 revalidates with
    // the addon's ETag, so a kept answer it still vouches for comes back as a cheap 304): a new episode, or a source just cached on a debrid
    // service, must never wait out an hour-long max-age. Catalogs may come from the HTTP cache.
    @GET
    @Headers("Cache-Control: max-age=0")
    suspend fun getMeta(@Url url: String): MetaResponse

    @GET
    @Headers("Cache-Control: max-age=0")
    suspend fun getStreams(@Url url: String): StreamResponse

    @GET
    @Headers("Cache-Control: max-age=0")
    suspend fun getSubtitles(@Url url: String): SubtitleResponse
}
