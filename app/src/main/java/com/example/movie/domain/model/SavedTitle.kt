package com.example.movie.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SavedTitle(
    val id: String,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: Int? = null,
    val releaseDate: String? = null,
    val kind: String = ContentKind.Movie.name,
    val type: String = "movie",
    val originalTitle: String = "",
    val overview: String = "",
    val genres: String = "",
    val country: String = "",
    val director: String = "",
    val ratingKp: Float? = null,
    val ratingImdb: Float? = null,
    val age: Int? = null,
    val logoUrl: String? = null,
    /** Номер Кинопоиска, если карточка Вокино и полка — один фильм. */
    @SerialName("kp_id") val kpId: String? = null,
)

internal fun String.isKinopoiskId(): Boolean =
    length in 1..10 && all(Char::isDigit) && toIntOrNull()?.let { it > 0 } == true

internal fun Movie.toSaved(): SavedTitle = SavedTitle(
    id = id,
    title = title,
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    year = year,
    releaseDate = releaseDate,
    kind = kind.name,
    type = type.favoriteType(kind == ContentKind.Series),
    originalTitle = originalTitle,
    overview = overview,
    genres = genres,
    country = country,
    director = director,
    ratingKp = ratingKp,
    ratingImdb = ratingImdb,
    age = age,
    logoUrl = logoUrl,
)

internal fun MovieDetail.toSaved(): SavedTitle = SavedTitle(
    id = id,
    title = title,
    posterUrl = posterUrl,
    backdropUrl = backdrops.firstOrNull { it.isNotBlank() },
    year = year,
    releaseDate = releaseDate,
    type = type.favoriteType(),
    overview = overview,
    genres = genres.joinToString(", "),
    ratingKp = ratingKp,
    ratingImdb = ratingImdb,
    age = age,
    logoUrl = logoUrl,
)

internal fun SavedTitle.toMovie(): Movie = Movie(
    id = id,
    title = title,
    originalTitle = originalTitle,
    year = year,
    releaseDate = releaseDate,
    overview = overview,
    genres = genres,
    country = country,
    director = director,
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    logoUrl = logoUrl,
    ratingKp = ratingKp,
    ratingImdb = ratingImdb,
    age = age,
    kind = when (type) {
        "serial" -> ContentKind.Series
        "anime" -> ContentKind.Anime
        else -> ContentKind.Movie
    },
    camrip = false,
    type = type,
)

internal fun String.favoriteType(series: Boolean = false): String = when (lowercase()) {
    "serial", "series", "tv" -> "serial"
    "multfilm", "mult", "cartoon" -> "multfilm"
    "anime" -> "anime"
    "movie" -> "movie"
    else -> if (series) "serial" else "movie"
}
