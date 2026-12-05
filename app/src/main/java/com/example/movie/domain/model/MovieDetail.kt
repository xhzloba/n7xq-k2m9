package com.example.movie.domain.model

data class CastMember(
    val id: String,
    val name: String,
    val photoUrl: String?,
    val biography: String = "",
    /** Как в API: `04.08.1955`. */
    val birthday: String = "",
    val birthPlace: String = "",
)

data class MovieDetail(
    val id: String,
    val title: String,
    val logoUrl: String?,
    val posterUrl: String?,
    val year: Int?,
    val releaseDate: String? = null,
    val runtimeMinutes: Int?,
    val age: Int?,
    val genres: List<String>,
    val overview: String,
    val ratingKp: Float?,
    val ratingImdb: Float?,
    val backdrops: List<String>,
    val type: String = "",
    val director: String = "",
    val country: String = "",
    val cast: List<CastMember> = emptyList(),
    val similar: List<Movie> = emptyList(),
    val sequels: List<Movie> = emptyList(),
    val franchise: Franchise? = null,
)
