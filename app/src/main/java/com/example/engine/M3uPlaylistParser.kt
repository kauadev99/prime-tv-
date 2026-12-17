package com.example.engine

import com.example.core.security.InputValidators
import com.example.domain.model.EpisodeItem
import com.example.domain.model.LiveChannel
import com.example.domain.model.MediaCategory
import com.example.domain.model.MediaContentType
import com.example.domain.model.MovieItem
import com.example.domain.model.SeasonItem
import com.example.domain.model.SeriesItem

data class ParsedM3uCatalog(
    val liveCategories: List<MediaCategory>,
    val liveChannels: List<LiveChannel>,
    val movieCategories: List<MediaCategory>,
    val movies: List<MovieItem>,
    val seriesCategories: List<MediaCategory>,
    val series: List<SeriesItem>,
    val seriesEpisodes: Map<String, List<SeasonItem>> = emptyMap(),
    val xmltvEpgUrl: String = "",
    val discardedInvalidLinks: Int,
    val discardedDuplicates: Int,
)

object M3uPlaylistParser {
    private val attrRegex = Regex("""([a-zA-Z0-9_\-]+)="([^"]*)"""")
    private val vodExtensions = setOf(".mp4", ".mkv", ".avi", ".mov", ".m4v")
    private val seasonEpisodeRegex = Regex("""(?i)\b(?:S|T)(\d{1,2})\s*E(\d{1,3})\b""")
    private val seasonOnlyRegex = Regex("""(?i)\b(?:Temporada|Season)\s*(\d{1,2})\b""")
    private val episodeOnlyRegex = Regex("""(?i)\b(?:Ep\.?|Episodio|Episode)\s*(\d{1,3})\b""")
    private val seriesPattern = Regex("""(?i)\b(S\d{1,2}\s*E\d{1,3}|Temporada\s*\d+|Ep\.?\s*\d+|T\d{1,2}\s*E\d{1,3})\b""")

    fun parse(rawContent: String): ParsedM3uCatalog {
        val lines = rawContent.lines()
        val liveList = mutableListOf<LiveChannel>()
        val movieList = mutableListOf<MovieItem>()
        val seriesMap = LinkedHashMap<String, SeriesItem>()
        val episodesBySeriesAndSeason = LinkedHashMap<String, LinkedHashMap<Int, MutableList<EpisodeItem>>>()
        val seenUrls = HashSet<String>()
        var xmltvUrl = ""
        var discardedInvalid = 0
        var discardedDuplicates = 0

        var pendingAttrs: Map<String, String> = emptyMap()
        var pendingTitle = ""
        var hasExtInf = false
        var channelNumber = 1

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTM3U", ignoreCase = true)) {
                val headerAttrs = attrRegex.findAll(line).associate { match ->
                    match.groupValues[1].lowercase() to match.groupValues[2].trim()
                }
                val candidateEpg = headerAttrs["url-tvg"].orEmpty().ifBlank { headerAttrs["x-tvg-url"].orEmpty() }
                if (InputValidators.isValidHttpsUrl(candidateEpg)) {
                    xmltvUrl = candidateEpg
                }
                continue
            }

            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val commaIdx = line.indexOf(',')
                val header = if (commaIdx >= 0) line.substring(0, commaIdx) else line
                pendingTitle = if (commaIdx >= 0) line.substring(commaIdx + 1).trim() else ""
                pendingAttrs = attrRegex.findAll(header).associate { match ->
                    match.groupValues[1].lowercase() to match.groupValues[2].trim()
                }
                hasExtInf = true
                continue
            }

            if (line.startsWith("#EXTGRP:", ignoreCase = true)) {
                val grp = line.substringAfter(':').trim()
                if (grp.isNotEmpty() && pendingAttrs["group-title"].isNullOrBlank()) {
                    pendingAttrs = pendingAttrs + ("group-title" to grp)
                }
                continue
            }

            if (line.startsWith("#")) continue

            // Stream URL line
            if (!InputValidators.isValidHttpsUrl(line)) {
                discardedInvalid++
                hasExtInf = false
                pendingAttrs = emptyMap()
                pendingTitle = ""
                continue
            }

            if (!seenUrls.add(line)) {
                discardedDuplicates++
                hasExtInf = false
                pendingAttrs = emptyMap()
                pendingTitle = ""
                continue
            }

            val title = pendingTitle.ifBlank {
                pendingAttrs["tvg-name"].orEmpty().ifBlank { "Canal $channelNumber" }
            }
            val logo = pendingAttrs["tvg-logo"].orEmpty().takeIf { InputValidators.isValidHttpsUrl(it) }.orEmpty()
            val group = pendingAttrs["group-title"].orEmpty().ifBlank { "Geral" }
            val epgId = pendingAttrs["tvg-id"].orEmpty()
            val categoryId = InputValidators.safeFirestoreDocId(group.lowercase())

            val lowerUrl = line.lowercase().substringBefore('?')
            val lowerGroup = group.lowercase()
            val isSeries = seriesPattern.containsMatchIn(title) ||
                lowerGroup.contains("série") || lowerGroup.contains("serie") || lowerGroup.contains("series")
            val isMovie = !isSeries && (
                vodExtensions.any { lowerUrl.endsWith(it) } ||
                    lowerGroup.contains("filme") || lowerGroup.contains("movie") || lowerGroup.contains("vod")
                )

            val id = InputValidators.sha256Hex(line).take(16)
            when {
                isSeries -> {
                    val baseTitle = title.replace(seriesPattern, "").trim().trimEnd('-', ':').trim().ifBlank { title }
                    val seriesKey = InputValidators.safeFirestoreDocId(baseTitle.lowercase())
                    if (!seriesMap.containsKey(seriesKey)) {
                        seriesMap[seriesKey] = SeriesItem(
                            id = seriesKey,
                            title = baseTitle,
                            posterUrl = logo,
                            categoryId = categoryId,
                            categoryName = group,
                            synopsis = "Série carregada via playlist ($group).",
                        )
                    }
                    val seMatch = seasonEpisodeRegex.find(title)
                    val seasonNum = seMatch?.groupValues?.get(1)?.toIntOrNull()
                        ?: seasonOnlyRegex.find(title)?.groupValues?.get(1)?.toIntOrNull()
                        ?: 1
                    val epBucket = episodesBySeriesAndSeason
                        .getOrPut(seriesKey) { LinkedHashMap() }
                        .getOrPut(seasonNum) { mutableListOf() }
                    val epNum = seMatch?.groupValues?.get(2)?.toIntOrNull()
                        ?: episodeOnlyRegex.find(title)?.groupValues?.get(1)?.toIntOrNull()
                        ?: (epBucket.size + 1)
                    epBucket.add(
                        EpisodeItem(
                            id = id,
                            episodeNumber = epNum,
                            seasonNumber = seasonNum,
                            title = title,
                            stillUrl = logo,
                            streamUrl = line,
                            containerExtension = lowerUrl.substringAfterLast('.', "mp4"),
                        ),
                    )
                }
                isMovie -> {
                    movieList.add(
                        MovieItem(
                            id = id,
                            title = title,
                            posterUrl = logo,
                            categoryId = categoryId,
                            categoryName = group,
                            streamUrl = line,
                            containerExtension = lowerUrl.substringAfterLast('.', "mp4"),
                        ),
                    )
                }
                else -> {
                    liveList.add(
                        LiveChannel(
                            id = id,
                            number = channelNumber++,
                            name = title,
                            streamUrl = line,
                            logoUrl = logo,
                            categoryId = categoryId,
                            categoryName = group,
                            epgChannelId = epgId,
                        ),
                    )
                }
            }

            if (hasExtInf) {
                hasExtInf = false
                pendingAttrs = emptyMap()
                pendingTitle = ""
            }
        }

        val liveCats = liveList.map { it.categoryId to it.categoryName }
            .distinctBy { it.first }
            .map { MediaCategory(it.first, it.second, MediaContentType.LIVE) }
        val movieCats = movieList.map { it.categoryId to it.categoryName }
            .distinctBy { it.first }
            .map { MediaCategory(it.first, it.second, MediaContentType.MOVIE) }
        val seriesList = seriesMap.values.toList()
        val seriesCats = seriesList.map { it.categoryId to it.categoryName }
            .distinctBy { it.first }
            .map { MediaCategory(it.first, it.second, MediaContentType.SERIES) }

        val finalSeasonsMap = episodesBySeriesAndSeason.mapValues { (_, seasons) ->
            seasons.entries.sortedBy { it.key }.map { (seasonNum, eps) ->
                SeasonItem(
                    seasonNumber = seasonNum,
                    name = "Temporada $seasonNum",
                    episodes = eps.sortedBy { it.episodeNumber },
                )
            }
        }

        return ParsedM3uCatalog(
            liveCategories = liveCats,
            liveChannels = liveList,
            movieCategories = movieCats,
            movies = movieList,
            seriesCategories = seriesCats,
            series = seriesList,
            seriesEpisodes = finalSeasonsMap,
            xmltvEpgUrl = xmltvUrl,
            discardedInvalidLinks = discardedInvalid,
            discardedDuplicates = discardedDuplicates,
        )
    }
}
