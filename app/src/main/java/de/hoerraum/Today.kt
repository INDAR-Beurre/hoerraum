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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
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
        val open = remaining.filterNot { lib.isHeard(it.id) }.associateBy { it.id }
        open[lib.currentId] ?: lib.history.firstNotNullOfOrNull { id -> open[id]?.takeIf { lib.progress(id) > 0 } }
            ?: open.values.firstOrNull()
    }
    val latest = remember(remaining, lead) { remaining.filterNot { it.id == lead?.id } }
    val shows = remember(lib.shows, lib.following) { lib.shows.sortedBy { it.name !in lib.following } }
    val actions = listOf(
        ToolbarAction(Icons.AutoMirrored.Rounded.QueueMusic, "Warteschlange") { nav.panel = Panel.Queue },
        ToolbarAction(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings })
    GlassChrome(actions) { PullToRefreshBox(isRefreshing = lib.manualRefresh, onRefresh = lib::refresh) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item(key = "title", contentType = "title") {
                Box(Modifier.fillMaxWidth().gutter().padding(vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .padding(end = 112.dp), verticalAlignment = Alignment.CenterVertically) {
                        Wave(ink.primary, Modifier.size(28.dp))
                        Text("Hörraum", Modifier.padding(start = 8.dp), style = type.headlineLarge,
                            letterSpacing = (-1.6).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!LocalFloatingChrome.current) LiquidToolbar(actions, Modifier.align(Alignment.CenterEnd))
                }
            }
            item(key = "lead", contentType = "lead") {
                androidx.compose.animation.Crossfade(lead, label = "Weiterhören") { ContinueRow(lib, nav, it) }
            }
            item(key = "shows", contentType = "shows") {
                Section("Sendungen", "Alle") { nav.show = "*" }
                LazyRow(contentPadding = PaddingValues(horizontal = Margin, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shows, key = { it.name }) { show ->
                        Artwork(show.art, show.name, 92, 18,
                            Modifier.clip(SmoothShape(18.dp)).clickable { Haptics.play(Buzz.Tap); nav.show = show.name })
                    }
                }
            }
            item(key = "new", contentType = "new") {
                if (lib.todayDownloads && remaining.isNotEmpty()) {
                    ShowDownloads(lib, remaining, today = true)
                } else Section("Neue Folgen")
                if (remaining.isEmpty()) {
                    if (lib.syncing) LinearProgressIndicator(Modifier.fillMaxWidth().gutter())
                    else if (hiddenHeard > 0) Note(Icons.Rounded.CheckCircle, "Alle Folgen gehört",
                        action = "Gehörte zeigen", click = lib::toggleHideHeard)
                    else Note(Icons.Rounded.CloudOff, "Keine Folgen verfügbar", action = "Erneut laden", click = lib::refresh)
                } else if (!lib.syncing && lib.errors.isNotEmpty()) {
                    QuietButton(onClick = lib::refresh, modifier = Modifier.gutter()) { Text("Fehlende Sendungen laden") }
                }
            }
            items(latest, key = { it.id }, contentType = { "episode" }) { MovingRow { EpisodeRow(lib, nav, it) } }
            if (remaining.isEmpty() && !lib.syncing) item {
                QuietButton(onClick = { nav.goTo = 3 }, modifier = Modifier.gutter()) { Text("Zur Mediathek") }
            }
        }
    } }
}

@Composable
private fun ContinueRow(lib: Library, nav: Pages, ep: Episode?) {
    if (ep == null) return
    val art = ep.artwork(lib)
    CoverTheme(art, ep.show) {
        val saved = ep.id in lib.saved
        val response = rememberAcknowledgement(saved)
        val viewed = rememberAcknowledgement(ep.id == lib.currentId)
        val playing = ep.id == lib.currentId && lib.playing
        fun position() = if (ep.id == lib.currentId) lib.position else lib.progress(ep.id)
        val started by remember(ep) { derivedStateOf { position() > 0 && ep.duration > 0 } }
        val left by remember(ep) { derivedStateOf { lengthLabel(ep.duration - position()) } }
        val shape = SmoothShape(30.dp)
        Column(Modifier.fillMaxWidth().gutter().padding(top = 6.dp, bottom = 8.dp)
            .clip(shape).background(ink.primaryContainer).glassEdge(shape)
            .clickable { Haptics.play(Buzz.Tap); nav.listen(lib, ep) }.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.graphicsLayer { scaleX = viewed.value; scaleY = scaleX }) { Artwork(art, ep.show, 112, 22) }
                Column(Modifier.weight(1f)) {
                    Text(if (started) "Weiterhören" else "Neueste Folge", color = ink.onPrimaryContainer.copy(alpha = .78f),
                        style = type.labelMedium)
                    Text(ep.title, Modifier.padding(top = 3.dp), style = type.titleMedium, maxLines = 4,
                        overflow = TextOverflow.Ellipsis, color = ink.onPrimaryContainer)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftButton(onClick = { if (playing) lib.pause() else nav.listen(lib, ep) }) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pausieren" else "Abspielen", Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (started) "Noch $left" else lengthLabel(ep.duration).ifEmpty { "Abspielen" }, maxLines = 1)
                }
                Box(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    if (started) LinearProgressIndicator(progress = { (position().toFloat() / ep.duration).coerceIn(0f, 1f) },
                        Modifier.fillMaxWidth().height(4.dp), color = ink.primary, trackColor = ink.primary.copy(alpha = .18f), gapSize = 0.dp,
                        drawStopIndicator = {})
                }
                IconButton(onClick = {
                    Haptics.play(if (saved) Buzz.Off else Buzz.On)
                    lib.save(ep)
                }) {
                    Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        if (saved) "Von Merkliste entfernen" else "Folge merken",
                        Modifier.graphicsLayer { scaleX = response.value; scaleY = scaleX }, tint = ink.onPrimaryContainer)
                }
            }
        }
    }
}

/** The cover on a stage of its own colours, and the two things to do with a show. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShowHead(lib: Library, nav: Pages, show: Show, newest: Episode?, leave: () -> Unit) {
    val follows = show.name in lib.following
    Column(Modifier.fillMaxWidth().gutter().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.shadow(18.dp, SmoothShape(34.dp), clip = false)) { Artwork(show.art, show.name, 188, 34) }
        // Long German names are divided where a dictionary would.
        Text(show.name, Modifier.padding(top = 18.dp), style = type.headlineMedium.copy(hyphens = androidx.compose.ui.text.style.Hyphens.Auto,
            localeList = androidx.compose.ui.text.intl.LocaleList("de")), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            if (newest != null) {
                val playing = newest.id == lib.currentId && lib.playing
                SoftButton(onClick = { if (playing) lib.pause() else nav.listen(lib, newest) },
                    style = if (follows) SoftButtonStyle.Primary else SoftButtonStyle.Tonal) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(21.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (playing) "Pausieren" else "Neueste")
                }
            }
            SoftButton(onClick = { if (show.custom && follows) leave() else lib.follow(show) },
                style = if (follows) SoftButtonStyle.Tonal else SoftButtonStyle.Primary) {
                Icon(if (follows) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(19.dp))
                Spacer(Modifier.width(5.dp))
                Text(if (follows) "Abonniert" else "Abonnieren")
            }
        }
    }
}

@Composable
fun ShowsPage(lib: Library, nav: Pages, pad: PaddingValues, name: String) {
    val show = lib.shows.firstOrNull { it.name == name }
    val episodes = remember(name, lib.episodes) { lib.episodes.filter { it.show == name } }
    val exclusive = remember(name, lib.publisherEpisodes) { lib.publisherEpisodes[name].orEmpty() }
    var removing by remember(name) { mutableStateOf(false) }
    if (show != null && removing) GlassDialog(onDismissRequest = { removing = false },
        title = { Text("RSS-Abo beenden?") },
        text = { Text("„${show.name}“ wird nicht mehr aktualisiert. Gemerkte und geladene Folgen bleiben erhalten.") },
        confirmButton = { QuietButton(onClick = {
            removing = false
            nav.show = ""
            lib.removeSubscription(show)
        }) { Text("Entfernen", color = ink.error) } },
        dismissButton = { QuietButton(onClick = { removing = false }) { Text("Abbrechen") } })
    LaunchedEffect(show?.page) { show?.let { lib.loadPublisher(it) } }
    val actions = when {
        show == null -> listOf(ToolbarAction(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings })
        !show.custom && show.page != FAZ_PODCASTS -> listOf(ToolbarAction(Icons.Rounded.Headphones, "FAZ+") { nav.openFaz(show.page) })
        else -> emptyList()
    }
    Box(Modifier.widthIn(max = 700.dp)) { GlassChrome(actions, nav::closeShow) { key(name) {
        LazyColumn(Modifier.widthIn(max = 700.dp).fillMaxSize(), contentPadding = pad) {
            if (show == null) {
                item { TitleRow("Sendungen", nav, nav::closeShow) }
                items(lib.shows) {
                    ShowRow(it, if (it.name in lib.following) "Abonniert" else "",
                        if (it.name in lib.following) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight) { nav.show = it.name }
                }
            } else {
                item {
                    if (LocalFloatingChrome.current) Spacer(Modifier.height(22.dp))
                    else Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Action(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück", click = nav::closeShow)
                        Spacer(Modifier.weight(1f))
                        if (!show.custom && show.page != FAZ_PODCASTS) QuietButton(onClick = { nav.openFaz(show.page) }) {
                            Text("FAZ+")
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.Headphones, null, Modifier.size(18.dp))
                        }
                    }
                    ShowHead(lib, nav, show, episodes.firstOrNull { it.audio.isNotBlank() }) { removing = true }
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
                        MovingRow { PublisherEpisodeRow(lib, nav, it, onShowPage = true) }
                    }
                    if (episodes.isNotEmpty()) item { Section("Öffentlich") }
                }
                items(episodes, key = { it.id }) { MovingRow { EpisodeRow(lib, nav, it, false) } }
            }
        }
    } } }
}

@Composable
fun PublisherEpisodeRow(lib: Library, nav: Pages, episode: PublisherEpisode,
    onShowPage: Boolean = false, plus: Boolean = !onShowPage, show: Boolean = !onShowPage) {
    val saved = episode.page in lib.links
    val public = remember(episode, lib.episodes) { matchingFeedEpisode(episode, lib.episodes)?.takeIf { it.downloadable } }
    val active = nav.publisher?.takeIf { it.page == episode.page }
    val heard = lib.isHeard(episode.id, episode.page)
    val start = episodeSwipeVisual(lib, lib.swipeStart, episode.id, saved, false, queueAvailable = false)
    val end = episodeSwipeVisual(lib, lib.swipeEnd, episode.id, saved, false, queueAvailable = false)
    SwipeRow(episode.id, lib.swipeEnabled && (start != null || end != null), start, end,
        onStart = { performPublisherSwipe(lib, lib.swipeStart, episode) },
        onEnd = { performPublisherSwipe(lib, lib.swipeEnd, episode) }) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "FAZ+ abspielen") { Haptics.play(Buzz.Tap); nav.openFaz(episode.page, episode) }
            .padding(start = Margin, end = 8.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // `plus` and `show`: whatever the heading above already says is left out.
            // On its own show page the cover, the show and FAZ+ already stand above the list.
            if (!onShowPage) {
                Artwork(episode.art, episode.show, 56, 12)
                Spacer(Modifier.width(13.dp))
            }
            Column(Modifier.weight(1f).padding(end = 13.dp)) {
                Text(episode.title, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active?.playing == true) Wave(ink.primary, Modifier.padding(end = 5.dp).size(14.dp), playing = true)
                    val facts = fields(if (plus) "FAZ+" else "", if (public == null) "Nur online" else "",
                        if (heard) "Gehört" else "", if (show) episode.show else "")
                    if (facts.isNotEmpty()) Text(facts, style = type.bodySmall,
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
}
