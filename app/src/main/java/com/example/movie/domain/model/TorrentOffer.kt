package com.example.movie.domain.model

data class TorrentOffer(
    val id: String,
    val title: String,
    val quality: Int?,
    val sizeName: String,
    val voice: String,
    val trackerName: String,
    val seeds: Int,
    val peers: Int,
    val bitrate: String,
    val magnet: String,
) {
    override fun toString(): String =
        "TorrentOffer(id=$id, title=$title, quality=$quality, size=$sizeName, seeds=$seeds, peers=$peers, tracker=$trackerName)"
}
