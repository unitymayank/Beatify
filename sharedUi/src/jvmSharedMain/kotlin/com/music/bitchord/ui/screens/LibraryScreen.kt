package com.music.bitchord.ui.screens

import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.LibrarySort
import com.music.bitchord.ui.AppUi
import com.music.bitchord.ui.components.LIBRARY_GRID_SPACING
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.ShelfRow
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.libraryGrid
import com.music.bitchord.ui.components.librarySkeleton
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.design.BDT
import com.music.bitchord.ui.design.Eyebrow
import com.music.bitchord.ui.design.MonoLabel
import com.music.bitchord.ui.design.RoundIconButton
import com.music.bitchord.ui.icons.BitChordIcons

/**
 * The signed-in library: the saved collections, as shelves of cards.
 *
 * Deliberately only the collections. This page used to end with two runs of
 * track rows — "Liked Music" and "Songs" — which are two overlapping answers
 * to the same question and read as one list that couldn't make up its mind: a
 * track that stopped being liked didn't leave the page, it moved down it, into
 * a section most people had taken for more of the same. Liked Music is a
 * playlist, and it is reached the way every other playlist here is, by opening
 * its card.
 *
 * The liked list is still fetched — it is what the rest of the app reads a
 * track's rating off (see MainViewModel's `likeStatuses`); it just isn't a
 * second place to browse it.
 *
 * The layout follows the Library design mockup: an eyebrowed LIBRARY header
 * with the history button, a single Replay hero card, the plain SOURCES list,
 * then glass-card shelves, with Subscriptions and Podcasts folded into one
 * pair of summary tiles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    signedIn: Boolean,
    state: UiState<LibraryPage>,
    listState: LazyListState,
    onShelfItemClick: (ShelfItem) -> Unit,
    onShelfItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    /**
     * A shelf's "Show all" — every shelf's row here stops at five cards (see
     * [LibraryGridShelf]), so this is the only way to reach whatever didn't
     * fit.
     */
    onShowAll: (HomeShelf) -> Unit,
    /**
     * The way in to Replay at the head of the page — the hero card, its
     * placeholder while the history is read, or nothing at all.
     */
    replay: @Composable () -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /**
     * The device's folders — downloads, local files, the remote libraries this
     * build supports — drawn as the SOURCES list under the Replay card. Built
     * by the app, since which of those exist is the platform's business.
     */
    links: List<LibraryLink>,
    /**
     * The "On device" shelf under that list: the releases kept on this device
     * whole. Left off the page entirely while there are none.
     */
    deviceItems: List<ShelfItem>,
    /** The big "Library" heading; the desktop's pages carry none. */
    showTitle: Boolean = true,
    /** The eyebrow above the title — "V1.46.0 · COLLECTION"; blank hides it. */
    headerEyebrow: String = "",
    /** Opens the listening history; null leaves the header button off. */
    onHistory: (() -> Unit)? = null,
    /** The history button's content description. */
    historyLabel: String = "",
) {
    val pinnedPlaylists by AppUi.host.pinnedPlaylists.collectAsStateWithLifecycle()
    val onDevice = stringResource(Res.string.on_device)
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            if (showTitle) {
                item(key = "header") {
                    LibraryHeader(
                        eyebrow = headerEyebrow,
                        historyLabel = historyLabel,
                        onHistory = onHistory,
                    )
                }
            }
            item(key = "replay") { replay() }
            if (links.isNotEmpty()) {
                item(key = "links") { LibraryLinkList(links = links, onClick = onShelfItemClick) }
            }
            if (deviceItems.isNotEmpty()) {
                item(key = "shelf:$onDevice") {
                    val onDeviceShelf = HomeShelf(title = onDevice, items = deviceItems)
                    LibraryGridShelf(
                        shelf = onDeviceShelf,
                        onItemClick = onShelfItemClick,
                        onItemLongPress = onShelfItemLongPress,
                        onShowAll = { onShowAll(onDeviceShelf) },
                        downloadedBadges = true,
                    )
                }
            }
            if (!signedIn) {
                item(key = "shelf:$PLAYLISTS") {
                    val emptyPlaylists = HomeShelf(PLAYLISTS, emptyList())
                    PlaylistShelf(
                        shelf = emptyPlaylists,
                        onItemClick = onShelfItemClick,
                        onItemLongPress = onShelfItemLongPress,
                        onNewPlaylist = onNewPlaylist,
                        onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                        onShowAll = { onShowAll(emptyPlaylists) },
                    )
                }
                item {
                    MessageState(
                        message = stringResource(Res.string.library_sign_in_description),
                        actionLabel = stringResource(Res.string.sign_in),
                        onAction = onSignIn,
                    )
                }
                return@LazyColumn
            }
            when (state) {
                is UiState.Loading -> librarySkeleton()
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    // A fresh account has no Playlists shelf at all, and that
                    // is exactly the account most in need of the button that
                    // makes one — so the row is drawn either way, empty but
                    // for the tile that creates the first playlist.
                    val shelves = state.data.shelves
                    if (shelves.none { it.title == PLAYLISTS }) {
                        item(key = "shelf:$PLAYLISTS") {
                            val emptyPlaylists = HomeShelf(PLAYLISTS, emptyList())
                            PlaylistShelf(
                                shelf = emptyPlaylists,
                                onItemClick = onShelfItemClick,
                                onItemLongPress = onShelfItemLongPress,
                                onNewPlaylist = onNewPlaylist,
                                onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                                onShowAll = { onShowAll(emptyPlaylists) },
                            )
                        }
                    }
                    shelves.forEach { shelf ->
                        when (shelf.title) {
                            PLAYLISTS -> item(key = "shelf:${shelf.title}") {
                                val pinnedFirst = shelf.pinnedFirst(pinnedPlaylists)
                                PlaylistShelf(
                                    shelf = pinnedFirst,
                                    onItemClick = onShelfItemClick,
                                    onItemLongPress = onShelfItemLongPress,
                                    onNewPlaylist = onNewPlaylist,
                                    onImportSpotifyPlaylist = onImportSpotifyPlaylist,
                                    onShowAll = { onShowAll(pinnedFirst) },
                                    pinnedPlaylists = pinnedPlaylists,
                                )
                            }
                            ARTISTS -> item(key = "shelf:${shelf.title}") {
                                LibraryArtistShelf(
                                    shelf = shelf,
                                    onItemClick = onShelfItemClick,
                                    onShowAll = { onShowAll(shelf) },
                                )
                            }
                            // Drawn together below, as the pair of summary
                            // tiles the mockup calls CHANNELS & PODCASTS.
                            SUBSCRIPTIONS, PODCASTS -> Unit
                            else -> item(key = "shelf:${shelf.title}") {
                                LibraryGridShelf(
                                    shelf = shelf,
                                    onItemClick = onShelfItemClick,
                                    onItemLongPress = onShelfItemLongPress,
                                    onShowAll = { onShowAll(shelf) },
                                )
                            }
                        }
                    }
                    val subscriptions = shelves.firstOrNull { it.title == SUBSCRIPTIONS }
                    val podcasts = shelves.firstOrNull { it.title == PODCASTS }
                    if (subscriptions != null || podcasts != null) {
                        item(key = "shelf:channels") {
                            ChannelsPodcastsRow(
                                subscriptions = subscriptions,
                                podcasts = podcasts,
                                onShowAll = onShowAll,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The page header: the eyebrow and the big title on the left, the history
 * button — a glass circle, as the mockup draws it — on the right.
 */
@Composable
private fun LibraryHeader(
    eyebrow: String,
    historyLabel: String,
    onHistory: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .padding(top = 8.dp, bottom = 16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            if (eyebrow.isNotBlank()) {
                Eyebrow(eyebrow)
                Spacer(Modifier.height(4.dp))
            }
            Text(
                text = stringResource(Res.string.library).uppercase(),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    letterSpacing = (-0.75).sp,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        if (onHistory != null) {
            RoundIconButton(
                icon = Icons.Rounded.History,
                desc = historyLabel,
                onClick = onHistory,
                size = 48.dp,
                container = BDT.Card,
            )
        }
    }
}

/**
 * One of the Library's folder rows: the page [item] opens, behind [icon].
 *
 * [logo], when set, is drawn in place of [icon] — a service's own mark.
 * [badge] is a short status (the mockup's "LINKED" on Spotify) shown before
 * the chevron; [accent] tints the glyph signal red, again as the mockup marks
 * the Spotify row.
 */
data class LibraryLink(
    val item: ShelfItem,
    val icon: ImageVector,
    val logo: DrawableResource? = null,
    val badge: String? = null,
    val accent: Boolean = false,
)

/**
 * The folders as a plain list under a SOURCES heading — icon, name, chevron,
 * hairlines between — the way a music app's library has always opened, rather
 * than as cards that all look alike because none of them has artwork.
 */
@Composable
private fun LibraryLinkList(links: List<LibraryLink>, onClick: (ShelfItem) -> Unit) {
    Column(Modifier.padding(top = 4.dp, bottom = 24.dp)) {
        MonoLabel(
            text = stringResource(Res.string.sources),
            color = BDT.Muted,
            size = 12,
            modifier = Modifier.padding(horizontal = PAGE_GUTTER).padding(bottom = 8.dp),
        )
        links.forEachIndexed { index, link ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { onClick(link.item) }
                    .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
            ) {
                if (link.logo != null) {
                    // A mark, not a glyph: white on dark, black on light, with
                    // its cut-outs left clear.
                    Icon(
                        painter = painterResource(link.logo),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(LINK_ICON_SIZE),
                    )
                } else {
                    Icon(
                        imageVector = link.icon,
                        contentDescription = null,
                        tint = if (link.accent) BDT.Red else BDT.Muted,
                        modifier = Modifier.size(LINK_ICON_SIZE),
                    )
                }
                Spacer(Modifier.width(LINK_ICON_GAP))
                Text(
                    text = link.item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (link.badge != null) {
                    MonoLabel(text = link.badge, color = BDT.Muted)
                    Spacer(Modifier.width(8.dp))
                }
                Icon(
                    imageVector = BitChordIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f),
                    modifier = Modifier.size(20.dp),
                )
            }
            if (index < links.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = PAGE_GUTTER + LINK_ICON_SIZE + LINK_ICON_GAP),
                    thickness = 0.5.dp,
                    color = BDT.Border,
                )
            }
        }
    }
}

private val LINK_ICON_SIZE = 24.dp
private val LINK_ICON_GAP = 16.dp

/** The mockup's shelf heading: a mono uppercase label, SHOW ALL on the right. */
@Composable
private fun LibrarySectionHeader(title: String, onShowAll: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER)
            .padding(bottom = 12.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoLabel(
            text = localizeShelfTitle(title),
            color = BDT.Muted,
            size = 12,
            modifier = Modifier.weight(1f),
        )
        if (onShowAll != null) {
            MonoLabel(
                text = stringResource(Res.string.show_all),
                color = BDT.Text,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

/** A Library shelf card is this wide — the mockup's w-36. */
private val LIBRARY_CARD_WIDTH = 144.dp

/** The small round marker overlaid on a cover: a pin, a download tick. */
@Composable
private fun CoverBadge(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.85f))
            .border(BorderStroke(1.dp, BDT.Border), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
    }
}

/** The New playlist tile's dashed square; nothing in [Modifier.border] dashes. */
private fun Modifier.dashedBorder(color: Color, cornerRadius: Dp): Modifier = drawBehind {
    drawRoundRect(
        color = color,
        style = Stroke(
            width = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
        ),
        cornerRadius = CornerRadius(cornerRadius.toPx()),
    )
}

/**
 * The mockup's Library card: a 20dp glass container holding an 8dp cover,
 * with the pin and download markers overlaid on the cover rather than inline
 * in the title row. Liked Music's cover is the filled red heart tile the
 * mockup draws, whatever thumbnail YouTube sends for it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGlassCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier.width(LIBRARY_CARD_WIDTH),
    isPinned: Boolean = false,
    downloadedBadge: Boolean = false,
) {
    val shape = RoundedCornerShape(BDT.R20)
    Column(
        modifier = modifier
            .clip(shape)
            .background(BDT.Card)
            .border(BorderStroke(1.dp, BDT.Border), shape)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(8.dp),
    ) {
        val coverShape = RoundedCornerShape(BDT.R8)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(coverShape)
                .border(BorderStroke(1.dp, BDT.Border), coverShape)
                .background(BDT.High),
        ) {
            when {
                item.browseId == "VLLM" || item.browseId == "LM" -> Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = BDT.Red,
                    modifier = Modifier.align(Alignment.Center).size(36.dp),
                )
                item.thumbnailUrl != null -> AsyncImage(
                    model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = BDT.Muted,
                    modifier = Modifier.align(Alignment.Center).size(32.dp),
                )
            }
            if (isPinned) {
                CoverBadge(
                    icon = Icons.Rounded.PushPin,
                    tint = BDT.Red,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
            if (downloadedBadge) {
                CoverBadge(
                    icon = Icons.Rounded.DownloadDone,
                    tint = BDT.Text,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val displaySubtitle = localizeCardSubtitle(item.subtitle)
        if (displaySubtitle.isNotBlank()) {
            MonoLabel(text = displaySubtitle, color = BDT.Muted)
        }
    }
}

/**
 * One of the two tiles the Playlists row is bookended with: New playlist, and
 * Import Spotify when this build has somewhere to import to. [dashedCover] is
 * the not-a-thing-yet square; [redIcon] is the mockup's signal-red glyph.
 */
@Composable
private fun LibraryCreationTile(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(LIBRARY_CARD_WIDTH),
    dashedCover: Boolean = false,
    redIcon: Boolean = false,
) {
    val shape = RoundedCornerShape(BDT.R20)
    Column(
        modifier = modifier
            .clip(shape)
            .background(BDT.Card)
            .border(BorderStroke(1.dp, BDT.Border), shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        val coverShape = RoundedCornerShape(BDT.R8)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(coverShape)
                .background(BDT.Surface)
                .then(
                    if (dashedCover) Modifier.dashedBorder(MaterialTheme.colorScheme.outline, BDT.R8)
                    else Modifier.border(BorderStroke(1.dp, BDT.Border), coverShape)
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (redIcon) BDT.Red else BDT.Text,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MonoLabel(text = subtitle, color = BDT.Muted)
    }
}

/**
 * The Artists shelf: circular portraits with the name centered underneath, as
 * the mockup draws them. Holding an artist does nothing — there is no menu
 * for one (see `onBrowseLongPress`), so these cards take no long-press.
 */
@Composable
private fun LibraryArtistShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onShowAll: () -> Unit,
) {
    val visibleItems = shelf.items.take(LIBRARY_ROW_MAX_ITEMS)
    val cardKeys = remember(visibleItems) { shelfCardKeys(visibleItems) }
    Column(Modifier.padding(bottom = 24.dp)) {
        LibrarySectionHeader(
            title = shelf.title,
            onShowAll = onShowAll.takeIf { shelf.items.size > LIBRARY_ROW_MAX_ITEMS },
        )
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            flingBehavior = ScrollableDefaults.flingBehavior(),
        ) {
            items(visibleItems.size, key = { cardKeys[it] }) { index ->
                val item = visibleItems[index]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(96.dp)
                        .clip(RoundedCornerShape(BDT.R12))
                        .clickable { onItemClick(item) },
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .border(BorderStroke(1.dp, BDT.Border), CircleShape)
                            .background(BDT.High),
                    ) {
                        if (item.thumbnailUrl != null) {
                            AsyncImage(
                                model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = BDT.Muted,
                                modifier = Modifier.align(Alignment.Center).size(32.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Subscriptions and Podcasts as the mockup's pair of summary tiles: a title,
 * the count of what's behind it, a chevron. The tiles open the same grid a
 * shelf's Show all would; the counts are the shelves' real sizes.
 */
@Composable
private fun ChannelsPodcastsRow(
    subscriptions: HomeShelf?,
    podcasts: HomeShelf?,
    onShowAll: (HomeShelf) -> Unit,
) {
    Column(Modifier.padding(bottom = 24.dp)) {
        MonoLabel(
            text = stringResource(Res.string.channels_and_podcasts),
            color = BDT.Muted,
            size = 12,
            modifier = Modifier.padding(horizontal = PAGE_GUTTER).padding(bottom = 12.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
        ) {
            if (subscriptions != null) {
                ChannelSummaryTile(
                    shelf = subscriptions,
                    count = stringResource(Res.string.channels_count, subscriptions.items.size),
                    onClick = { onShowAll(subscriptions) },
                    modifier = Modifier.weight(1f),
                )
            }
            if (podcasts != null) {
                ChannelSummaryTile(
                    shelf = podcasts,
                    count = stringResource(Res.string.shows_count, podcasts.items.size),
                    onClick = { onShowAll(podcasts) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ChannelSummaryTile(
    shelf: HomeShelf,
    count: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(BDT.R20)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(BDT.Card)
            .border(BorderStroke(1.dp, BDT.Border), shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = localizeShelfTitle(shelf.title),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MonoLabel(text = count, color = BDT.Muted)
        }
        Icon(
            imageVector = BitChordIcons.ChevronRight,
            contentDescription = null,
            tint = BDT.Muted,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * The one shelf on this page that can be written to: it leads with the tile
 * that creates a playlist, and holding a card gets rename and delete on top of
 * the queue actions every other shelf's menu offers.
 */
@Composable
private fun PlaylistShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onNewPlaylist: () -> Unit,
    onImportSpotifyPlaylist: (() -> Unit)? = null,
    onShowAll: () -> Unit,
    pinnedPlaylists: List<String> = emptyList(),
) {
    val creationCards: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING)) {
            LibraryCreationTile(
                icon = Icons.Rounded.Add,
                label = stringResource(Res.string.new_playlist),
                subtitle = stringResource(Res.string.yt_music),
                onClick = onNewPlaylist,
                dashedCover = true,
            )
            if (onImportSpotifyPlaylist != null) {
                LibraryCreationTile(
                    icon = Icons.Rounded.SyncAlt,
                    label = stringResource(Res.string.import_spotify),
                    subtitle = stringResource(Res.string.sync_lists),
                    onClick = onImportSpotifyPlaylist,
                    redIcon = true,
                )
            }
        }
    }

    val hasPlaylists = shelf.items.isNotEmpty()

    LibraryGridShelf(
        shelf = shelf,
        onItemClick = onItemClick,
        onItemLongPress = onItemLongPress,
        onShowAll = onShowAll,
        pinnedPlaylists = pinnedPlaylists,
        leadingCard = if (!hasPlaylists) creationCards else null,
        trailingCard = if (hasPlaylists) creationCards else null,
    )
}

/** A Library shelf's preview row never swipes past this many cards. */
private const val LIBRARY_ROW_MAX_ITEMS = 5

/**
 * A Library shelf: a sideways-scrolling row of glass cards stopped at
 * [LIBRARY_ROW_MAX_ITEMS] rather than left to run the shelf's whole length —
 * with a "Show all" beside the title whenever there's more than that, opening
 * the rest as a vertically-scrolling grid instead. See [LibraryGridPage].
 *
 * [leadingCard], if given, occupies the first slot and counts against that
 * cap — see [PlaylistShelf]. [downloadedBadges] marks every card with the
 * download tick, for the On device shelf whose cards all are.
 */
@Composable
internal fun LibraryGridShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    onShowAll: () -> Unit,
    leadingCard: (@Composable () -> Unit)? = null,
    trailingCard: (@Composable () -> Unit)? = null,
    pinnedPlaylists: List<String> = emptyList(),
    downloadedBadges: Boolean = false,
) {
    val extraCount = (if (leadingCard != null) 1 else 0) + (if (trailingCard != null) 1 else 0)
    val visibleItems = shelf.items.take((LIBRARY_ROW_MAX_ITEMS - extraCount).coerceAtLeast(0))
    val cardKeys = remember(visibleItems) { shelfCardKeys(visibleItems) }
    Column(Modifier.padding(bottom = 24.dp)) {
        LibrarySectionHeader(
            title = shelf.title,
            onShowAll = onShowAll.takeIf { shelf.items.size + extraCount > LIBRARY_ROW_MAX_ITEMS },
        )
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            flingBehavior = ScrollableDefaults.flingBehavior(),
        ) {
            leadingCard?.let { card -> item(key = "leading") { card() } }
            items(visibleItems.size, key = { cardKeys[it] }) { index ->
                val item = visibleItems[index]
                LibraryGlassCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    isPinned = item.browseId != null && item.browseId in pinnedPlaylists,
                    downloadedBadge = downloadedBadges,
                )
            }
            trailingCard?.let { card -> item(key = "trailing") { card() } }
        }
    }
}

/**
 * One key per card in a shelf row, unique however the cards repeat. A lazy row
 * throws on a key it has seen twice, and two cards can share a browse id (a
 * shelf that lists one twice) or, with none, a title. Prefixed so no card's
 * key can be the row's "leading" or "trailing" card's.
 */
internal fun shelfCardKeys(items: List<ShelfItem>): List<String> {
    val seen = HashMap<String, Int>()
    return items.map { item ->
        val base = "card:" + (item.browseId ?: item.videoId ?: item.title)
        val count = (seen[base] ?: 0) + 1
        seen[base] = count
        if (count == 1) base else "$base#$count"
    }
}

/**
 * Everything a Library shelf's "Show all" opens onto — the same cards, at the
 * same [libraryGrid] width, run down the screen instead of stopping at one row.
 */
@Composable
fun LibraryGridPage(
    shelf: HomeShelf,
    gridState: LazyGridState,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: (ShelfItem) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onNewPlaylist: (() -> Unit)? = null,
) {
    // Re-read live rather than trusting [shelf] to already be sorted: this page
    // is opened from a snapshot (see `AppRoute.LibraryShowAll`), and a
    // pin toggled from this page's own long-press menu must move the card
    // immediately rather than waiting for the row underneath to be revisited.
    val pinnedPlaylists by AppUi.host.pinnedPlaylists.collectAsStateWithLifecycle()
    val librarySort by AppUi.host.librarySort.collectAsStateWithLifecycle()
    // Pinning wins over the default order, but an explicit sort is a stronger,
    // more deliberate signal than a pin and is left to reorder the whole grid,
    // pinned cards included.
    val sortedShelf = shelf.pinnedFirst(pinnedPlaylists).sortedForLibrary(librarySort)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
        ) {
            if (onNewPlaylist != null) {
                item(key = "leading") {
                    NewShelfCard(
                        icon = BitChordIcons.Plus,
                        label = stringResource(Res.string.new_playlist),
                        subtitle = stringResource(Res.string.saved_to_youtube_music),
                        onClick = onNewPlaylist,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            items(sortedShelf.items, key = { it.browseId ?: it.title }) { item ->
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) },
                    modifier = Modifier.fillMaxWidth(),
                    isPinned = item.browseId != null && item.browseId in pinnedPlaylists,
                )
            }
        }
    }
}

/**
 * Moves whichever of this shelf's cards are in [pinned] to the front, in the
 * order they were pinned, leaving everything else in its existing order behind
 * them.
 *
 * A no-op on any shelf that isn't Playlists: [pinned] only ever holds playlist
 * browse ids, so an album or artist shelf never has a card that matches.
 */
private fun HomeShelf.pinnedFirst(pinned: List<String>): HomeShelf {
    if (pinned.isEmpty()) return this
    val byId = items.filter { it.browseId != null }.associateBy { it.browseId }
    val pinnedItems = pinned.mapNotNull { byId[it] }
    if (pinnedItems.isEmpty()) return this
    val pinnedSet = pinnedItems.toSet()
    return copy(items = pinnedItems + items.filter { it !in pinnedSet })
}

/**
 * A card's title is all a Library shelf carries, so [LibrarySort.DEFAULT] is
 * the only option that isn't alphabetical — everything else sorts on it.
 */
private fun HomeShelf.sortedForLibrary(sort: LibrarySort): HomeShelf = when (sort) {
    LibrarySort.DEFAULT -> this
    LibrarySort.TITLE_ASC -> copy(items = items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }))
    LibrarySort.TITLE_DESC -> copy(
        items = items.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title }),
    )
}

/** The library feed whose cards are the account's own — see [PlaylistShelf]. */
private const val PLAYLISTS = YtMusicRepository.PLAYLISTS_SHELF

/** The feed titles the mockup gives their own rendering: circles, or tiles. */
private const val ARTISTS = "Artists"
private const val SUBSCRIPTIONS = "Subscriptions"
private const val PODCASTS = "Podcasts"
