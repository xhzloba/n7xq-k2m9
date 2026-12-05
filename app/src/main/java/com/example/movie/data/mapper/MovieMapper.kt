package com.example.movie.data.mapper

import com.example.movie.data.remote.dto.CastMemberDto
import com.example.movie.data.remote.dto.ChannelDto
import com.example.movie.data.remote.dto.MovieDetailsDto
import com.example.movie.data.remote.dto.ViewResponseDto
import com.example.movie.domain.model.CastMember
import com.example.movie.domain.model.ContentKind
import com.example.movie.domain.model.Movie
import com.example.movie.domain.model.MovieDetail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

internal fun ChannelDto.toDomain(): Movie {
    val details = details
    val backdrop = details.bgPoster?.backdrop.orNullIfBlank()
        ?: details.widePoster.orNullIfBlank()
        ?: details.poster.orNullIfBlank()
    return Movie(
        id = details.id.ifBlank { details.ident },
        title = details.name.trim(),
        originalTitle = details.originalname.trim(),
        year = details.released.takeIf { it > 0 },
        releaseDate = details.releaseDate.isoDate(),
        overview = details.about.trim(),
        genres = details.genre.trim(),
        country = details.country.trim(),
        director = details.director.trim(),
        posterUrl = details.poster.orNullIfBlank(),
        backdropUrl = backdrop,
        logoUrl = details.logoPoster.orNullIfBlank(),
        ratingKp = details.ratingKp.positiveRating(),
        ratingImdb = details.ratingImdb.positiveRating(),
        age = details.age?.takeIf { it > 0 },
        kind = details.toKind(),
        camrip = details.camrip,
        type = details.type,
    )
}

private val viewJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    isLenient = true
    explicitNulls = false
}

internal fun ViewResponseDto.toMovieDetail(): MovieDetail {
    val movie = details.toDetail()
    return movie.copy(
        cast = casts.asItems<CastMemberDto>().mapNotNull { member ->
            val name = member.title.trim()
            if (name.isEmpty()) {
                null
            } else {
                CastMember(
                    id = member.id.ifBlank { name },
                    name = name,
                    photoUrl = member.poster.orNullIfBlank(),
                    biography = member.biography.plainText(),
                    birthday = member.birthday.plainText(),
                    birthPlace = member.birthPlace.plainText(),
                )
            }
        },
        similar = similars.asItems<ChannelDto>().map { it.toDomain() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() },
        sequels = sequelsAndPrequels.asItems<ChannelDto>().map { it.toDomain() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() },
    )
}

private inline fun <reified T> JsonElement?.asItems(): List<T> {
    val array = this as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        runCatching { viewJson.decodeFromJsonElement<T>(element) }.getOrNull()
    }
}

internal fun MovieDetailsDto.toDetail(): MovieDetail {
    val backdrops = buildList {
        bgPoster?.backdrop.orNullIfBlank()?.fullBackdrop()?.let(::add)
        val pattern = bgPoster?.pattern.orNullIfBlank()?.fullBackdrop()
        bgPoster?.ids.orEmpty().forEach { rawId ->
            val id = rawId.trim()
            if (id.isEmpty() || pattern == null) return@forEach
            val url = pattern.replace("{id}", id)
            if (url !in this) add(url)
        }
    }
    return MovieDetail(
        id = id.ifBlank { ident },
        title = name.trim(),
        logoUrl = logoPoster.orNullIfBlank(),
        posterUrl = poster.orNullIfBlank(),
        year = released.takeIf { it > 0 },
        releaseDate = releaseDate.isoDate(),
        runtimeMinutes = runtime.takeIf { it > 0 },
        age = age?.takeIf { it > 0 },
        genres = genre.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        overview = about.trim(),
        ratingKp = ratingKp.positiveRating(),
        ratingImdb = ratingImdb.positiveRating(),
        backdrops = backdrops,
        type = type,
        director = director.trim(),
        country = country.trim(),
    )
}

private fun MovieDetailsDto.toKind(): ContentKind =
    when (type.lowercase()) {
        "movie" -> ContentKind.Movie
        "serial" -> ContentKind.Series
        "anime" -> ContentKind.Anime
        else -> if (isTv) ContentKind.Series else ContentKind.Other
    }

private fun String?.orNullIfBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private val BackdropSize = Regex("/t/p/w\\d+/")

private fun String.fullBackdrop(): String = replace(BackdropSize, "/t/p/original/")

private fun JsonElement?.isoDate(): String? {
    val raw = when (this) {
        null, is JsonNull -> return null
        is JsonPrimitive -> contentOrNull?.trim().orEmpty()
        else -> return null
    }
    if (raw.length != 10 || raw[4] != '-' || raw[7] != '-') return null
    if (!raw.all { it.isDigit() || it == '-' }) return null
    return raw
}

private val HtmlTag = Regex("<[^>]+>")
private val HtmlCode = Regex("&#(\\d{1,5});")
private val HtmlNamed = mapOf(
    "&nbsp;" to " ",
    "&laquo;" to "«",
    "&raquo;" to "»",
    "&mdash;" to "—",
    "&ndash;" to "–",
    "&quot;" to "\"",
    "&amp;" to "&",
)

/** Биография приходит с HTML-сущностями (`&#160;`). */
private fun JsonElement?.plainText(): String {
    val raw = (this as? JsonPrimitive)?.contentOrNull ?: return ""
    var text = raw.replace(HtmlTag, "")
    text = HtmlCode.replace(text) { match ->
        when (val code = match.groupValues[1].toInt()) {
            160 -> " "
            in 1..0xFFFF -> code.toChar().toString()
            else -> ""
        }
    }
    HtmlNamed.forEach { (entity, plain) -> text = text.replace(entity, plain) }
    return text.trim()
}

private fun JsonElement?.positiveRating(): Float? {
    val raw = when (this) {
        null, is JsonNull -> return null
        is JsonPrimitive -> contentOrNull
        else -> null
    } ?: return null
    return raw.trim().replace(',', '.').toFloatOrNull()?.takeIf { it > 0f }
}
