package bg.stbemu.player

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.media3.ui.AspectRatioFrameLayout
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Navy = Color(0xFF071321)
private val Sidebar = Color(0xFF0B1C2E)
private val Panel = Color(0xFF142A40)
private val PanelLight = Color(0xFF1B3853)
private val Cyan = Color(0xFF19C5DE)
private val Muted = Color(0xFF91A8BC)
private val White = Color(0xFFF4F8FC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("stb_profiles", Context.MODE_PRIVATE)
        setContent {
            var portal by remember { mutableStateOf(prefs.getString("portal", "") ?: "") }
            var mac by remember { mutableStateOf(prefs.getString("mac", "00:1A:79:00:00:00") ?: "") }
            var model by remember { mutableStateOf(prefs.getString("model", "MAG 254") ?: "MAG 254") }
            var status by remember { mutableStateOf("Готов за свързване") }
            var busy by remember { mutableStateOf(false) }
            var page by remember { mutableStateOf("home") }
            var loadedChannels by remember { mutableIntStateOf(0) }
            var loadedCategories by remember { mutableIntStateOf(0) }
            var countryGroups by remember { mutableStateOf("") }
            var channelItems by remember { mutableStateOf(emptyList<StalkerChannel>()) }
            var channelSearch by remember { mutableStateOf("") }
            var playingUrl by remember { mutableStateOf("") }
            var playingTitle by remember { mutableStateOf("") }
            var fullScreen by remember { mutableStateOf(false) }
            var videoScaleMode by remember { mutableIntStateOf(1) }
            var selectedList by remember { mutableStateOf("Всички") }
            var favoriteIds by remember { mutableStateOf(prefs.getStringSet("favorite_ids", emptySet())?.toSet() ?: emptySet()) }
            var recentIds by remember { mutableStateOf(prefs.getString("recent_ids", "")?.split("|")?.filter { it.isNotBlank() } ?: emptyList()) }
            var playingChannelId by remember { mutableStateOf("") }
            var epgItems by remember { mutableStateOf(emptyList<StalkerProgram>()) }
            var epgBusy by remember { mutableStateOf(false) }
            val initialProfiles = remember { readPortalProfiles(prefs) }
            var portalProfiles by remember { mutableStateOf(initialProfiles) }
            var activeProfileId by remember { mutableStateOf(initialProfiles.firstOrNull()?.id ?: "") }
            var profileName by remember { mutableStateOf(initialProfiles.firstOrNull()?.name ?: "Основен") }

            fun saveCurrentProfile() {
                val current = PortalProfile(activeProfileId.ifBlank { UUID.randomUUID().toString() }, profileName.ifBlank { "Портал " + (portalProfiles.size + 1) }, portal.trim(), mac.trim(), model)
                activeProfileId = current.id
                portalProfiles = (portalProfiles.filterNot { it.id == current.id } + current)
                writePortalProfiles(prefs, portalProfiles)
                prefs.edit().putString("portal", portal.trim()).putString("mac", mac.trim()).putString("model", model).apply()
            }

            fun selectProfile(profile: PortalProfile) {
                activeProfileId = profile.id
                profileName = profile.name
                portal = profile.portal
                mac = profile.mac
                model = profile.model
                status = "Избран портал: " + profile.name
            }

            BackHandler(enabled = fullScreen) { fullScreen = false }

            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Navy, surface = Panel)) {
                if (fullScreen && playingUrl.isNotBlank()) {
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        VideoPlayer(playingUrl, videoScaleMode)
                        Row(
                            modifier = Modifier.align(Alignment.TopEnd).padding(18.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = Color(0x99000000),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.clickable { videoScaleMode = (videoScaleMode + 1) % 3 }.focusable()
                            ) {
                                Text(
                                    when (videoScaleMode) { 0 -> "FIT"; 1 -> "ZOOM"; else -> "STRETCH" },
                                    color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                                )
                            }
                            Surface(
                                color = Color(0x99000000),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.clickable { fullScreen = false }.focusable()
                            ) {
                                Text("✕  ИЗХОД", color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
                            }
                        }
                        Text(playingTitle, color = White, fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomStart).padding(18.dp))
                    }
                } else {
                Row(Modifier.fillMaxSize().background(Navy)) {
                    Column(
                        Modifier.width(205.dp).fillMaxHeight().background(Sidebar).padding(horizontal = 14.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("STB", color = Cyan, fontSize = 29.sp, fontWeight = FontWeight.Black)
                        Text("EMU PLAYER", color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(20.dp))
                        SideNavItem("⌂", "Начало", page == "home") { page = "home" }
                        SideNavItem("▤", "Телевизия", page == "channels") { page = "channels"; selectedList = "Всички" }
                        SideNavItem("◷", "ТВ програма", page == "epg") { page = "epg" }
                        SideNavItem("★", "Любими", page == "favorites") { page = "channels"; selectedList = "Любими" }
                        Spacer(Modifier.weight(1f))
                        SideNavItem("⚙", "Настройки", page == "settings") { page = "settings" }
                        Divider(color = PanelLight)
                        Text("MAG PROFILE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(model, color = White, fontSize = 12.sp)
                        Text("STALKER PORTAL", color = Muted, fontSize = 9.sp)
                    }

                    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    when (page) {
                                        "channels" -> "ТЕЛЕВИЗИЯ"
                                        "epg" -> "ТВ ПРОГРАМА"
                                        "favorites" -> "ЛЮБИМИ КАНАЛИ"
                                        "settings" -> "НАСТРОЙКИ"
                                        else -> "LIVE TV"
                                    },
                                    color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold
                                )
                                Text("STB EMU PLAYER  •  $model", color = Muted, fontSize = 10.sp)
                            }
                            Text(if (busy) "● СВЪРЗВАНЕ…" else "● ГОТОВ", color = if (busy) Cyan else Color(0xFF69D69A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(14.dp))
                        when (page) {
                            "settings" -> {
                                Text("МОИТЕ STALKER ПОРТАЛИ", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(7.dp))
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    portalProfiles.forEach { profile ->
                                        FilterChip(selected = activeProfileId == profile.id, onClick = { selectProfile(profile) }, label = { Text(profile.name, fontSize = 10.sp) })
                                    }
                                }
                                Text("Име на профила", color = Muted, fontSize = 11.sp)
                                InputBox(profileName, { profileName = it }, "Напр. Основен портал")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        saveCurrentProfile()
                                        val next = PortalProfile(UUID.randomUUID().toString(), (portalProfiles.size + 1).toString(), "", "00:1A:79:00:00:00", model)
                                        portalProfiles = portalProfiles + next
                                        writePortalProfiles(prefs, portalProfiles)
                                        selectProfile(next)
                                        status = "Попълни данните за новия Stalker портал."
                                    }) { Text("＋ ДОБАВИ ПОРТАЛ") }
                                    OutlinedButton(enabled = portalProfiles.size > 1, onClick = {
                                        portalProfiles = portalProfiles.filterNot { it.id == activeProfileId }
                                        writePortalProfiles(prefs, portalProfiles)
                                        selectProfile(portalProfiles.first())
                                    }) { Text("ИЗТРИЙ ИЗБРАНИЯ") }
                                }
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        saveCurrentProfile()
                                        status = "Профилът " + profileName + " е запазен."
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Cyan)
                                ) { Text("ЗАПАЗИ НАСТРОЙКИТЕ", color = Navy, fontWeight = FontWeight.Bold) }
                                Spacer(Modifier.height(8.dp))
                                Text("ПОРТАЛ И УСТРОЙСТВО", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(12.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Portal URL", color = Muted, fontSize = 11.sp)
                                        InputBox(portal, { portal = it }, "http://portal.example.com/c/")
                                        Spacer(Modifier.height(12.dp))
                                        Text("MAC адрес", color = Muted, fontSize = 11.sp)
                                        InputBox(mac, { mac = it.uppercase() }, "00:1A:79:XX:XX:XX")
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("Модел на приемника", color = Muted, fontSize = 11.sp)
                                        listOf("MAG 250", "MAG 254", "MAG 322").forEach { m ->
                                            Surface(
                                                color = if (model == m) PanelLight else Panel,
                                                shape = RoundedCornerShape(8.dp),
                                                border = if (model == m) BorderStroke(1.dp, Cyan) else null,
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { model = m }.focusable()
                                            ) {
                                                Text(if (model == m) "●  $m" else "○  $m", color = White, modifier = Modifier.padding(12.dp))
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(status, color = Muted, fontSize = 12.sp)
                                Button(
                                    enabled = !busy && portal.startsWith("http"),
                                    onClick = {
                                        saveCurrentProfile()
                                        busy = true
                                        status = "Свързване с портала…"
                                        thread {
                                            var fetched = emptyList<StalkerChannel>()
                                            var categories = 0
                                            val result = try {
                                                val data = StalkerClient(portal, mac, model.replace(" ", "")).loadChannels()
                                                fetched = data.channels
                                                categories = data.categories.size
                                                "Успешна Stalker сесия."
                                            } catch (e: Exception) {
                                                "Грешка: ${e.localizedMessage ?: "провери URL и MAC адреса"}"
                                            }
                                            runOnUiThread {
                                                channelItems = fetched
                                                loadedChannels = fetched.size
                                                loadedCategories = categories
                                                countryGroups = fetched.groupingBy { it.country }.eachCount().entries
                                                    .sortedByDescending { it.value }.joinToString("  •  ") { "${it.key}: ${it.value}" }
                                                status = "$result Канали: $loadedChannels; категории: $loadedCategories."
                                                busy = false
                                                if (fetched.isNotEmpty()) page = "channels"
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Cyan)
                                ) { Text(if (busy) "ИЗЧАКАЙ…" else "СВЪРЖИ И ЗАРЕДИ КАНАЛИТЕ", color = Navy) }
                            }
                            "epg" -> {
                                Column(Modifier.fillMaxSize()) {
                                    Text(if (playingTitle.isBlank()) "Избери канал от телевизията, за да видиш програмата му." else "Програма: $playingTitle", color = Muted, fontSize = 12.sp)
                                    Spacer(Modifier.height(10.dp))
                                    Button(enabled = !epgBusy && portal.startsWith("http") && playingChannelId.isNotBlank(), onClick = {
                                        epgBusy = true
                                        epgItems = emptyList()
                                        thread {
                                            val result = try {
                                                val client = StalkerClient(portal, mac, model.replace(" ", ""))
                                                client.loadChannels()
                                                client.loadEpg(playingChannelId)
                                            } catch (e: Exception) { emptyList() }
                                            runOnUiThread { epgItems = result; epgBusy = false }
                                        }
                                    }, colors = ButtonDefaults.buttonColors(containerColor = Cyan)) {
                                        Text(if (epgBusy) "ЗАРЕЖДАНЕ…" else "ЗАРЕДИ ТВ ПРОГРАМАТА", color = Navy)
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    if (epgItems.isEmpty() && !epgBusy) Text("Няма заредена програма. Натисни бутона, за да поискаш EPG от портала.", color = Muted, fontSize = 12.sp)
                                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                                        epgItems.forEach { item ->
                                            Surface(color = Panel, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                                Column(Modifier.padding(12.dp)) {
                                                    Text(listOf(item.start, item.end).filter { it.isNotBlank() }.joinToString(" – "), color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                    Text(item.title, color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                                    if (item.description.isNotBlank()) Text(item.description, color = Muted, fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            "favorites" -> {
                                Surface(color = Panel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Избраните канали ще се показват тук.", color = Muted)
                                    }
                                }
                            }
                            else -> {
                                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Column(Modifier.weight(1.65f).fillMaxHeight()) {
                                        Surface(color = Color.Black, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
                                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                if (playingUrl.isNotBlank()) {
                                                    VideoPlayer(playingUrl, videoScaleMode)
                                                } else {
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text("▶", color = Cyan, fontSize = 48.sp)
                                                        Text("ТЕЛЕВИЗИОНЕН ЕКРАН", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                                        Text("Избери канал от списъка", color = Muted, fontSize = 12.sp)
                                                    }
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(if (playingTitle.isBlank()) "Няма избран канал" else playingTitle, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                                Text(status, color = Muted, fontSize = 10.sp, maxLines = 2)
                                                if (epgItems.isNotEmpty()) {
                                                    Text("СЕГА: "+epgItems[0].title, color = Cyan, fontSize = 10.sp, maxLines = 1)
                                                    if (epgItems.size > 1) Text("СЛЕДВА: "+epgItems[1].title, color = Muted, fontSize = 10.sp, maxLines = 1)
                                                }
                                            }
                                            if (playingUrl.isNotBlank()) {
                                                OutlinedButton(onClick = { playingUrl = ""; playingTitle = "" }) { Text("ЗАТВОРИ") }
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            StatPanel("КАНАЛИ", loadedChannels.toString(), Modifier.weight(1f))
                                            StatPanel("КАТЕГОРИИ", loadedCategories.toString(), Modifier.weight(1f))
                                            StatPanel("ПРОФИЛ", model, Modifier.weight(1f))
                                        }
                                    }
                                    Column(Modifier.width(310.dp).fillMaxHeight()) {
                                        Text("КАНАЛИ", color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(7.dp))
                                        InputBox(channelSearch, { channelSearch = it }, "Търси канал…")
                                        Spacer(Modifier.height(7.dp))
                                        if (countryGroups.isNotBlank()) {
                                            Text(countryGroups, color = Muted, fontSize = 9.sp, maxLines = 2)
                                        }
                                        val smartLists = listOf("Всички", "Любими", "Последно гледани", "Български", "Спорт", "Филми", "Сериали", "Детски", "Новини", "Музика", "Документални", "Радио", "HD", "4K", "Международни", "Други")
                                        val countryLists = channelItems.map { it.country }.filter { it.isNotBlank() && it != "Други" }.distinct().sorted()
                                        val categoryLists = channelItems.map { it.categoryName }.filter { it.isNotBlank() }.distinct().sorted()
                                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            (smartLists + countryLists + categoryLists).distinct().forEach { listName ->
                                                FilterChip(selected = selectedList == listName, onClick = { selectedList = listName },
                                                    label = { Text(listName, fontSize = 9.sp) }, modifier = Modifier.height(32.dp))
                                            }
                                        }
                                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                            val baseList = when (selectedList) {
                                                "Любими" -> channelItems.filter { favoriteIds.contains(it.id) }
                                                "Последно гледани" -> recentIds.mapNotNull { id -> channelItems.firstOrNull { it.id == id } }
                                                "Български" -> channelItems.filter { it.country == "България" }
                                                "Спорт" -> channelItems.filter { Regex("sport|спорт|football|soccer|tennis|баскетбол|футбол", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.categoryName) }
                                                "Филми" -> channelItems.filter { Regex("movie|film|cinema|филм|кино", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.categoryName) }
                                                "Детски" -> channelItems.filter { Regex("kids|children|cartoon|детск|анимац", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.categoryName) }
                                                "Новини" -> channelItems.filter { Regex("news|новини|новинар", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.categoryName) }
                                                "Музика" -> channelItems.filter { Regex("music|музик", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.categoryName) }
                                                "Сериали" -> channelItems.filter { Regex("series|serial|сериал|драма|drama", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.categoryName) }
                                                "Документални" -> channelItems.filter { Regex("document|документ|history|история|nature|природа|discovery|animal|наука", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.categoryName) }
                                                "Радио" -> channelItems.filter { Regex("radio|радио|fm\\b", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.categoryName) }
                                                "HD" -> channelItems.filter { Regex("(^|[ ._-])hd([ ._-]|$)|1080", RegexOption.IGNORE_CASE).containsMatchIn(it.name) }
                                                "4K" -> channelItems.filter { Regex("4k|uhd|2160", RegexOption.IGNORE_CASE).containsMatchIn(it.name) }
                                                "Международни" -> channelItems.filter { it.country != "България" && it.country != "Други" }
                                                "Други" -> channelItems.filter { it.country == "Други" }
                                                else -> channelItems.filter { selectedList == "Всички" || it.country == selectedList || it.categoryName == selectedList }
                                            }
                                            val visible = baseList.filter {
                                                it.name.contains(channelSearch, true) ||
                                                    it.categoryName.contains(channelSearch, true) ||
                                                    it.country.contains(channelSearch, true)
                                            }.take(400)
                                            if (visible.isEmpty()) {
                                                Text("Няма заредени канали.\nОтвори Настройки и свържи портала.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                                            }
                                            visible.forEachIndexed { index, channel ->
                                                Surface(
                                                    color = if (channel.name == playingTitle) PanelLight else Panel,
                                                    shape = RoundedCornerShape(7.dp),
                                                    border = if (channel.name == playingTitle) BorderStroke(1.dp, Cyan) else null,
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).clickable {
                                                        if (!busy) {
                                                            busy = true
                                                            status = "Подготвя се потокът: ${channel.name}"
                                                            thread {
                                                                val stream = try {
                                                                    StalkerClient(portal, mac, model.replace(" ", "")).createStreamUrl(channel)
                                                                } catch (e: Exception) {
                                                                    "ERROR:${e.localizedMessage ?: "Неуспешно създаване на поток"}"
                                                                }
                                                                runOnUiThread {
                                                                    if (stream.startsWith("ERROR:")) status = stream.removePrefix("ERROR:")
                                                                    else {
                                                                        playingTitle = channel.name
                                                                        playingChannelId = channel.id
                                                                        playingUrl = stream
                                                                        epgItems = emptyList()
                                                                        thread {
                                                                            val programs = try {
                                                                                val epgClient = StalkerClient(portal, mac, model.replace(" ", ""))
                                                                                epgClient.loadChannels()
                                                                                epgClient.loadEpg(channel.id)
                                                                            } catch (_: Exception) { emptyList() }
                                                                            runOnUiThread { if (playingChannelId == channel.id) epgItems = programs }
                                                                        }
                                                                        recentIds = (listOf(channel.id) + recentIds.filterNot { it == channel.id }).take(100)
                                                                        prefs.edit().putString("recent_ids", recentIds.joinToString("|")).apply()
                                                                        fullScreen = true
                                                                        status = "Възпроизвеждане: ${channel.name}"
                                                                    }
                                                                    busy = false
                                                                }
                                                            }
                                                        }
                                                    }.focusable()
                                                ) {
                                                    Row(Modifier.padding(horizontal = 9.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Text(String.format("%03d", index + 1), color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                        Spacer(Modifier.width(8.dp))
                                                        Column(Modifier.weight(1f)) {
                                                            Text(channel.name, color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                                            Text(listOf(channel.categoryName, channel.country).filter { it.isNotBlank() }.distinct().joinToString(" • "), color = Muted, fontSize = 9.sp, maxLines = 1)
                                                        }
                                                        Text(if (favoriteIds.contains(channel.id)) "★" else "☆",
                                                            color = if (favoriteIds.contains(channel.id)) Cyan else Muted, fontSize = 16.sp,
                                                            modifier = Modifier.clickable {
                                                                val updated = favoriteIds.toMutableSet()
                                                                if (!updated.add(channel.id)) updated.remove(channel.id)
                                                                favoriteIds = updated
                                                                prefs.edit().putStringSet("favorite_ids", updated).apply()
                                                            }.padding(horizontal = 5.dp))
                                                        Text("▶", color = Cyan, fontSize = 10.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

private data class PortalProfile(
    val id: String,
    val name: String,
    val portal: String,
    val mac: String,
    val model: String
)

private fun readPortalProfiles(prefs: android.content.SharedPreferences): List<PortalProfile> {
    val raw = prefs.getString("stalker_profiles", null)
    if (!raw.isNullOrBlank()) {
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                PortalProfile(
                    item.optString("id", UUID.randomUUID().toString()),
                    item.optString("name", "Портал " + (index + 1)),
                    item.optString("portal", ""),
                    item.optString("mac", "00:1A:79:00:00:00"),
                    item.optString("model", "MAG 254")
                )
            }
        } catch (_: Exception) { emptyList() }
    }
    val legacyPortal = prefs.getString("portal", "") ?: ""
    if (legacyPortal.isBlank()) return emptyList()
    val first = PortalProfile(
        UUID.randomUUID().toString(),
        "Основен",
        legacyPortal,
        prefs.getString("mac", "00:1A:79:00:00:00") ?: "00:1A:79:00:00:00",
        prefs.getString("model", "MAG 254") ?: "MAG 254"
    )
    writePortalProfiles(prefs, listOf(first))
    return listOf(first)
}

private fun writePortalProfiles(prefs: android.content.SharedPreferences, profiles: List<PortalProfile>) {
    val array = JSONArray()
    profiles.forEach { profile ->
        array.put(JSONObject().put("id", profile.id).put("name", profile.name)
            .put("portal", profile.portal).put("mac", profile.mac).put("model", profile.model))
    }
    prefs.edit().putString("stalker_profiles", array.toString()).apply()
}

@Composable
private fun SideNavItem(icon: String, label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) PanelLight else Color.Transparent,
        shape = RoundedCornerShape(8.dp),
        border = if (selected) BorderStroke(1.dp, Cyan) else null,
        modifier = Modifier.fillMaxWidth().height(44.dp).clickable(onClick = onClick).focusable()
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, color = if (selected) Cyan else Muted, fontSize = 18.sp)
            Spacer(Modifier.width(12.dp))
            Text(label, color = if (selected) White else Muted, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable
private fun StatPanel(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(color = Panel, shape = RoundedCornerShape(8.dp), modifier = modifier) {
        Column(Modifier.padding(10.dp)) {
            Text(label, color = Muted, fontSize = 9.sp)
            Text(value, color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun InputBox(value: String, onChange: (String) -> Unit, hint: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(hint, color = Muted, fontSize = 12.sp) },
        textStyle = androidx.compose.ui.text.TextStyle(color = White, fontSize = 14.sp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters,
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii,
            imeAction = androidx.compose.ui.text.input.ImeAction.Done
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = White,
            unfocusedTextColor = White,
            focusedBorderColor = Accent,
            unfocusedBorderColor = Muted,
            cursorColor = Accent,
            focusedContainerColor = Panel,
            unfocusedContainerColor = Panel
        )
    )
}

@Composable
private fun VideoPlayer(url: String, scaleMode: Int) {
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
    val activePlayer = player
    AndroidView(
        factory = { ctx -> PlayerView(ctx).apply {
            this.player = activePlayer
            useController = true
            resizeMode = when (scaleMode) {
                0 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            }
        } },
        update = {
            it.player = player
            it.resizeMode = when (scaleMode) {
                0 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
