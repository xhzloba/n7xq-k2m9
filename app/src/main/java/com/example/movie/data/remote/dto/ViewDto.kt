package com.example.movie.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class ViewResponseDto(
    val details: MovieDetailsDto = MovieDetailsDto(),
    val error: Int? = null,
    val casts: JsonElement? = null,
    val similars: JsonElement? = null,
    val sequelsAndPrequels: JsonElement? = null,
)

@Serializable
internal data class CastMemberDto(
    val id: String = "",
    val title: String = "",
    val poster: String? = null,
    val biography: JsonElement? = null,
    val birthday: JsonElement? = null,
    @SerialName("place_of_birth") val birthPlace: JsonElement? = null,
)
