package com.fullhdfilm.tv.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import okhttp3.OkHttpClient
import okhttp3.Request

data class MediaItem(
    val title: String,
    val url: String,
    val posterUrl: String?,
    val isSeries: Boolean
)

data class EpisodeItem(
    val name: String,
    val url: String,
    val season: Int,
    val episode: Int
)

data class DetailItem(
    val title: String,
    val posterUrl: String?,
    val description: String?,
    val year: Int?,
    val score: String?,
    val genres: List<String>,
    val episodes: List<EpisodeItem>,
    val isSeries: Boolean
)

class FullHDFilmRepository {
    private val client = OkHttpClient()
    private val domainList = listOf(
        "https://www.hdfilmcehennemi.nl",
        "https://www.hdfilmcehennemi.is",
        "https://www.hdfilmcehennemi.cx",
        "https://www.hdfilmcehennemi.cc",
        "https://www.hdfilmcehennemi.ws",
        "https://www.hdfilmcehennemi.la"
    )
    private var currentBaseUrl = domainList.first()

    suspend fun resolveBaseUrl(): String = withContext(Dispatchers.IO) {
        for (domain in domainList) {
            try {
                val req = Request.Builder().url(domain).header("User-Agent", "Mozilla/5.0").build()
                val resp = client.newCall(req).execute()
                if (resp.isSuccessful || resp.code in 300..399) {
                    currentBaseUrl = domain
                    return@withContext domain
                }
            } catch (_: Exception) {}
        }
        return@withContext domainList.first()
    }

    suspend fun getHomePage(categoryPath: String = ""): List<MediaItem> = withContext(Dispatchers.IO) {
        val base = resolveBaseUrl()
        val url = if (categoryPath.isEmpty()) base else "$base/$categoryPath"
        val doc = fetchDoc(url)
        val items = mutableListOf<MediaItem>()

        doc.select("a.poster, div.poster, div.mini-poster, .poster-wrapper, div.film").forEach { elem ->
            val link = if (elem.tagName() == "a") elem else elem.selectFirst("a[href]") ?: return@forEach
            val href = link.attr("href")
            val absUrl = if (href.startsWith("http")) href else "$base$href"
            if (absUrl == base || absUrl.contains("/category/") || absUrl.contains("/tur/")) return@forEach

            val title = elem.selectFirst(".poster-title, .title, h2, h3, span.film-title")?.text()?.trim()
                ?: link.attr("title").trim()
            if (title.isEmpty()) return@forEach

            val poster = elem.selectFirst("img")?.let {
                it.attr("data-src").ifEmpty { it.attr("src") }
            }?.let { if (it.startsWith("http")) it else "$base$it" }

            val isSeries = absUrl.contains("/dizi/")

            items.add(MediaItem(title, absUrl, poster, isSeries))
        }
        items.distinctBy { it.url }
    }

    suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        val base = resolveBaseUrl()
        val encoded = URLEncoder.encode(query, "utf-8")
        val searchUrl = "$base/search?q=$encoded"
        val items = mutableListOf<MediaItem>()
        try {
            val doc = fetchDoc(searchUrl)
            doc.select("a.poster, div.poster, div.film, a[href*='/film/'], a[href*='/dizi/']").forEach { elem ->
                val link = if (elem.tagName() == "a") elem else elem.selectFirst("a[href]") ?: return@forEach
                val href = link.attr("href")
                val absUrl = if (href.startsWith("http")) href else "$base$href"
                val title = elem.selectFirst(".title, h3, span.film-title")?.text()?.trim() ?: link.attr("title")
                if (title.isNotEmpty()) {
                    val poster = elem.selectFirst("img")?.attr("data-src")?.ifEmpty { elem.selectFirst("img")?.attr("src") }
                    items.add(MediaItem(title, absUrl, poster, absUrl.contains("/dizi/")))
                }
            }
        } catch (_: Exception) {}
        items.distinctBy { it.url }
    }

    suspend fun loadDetail(url: String): DetailItem = withContext(Dispatchers.IO) {
        val base = resolveBaseUrl()
        val doc = fetchDoc(url)
        val rawTitle = doc.selectFirst("h1, .poster-title")?.text()?.trim() ?: "Film"
        val title = rawTitle.replace(Regex("(?i)\\s*(izle|film izle).*"), "").trim()
        val poster = doc.selectFirst("meta[property='og:image']")?.attr("content")
        val desc = doc.selectFirst(".movie-story, .story, .film-ozeti p")?.text()?.trim()
        val year = doc.selectFirst("span.film-yil, a[href*='/yil/']")?.text()?.filter { it.isDigit() }?.toIntOrNull()
        val score = doc.selectFirst(".imdb, .rating")?.text()?.trim()
        val genres = doc.select("a[href*='/tur/']").map { it.text().trim() }

        val isSeries = url.contains("/dizi/") || doc.select(".season-wrapper, .season").isNotEmpty()
        val episodes = mutableListOf<EpisodeItem>()

        if (isSeries) {
            doc.select(".season-wrapper, .season").forEachIndexed { sIdx, sElem ->
                sElem.select("a[href*='/bolum/'], .episode-item a").forEachIndexed { eIdx, eElem ->
                    val epUrl = eElem.attr("href")
                    val absEpUrl = if (epUrl.startsWith("http")) epUrl else "$base$epUrl"
                    val epName = eElem.text().trim().ifEmpty { "Bölüm ${eIdx + 1}" }
                    episodes.add(EpisodeItem(epName, absEpUrl, sIdx + 1, eIdx + 1))
                }
            }
            if (episodes.isEmpty()) {
                doc.select("a[href*='/bolum/']").forEachIndexed { eIdx, eElem ->
                    val epUrl = eElem.attr("href")
                    val absEpUrl = if (epUrl.startsWith("http")) epUrl else "$base$epUrl"
                    episodes.add(EpisodeItem("Bölüm ${eIdx + 1}", absEpUrl, 1, eIdx + 1))
                }
            }
        }

        DetailItem(title, poster, desc, year, score, genres, episodes, isSeries)
    }

    suspend fun loadLinks(url: String): List<String> = withContext(Dispatchers.IO) {
        val base = resolveBaseUrl()
        val doc = fetchDoc(url)
        val embedUrls = mutableListOf<String>()

        doc.select(".alternative-links button[data-video], .alternative-links a[data-video]").forEach { btn ->
            val vid = btn.attr("data-video")
            if (vid.isNotEmpty()) {
                try {
                    val jsonReq = Request.Builder().url("$base/video/$vid/").header("X-Requested-With", "fetch").header("Referer", url).build()
                    val jsonResp = client.newCall(jsonReq).execute().body?.string() ?: ""
                    val m = Regex("src=[\"']([^\"']+)[\"']").find(jsonResp)
                    if (m != null) {
                        var embed = m.groupValues[1].replace("\\/", "/")
                        if (!embed.startsWith("http")) embed = "$base$embed"
                        embedUrls.add(embed)
                    }
                } catch (_: Exception) {}
            }
        }

        doc.select("iframe[src], iframe[data-src]").forEach {
            val src = it.attr("src").ifEmpty { it.attr("data-src") }
            if (src.isNotEmpty() && !src.contains("youtube")) {
                embedUrls.add(if (src.startsWith("http")) src else "$base$src")
            }
        }

        val videoStreams = mutableListOf<String>()
        for (embed in embedUrls) {
            try {
                val embedHtml = client.newCall(Request.Builder().url(embed).header("Referer", url).build()).execute().body?.string() ?: ""
                val m3u8Match = Regex("(https?://[^\\s\"'<>]+?\\.m3u8[^\\s\"'<>]*)").find(embedHtml)
                if (m3u8Match != null) {
                    videoStreams.add(m3u8Match.value.replace("\\/", "/"))
                }
            } catch (_: Exception) {}
        }
        videoStreams.distinct()
    }

    private fun fetchDoc(url: String): Document {
        val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)").build()
        val resp = client.newCall(req).execute()
        return Jsoup.parse(resp.body?.string() ?: "", url)
    }
}
