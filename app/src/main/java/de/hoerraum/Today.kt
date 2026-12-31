package de.hoerraum

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import de.hoerraum.motion.LocalReducedMotion
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import de.hoerraum.glass.*
import de.hoerraum.ui.*
import de.hoerraum.theme.Jakarta

// Both the featured episode and the scrollable list come from this same selection.
internal fun todayEpisodes(episodes: List<Episode>, following: List<String>): List<Episode> =
    episodes.filter { !it.preview && it.downloadable && (following.isEmpty() || it.show in following) }
        .distinctBy { it.id }

internal fun leadEpisode(
    remaining: List<Episode>,
    currentId: String?,
    history: List<String>,
    isHeard: (String) -> Boolean,
    progress: (String) -> Long,
): Episode? {
    if (remaining.isEmpty()) return null
    if (currentId != null) {
        val current = remaining.firstOrNull { it.id == currentId }
        if (current != null && !isHeard(current.id)) return current
    }
    if (history.isNotEmpty()) {
        val byId = remaining.associateBy { it.id }
        for (id in history) {
            val ep = byId[id]
            if (ep != null && progress(id) > 0 && !isHeard(id)) return ep
        }
    }
    return remaining.firstOrNull { !isHeard(it.id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Today(lib: Library, nav: Pages, pad: PaddingValues) {
    val all = remember(lib.episodes, lib.following) {
        todayEpisodes(lib.episodes, lib.following)
    }
    val remaining = remember(all, lib.heardVersion, lib.hideHeard, lib.playing) {
        if (!lib.hideHeard) all else all.filter { !lib.isHeard(it.id) }
    }
    val hiddenHeard = all.size - remaining.size
    val lead = remember(remaining, lib.currentId, lib.history, lib.playing, lib.heardVersion) {
        leadEpisode(remaining, lib.currentId, lib.history, lib::isHeard, lib::progress)
    }
    val latest = remember(remaining, lead) { remaining.filterNot { it.id == lead?.id } }
    val shows = remember(lib.shows, lib.following) { lib.shows.sortedBy { it.name !in lib.following } }
    val actions = listOf(
        ToolbarAction(Icons.AutoMirrored.Rounded.QueueMusic, tr(R.string.queue)) { nav.panel = Panel.Queue },
        ToolbarAction(Icons.Rounded.Tune, tr(R.string.settings)) { nav.panel = Panel.Settings })
    GlassChrome(actions) { PullToRefreshBox(isRefreshing = lib.manualRefresh, onRefresh = lib::refresh) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item(key = "title", contentType = "title") {
                Box(Modifier.fillMaxWidth().gutter().padding(vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .padding(end = 112.dp), verticalAlignment = Alignment.CenterVertically) {
                        Wave(ink.primary, Modifier.size(28.dp))
                        Text("Hörraum", Modifier.padding(start = 8.dp), style = type.headlineLarge.copy(fontFamily = Jakarta),
                            letterSpacing = (-1.6).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!LocalFloatingChrome.current) LiquidToolbar(actions, Modifier.align(Alignment.CenterEnd))
                }
            }
            item(key = "lead", contentType = "lead") {
                val reduced = LocalReducedMotion.current
                AnimatedContent(lead, transitionSpec = {
                    // Another episode takes its place. The card finds its new height, and what is below goes along.
                    when {
                        reduced -> EnterTransition.None.togetherWith(ExitTransition.None).using(null)
                        initialState == null || targetState == null -> fadeIn(tween(220)).togetherWith(fadeOut(tween(120))).using(null)
                        else -> (fadeIn(tween(240, 70)) + scaleIn(spring(.8f, 380f), .94f)).togetherWith(fadeOut(tween(130)) + scaleOut(tween(180), .97f))
                            .using(SizeTransform(clip = false) { _, _ -> spring(1f, 420f) })
                    }
                }, contentKey = { it?.id }, label = "Weiterhören") { ContinueRow(lib, nav, it) }
            }
            item(key = "shows", contentType = "shows") {
                Section(tr(R.string.shows), tr(R.string.all_shows)) { nav.show = "*" }
                LazyRow(contentPadding = PaddingValues(horizontal = Margin, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shows, key = { it.name }) { show ->
                        Artwork(show.art, show.name, 92, 12,
                            Modifier.clip(RoundedCornerShape(12.dp)).clickable { Haptics.play(Buzz.Tap); nav.show = show.name })
                    }
                }
            }
            item(key = "new", contentType = "new") {
                if (lib.todayDownloads && remaining.isNotEmpty()) {
                    ShowDownloads(lib, remaining, today = true)
                } else Section(tr(R.string.new_episodes))
                Reveal(remaining.isEmpty() && lib.syncing) { LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(vertical = 8.dp)) }
                if (remaining.isEmpty()) {
                    if (lib.syncing) Unit
                    else if (hiddenHeard > 0) Note(Icons.Rounded.CheckCircle, tr(R.string.all_heard),
                        action = tr(R.string.show_heard), click = lib::toggleHideHeard)
                    else Note(Icons.Rounded.CloudOff, tr(R.string.no_episodes), action = tr(R.string.reload), click = lib::refresh)
                }
                Reveal(remaining.isNotEmpty() && !lib.syncing && lib.errors.isNotEmpty()) {
                    QuietButton(onClick = lib::refresh, modifier = Modifier.gutter()) { Text(tr(R.string.load_missing_shows)) }
                }
            }
            items(latest, key = { it.id }, contentType = { "episode" }) { MovingRow { EpisodeRow(lib, nav, it) } }
            if (remaining.isEmpty() && !lib.syncing) item(key = "shelf") { MovingRow {
                QuietButton(onClick = { nav.goTo = 3 }, modifier = Modifier.gutter()) { Text(tr(R.string.to_library)) }
            } }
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
        val shape = RoundedCornerShape(16.dp)
        Column(Modifier.fillMaxWidth().gutter().padding(top = 6.dp, bottom = 8.dp)
            .clip(shape).background(ink.primaryContainer).glassEdge(shape)
            .clickable { Haptics.play(Buzz.Tap); nav.listen(lib, ep) }.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.graphicsLayer { scaleX = viewed.value; scaleY = scaleX }) { Artwork(art, ep.show, 112, 10) }
                Column(Modifier.weight(1f)) {
                    Text(if (started) tr(R.string.continue_listening) else tr(R.string.newest_episode), color = ink.onPrimaryContainer.copy(alpha = .78f),
                        style = type.labelMedium)
                    Text(ep.title, Modifier.padding(top = 3.dp), style = type.titleMedium.dividing(ep.title), maxLines = 4,
                        overflow = TextOverflow.Ellipsis, color = ink.onPrimaryContainer)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftButton(onClick = { if (playing) lib.pause() else nav.listen(lib, ep) }) {
                    PlayPause(playing, if (playing) tr(R.string.pause) else tr(R.string.play), Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (started) tr(R.string.time_left, left) else lengthLabel(ep.duration).ifEmpty { tr(R.string.play) }, maxLines = 1)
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
                    SwapIcon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        if (saved) tr(R.string.unsave_episode) else tr(R.string.save_episode),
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
        Box(Modifier.shadow(18.dp, RoundedCornerShape(16.dp), clip = false)) { Artwork(show.art, show.name, 188, 16) }
        Text(show.name, Modifier.padding(top = 18.dp), style = type.headlineMedium.dividing(show.name, 0), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            if (newest != null) {
                val playing = newest.id == lib.currentId && lib.playing
                SoftButton(onClick = { if (playing) lib.pause() else nav.listen(lib, newest) },
                    style = if (follows) SoftButtonStyle.Primary else SoftButtonStyle.Tonal) {
                    PlayPause(playing, null, Modifier.size(21.dp))
                    Spacer(Modifier.width(5.dp))
                    SwapText(if (playing) tr(R.string.pause) else tr(R.string.newest))
                }
            }
            SoftButton(onClick = { if (show.custom && follows) leave() else lib.follow(show) },
                style = if (follows) SoftButtonStyle.Tonal else SoftButtonStyle.Primary) {
                SwapIcon(if (follows) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(19.dp))
                Spacer(Modifier.width(5.dp))
                SwapText(if (follows) tr(R.string.subscribed) else tr(R.string.subscribe))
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
        title = { Text(tr(R.string.rss_end_title)) },
        text = { Text(tr(R.string.rss_end_text, show.name)) },
        confirmButton = { QuietButton(onClick = {
            removing = false
            nav.show = ""
            lib.removeSubscription(show)
        }) { Text(tr(R.string.remove), color = ink.error) } },
        dismissButton = { QuietButton(onClick = { removing = false }) { Text(tr(R.string.cancel)) } })
    LaunchedEffect(show?.page) { show?.let { lib.loadPublisher(it) } }
    val customSpeed = show?.let { lib.showSpeed(it.name) }
    val speedLabel = show?.let { tr(R.string.speed_is, rateLabel(lib.effectiveSpeedFor(it.name))) }.orEmpty()
    val actions = when {
        show == null -> listOf(ToolbarAction(Icons.Rounded.Tune, tr(R.string.settings)) { nav.panel = Panel.Settings })
        else -> buildList {
            if (!show.custom && show.page != FAZ_PODCASTS) add(ToolbarAction(Icons.Rounded.Headphones, "FAZ+") { nav.openFaz(show.page) })
            add(ToolbarAction(Icons.Rounded.Speed, speedLabel, on = customSpeed != null) { nav.openShowSpeed(show.name) })
        }
    }
    Box(Modifier.widthIn(max = 700.dp)) { GlassChrome(actions, nav::closeShow) { key(name) {
        LazyColumn(Modifier.widthIn(max = 700.dp).fillMaxSize(), contentPadding = pad) {
            if (show == null) {
                item { TitleRow(tr(R.string.shows), nav, nav::closeShow) }
                items(lib.shows, key = { it.name }) {
                    val subtitle = fields(
                        if (it.name in lib.following) tr(R.string.subscribed) else "",
                        lib.showSpeed(it.name)?.let(::rateLabel).orEmpty(),
                    )
                    ShowRow(it, subtitle,
                        if (it.name in lib.following) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight) { nav.show = it.name }
                }
            } else {
                item {
                    // Two floating buttons reach over the centred cover, so it starts below them.
                    if (LocalFloatingChrome.current) Spacer(Modifier.height(if (actions.size > 1) 66.dp else 22.dp))
                    else Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Action(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.back), click = nav::closeShow)
                        Spacer(Modifier.weight(1f))
                        if (!show.custom && show.page != FAZ_PODCASTS) QuietButton(onClick = { nav.openFaz(show.page) }) {
                            Text("FAZ+")
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.Headphones, null, Modifier.size(18.dp))
                        }
                        Action(Icons.Rounded.Speed, speedLabel, if (customSpeed != null) ink.primary else ink.onSurface) {
                            nav.openShowSpeed(show.name)
                        }
                    }
                    ShowHead(lib, nav, show, episodes.firstOrNull { it.audio.isNotBlank() }) { removing = true }
                    ShowDownloads(lib, episodes)
                    HorizontalDivider(Modifier.gutter().padding(top = 10.dp), color = ink.outlineVariant)
                    if (show.custom && name in lib.errors && !lib.syncing) {
                        Note(Icons.Rounded.WifiOff, tr(R.string.rss_unreachable), action = tr(R.string.reload), click = lib::refresh)
                    } else if (episodes.isEmpty() && exclusive.isEmpty() && !lib.syncing && name in lib.publisherFailed && name !in lib.publisherLoading) {
                        Note(Icons.Rounded.WifiOff, tr(R.string.no_episodes_loaded), action = tr(R.string.reload)) {
                            lib.refresh()
                        }
                    }
                    // One bar for whatever is still on its way, in a place it opens and closes by itself.
                    Reveal(exclusive.isEmpty() && (name in lib.publisherLoading || episodes.isEmpty() && lib.syncing)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(top = 14.dp, bottom = 2.dp))
                    }
                }
                if (episodes.isNotEmpty() && name in lib.publisherFailed && name !in lib.publisherLoading && exclusive.isEmpty()) item(key = "failed") { MovingRow {
                    Note(Icons.Rounded.CloudOff, tr(R.string.plus_not_loaded), action = tr(R.string.reload)) {
                        lib.loadPublisher(show, force = true)
                    }
                } }
                if (exclusive.isNotEmpty()) {
                    item(key = "plus") { MovingRow { Section("FAZ+") } }
                    items(exclusive, key = { "publisher:" + it.id }) {
                        MovingRow { PublisherEpisodeRow(lib, nav, it, onShowPage = true) }
                    }
                    if (episodes.isNotEmpty()) item(key = "public") { MovingRow { Section(tr(R.string.public_section)) } }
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
    val start = if (lib.swipeEnabled) episodeSwipeVisual(lib.swipeStart, saved, false, queueAvailable = false) else null
    val end = if (lib.swipeEnabled) episodeSwipeVisual(lib.swipeEnd, saved, false, queueAvailable = false) else null
    SwipeRow(episode.id, start != null || end != null, start, end,
        onStart = { performPublisherSwipe(lib, lib.swipeStart, episode) },
        onEnd = { performPublisherSwipe(lib, lib.swipeEnd, episode) }) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = tr(R.string.plus_play)) { Haptics.play(Buzz.Tap); nav.openFaz(episode.page, episode) }
            .padding(start = Margin, end = 8.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // `plus` and `show`: whatever the heading above already says is left out.
            // On its own show page the cover, the show and FAZ+ already stand above the list.
            if (!onShowPage) {
                Artwork(episode.art, episode.show, 56, 8)
                Spacer(Modifier.width(13.dp))
            }
            Column(Modifier.weight(1f).padding(end = 13.dp)) {
                Text(episode.title, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Appear(active?.playing == true, 5.dp) { Wave(ink.primary, Modifier.size(14.dp), playing = true) }
                    val facts = fields(if (plus) "FAZ+" else "", if (public == null) tr(R.string.only_online) else "",
                        if (heard) tr(R.string.heard) else "", if (show) episode.show else "")
                    if (facts.isNotEmpty()) Text(facts, style = type.bodySmall,
                        color = if (active != null) ink.primary else ink.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (public != null) {
                if (public.id in lib.offline) {
                    Action(Icons.Rounded.DownloadDone, tr(R.string.public_offline), ink.primary) { nav.listen(lib, public) }
                } else DownloadButton(lib, public, publicEdition = true)
            }
            Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                if (saved) tr(R.string.unsave_episode) else tr(R.string.plus_save), ink.primary) { lib.toggleLink(episode) }
        }
    }
}
