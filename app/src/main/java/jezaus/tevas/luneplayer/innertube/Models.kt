/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.innertube

import org.json.JSONArray
import org.json.JSONObject

/** One run of an artist line, with the channel id when it links one. */
data class ArtistRun(val text: String, val id: String?) {
    fun toJson(): JSONObject = JSONObject().put("text", text).apply { if (id != null) put("id", id) }

    companion object {
        fun fromJson(o: JSONObject) = ArtistRun(o.optString("text"), o.str("id"))
    }
}

/** A playable track row. Limusic's `SongItem`, trimmed to what an anonymous player uses. */
data class SongItem(
    val videoId: String,
    val title: String,
    val artists: String = "",
    val artistId: String? = null,
    val artistRuns: List<ArtistRun> = emptyList(),
    val album: String? = null,
    val albumId: String? = null,
    val duration: String? = null,
    val thumbnail: String? = null,
    val playCount: String? = null,
    val isVideo: Boolean = false,
    val explicit: Boolean = false,
    /** Added by autoplay/radio rather than by a person. */
    val autoplay: Boolean = false,
    /** The row's id *within* the playlist it came from (`playlistSetVideoId`): what removing it takes. */
    val setVideoId: String? = null,
    /** The row's menu offers "Remove from playlist": the signed-in account may edit that playlist. */
    val removable: Boolean = false,
    /** The account's rating, from the row's menu: LIKE, DISLIKE or INDIFFERENT (null: not said). */
    val likeStatus: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("videoId", videoId)
        put("title", title)
        put("artists", artists)
        artistId?.let { put("artistId", it) }
        if (artistRuns.isNotEmpty()) put("artistRuns", JSONArray(artistRuns.map { it.toJson() }))
        album?.let { put("album", it) }
        albumId?.let { put("albumId", it) }
        duration?.let { put("duration", it) }
        thumbnail?.let { put("thumbnail", it) }
        playCount?.let { put("playCount", it) }
        put("isVideo", isVideo)
        put("explicit", explicit)
        if (autoplay) put("autoplay", true)
        setVideoId?.let { put("setVideoId", it) }
        if (removable) put("removable", true)
        likeStatus?.let { put("likeStatus", it) }
    }

    companion object {
        fun fromJson(o: JSONObject) = SongItem(
            videoId = o.getString("videoId"),
            title = o.optString("title"),
            artists = o.optString("artists"),
            artistId = o.str("artistId"),
            artistRuns = o.optJSONArray("artistRuns").objects().map(ArtistRun::fromJson),
            album = o.str("album"),
            albumId = o.str("albumId"),
            duration = o.str("duration"),
            thumbnail = o.str("thumbnail"),
            playCount = o.str("playCount"),
            isVideo = o.optBoolean("isVideo"),
            explicit = o.optBoolean("explicit"),
            autoplay = o.optBoolean("autoplay"),
            setVideoId = o.str("setVideoId"),
            removable = o.optBoolean("removable"),
            likeStatus = o.str("likeStatus"),
        )
    }
}

/** A card: `song` plays [id] (a videoId); `album`/`artist`/`playlist` navigate to [id] (a browseId). */
data class BrowseItem(
    val kind: String,
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val thumbnail: String? = null,
    val duration: String? = null,
    val albumId: String? = null,
    val artistRuns: List<ArtistRun> = emptyList(),
    val playCount: String? = null,
    val isVideo: Boolean = false,
    val explicit: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("kind", kind)
        put("id", id)
        put("title", title)
        subtitle?.let { put("subtitle", it) }
        thumbnail?.let { put("thumbnail", it) }
        duration?.let { put("duration", it) }
        albumId?.let { put("albumId", it) }
        if (artistRuns.isNotEmpty()) put("artistRuns", JSONArray(artistRuns.map { it.toJson() }))
        playCount?.let { put("playCount", it) }
        put("isVideo", isVideo)
        put("explicit", explicit)
    }
}

data class Section(
    val title: String,
    val items: List<BrowseItem>,
    val moreBrowseId: String? = null,
    val moreParams: String? = null,
    /** A home shelf the UI treats specially: `speed_dial` (the signed-in "Speed dial" / "Listen again"). */
    val kind: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        kind?.let { put("kind", it) }
        put("items", JSONArray(items.map { it.toJson() }))
        moreBrowseId?.let { put("moreBrowseId", it) }
        moreParams?.let { put("moreParams", it) }
    }
}

data class HomeChip(val title: String, val params: String)

data class HomePage(val chips: List<HomeChip>, val sections: List<Section>, val continuation: String?) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("chips", JSONArray(chips.map { JSONObject().put("title", it.title).put("params", it.params) }))
        put("sections", JSONArray(sections.map { it.toJson() }))
        continuation?.let { put("continuation", it) }
    }
}

data class AlbumPage(
    val title: String?,
    val artist: String?,
    val artistId: String?,
    val artistRuns: List<ArtistRun>,
    val subtitle: String?,
    val secondSubtitle: String?,
    val description: String?,
    val thumbnail: String?,
    val items: List<SongItem>,
    val explicit: Boolean,
    val playlistId: String?,
    val sections: List<Section>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        title?.let { put("title", it) }
        artist?.let { put("artist", it) }
        artistId?.let { put("artistId", it) }
        put("artistRuns", JSONArray(artistRuns.map { it.toJson() }))
        subtitle?.let { put("subtitle", it) }
        secondSubtitle?.let { put("secondSubtitle", it) }
        description?.let { put("description", it) }
        thumbnail?.let { put("thumbnail", it) }
        put("items", JSONArray(items.map { it.toJson() }))
        put("explicit", explicit)
        playlistId?.let { put("playlistId", it) }
        put("sections", JSONArray(sections.map { it.toJson() }))
    }
}

data class ArtistPage(
    val name: String?,
    val thumbnail: String?,
    val avatar: String?,
    val description: String?,
    val subscribers: String?,
    val monthlyListeners: String?,
    val radioPlaylistId: String?,
    val topSongs: List<SongItem>,
    val topSongsId: String?,
    val sections: List<Section>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        name?.let { put("name", it) }
        thumbnail?.let { put("thumbnail", it) }
        avatar?.let { put("avatar", it) }
        description?.let { put("description", it) }
        subscribers?.let { put("subscribers", it) }
        monthlyListeners?.let { put("monthlyListeners", it) }
        radioPlaylistId?.let { put("radioPlaylistId", it) }
        put("topSongs", JSONArray(topSongs.map { it.toJson() }))
        topSongsId?.let { put("topSongsId", it) }
        put("sections", JSONArray(sections.map { it.toJson() }))
    }
}

data class PlaylistPage(
    val title: String?,
    val subtitle: String?,
    val thumbnail: String?,
    val description: String?,
    val items: List<SongItem>,
    val continuation: String?,
    /** The signed-in account owns it: songs can be removed and the playlist deleted. */
    val editable: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        title?.let { put("title", it) }
        subtitle?.let { put("subtitle", it) }
        thumbnail?.let { put("thumbnail", it) }
        description?.let { put("description", it) }
        put("items", JSONArray(items.map { it.toJson() }))
        continuation?.let { put("continuation", it) }
        if (editable) put("editable", true)
    }
}

data class PlaylistContinuation(val items: List<SongItem>, val continuation: String?) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("items", JSONArray(items.map { it.toJson() }))
        continuation?.let { put("continuation", it) }
    }
}

data class SearchResults(
    val top: MutableList<BrowseItem> = mutableListOf(),
    val songs: MutableList<BrowseItem> = mutableListOf(),
    val albums: MutableList<BrowseItem> = mutableListOf(),
    val artists: MutableList<BrowseItem> = mutableListOf(),
    val playlists: MutableList<BrowseItem> = mutableListOf(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("top", JSONArray(top.map { it.toJson() }))
        put("songs", JSONArray(songs.map { it.toJson() }))
        put("albums", JSONArray(albums.map { it.toJson() }))
        put("artists", JSONArray(artists.map { it.toJson() }))
        put("playlists", JSONArray(playlists.map { it.toJson() }))
    }
}

data class SearchSuggestions(val queries: List<String>, val items: List<BrowseItem>) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("queries", JSONArray(queries))
        put("items", JSONArray(items.map { it.toJson() }))
    }
}

data class Mood(val title: String, val params: String, val color: String)

data class MoodSection(val title: String, val items: List<Mood>) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("items", JSONArray(items.map {
            JSONObject().put("title", it.title).put("params", it.params).put("color", it.color)
        }))
    }
}

data class NextResult(
    val items: List<SongItem>,
    val continuation: String?,
    val automixPlaylistId: String?,
)
