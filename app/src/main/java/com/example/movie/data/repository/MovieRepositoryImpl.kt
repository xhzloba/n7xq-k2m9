package com.example.movie.data.repository

import com.example.movie.data.mapper.kpId
import com.example.movie.data.mapper.toDomain
import com.example.movie.data.mapper.toFranchise
import com.example.movie.data.mapper.toMovieDetail
import com.example.movie.data.mapper.toShelves
import com.example.movie.data.mapper.toTorrentOffers
import com.example.movie.data.remote.FranchiseApi
import com.example.movie.data.remote.VokinoApi
import com.example.movie.data.remote.VokinoSlots
import com.example.movie.data.remote.dto.CatalogResponseDto
import com.example.movie.data.remote.dto.ChannelDto
import com.example.movie.data.remote.dto.FranchiseHitDto
import com.example.movie.domain.model.CatalogQuery
import com.example.movie.domain.model.DataError
import com.example.movie.domain.model.Franchise
import com.example.movie.domain.model.Movie
import com.example.movie.domain.model.MovieDetail
import com.example.movie.domain.model.MoviePage
import com.example.movie.domain.model.Shelf
import com.example.movie.domain.model.TorrentOffer
import com.example.movie.domain.model.WatchCheck
import com.example.movie.domain.repository.MovieRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class MovieRepositoryImpl(
    private val api: VokinoApi,
    private val franchiseApi: FranchiseApi,
    private val token: String,
    private val franchiseToken: String,
    http: OkHttpClient,
    private val lookupTimeoutMs: () -> Long = { 4_000L },
) : MovieRepository {
    private val slots = VokinoSlots()
    private val embed = http.newBuilder()
        .callTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()
    override suspend fun getShelves(): Result<List<Shelf>> = runApi {
        api.main(token).toShelves()
    }

    override suspend fun getMovies(
        query: CatalogQuery,
        page: Int,
        limit: Int?,
        background: Boolean,
    ): Result<List<Movie>> = getMoviePage(query, page, limit, background).map { pageResult ->
        val cap = limit ?: if (query.uhd || query.dolbyVision || query.hdr) 15 else null
        if (cap != null) pageResult.movies.take(cap) else pageResult.movies
    }

    override suspend fun getMoviePage(
        query: CatalogQuery,
        page: Int,
        limit: Int?,
        background: Boolean,
    ): Result<MoviePage> = runApi(background = background) {
        val compilation = query.compilation?.takeIf { it.isNotBlank() }
        if (compilation != null && page > 1) return@runApi MoviePage(movies = emptyList(), hasMore = false)
        val response = if (compilation != null) {
            api.compilation(id = compilation, token = token)
        } else {
            api.list(
                sort = query.sort.takeIf { it.isNotBlank() },
                type = query.type,
                page = page,
                token = token,
                uhd = if (query.uhd) 1 else null,
                dolbyVision = if (query.dolbyVision) 1 else null,
                hdr = if (query.hdr) 1 else null,
                genre = query.genre?.takeIf { it.isNotBlank() },
                country = query.country?.takeIf { it.isNotBlank() },
                cast = query.cast?.takeIf { it.isNotBlank() },
                director = query.director?.takeIf { it.isNotBlank() },
            )
        }
        val movies = response
            .requireChannels()
            .map { it.toDomain() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .let { list -> if (limit != null) list.take(limit) else list }
        MoviePage(
            movies = movies,
            hasMore = !response.page?.next.isNullOrBlank(),
        )
    }

    override suspend fun getRecommendations(): Result<List<Movie>> = runApi {
        api.recommendations(token)
            .requireChannels()
            .map { it.toDomain() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
    }

    override suspend fun search(name: String, page: Int): Result<MoviePage> = runApi {
        val response = api.search(name = name, token = token, page = page)
        response.failIfLimited()
        val movies = response.channels
            .map { it.toDomain() }
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.id }
        MoviePage(movies = movies, hasMore = !response.page?.next.isNullOrBlank())
    }

    override suspend fun getMovie(id: String, background: Boolean): Result<MovieDetail> = runApi(background) {
        val response = api.view(id, token)
        response.error.throwIfLimited()
        response.toMovieDetail()
    }

    override suspend fun torrents(id: String): Result<List<TorrentOffer>> = runApi {
        api.torrents(id, sort = "seed_desc", token = token).channels.toTorrentOffers()
    }

    override suspend fun franchise(id: String, title: String?, year: Int?): Franchise? =
        when (val check = watchCheck(id, title, year)) {
            is WatchCheck.Ready -> check.franchise
            else -> null
        }

    override suspend fun watchCheck(id: String, title: String?, year: Int?): WatchCheck {
        if (franchiseToken.isBlank()) return WatchCheck.Unknown
        val card = try {
            withTimeout(lookupTimeoutMs().coerceIn(4_000L, 20_000L)) { lookupCard(id, title, year) }
        } catch (timeout: TimeoutCancellationException) {
            return WatchCheck.Unknown
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: HttpException) {
            return if (http.code() == 404 || http.code() == 410) WatchCheck.Missing else WatchCheck.Unknown
        } catch (_: IOException) {
            return WatchCheck.Unknown
        } catch (_: Exception) {
            return WatchCheck.Unknown
        }
        if (card == null) return WatchCheck.Missing
        val franchiseId = card.id ?: return if (card.playable) WatchCheck.Ready(card) else WatchCheck.Unknown
        val live = embedPlays(franchiseId)
        return when (live) {
            true -> WatchCheck.Ready(card.copy(playable = true))
            false -> WatchCheck.Ready(card.copy(playable = false))
            null -> if (card.playable) WatchCheck.Ready(card) else WatchCheck.Unknown
        }
    }

    private suspend fun lookupCard(id: String, title: String?, year: Int?): Franchise? {
        val byKp = cardByKp(id)
        if (byKp != null) return byKp
        return cardByTitle(title, year)
    }

    private suspend fun cardByKp(id: String): Franchise? {
        // С Кинопоиска id уже номер Кинопоиска. timeline Вокино его не знает
        // и в очереди предзагрузки часто не успевает за таймаут.
        val direct = kinopoiskIdOrNull(id)
        if (direct != null) {
            franchiseByKp(direct)?.let { return it }
        }
        val kp = timelineKp(id) ?: return null
        if (kp == direct) return null
        return franchiseByKp(kp)
    }

    private suspend fun franchiseByKp(kp: Int): Franchise? = try {
        franchiseApi.details(franchiseToken, kp).toFranchise()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (http: HttpException) {
        if (http.code() == 404 || http.code() == 410) null else throw http
    }

    private suspend fun cardByTitle(title: String?, year: Int?): Franchise? {
        val name = title?.trim().orEmpty()
        if (name.length < 3) return null
        val hit = try {
            franchiseApi.list(franchiseToken, name).results.pick(name, year)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: HttpException) {
            if (http.code() == 404 || http.code() == 410) return null else throw http
        } ?: return null
        val franchiseId = hit.id ?: return null
        return try {
            franchiseApi.detailsById(franchiseToken, franchiseId).toFranchise()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: HttpException) {
            if (http.code() == 404 || http.code() == 410) null else throw http
        }
    }

    private suspend fun embedPlays(id: Int): Boolean? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://embed.liftw.ws/embed/movie/$id")
            .header("User-Agent", "AmigoPlay")
            .build()
        try {
            embed.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> true
                    404, 410 -> false
                    else -> null
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun timelineKp(id: String): Int? {
        var attempt = 0
        while (true) {
            try {
                val body = slots.use { api.timeline(ident = id, token = token) }
                body.error.throwIfLimited()
                return body.kpId()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RateLimited) {
                if (attempt++ >= TimelineRetries) return null
                delay(220L * (attempt + 1))
            } catch (http: HttpException) {
                if (http.code() != 429 || attempt++ >= TimelineRetries) return null
                delay(220L * (attempt + 1))
            } catch (_: Exception) {
                return null
            }
        }
    }

    private fun CatalogResponseDto.requireChannels(): List<ChannelDto> {
        failIfLimited()
        return channels
    }

    private fun CatalogResponseDto.failIfLimited() {
        error.throwIfLimited()
        if (error != null) throw IllegalStateException("catalog $error")
    }

    private fun Int?.throwIfLimited() {
        if (this == 429) throw RateLimited()
    }

    private suspend fun <T> runApi(background: Boolean = false, block: suspend () -> T): Result<T> {
        var attempt = 0
        while (true) {
            try {
                return Result.success(slots.use(if (background) 1 else 0, block))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RateLimited) {
                if (attempt++ >= 5) return Result.failure(DataError.Network())
                delay(220L * (attempt + 1))
            } catch (_: IOException) {
                if (attempt++ >= 2) return Result.failure(DataError.Network())
                delay(300L * attempt)
            } catch (http: HttpException) {
                val code = http.code()
                if ((code == 429 || code in 500..599) && attempt++ < 3) {
                    delay(300L * attempt)
                    continue
                }
                return Result.failure(DataError.Http(code))
            } catch (_: SerializationException) {
                return Result.failure(DataError.Parsing())
            } catch (_: Exception) {
                return Result.failure(DataError.Unknown())
            }
        }
    }
}

private class RateLimited : Exception()

/** Два повтора, не пять: «Смотреть» сидит в таймауте 4 с и после них ищет карточку по названию. */
private const val TimelineRetries = 2

private fun kinopoiskIdOrNull(id: String): Int? {
    if (id.length !in 1..10 || id.any { !it.isDigit() }) return null
    return id.toIntOrNull()?.takeIf { it > 0 }
}

private fun List<FranchiseHitDto>.pick(title: String, year: Int?): FranchiseHitDto? {
    val wanted = title.folded()
    if (wanted.isEmpty()) return null
    val named = filter { it.name.folded() == wanted || it.originName.folded() == wanted }
    if (named.isEmpty()) return null
    if (year != null) {
        named.firstOrNull { it.year == year }?.let { return it }
        if (named.any { it.year != null && it.year != year }) return null
    }
    return named.singleOrNull()
}

private fun String?.folded(): String = orEmpty()
    .lowercase()
    .replace('ё', 'е')
    .filter { it.isLetterOrDigit() }
