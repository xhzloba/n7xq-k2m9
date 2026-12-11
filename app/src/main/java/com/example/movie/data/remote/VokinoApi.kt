package com.example.movie.data.remote

import com.example.movie.data.remote.dto.CatalogResponseDto
import com.example.movie.data.remote.dto.MainResponseDto
import com.example.movie.data.remote.dto.TimelineDto
import com.example.movie.data.remote.dto.TorrentsResponseDto
import com.example.movie.data.remote.dto.ViewResponseDto
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

internal interface VokinoApi {
    @GET("v2/main")
    suspend fun main(@Query("token") token: String): MainResponseDto

    @GET("v2/list")
    suspend fun list(
        @Query("sort") sort: String?,
        @Query("type") type: String?,
        @Query("page") page: Int,
        @Query("token") token: String,
        @Query("uhd") uhd: Int? = null,
        @Query("dolbyvision") dolbyVision: Int? = null,
        @Query("hdr") hdr: Int? = null,
        @Query("genre") genre: String? = null,
        @Query("country") country: String? = null,
        @Query("cast") cast: String? = null,
        @Query("director") director: String? = null,
    ): CatalogResponseDto

    @GET("v2/compilations/content/{id}")
    suspend fun compilation(
        @Path("id") id: String,
        @Query("token") token: String,
    ): CatalogResponseDto

    @GET("v2/recommendations/list")
    suspend fun recommendations(@Query("token") token: String): CatalogResponseDto

    @GET("v2/search")
    suspend fun search(
        @Query("name") name: String,
        @Query("token") token: String,
        @Query("page") page: Int = 1,
    ): CatalogResponseDto

    @GET("v2/view/{id}")
    suspend fun view(
        @Path("id") id: String,
        @Query("token") token: String,
    ): ViewResponseDto

    @GET("v2/torrents/{id}")
    suspend fun torrents(
        @Path("id") id: String,
        @Query("sort") sort: String,
        @Query("token") token: String,
    ): TorrentsResponseDto

    @GET("v2/timeline/watch")
    suspend fun timeline(
        @Query("ident") ident: String,
        @Query("current") current: Int = 100,
        @Query("time") time: Int = 100,
        @Query("token") token: String,
    ): TimelineDto
}
