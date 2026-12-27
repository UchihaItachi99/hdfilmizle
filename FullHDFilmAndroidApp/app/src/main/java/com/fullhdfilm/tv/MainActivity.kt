package com.fullhdfilm.tv

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.fullhdfilm.tv.data.*
import kotlinx.coroutines.launch
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.common.MediaItem as Media3Item

class MainActivity : ComponentActivity() {
    private val repository = FullHDFilmRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var currentScreen by remember { mutableStateOf("home") }
            var selectedItemUrl by remember { mutableStateOf<String?>(null) }
            var playingVideoUrl by remember { mutableStateOf<String?>(null) }

            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                when {
                    playingVideoUrl != null -> {
                        VideoPlayerScreen(videoUrl = playingVideoUrl!!) {
                            playingVideoUrl = null
                        }
                    }
                    selectedItemUrl != null -> {
                        DetailScreen(
                            url = selectedItemUrl!!,
                            repository = repository,
                            onPlay = { url -> playingVideoUrl = url },
                            onBack = { selectedItemUrl = null }
                        )
                    }
                    else -> {
                        HomeScreen(
                            repository = repository,
                            onItemClick = { item -> selectedItemUrl = item.url }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HomeScreen(repository: FullHDFilmRepository, onItemClick: (MediaItem) -> Unit) {
    val scope = rememberCoroutineScope()
    var movies by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var series by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var recommendations by remember { mutableStateOf<List<MediaItem>>(emptyList()) }

    LaunchedEffect(Unit) {
        scope.launch {
            movies = repository.getHomePage("")
            series = repository.getHomePage("dizi/")
            recommendations = repository.getHomePage("category/tavsiye-filmler-izle2/")
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item {
            Text("FullHDFilm - Android TV", color = Color.White, style = MaterialTheme.typography.headlineLarge)
        }

        if (movies.isNotEmpty()) {
            item {
                MediaRow("Son Eklenen Filmler", movies, onItemClick)
            }
        }
        if (series.isNotEmpty()) {
            item {
                MediaRow("Son Eklenen Diziler", series, onItemClick)
            }
        }
        if (recommendations.isNotEmpty()) {
            item {
                MediaRow("Tavsiye Filmler", recommendations, onItemClick)
            }
        }
    }
}

@Composable
fun MediaRow(title: String, items: List<MediaItem>, onItemClick: (MediaItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items) { item ->
                MediaCard(item, onItemClick)
            }
        }
    }
}

@Composable
fun MediaCard(item: MediaItem, onItemClick: (MediaItem) -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    
    Card(
        onClick = { onItemClick(item) },
        modifier = Modifier
            .width(140.dp)
            .height(200.dp)
            .focusable()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f)),
                contentAlignment = Alignment.BottomStart
            ) {
                Text(
                    text = item.title,
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
    }
}

@Composable
fun DetailScreen(url: String, repository: FullHDFilmRepository, onPlay: (String) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<DetailItem?>(null) }
    var links by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(url) {
        scope.launch {
            detail = repository.loadDetail(url)
            links = repository.loadLinks(url)
            loading = false
        }
    }

    if (loading || detail == null) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.Red)
        }
    } else {
        val d = detail!!
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(32.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp)
        ) {
            AsyncImage(
                model = d.posterUrl,
                contentDescription = d.title,
                modifier = Modifier.width(250.dp).height(380.dp),
                contentScale = ContentScale.Crop
            )
            Column(
                modifier = Modifier.fillMaxWeight().fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(d.title, color = Color.White, style = MaterialTheme.typography.headlineMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    d.year?.let { Text("Yıl: $it", color = Color.Gray) }
                    d.score?.let { Text("IMDb: $it", color = Color.Yellow) }
                }
                Text(d.description ?: "", color = Color.LightGray, style = MaterialTheme.typography.bodyMedium)

                if (links.isNotEmpty()) {
                    Button(onClick = { onPlay(links.first()) }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) {
                        Text("Filmi İzle (Oynat)", color = Color.White)
                    }
                }

                if (d.isSeries && d.episodes.isNotEmpty()) {
                    Text("Bölümler", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(d.episodes) { ep ->
                            Button(onClick = {
                                scope.launch {
                                    val epLinks = repository.loadLinks(ep.url)
                                    if (epLinks.isNotEmpty()) {
                                        onPlay(epLinks.first())
                                    }
                                }
                            }) {
                                Text("${ep.season}. Sezon ${ep.episode}. Bölüm - ${ep.name}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VideoPlayerScreen(videoUrl: String, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(Media3Item.fromUri(Uri.parse(videoUrl)))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
            }
        },
        modifier = Modifier.fillMaxSize().background(Color.Black)
    )
}
