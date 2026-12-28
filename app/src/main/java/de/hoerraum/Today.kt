package de.hoerraum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import de.hoerraum.glass.*
import de.hoerraum.ui.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Today(lib: Library, nav: Pages, pad: PaddingValues) {
    val feed = remember(lib.episodes, lib.following) {
        lib.episodes.filter { !it.local && (lib.following.isEmpty() || it.show in lib.following) }
            .distinctBy { it.title.trim().lowercase() }
    }
    val lead = feed.firstOrNull { !it.preview && it.audio.isNotEmpty() }
    val remaining = remember(feed, lead) { feed.filterNot { it == lead } }
    val shows = remember(lib.following) { stations.sortedBy { it.name !in lib.following } }
    var manualRefresh by remember { mutableStateOf(false) }
    LaunchedEffect(lib.syncing) { if (!lib.syncing) manualRefresh = false }
    val refreshing = lib.syncing && manualRefresh
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { manualRefresh = true; lib.refresh() }) {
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
                androidx.compose.animation.AnimatedVisibility(visible = lead != null,
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 7 }) {
                    if (lead != null) FeaturedEpisode(lib, nav, lead)
                }
                Section("Sendungen", "Alle") { nav.show = "*" }
                LazyRow(contentPadding = PaddingValues(horizontal = Margin, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shows, key = { it.name }) { show ->
                        Artwork(show.art, show.name, 86, 16,
                            Modifier.clip(SmoothShape(16.dp)).clickable { nav.show = show.name })
                    }
                }
                Section("Neue Folgen")
                if (feed.isEmpty()) {
                    if (lib.syncing) LinearProgressIndicator(Modifier.fillMaxWidth().gutter())
                    else Note(Icons.Rounded.CloudOff, "Keine Folgen verfügbar", action = "Erneut laden", click = lib::refresh)
                } else if (!lib.syncing && lib.errors.isNotEmpty()) {
                    TextButton(onClick = lib::refresh, modifier = Modifier.gutter()) { Text("Fehlende Sendungen laden") }
                }
            }
            items(remaining, key = { it.id }) { EpisodeRow(lib, nav, it) }
            if (feed.isEmpty() && !lib.syncing) item {
                TextButton(onClick = { nav.goTo = 3 }, modifier = Modifier.gutter()) { Text("Zur Mediathek") }
            }
        }
    }
}

@Composable
private fun FeaturedEpisode(lib: Library, nav: Pages, ep: Episode) {
    val saved = ep.id in lib.saved
    val playing = lib.playing && ep.id == lib.currentId
    Box(Modifier.fillMaxWidth().gutter().clip(SmoothShape(26.dp)).clickable { nav.listen(lib, ep) }) {
        Box(Modifier.fillMaxWidth().background(Color(0xFF003B3A))) {
            AsyncImage(R.drawable.frankfurt, null, Modifier.matchParentSize(),
                contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd)
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to Color(0xDC002927), .54f to Color(0xA0002927), .86f to Color.Transparent)))
            Column(Modifier.padding(16.dp).fillMaxWidth(.76f).heightIn(min = 148.dp)) {
                Text(ep.show, style = type.labelMedium, color = Color(0xFFC9F4DE), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ep.title, Modifier.padding(top = 4.dp, bottom = 58.dp), style = type.titleLarge,
                    fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-.5).sp,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, color = Color.White)
            }
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            GlassButton({ if (playing) lib.pause() else nav.listen(lib, ep) },
                tint = Color.White.copy(.84f), contentColor = Color(0xFF06372E)) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Hören")
                Text(lengthLabel(ep.duration).ifBlank { "Hören" }, style = type.labelLarge)
            }
            GlassIconButton(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                if (saved) "Nicht mehr merken" else "Folge merken") { lib.save(ep) }
        }
    }
}

@Composable
fun ShowsPage(lib: Library, nav: Pages, pad: PaddingValues, name: String) {
    val show = stations.firstOrNull { it.name == name }
    val episodes = remember(name, lib.episodes) { lib.episodes.filter { it.show == name } }
    val exclusive = remember(name, lib.publisherEpisodes) { lib.publisherEpisodes[name].orEmpty() }
    LaunchedEffect(show?.name) { show?.let { lib.loadPublisher(it) } }
    key(name) {
        LazyColumn(Modifier.widthIn(max = 700.dp).fillMaxSize(), contentPadding = pad) {
            if (show == null) {
                item { TitleRow("Sendungen", nav) { nav.show = "" } }
                items(stations) {
                    ShowRow(it, if (it.name in lib.following) "Abonniert" else "",
                        if (it.name in lib.following) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight) { nav.show = it.name }
                }
            } else {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Action(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück") { nav.show = "" }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { nav.openFaz(show.page) }) {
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
                            SoftButton(onClick = { lib.follow(show) }) {
                                Icon(if (follows) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(19.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(if (follows) "Abonniert" else "Abonnieren")
                            }
                        }
                    }
                    HorizontalDivider(Modifier.gutter().padding(top = 10.dp), color = ink.outlineVariant)
                    if (episodes.isEmpty() && exclusive.isEmpty()) {
                        if (lib.syncing || name in lib.publisherLoading) LinearProgressIndicator(Modifier.fillMaxWidth().gutter())
                        else if (name in lib.publisherFailed) {
                            Note(Icons.Rounded.WifiOff, "Keine Folgen geladen", action = "Erneut laden") {
                                lib.refresh()
                                lib.loadPublisher(show, force = true)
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
                        PublisherEpisodeRow(lib, nav, it)
                    }
                    item { Section("Öffentlich") }
                }
                items(episodes, key = { it.id }) { EpisodeRow(lib, nav, it, false) }
            }
        }
    }
}

@Composable
fun PublisherEpisodeRow(lib: Library, nav: Pages, episode: PublisherEpisode) {
    val saved = episode.page in lib.links
    val active = nav.publisher?.takeIf { it.page == episode.page }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "FAZ+ abspielen") { nav.openFaz(episode.page, episode) }
        .padding(start = Margin, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Artwork(episode.art, episode.show, 46, 8)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(episode.title, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (active?.playing == true) Wave(ink.primary, Modifier.padding(end = 5.dp).size(14.dp))
                Text(fields("FAZ+", episode.show), style = type.bodySmall,
                    color = if (active != null) ink.primary else ink.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
            if (saved) "Von Merkliste entfernen" else "FAZ+ merken", ink.primary) { lib.toggleLink(episode) }
    }
    HorizontalDivider(Modifier.padding(start = Margin + 59.dp, end = Margin), thickness = .6.dp,
        color = ink.outlineVariant.copy(.55f))
}
