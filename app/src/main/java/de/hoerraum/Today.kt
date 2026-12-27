package de.hoerraum

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.hoerraum.glass.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.text.font.FontFamily
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Today(lib: Library, nav: Pages, pad: PaddingValues) {
    val feed = remember(lib.episodes, lib.following) {
        lib.episodes.filter { !it.local && (lib.following.isEmpty() || it.show in lib.following) }
            .distinctBy { it.title.trim().lowercase() }
    }
    val featured = feed.firstOrNull { !it.preview && it.audio.isNotBlank() }
    val shows = remember(lib.following) { stations.sortedBy { it.name !in lib.following } }
    val refreshing = lib.syncing && feed.isNotEmpty()
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = lib::refresh) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = Margin, end = 10.dp, top = 7.dp, bottom = 17.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)),
                            style = type.labelMedium, color = ink.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Wave(ink.primary, Modifier.size(30.dp, 29.dp))
                            Text("Hörraum", style = type.headlineLarge, letterSpacing = (-1.6).sp)
                        }
                    }
                    Action(Icons.AutoMirrored.Rounded.QueueMusic, "Warteschlange") { nav.panel = Panel.Queue }
                    Action(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings }
                }
            }
            item {
                if (featured != null) Spotlight(lib, nav, featured)
                else if (lib.syncing) Box(Modifier.fillMaxWidth().gutter().height(222.dp)
                    .clip(RoundedCornerShape(28.dp)).background(ink.primaryContainer), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.frankfurt), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Row(Modifier.align(Alignment.CenterStart).padding(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        Text("Folgen laden …", color = Color.White)
                    }
                } else Note(Icons.Rounded.CloudOff, "Keine Folgen verfügbar",
                    "Verbindung prüfen oder eine andere Sendung auswählen.", "Erneut laden", lib::refresh)
            }
            item {
                Section(if (lib.following.isEmpty()) "Sendungen" else "Deine Sendungen", "Alle") { nav.show = "*" }
                LazyRow(contentPadding = PaddingValues(start = Margin, end = Margin, top = 5.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shows, key = { it.name }) { show ->
                        Artwork(show.art, show.name, 104, 20, Modifier.clip(RoundedCornerShape(20.dp)).clickable { nav.show = show.name })
                    }
                }
            }
            item {
                Section("Neue Folgen", "Suchen") { nav.goTo = 1 }
                if (!lib.syncing && lib.errors.isNotEmpty() && featured != null) {
                    TextButton(onClick = lib::refresh, modifier = Modifier.gutter()) {
                        Text("Einige Sendungen fehlen. Erneut laden")
                    }
                }
            }
            items(feed.filterNot { it == featured }, key = { it.id }) { EpisodeRow(lib, nav, it) }
            if (feed.isEmpty() && !lib.syncing) item {
                TextButton(onClick = { nav.goTo = 3 }, modifier = Modifier.gutter()) { Text("Zur Mediathek") }
            }
        }
    }
}

@Composable
private fun Spotlight(lib: Library, nav: Pages, ep: Episode) {
    val active = ep.id == lib.currentId && lib.playing
    val saved = ep.id in lib.saved
    val resume = lib.progress(ep.id) > 2000L
    val accent = Color(0xFFD8F99C)
    Box(Modifier.fillMaxWidth().gutter().clip(RoundedCornerShape(28.dp)).background(Color(0xFF003B3A))
        .clickable { nav.info(ep) }) {
        Image(painterResource(R.drawable.frankfurt), null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd)
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to Color(0xAA002927), .47f to Color(0x73002927), .73f to Color.Transparent)))
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp)
            .heightIn(min = 184.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(.77f), verticalAlignment = Alignment.CenterVertically) {
                Text(ep.show, color = accent, style = type.labelMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(ep.title, Modifier.fillMaxWidth(.66f).padding(vertical = 10.dp),
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                fontSize = 23.sp, lineHeight = 27.sp, letterSpacing = (-.6).sp,
                maxLines = 4, overflow = TextOverflow.Ellipsis, color = Color.White)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {
                    if (active) lib.pause() else nav.listen(lib, ep)
                }, colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF06372E)),
                    contentPadding = PaddingValues(start = 11.dp, end = 16.dp), modifier = Modifier.heightIn(min = 46.dp)) {
                    Icon(if (active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(23.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (active) "Pause" else if (resume) "Weiter" else "Hören", style = type.labelLarge)
                }
                Text(lengthLabel(ep.duration), Modifier.weight(1f).padding(start = 12.dp), style = type.labelMedium,
                    maxLines = 1, color = Color.White)
                IconButton(onClick = { lib.save(ep) }, modifier = Modifier.size(48.dp)) {
                    Box(Modifier.size(40.dp).background(Color(0xAB073A35), CircleShape)
                        .border(1.dp, Color.White.copy(.4f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            if (saved) "Von Merkliste entfernen" else "Folge merken", tint = if (saved) accent else Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun ShowsPage(lib: Library, nav: Pages, pad: PaddingValues, name: String) {
    val context = LocalContext.current
    val show = stations.firstOrNull { it.name == name }
    val episodes = remember(name, lib.episodes) { lib.episodes.filter { it.show == name } }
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
                        TextButton(onClick = { openPublisher(context, lib, show.page) }) {
                            Text("Alle Folgen auf FAZ+")
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                        }
                    }
                    Row(Modifier.fillMaxWidth().gutter().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Artwork(show.art, show.name, 108, 22)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(show.name, style = type.titleLarge, letterSpacing = (-.5).sp)
                            val follows = name in lib.following
                            Button(onClick = { lib.follow(show) }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                                Icon(if (follows) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(19.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(if (follows) "Abonniert" else "Abonnieren")
                            }
                        }
                    }
                    Section("Öffentliche Folgen")
                    if (episodes.isEmpty()) {
                        if (lib.syncing) LinearProgressIndicator(Modifier.fillMaxWidth().gutter())
                        else Note(Icons.Rounded.WifiOff, "Keine Folgen geladen", action = "Erneut laden", click = lib::refresh)
                    }
                }
                items(episodes, key = { it.id }) { EpisodeRow(lib, nav, it, false) }
            }
        }
    }
}
