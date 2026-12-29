package de.hoerraum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.graphicsLayer
import de.hoerraum.glass.*
import de.hoerraum.ui.*

// Both the featured episode and the scrollable list come from this same selection.
internal fun todayEpisodes(episodes: List<Episode>, following: List<String>): List<Episode> =
    episodes.filter { !it.preview && it.downloadable && (following.isEmpty() || it.show in following) }
        .distinctBy { it.id }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Today(lib: Library, nav: Pages, pad: PaddingValues) {
    val all = remember(lib.episodes, lib.following) {
        todayEpisodes(lib.episodes, lib.following)
    }
    val remaining = remember(all, lib.heardVersion, lib.hideHeard, lib.playing) {
        all.filter { !lib.hideHeard || !lib.isHeard(it.id) }
    }
    val hiddenHeard = all.size - remaining.size
    val lead = remember(remaining, lib.currentId, lib.history, lib.playing, lib.heardVersion) {
        remaining.firstOrNull { it.id == lib.currentId && !lib.isHeard(it.id) }
            ?: lib.history.firstNotNullOfOrNull { id ->
                remaining.firstOrNull { it.id == id && !lib.isHeard(id) && lib.progress(id) > 0 }
            } ?: remaining.firstOrNull { !lib.isHeard(it.id) }
    }
    val latest = remember(remaining, lead) { remaining.filterNot { it.id == lead?.id } }
    val shows = remember(lib.shows, lib.following) { lib.shows.sortedBy { it.name !in lib.following } }
    PullToRefreshBox(isRefreshing = lib.manualRefresh, onRefresh = lib::refresh) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Box(Modifier.fillMaxWidth().gutter().padding(vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .padding(end = 112.dp), verticalAlignment = Alignment.CenterVertically) {
                        Wave(ink.primary, Modifier.size(28.dp))
                        Text("Hörraum", Modifier.padding(start = 8.dp), style = type.headlineLarge,
                            letterSpacing = (-1.6).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    LiquidToolbar(listOf(
                        ToolbarAction(Icons.AutoMirrored.Rounded.QueueMusic, "Warteschlange") { nav.panel = Panel.Queue },
                        ToolbarAction(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings }
                    ), Modifier.align(Alignment.CenterEnd))
                }
                androidx.compose.animation.Crossfade(lead, label = "Weiterhören") { ContinueRow(lib, nav, it) }
                Section("Sendungen", "Alle") { nav.show = "*" }
                LazyRow(contentPadding = PaddingValues(horizontal = Margin, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shows, key = { it.name }) { show ->
                        Artwork(show.art, show.name, 86, 16,
                            Modifier.clip(SmoothShape(16.dp)).clickable { nav.show = show.name })
                    }
                }
                if (lib.todayDownloads && remaining.isNotEmpty()) {
                    ShowDownloads(lib, remaining, today = true)
                } else Section("Neue Folgen")
                if (remaining.isEmpty()) {
                    if (lib.syncing) LinearProgressIndicator(Modifier.fillMaxWidth().gutter())
                    else if (hiddenHeard > 0) Note(Icons.Rounded.CheckCircle, "Alle Folgen gehört",
                        action = "Gehörte zeigen", click = lib::toggleHideHeard)
                    else Note(Icons.Rounded.CloudOff, "Keine Folgen verfügbar", action = "Erneut laden", click = lib::refresh)
                } else if (!lib.syncing && lib.errors.isNotEmpty()) {
                    TextButton(onClick = lib::refresh, modifier = Modifier.gutter()) { Text("Fehlende Sendungen laden") }
                }
            }
            items(latest, key = { it.id }) { MovingRow { EpisodeRow(lib, nav, it) } }
            if (remaining.isEmpty() && !lib.syncing) item {
                TextButton(onClick = { nav.goTo = 3 }, modifier = Modifier.gutter()) { Text("Zur Mediathek") }
            }
        }
    }
}

@Composable
private fun ContinueRow(lib: Library, nav: Pages, ep: Episode?) {
    if (ep == null) return
    val saved = ep.id in lib.saved
    val response = rememberAcknowledgement(saved)
    val viewed = rememberAcknowledgement(ep.id == lib.currentId)
    val haptic = LocalHapticFeedback.current
    val position = if (ep.id == lib.currentId) lib.position else lib.progress(ep.id)
    val progress = if (ep.duration > 0) (position.toFloat() / ep.duration).coerceIn(0f, 1f) else 0f
    Row(Modifier.fillMaxWidth().gutter().padding(top = 6.dp, bottom = 8.dp)
        .clip(SmoothShape(22.dp)).background(ink.primaryContainer.copy(alpha = .68f))
        .clickable { nav.listen(lib, ep) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.graphicsLayer { scaleX = viewed; scaleY = viewed }, contentAlignment = Alignment.Center) {
            Artwork(ep.art.ifBlank { ep.showArt(lib) }, ep.show, 86, 14)
            SoftIconButton(if (ep.id == lib.currentId && lib.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (ep.id == lib.currentId && lib.playing) "Pausieren" else "Abspielen",
                style = SoftButtonStyle.Primary) {
                if (ep.id == lib.currentId && lib.playing) lib.pause() else nav.listen(lib, ep)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 15.dp)) {
            Text(if (position > 0) "Weiterhören" else "Neueste Folge", color = ink.onPrimaryContainer,
                style = type.labelMedium)
            Text(ep.title, Modifier.padding(top = 3.dp, bottom = 6.dp), style = type.titleMedium, maxLines = 2,
                overflow = TextOverflow.Ellipsis, color = ink.onPrimaryContainer)
            if (progress > 0f) {
                LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().height(3.dp),
                    color = ink.primary, trackColor = ink.primary.copy(alpha = .16f), gapSize = 0.dp,
                    drawStopIndicator = {})
                Text(clock(ep.duration - position) + " übrig", Modifier.padding(top = 6.dp),
                    style = type.labelSmall, color = ink.onSurfaceVariant)
            }
        }
        GlassIconButton(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
            if (saved) "Von Merkliste entfernen" else "Folge merken", size = 48.dp, iconSize = 22.dp,
            selected = saved, tint = ink.primaryContainer.copy(alpha = .7f),
            modifier = Modifier.graphicsLayer { scaleX = response; scaleY = response }) {
            haptic.performHapticFeedback(if (saved) HapticFeedbackType.GestureEnd else HapticFeedbackType.SegmentFrequentTick)
            lib.save(ep)
        }
    }
}

private fun Episode.showArt(lib: Library): String = lib.shows.firstOrNull { it.name == show }?.art.orEmpty()

@Composable
fun ShowsPage(lib: Library, nav: Pages, pad: PaddingValues, name: String) {
    val show = lib.shows.firstOrNull { it.name == name }
    val episodes = remember(name, lib.episodes) { lib.episodes.filter { it.show == name } }
    val exclusive = remember(name, lib.publisherEpisodes) { lib.publisherEpisodes[name].orEmpty() }
    var removing by remember(name) { mutableStateOf(false) }
    if (show != null && removing) AlertDialog(onDismissRequest = { removing = false },
        title = { Text("RSS-Abo beenden?") },
        text = { Text("„${show.name}“ wird nicht mehr aktualisiert. Gemerkte und geladene Folgen bleiben erhalten.") },
        confirmButton = { TextButton(onClick = {
            removing = false
            nav.show = ""
            lib.removeSubscription(show)
        }) { Text("Entfernen", color = ink.error) } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Abbrechen") } })
    LaunchedEffect(show?.page) { show?.let { lib.loadPublisher(it) } }
    key(name) {
        LazyColumn(Modifier.widthIn(max = 700.dp).fillMaxSize(), contentPadding = pad) {
            if (show == null) {
                item { TitleRow("Sendungen", nav) { nav.show = "" } }
                items(lib.shows) {
                    ShowRow(it, if (it.name in lib.following) "Abonniert" else "",
                        if (it.name in lib.following) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight) { nav.show = it.name }
                }
            } else {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Action(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück") { nav.show = "" }
                        Spacer(Modifier.weight(1f))
                        if (!show.custom && show.page != FAZ_PODCASTS) TextButton(onClick = { nav.openFaz(show.page) }) {
                            Text("FAZ+")
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.Headphones, null, Modifier.size(18.dp))
                        }
                    }
                    Row(Modifier.fillMaxWidth().gutter().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Artwork(show.art, show.name, 108, 10)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(show.name, style = type.titleLarge, letterSpacing = (-.5).sp)
                            val follows = name in lib.following
                            SoftButton(onClick = { if (show.custom && follows) removing = true else lib.follow(show) }) {
                                Icon(if (follows) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(19.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(if (follows) "Abonniert" else "Abonnieren")
                            }
                        }
                    }
                    ShowDownloads(lib, episodes)
                    HorizontalDivider(Modifier.gutter().padding(top = 10.dp), color = ink.outlineVariant)
                    if (show.custom && name in lib.errors && !lib.syncing) {
                        Note(Icons.Rounded.WifiOff, "RSS-Feed nicht erreichbar", action = "Erneut laden", click = lib::refresh)
                    } else if (episodes.isEmpty() && exclusive.isEmpty()) {
                        if (lib.syncing || name in lib.publisherLoading) LinearProgressIndicator(Modifier.fillMaxWidth().gutter())
                        else if (name in lib.publisherFailed) {
                            Note(Icons.Rounded.WifiOff, "Keine Folgen geladen", action = "Erneut laden") {
                                lib.refresh()
                            }
                        }
                    }
                }
                if (name in lib.publisherLoading && exclusive.isEmpty()) item {
                    LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(top = 12.dp))
                } else if (name in lib.publisherFailed && exclusive.isEmpty()) item {
                    Note(Icons.Rounded.CloudOff, "FAZ+ nicht geladen", action = "Erneut") {
                        lib.loadPublisher(show, force = true)
                    }
                }
                if (exclusive.isNotEmpty()) {
                    item { Section("FAZ+") }
                    items(exclusive, key = { "publisher:" + it.id }) {
                        MovingRow { PublisherEpisodeRow(lib, nav, it) }
                    }
                    if (episodes.isNotEmpty()) item { Section("Öffentlich") }
                }
                items(episodes, key = { it.id }) { MovingRow { EpisodeRow(lib, nav, it, false) } }
            }
        }
    }
}

@Composable
fun PublisherEpisodeRow(lib: Library, nav: Pages, episode: PublisherEpisode) {
    val saved = episode.page in lib.links
    val public = remember(episode, lib.episodes) { matchingFeedEpisode(episode, lib.episodes)?.takeIf { it.downloadable } }
    val active = nav.publisher?.takeIf { it.page == episode.page }
    val heard = lib.isHeard(episode.id)
    val start = episodeSwipeVisual(lib, lib.swipeStart, episode.id, saved, false, queueAvailable = false)
    val end = episodeSwipeVisual(lib, lib.swipeEnd, episode.id, saved, false, queueAvailable = false)
    SwipeRow(episode.id, lib.swipeEnabled && (start != null || end != null), start, end,
        onStart = { performPublisherSwipe(lib, lib.swipeStart, episode) },
        onEnd = { performPublisherSwipe(lib, lib.swipeEnd, episode) }) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "FAZ+ abspielen") { nav.openFaz(episode.page, episode) }
            .padding(start = Margin, end = 8.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Artwork(episode.art, episode.show, 46, 8)
            Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                Text(episode.title, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active?.playing == true) Wave(ink.primary, Modifier.padding(end = 5.dp).size(14.dp), playing = true)
                    Text(fields("FAZ+", if (public == null) "Nur online" else "", if (heard) "Gehört" else "", episode.show), style = type.bodySmall,
                        color = if (active != null) ink.primary else ink.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (public != null) {
                if (public.id in lib.offline) {
                    Action(Icons.Rounded.DownloadDone, "Öffentliche Fassung offline spielen", ink.primary) { nav.listen(lib, public) }
                } else DownloadButton(lib, public, publicEdition = true)
            }
            Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                if (saved) "Von Merkliste entfernen" else "FAZ+ merken", ink.primary) { lib.toggleLink(episode) }
        }
    }
    HorizontalDivider(Modifier.padding(start = Margin + 59.dp, end = Margin), thickness = .6.dp,
        color = ink.outlineVariant.copy(.55f))
}
