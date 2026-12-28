package bg.stbemu.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private val Navy = Color(0xFF101A2B)
private val Panel = Color(0xFF1B2A40)
private val Cyan = Color(0xFF16B9D4)
private val Muted = Color(0xFF9EADC0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("stb_profiles", Context.MODE_PRIVATE)
        setContent {
            var portal by remember { mutableStateOf(prefs.getString("portal", "") ?: "") }
            var mac by remember { mutableStateOf(prefs.getString("mac", "00:1A:79:00:00:00") ?: "") }
            var model by remember { mutableStateOf(prefs.getString("model", "MAG 254") ?: "MAG 254") }
            var status by remember { mutableStateOf("Готов за настройка") }
            var busy by remember { mutableStateOf(false) }
            var page by remember { mutableStateOf("home") }
            var profiles by remember { mutableStateOf(listOf("Основен портал")) }
            var loadedChannels by remember { mutableIntStateOf(0) }
            var loadedCategories by remember { mutableIntStateOf(0) }
            var countryGroups by remember { mutableStateOf("") }
            var channelItems by remember { mutableStateOf(emptyList<StalkerChannel>()) }
            var channelSearch by remember { mutableStateOf("") }
            var playingUrl by remember { mutableStateOf("") }
            var playingTitle by remember { mutableStateOf("") }
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Navy, surface = Panel)) {
                Column(Modifier.fillMaxSize().background(Navy).verticalScroll(rememberScrollState()).padding(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("STB EMU", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black)
                            Text("PORTAL IPTV PLAYER  •  $model", color = Muted, fontSize = 11.sp)
                        }
                        Text("●", color = Cyan, fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        Text("БЪЛГАРСКИ", color = Muted, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NavTile("НАЧАЛО", page == "home") { page = "home" }
                        NavTile("ПРОФИЛИ", page == "profiles") { page = "profiles" }
                        NavTile("НАСТРОЙКИ", page == "settings") { page = "settings" }
                    }
                    Spacer(Modifier.height(18.dp))
                    when (page) {
                        "profiles" -> {
                            Text("ПРОФИЛИ НА ПОРТАЛИ", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(12.dp))
                            profiles.forEach { name ->
                                Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { page = "home" }) {
                                    Text("▣   $name", color = Color.White, modifier = Modifier.padding(16.dp))
                                }
                            }
                            Button(onClick = { profiles = profiles + "Портал ${profiles.size + 1}" }) { Text("＋ Добави профил") }
                        }
                        "settings" -> {
                            Text("НАСТРОЙКИ НА УСТРОЙСТВОТО", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(14.dp))
                            Text("Модел на приемника", color = Muted)
                            listOf("MAG 250", "MAG 254", "MAG 322").forEach { m ->
                                Row(Modifier.fillMaxWidth().clickable { model = m }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (model == m) "◉" else "○", color = Cyan)
                                    Spacer(Modifier.width(10.dp)); Text(m, color = Color.White)
                                }
                            }
                        }
                        else -> {
                            Text("НАСТРОЙКА НА ПОРТАЛ", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("Въведи данните от IPTV доставчика.", color = Muted, fontSize = 13.sp)
                            Spacer(Modifier.height(14.dp))
                            Text("PORTAL URL", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            InputBox(portal, { portal = it }, "http://portal.example.com/c/")
                            Spacer(Modifier.height(12.dp))
                            Text("MAC ADDRESS", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            InputBox(mac, { mac = it.uppercase() }, "00:1A:79:XX:XX:XX")
                            Spacer(Modifier.height(16.dp))
                            Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(status, color = Color.White, modifier = Modifier.padding(14.dp), fontSize = 13.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = Panel,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.height(48.dp).clickable {
                                        prefs.edit().putString("portal", portal.trim()).putString("mac", mac.trim()).putString("model", model).apply()
                                        status = "Профилът е запазен локално"
                                    }
                                ) {
                                    Box(Modifier.padding(horizontal = 22.dp), contentAlignment = Alignment.Center) {
                                        Text("ЗАПАЗИ", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Surface(
                                    color = Cyan,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.height(48.dp).clickable(enabled = !busy && portal.startsWith("http")) {
                                        busy = true
                                        status = "Проверка на портала…"
                                        thread {
                                            var newCount = 0
                                            var newCategories = 0
                                            var newCountries = ""
                                            var fetchedChannels = emptyList<StalkerChannel>()
                                            val result = try {
                                                val data = StalkerClient(portal, mac, model.replace(" ", "")).loadChannels()
                                                fetchedChannels = data.channels
                                                newCount = data.channels.size
                                                newCategories = data.categories.size
                                                newCountries = data.channels.groupingBy { it.country }.eachCount()
                                                    .entries.sortedByDescending { it.value }
                                                    .joinToString("  •  ") { "${it.key}: ${it.value}" }
                                                "Успешна Stalker сесия. Заредени канали: $newCount; категории: $newCategories."
                                            } catch (e: Exception) {
                                                "Неуспешно зареждане: ${e.localizedMessage ?: "провери Portal URL и MAC адреса"}"
                                            }
                                            runOnUiThread {
                                                status = result
                                                loadedChannels = newCount
                                                loadedCategories = newCategories
                                                countryGroups = newCountries
                                                channelItems = fetchedChannels
                                                busy = false
                                            }
                                        }
                                    }
                                ) {
                                    Box(Modifier.padding(horizontal = 22.dp), contentAlignment = Alignment.Center) {
                                        Text(if (busy) "ИЗЧАКАЙ…" else "ПРОВЕРИ ПОРТАЛА", color = Navy, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            if (loadedChannels > 0) {
                                Text("КАНАЛИ: $loadedChannels    •    КАТЕГОРИИ: $loadedCategories", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                if (countryGroups.isNotBlank()) Text(countryGroups, color = Muted, fontSize = 11.sp)
                                Spacer(Modifier.height(12.dp))
                                if (playingUrl.isNotBlank()) {
                                    Text("ВЪЗПРОИЗВЕЖДАНЕ: $playingTitle", color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    VideoPlayer(playingUrl)
                                    Surface(color = Panel, shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier.clickable { playingUrl = ""; playingTitle = "" }) {
                                        Text("ЗАТВОРИ ПЛЕЙЪРА", color = Color.White, modifier = Modifier.padding(12.dp))
                                    }
                                    Spacer(Modifier.height(10.dp))
                                }
                                Text("СПИСЪК С КАНАЛИ", color = Cyan, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                InputBox(channelSearch, { channelSearch = it }, "Търси канал…")
                                val visibleChannels = channelItems.filter {
                                    it.name.contains(channelSearch, ignoreCase = true) ||
                                        it.categoryName.contains(channelSearch, ignoreCase = true) ||
                                        it.country.contains(channelSearch, ignoreCase = true)
                                }.take(250)
                                Text("Показани: ${visibleChannels.size}${if (channelItems.size > 250) " от първите 250" else ""}", color = Muted, fontSize = 11.sp)
                                Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                                    visibleChannels.forEach { channel ->
                                        Surface(color = Panel, shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                                                busy = true
                                                status = "Подготвя се потокът: ${channel.name}"
                                                thread {
                                                    val streamResult = try {
                                                        StalkerClient(portal, mac, model.replace(" ", "")).createStreamUrl(channel)
                                                    } catch (e: Exception) {
                                                        "ERROR:${e.localizedMessage ?: "Грешка при създаване на потока"}"
                                                    }
                                                    runOnUiThread {
                                                        if (streamResult.startsWith("ERROR:")) {
                                                            status = streamResult.removePrefix("ERROR:")
                                                        } else {
                                                            playingTitle = channel.name
                                                            playingUrl = streamResult
                                                            status = "Стартиране на: ${channel.name}"
                                                        }
                                                        busy = false
                                                    }
                                                }
                                            }) {
                                            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                Text("▶", color = Cyan, fontSize = 14.sp)
                                                Spacer(Modifier.width(10.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(channel.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(listOf(channel.categoryName, channel.country).filter { it.isNotBlank() }.distinct().joinToString(" • "),
                                                        color = Muted, fontSize = 10.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text("КАТЕГОРИИ", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("След свързване ще се зареждат категориите и държавите, които порталът предоставя.", color = Muted, fontSize = 12.sp)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                InfoCard("TV", "Телевизия")
                                InfoCard("EPG", "Програма")
                                InfoCard("★", "Любими")
                            }
                            Spacer(Modifier.height(12.dp))
                            Text("Stalker връзка и зареждане на канали са добавени. EPG и пълният TV списък с навигация са следващият етап.", color = Muted, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("STB EMU PLAYER  •  ANDROID TV READY  •  v0.1.0", color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun NavTile(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(color = if (selected) Cyan else Panel, shape = RoundedCornerShape(8.dp), modifier = Modifier.clickable(onClick = onClick)) {
        Text(label, color = if (selected) Navy else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}
@Composable
private fun InputBox(value: String, onChange: (String) -> Unit, hint: String) {
    Surface(color = Panel, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.padding(14.dp)) {
            if (value.isEmpty()) Text(hint, color = Muted, fontSize = 14.sp)
            BasicTextField(value, onChange, singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp), modifier = Modifier.fillMaxWidth())
        }
    }
}
@Composable
private fun InfoCard(icon: String, label: String) {
    Surface(color = Panel, shape = RoundedCornerShape(8.dp), modifier = Modifier.width(110.dp)) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(icon, color = Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(label, color = Color.White, fontSize = 11.sp)
        }
    }
}


@Composable
private fun VideoPlayer(url: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
        update = { it.player = player },
        modifier = Modifier.fillMaxWidth().height(260.dp)
    )
}
