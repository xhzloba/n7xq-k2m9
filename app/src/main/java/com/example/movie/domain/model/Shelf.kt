package com.example.movie.domain.model

data class CatalogQuery(
    val sort: String,
    val type: String? = null,
    val uhd: Boolean = false,
    val dolbyVision: Boolean = false,
    val hdr: Boolean = false,
    val genre: String? = null,
    val country: String? = null,
    /** Подборка `v2/compilations/content/{id}`: весь список одной страницей, sort и фильтры не действуют. */
    val compilation: String? = null,
    /** Фильмография человека `v2/list?cast=`. */
    val cast: String? = null,
    /** Фильмография режиссёра `v2/list?director=`. */
    val director: String? = null,
) {
    val id: String = buildString {
        append(sort)
        append(':')
        append(type.orEmpty())
        if (uhd) append(":uhd")
        if (dolbyVision) append(":dolby")
        if (hdr) append(":hdr")
        if (!genre.isNullOrBlank()) append(':').append(genre)
        if (!country.isNullOrBlank()) append(':').append(country)
        if (!compilation.isNullOrBlank()) append(":k:").append(compilation)
        if (!cast.isNullOrBlank()) append(":cast:").append(cast)
        if (!director.isNullOrBlank()) append(":director:").append(director)
    }
}

data class Shelf(
    val id: String,
    val title: String,
    val query: CatalogQuery,
)
