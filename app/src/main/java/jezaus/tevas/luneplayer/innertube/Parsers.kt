/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * crates/innertube/src/models/metadata.rs and browse.rs.
 */
package jezaus.tevas.luneplayer.innertube

import org.json.JSONArray
import org.json.JSONObject

internal object Parsers {

    private const val AUDIO_TRACK_TYPE = "MUSIC_VIDEO_TYPE_ATV"
    private const val UPLOADED_TRACK_TYPE = "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"
    private const val PODCAST_EPISODE_TYPE = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"

    // --- video type / badges ------------------------------------------------------------------

    private fun isVideoType(t: String) = t != AUDIO_TRACK_TYPE && t != UPLOADED_TRACK_TYPE && t != PODCAST_EPISODE_TYPE

    private fun endpointVideoType(endpoint: Any?): String? {
        val we = endpoint.obj("watchEndpoint") ?: endpoint.obj("watchPlaylistEndpoint") ?: return null
        return we.obj("watchEndpointMusicSupportedConfigs").obj("watchEndpointMusicConfig").str("musicVideoType")
    }

    private fun rowVideoType(node: Any?): String? {
        val overlay = (node.obj("overlay") ?: node.obj("thumbnailOverlay"))
            .obj("musicItemThumbnailOverlayRenderer").obj("content")
            .obj("musicPlayButtonRenderer").obj("playNavigationEndpoint")
        endpointVideoType(overlay)?.let { return it }
        return endpointVideoType(node.obj("navigationEndpoint"))
    }

    private fun isVideoRow(node: Any?) = rowVideoType(node)?.let(::isVideoType) ?: false
    private fun isVideoEndpoint(ep: Any?) = endpointVideoType(ep)?.let(::isVideoType) ?: false

    private fun isExplicit(node: Any?): Boolean =
        listOf("badges", "subtitleBadges", "subtitleBadge").any { key ->
            val b = (node as? JSONObject)?.opt(key) ?: return@any false
            findAll(b, "iconType").any { it == "MUSIC_EXPLICIT_BADGE" }
        }

    // --- subtitle runs ------------------------------------------------------------------------

    private class Group(var text: String, var artistLink: Boolean)

    private fun firstArtistId(runs: List<JSONObject>): String? = runs.firstNotNullOfOrNull { r ->
        r.obj("navigationEndpoint").obj("browseEndpoint").str("browseId")?.takeIf { it.startsWith("UC") }
    }

    private fun subtitleGroups(runs: List<JSONObject>): MutableList<Group> {
        val groups = mutableListOf<Group>()
        var cur = Group("", false)
        for (run in runs) {
            val t = run.str("text") ?: ""
            if (t.trim() == "•") {
                groups.add(cur); cur = Group("", false)
            } else {
                cur.text += t
                cur.artistLink = cur.artistLink || firstArtistId(listOf(run)) != null
            }
        }
        groups.add(cur)
        groups.forEach { it.text = it.text.trim() }
        return groups
    }

    private fun isTypeLabel(s: String) =
        s in setOf("Song", "Video", "Album", "Single", "EP", "Playlist", "Artist", "Episode", "Podcast")

    private fun isDuration(s: String): Boolean {
        val t = s.trim()
        return t.contains(':') && t.all { it.isDigit() || it == ':' }
    }

    /** "Artist • Album • 3:02" → (artists, album, duration). */
    private fun splitSubtitle(runs: List<JSONObject>?): Triple<String, String?, String?> {
        if (runs == null) return Triple("", null, null)
        val groups = subtitleGroups(runs)
        if (groups.size > 1 && !groups[0].artistLink &&
            (isTypeLabel(groups[0].text) || groups.drop(1).any { it.artistLink } ||
                (groups.size == 2 && isDuration(groups[1].text)))
        ) groups.removeAt(0)
        val texts = groups.map { it.text }
        val artists = texts.firstOrNull()?.takeIf { !isDuration(it) } ?: ""
        val duration = texts.lastOrNull { isDuration(it) }
        val album = texts.getOrNull(1)?.takeIf { it != duration }
        return Triple(artists, album, duration)
    }

    private fun artistsFromRuns(runs: List<JSONObject>?) = splitSubtitle(runs).first.ifEmpty { null }
    private fun durationFromRuns(runs: List<JSONObject>?) = splitSubtitle(runs).third

    private fun artistRuns(runs: List<JSONObject>?): List<ArtistRun> {
        if (runs == null) return emptyList()
        val fields = mutableListOf(mutableListOf<ArtistRun>())
        for (run in runs) {
            val text = run.str("text") ?: ""
            if (text.trim() == "•") fields.add(mutableListOf())
            else fields.last().add(ArtistRun(text, firstArtistId(listOf(run))))
        }
        fun linked(f: List<ArtistRun>) = f.any { it.id != null }
        if (fields.size > 1 && !linked(fields[0])) {
            val label = fields[0].joinToString("") { it.text }.trim()
            if (isTypeLabel(label) || fields.drop(1).any(::linked)) fields.removeAt(0)
        }
        val out = fields[0]
        return if (linked(out)) out else emptyList()
    }

    private fun albumFromRuns(runs: List<JSONObject>?): String? = runs?.firstNotNullOfOrNull { r ->
        val id = r.obj("navigationEndpoint").obj("browseEndpoint").str("browseId") ?: return@firstNotNullOfOrNull null
        val text = r.str("text")?.trim() ?: return@firstNotNullOfOrNull null
        text.takeIf { id.startsWith("MPRE") && it.isNotEmpty() }
    }

    private fun albumId(node: Any?): String? =
        findAll(node, "browseId").filterIsInstance<String>().firstOrNull { it.startsWith("MPRE") }

    // --- list rows ----------------------------------------------------------------------------

    private fun flexRuns(node: Any?, i: Int): List<JSONObject>? =
        node.arr("flexColumns")?.optJSONObject(i)
            .obj("musicResponsiveListItemFlexColumnRenderer").obj("text").arr("runs")?.objects()

    private fun flexColumnText(node: Any?, i: Int): String? =
        runsText(node.arr("flexColumns")?.optJSONObject(i).obj("musicResponsiveListItemFlexColumnRenderer").obj("text"))

    private fun flexColumnLinks(node: Any?, i: Int) =
        flexRuns(node, i)?.any { it.has("navigationEndpoint") } ?: false

    private fun fixedColumnText(node: Any?): String? = node.arr("fixedColumns").objects().firstNotNullOfOrNull {
        runsText(it.obj("musicResponsiveListItemFixedColumnRenderer").obj("text"))
    }?.takeIf(::isDuration)

    private fun playCount(node: Any?): String? {
        val text = flexColumnText(node, 2)?.trim() ?: return null
        if (flexColumnLinks(node, 2) || text.isEmpty() || !text[0].isDigit() || text.contains(':')) return null
        val sp = text.lastIndexOf(' ')
        return if (sp > 0) text.substring(0, sp) else text
    }

    private fun albumColumn(node: Any?): String? {
        val text = flexColumnText(node, 2)?.trim() ?: return null
        return text.takeIf { it.isNotEmpty() && !isDuration(it) && playCount(node) == null }
    }

    private fun listItemVideoId(node: Any?): String? =
        node.obj("playlistItemData").str("videoId")
            ?: node.obj("navigationEndpoint").obj("watchEndpoint").str("videoId")
            ?: node.obj("overlay")?.let { findFirstStr(it, "videoId") }

    fun parseListItem(node: JSONObject): SongItem? {
        val videoId = listItemVideoId(node) ?: return null
        val title = flexColumnText(node, 0) ?: return null
        val subRuns = flexRuns(node, 1)
        val (artists, albumSub, durationSub) = splitSubtitle(subRuns)
        val duration = durationSub ?: fixedColumnText(node)
            ?: flexColumnText(node, 2)?.takeIf(::isDuration)
        val isVideo = isVideoRow(node)
        val nFlex = node.arr("flexColumns")?.length() ?: 0
        val album = albumSub?.takeIf { !isVideo }
            ?: (3 until nFlex).firstNotNullOfOrNull { albumFromRuns(flexRuns(node, it)) }
            ?: albumColumn(node)
        return SongItem(
            videoId = videoId,
            title = title,
            artists = artists,
            artistId = subRuns?.let(::firstArtistId),
            artistRuns = artistRuns(subRuns),
            album = album,
            albumId = albumId(node),
            duration = duration,
            thumbnail = lastThumbnail(node),
            playCount = playCount(node),
            isVideo = isVideo,
            explicit = isExplicit(node),
            setVideoId = node.obj("playlistItemData").str("playlistSetVideoId"),
            // Limusic (metadata.rs): YouTube sends the remove action only where the account may
            // remove the row; a playlistSetVideoId alone comes on others' playlists too.
            removable = node.obj("menu")?.let { m -> findAll(m, "action").any { it == "ACTION_REMOVE_VIDEO" } } == true,
            likeStatus = node.obj("menu")?.let { findFirstStr(it, "likeStatus") },
        )
    }

    private fun parseEpisodeItem(node: JSONObject): SongItem? {
        val videoId = findFirstStr(node.obj("onTap") ?: node.obj("overlay") ?: return null, "videoId") ?: return null
        val title = runsText(node.obj("title")) ?: return null
        return SongItem(
            videoId = videoId,
            title = title,
            artists = runsText(node.obj("secondTitle")) ?: "",
            thumbnail = lastThumbnail(node.obj("thumbnail")),
        )
    }

    private fun parsePanelVideo(node: JSONObject): SongItem? {
        val videoId = node.str("videoId") ?: return null
        val title = runsText(node.obj("title")) ?: return null
        val byline = node.obj("longBylineText") ?: node.obj("shortBylineText")
        val runs = byline.arr("runs")?.objects()
        return SongItem(
            videoId = videoId,
            title = title,
            artists = artistsFromRuns(runs) ?: "",
            artistId = runs?.let(::firstArtistId),
            artistRuns = artistRuns(runs),
            album = albumFromRuns(runs),
            albumId = albumId(node),
            duration = runsText(node.obj("lengthText")),
            thumbnail = lastThumbnail(node),
            isVideo = isVideoRow(node),
            explicit = isExplicit(node),
        )
    }

    // --- cards --------------------------------------------------------------------------------

    private fun browseKindFromId(id: String) = when {
        id.startsWith("MPRE") || id.startsWith("VLMPRE") -> "album"
        id.startsWith("UC") -> "artist"
        else -> "playlist"
    }

    private fun browseTarget(id: String): Pair<String, String> {
        val clean = id.removePrefix("MPLA")
        return browseKindFromId(clean) to clean
    }

    private fun listItemToBrowseItem(node: JSONObject): BrowseItem? {
        val title = flexColumnText(node, 0) ?: return null
        val thumbnail = lastThumbnail(node)
        node.obj("navigationEndpoint").obj("browseEndpoint").str("browseId")?.let { bid ->
            val (kind, id) = browseTarget(bid)
            return BrowseItem(kind, id, title, flexColumnText(node, 1), thumbnail, explicit = isExplicit(node))
        }
        val vid = listItemVideoId(node) ?: return null
        val runs = flexRuns(node, 1)
        return BrowseItem(
            kind = "song", id = vid, title = title,
            subtitle = artistsFromRuns(runs), thumbnail = thumbnail,
            duration = durationFromRuns(runs), albumId = albumId(node),
            artistRuns = artistRuns(runs), playCount = playCount(node),
            isVideo = isVideoRow(node), explicit = isExplicit(node),
        )
    }

    private fun cardShelfMain(card: JSONObject): BrowseItem? {
        val title = runsText(card.obj("title")) ?: return null
        val thumbnail = lastThumbnail(card.obj("thumbnail"))
        val nav = card.obj("title").arr("runs")?.optJSONObject(0).obj("navigationEndpoint")
            ?: card.obj("onTap") ?: card.obj("navigationEndpoint")
        nav.obj("watchEndpoint").str("videoId")?.let { vid ->
            val runs = card.obj("subtitle").arr("runs")?.objects()
            return BrowseItem(
                kind = "song", id = vid, title = title, subtitle = artistsFromRuns(runs),
                thumbnail = thumbnail, duration = durationFromRuns(runs),
                albumId = albumId(card.obj("menu")), artistRuns = artistRuns(runs),
                isVideo = isVideoEndpoint(nav), explicit = isExplicit(card),
            )
        }
        val bid = nav.obj("browseEndpoint").str("browseId") ?: return null
        val (kind, id) = browseTarget(bid)
        return BrowseItem(kind, id, title, runsText(card.obj("subtitle")), thumbnail, explicit = isExplicit(card))
    }

    private fun parseTwoRowItem(node: JSONObject): BrowseItem? {
        val title = runsText(node.obj("title")) ?: return null
        val subtitle = runsText(node.obj("subtitle"))
        val thumbnail = lastThumbnail(node)
        val nav = node.obj("navigationEndpoint")
        val runs = node.obj("subtitle").arr("runs")?.objects()
        nav.obj("watchEndpoint").str("videoId")?.let { vid ->
            return BrowseItem(
                kind = "song", id = vid, title = title, subtitle = artistsFromRuns(runs),
                thumbnail = thumbnail, duration = durationFromRuns(runs), albumId = albumId(node),
                artistRuns = artistRuns(runs), isVideo = isVideoRow(node), explicit = isExplicit(node),
            )
        }
        nav.obj("watchPlaylistEndpoint").str("playlistId")?.let { pid ->
            return BrowseItem("playlist", "VL$pid", title, subtitle, thumbnail, explicit = isExplicit(node))
        }
        val bid = nav.obj("browseEndpoint").str("browseId") ?: return null
        val (kind, id) = browseTarget(bid)
        return BrowseItem(kind, id, title, subtitle, thumbnail, artistRuns = artistRuns(runs), explicit = isExplicit(node))
    }

    private fun parseCarouselItem(node: JSONObject): BrowseItem? {
        node.obj("musicTwoRowItemRenderer")?.let { return parseTwoRowItem(it) }
        val song = node.obj("musicResponsiveListItemRenderer")?.let(::parseListItem)
            ?: node.obj("musicMultiRowListItemRenderer")?.let(::parseEpisodeItem)
            ?: return null
        return BrowseItem(
            kind = "song", id = song.videoId, title = song.title,
            subtitle = song.artists.ifEmpty { null }, thumbnail = song.thumbnail,
            duration = song.duration, albumId = song.albumId, artistRuns = song.artistRuns,
            playCount = song.playCount, isVideo = song.isVideo, explicit = song.explicit,
        )
    }

    private fun parseCarousel(shelf: JSONObject): Section? {
        val header = findAllObjects(shelf, "musicCarouselShelfBasicHeaderRenderer").firstOrNull()
        val title = runsText(header.obj("title")) ?: ""
        val items = shelf.arr("contents").objects().mapNotNull(::parseCarouselItem)
        if (items.isEmpty()) return null
        val more = header.obj("moreContentButton")?.let { findAllObjects(it, "browseEndpoint").firstOrNull() }
        val moreId = more.str("browseId")
        // Speed dial (formerly "Listen again") is the shelf YouTube heads with the account's own name
        // and avatar; the title list covers feeds where that header is missing.
        val personal = header?.has("strapline") == true && header.has("thumbnail")
        val kind = if (moreId == "FEmusic_listen_again" || title.trim().lowercase() in SPEED_DIAL_TITLES || personal) {
            "speed_dial"
        } else null
        return Section(title, items, moreId, more.str("params"), kind)
    }

    /** YouTube's wording for the shelf in the languages Limusic captured (home_shelves.rs), lowercased. */
    private val SPEED_DIAL_TITLES = setOf(
        "speed dial", "listen again", "noch mal anhören", "vuelve a escucharlo", "réécouter", "dengarkan lagi",
        "ascolta di nuovo", "もう一度聴く", "다시 듣기", "posłuchaj jeszcze raz", "ouvir de novo", "ascultă din nou",
        "послушать ещё раз", "மீண்டும் கேளுங்கள்", "yeniden dinleyin", "послухати ще раз", "nghe lại", "再听一遍", "再聽一次",
        "klausykitės dar kartą", "klausyti dar kartą",
    )

    // --- continuation tokens ------------------------------------------------------------------

    fun continuationToken(root: Any?): String? =
        findAllObjects(root, "continuationCommand").firstNotNullOfOrNull { it.str("token") }
            ?: findAllObjects(root, "nextContinuationData").firstNotNullOfOrNull { it.str("continuation") }

    private fun trackShelf(root: Any?): JSONObject? =
        findAllObjects(root, "musicPlaylistShelfRenderer").firstOrNull()
            ?: findAllObjects(root, "musicShelfRenderer").firstOrNull()

    private fun shelfContinuation(root: Any?) = trackShelf(root)?.let(::continuationToken)

    private fun playlistHeader(root: Any?): JSONObject? =
        listOf("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer")
            .firstNotNullOfOrNull { findAllObjects(root, it).firstOrNull() }

    private fun headerDescription(root: Any?, header: JSONObject?): String? =
        runsText(header.obj("description"))
            ?: findAllObjects(root, "musicDescriptionShelfRenderer").firstNotNullOfOrNull { runsText(it.obj("description")) }

    // --- pages --------------------------------------------------------------------------------

    fun parseSearch(root: JSONObject): List<SongItem> =
        findAllObjects(root, "musicResponsiveListItemRenderer").mapNotNull(::parseListItem)

    fun parseSearchAll(root: JSONObject): SearchResults {
        val r = SearchResults()
        val contents = findAllObjects(root, "sectionListRenderer").firstNotNullOfOrNull { it.arr("contents") }
            ?: return r
        for (node in contents.objects()) {
            val card = node.obj("musicCardShelfRenderer")
            if (card != null) {
                cardShelfMain(card)?.let(r.top::add)
                for (c in card.arr("contents").objects()) {
                    c.obj("musicResponsiveListItemRenderer")?.let(::listItemToBrowseItem)?.let(r.top::add)
                }
            } else {
                for (li in findAllObjects(node, "musicResponsiveListItemRenderer")) {
                    val bi = listItemToBrowseItem(li) ?: continue
                    when (bi.kind) {
                        "album" -> r.albums.add(bi)
                        "artist" -> r.artists.add(bi)
                        "playlist" -> r.playlists.add(bi)
                        else -> r.songs.add(bi)
                    }
                }
            }
        }
        return r
    }

    fun parseSearchCards(root: JSONObject): List<BrowseItem> =
        findAllObjects(root, "musicResponsiveListItemRenderer").mapNotNull(::listItemToBrowseItem)

    fun parseSearchSuggestions(root: JSONObject): SearchSuggestions {
        val queries = mutableListOf<String>()
        val items = mutableListOf<BrowseItem>()
        for (section in findAllObjects(root, "searchSuggestionsSectionRenderer")) {
            for (c in section.arr("contents").objects()) {
                c.obj("musicResponsiveListItemRenderer")?.let { li ->
                    listItemToBrowseItem(li)?.let(items::add)
                    return@let
                } ?: run {
                    val s = c.obj("historySuggestionRenderer") ?: c.obj("searchSuggestionRenderer") ?: return@run
                    (findFirstStr(s, "query") ?: runsText(s.obj("suggestion")))?.let(queries::add)
                }
            }
        }
        return SearchSuggestions(queries, items)
    }

    fun parseNext(root: JSONObject): NextResult {
        val rows = mutableListOf<JSONObject>()
        // Skip a wrapper's `counterpart` arm, or a signed-in radio lists every song twice.
        fun walk(v: Any?) {
            when (v) {
                is JSONObject -> {
                    val keys = v.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k == "counterpart") continue
                        val value = v.opt(k)
                        if (k == "playlistPanelVideoRenderer" && value is JSONObject) rows.add(value)
                        walk(value)
                    }
                }
                is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
            }
        }
        walk(root)
        val continuation = findAllObjects(root, "nextRadioContinuationData").firstNotNullOfOrNull { it.str("continuation") }
            ?: findAllObjects(root, "nextContinuationData").firstNotNullOfOrNull { it.str("continuation") }
            ?: findFirstStr(root, "continuation")
        val automix = findAllObjects(root, "automixPreviewVideoRenderer").firstNotNullOfOrNull { findFirstStr(it, "playlistId") }
        return NextResult(rows.mapNotNull(::parsePanelVideo), continuation, automix)
    }

    fun parseHome(root: JSONObject): HomePage {
        val chips = findAllObjects(root, "chipCloudChipRenderer").mapNotNull { c ->
            val title = runsText(c.obj("text")) ?: return@mapNotNull null
            val params = c.obj("navigationEndpoint").obj("browseEndpoint").str("params") ?: return@mapNotNull null
            HomeChip(title, params)
        }
        var sections = findAllObjects(root, "musicCarouselShelfRenderer").mapNotNull(::parseCarousel)
        // One Speed dial, at the top.
        val dial = sections.firstOrNull { it.kind == "speed_dial" }
        if (dial != null) sections = listOf(dial) + sections.filter { it !== dial }.map { if (it.kind == "speed_dial") it.copy(kind = null) else it }
        return HomePage(chips, sections, continuationToken(root))
    }

    fun parseMoods(root: JSONObject): List<MoodSection> = findAllObjects(root, "gridRenderer").mapNotNull { grid ->
        val title = findAllObjects(grid.obj("header"), "gridHeaderRenderer")
            .firstNotNullOfOrNull { runsText(it.obj("title")) } ?: return@mapNotNull null
        val items = findAllObjects(grid.arr("items"), "musicNavigationButtonRenderer").mapNotNull { b ->
            val params = findAllObjects(b.obj("clickCommand"), "browseEndpoint")
                .firstNotNullOfOrNull { it.str("params") } ?: return@mapNotNull null
            val argb = b.obj("solid")?.optLong("leftStripeColor", -1L) ?: -1L
            val color = if (argb >= 0) String.format("#%06x", argb and 0xffffff) else "#444444"
            Mood(runsText(b.obj("buttonText")) ?: return@mapNotNull null, params, color)
        }
        if (items.isEmpty()) null else MoodSection(title, items)
    }

    /** A grid of two-row cards, falling back to list rows (library artists, some "More" pages). */
    fun parseGrid(root: JSONObject): List<BrowseItem> {
        val cards = findAllObjects(root, "musicTwoRowItemRenderer").mapNotNull(::parseTwoRowItem)
        val items = cards.ifEmpty {
            findAllObjects(root, "musicResponsiveListItemRenderer").mapNotNull(::listItemToBrowseItem)
        }
        val seen = HashSet<String>()
        return items.filter { seen.add(it.id) }
    }

    private fun playlistRows(root: Any?, show: String?): List<SongItem> {
        val tracks = findAllShallow(root, "musicResponsiveListItemRenderer").mapNotNull(::parseListItem)
        val episodes = findAllShallow(root, "musicMultiRowListItemRenderer").mapNotNull(::parseEpisodeItem)
            .map { if (it.artists.isEmpty()) it.copy(artists = show ?: "") else it }
        return tracks + episodes
    }

    fun parsePlaylist(root: JSONObject): PlaylistPage {
        val header = playlistHeader(root)
        val title = runsText(header.obj("title"))
        val subtitle = runsText(header.obj("secondSubtitle")) ?: runsText(header.obj("subtitle"))
        val cover = lastThumbnail(header.obj("thumbnail"))
        val items = playlistRows(root, title).map { if (it.thumbnail == null) it.copy(thumbnail = cover) else it }
        return PlaylistPage(
            title = title,
            subtitle = subtitle,
            thumbnail = header?.let(::lastThumbnail),
            description = headerDescription(root, header),
            items = items,
            continuation = shelfContinuation(root),
            // Your own playlists get the editable header; rows' remove actions say the same.
            editable = findAllObjects(root, "musicEditablePlaylistDetailHeaderRenderer").isNotEmpty() ||
                items.any { it.removable },
        )
    }

    fun parsePlaylistContinuation(root: JSONObject): PlaylistContinuation =
        PlaylistContinuation(playlistRows(root, null), shelfContinuation(root) ?: continuationToken(root))

    fun parseAlbum(root: JSONObject, browseId: String): AlbumPage {
        val header = playlistHeader(root)
        val title = runsText(header.obj("title"))
        val strapline = header.obj("straplineTextOne")
        val artist = runsText(strapline)
        val strapRuns = strapline.arr("runs")?.objects()
        val artistId = strapRuns?.let(::firstArtistId)
        val runs = artistRuns(strapRuns)
        val thumbnail = lastThumbnail(header.obj("thumbnail"))
        val items = findAllObjects(root, "musicResponsiveListItemRenderer").mapNotNull(::parseListItem).map {
            var s = it
            if (s.thumbnail == null) s = s.copy(thumbnail = thumbnail)
            if (s.artists.isEmpty()) s = s.copy(artists = artist ?: "", artistId = s.artistId ?: artistId, artistRuns = runs)
            s.copy(album = title ?: s.album, albumId = s.albumId ?: browseId)
        }
        val playlistId = findAllObjects(root, "musicResponsiveListItemRenderer").firstNotNullOfOrNull { row ->
            findAll(row, "playlistId").filterIsInstance<String>().firstOrNull { it.startsWith("OLAK5uy_") }
        } ?: header?.let { h ->
            findAllObjects(h, "toggleButtonRenderer").firstOrNull { findAll(it, "likeEndpoint").isNotEmpty() }
                ?.let { findFirstStr(it, "playlistId") }
        }
        val sections = findAllObjects(root, "musicCarouselShelfRenderer").mapNotNull(::parseCarousel)
            .map { s -> s.copy(items = s.items.filter { it.id != browseId }) }
            .filter { it.items.isNotEmpty() }
        return AlbumPage(
            title = title, artist = artist, artistId = artistId, artistRuns = runs,
            subtitle = runsText(header.obj("subtitle")),
            secondSubtitle = runsText(header.obj("secondSubtitle")),
            description = headerDescription(root, header),
            thumbnail = thumbnail, items = items, explicit = header != null && isExplicit(header),
            playlistId = playlistId, sections = sections,
        )
    }

    fun parseArtist(root: JSONObject): ArtistPage {
        val header = findAllObjects(root, "musicImmersiveHeaderRenderer").firstOrNull()
            ?: findAllObjects(root, "musicHeaderRenderer").firstOrNull()
            ?: findAllObjects(root, "musicVisualHeaderRenderer").firstOrNull()
        val sub = header?.let { findAllObjects(it, "subscribeButtonRenderer").firstOrNull() }
        var topSongs = emptyList<SongItem>()
        var topSongsId: String? = null
        val sections = mutableListOf<Section>()
        val contents = findAllObjects(root, "sectionListRenderer").firstNotNullOfOrNull { it.arr("contents") }
        for (node in contents.objects()) {
            val shelf = node.obj("musicShelfRenderer")
            if (shelf != null) {
                if (topSongs.isEmpty()) {
                    topSongs = findAllObjects(shelf, "musicResponsiveListItemRenderer").mapNotNull(::parseListItem)
                    topSongsId = findAll(shelf.obj("bottomEndpoint") ?: shelf, "browseId")
                        .filterIsInstance<String>().firstOrNull { it.startsWith("VL") }
                }
            } else node.obj("musicCarouselShelfRenderer")?.let(::parseCarousel)?.let(sections::add)
        }
        return ArtistPage(
            name = runsText(header.obj("title")),
            thumbnail = lastThumbnail(header.obj("thumbnail")) ?: header?.let(::lastThumbnail),
            avatar = lastThumbnail(header.obj("foregroundThumbnail")),
            description = runsText(header.obj("description")),
            subscribers = textOrRuns(sub.obj("longSubscriberCountText")) ?: textOrRuns(sub.obj("subscriberCountText")),
            monthlyListeners = textOrRuns(header.obj("monthlyListenerCount")),
            radioPlaylistId = header?.let { h ->
                findAll(h, "playlistId").filterIsInstance<String>().firstOrNull { it.startsWith("RD") }
            },
            topSongs = topSongs.filter { !it.isVideo },
            topSongsId = topSongsId,
            sections = sections,
        )
    }
}
