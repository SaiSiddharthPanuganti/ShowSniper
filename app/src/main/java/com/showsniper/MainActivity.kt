package com.showsniper

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { MaterialTheme { Screen() } }
    }

    @Composable fun tf(v: String, l: String, set: (String) -> Unit) =
        OutlinedTextField(v, set, label = { Text(l) }, singleLine = true, modifier = Modifier.fillMaxWidth())

    @Composable fun Screen() {
        var watches by remember { mutableStateOf(Store.load(this)) }
        var movie by remember { mutableStateOf("") }; var url by remember { mutableStateOf("") }
        var th by remember { mutableStateOf("") }; var fm by remember { mutableStateOf("") }
        var lg by remember { mutableStateOf("") }; var n by remember { mutableStateOf("2") }
        var r1 by remember { mutableStateOf("") }; var r2 by remember { mutableStateOf("") }
        var dry by remember { mutableStateOf(Bus.dryRun) }; var running by remember { mutableStateOf(Bus.running) }

        LazyColumn(Modifier.padding(16.dp).statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("ShowSniper", style = MaterialTheme.typography.headlineMedium) }
            item { tf(movie, "Movie") { movie = it } }
            item { tf(url, "BookMyShow movie/showtimes URL (paste from browser)") { url = it } }
            item { tf(th, "Theatres (comma separated, as shown on BMS)") { th = it } }
            item { tf(fm, "Formats e.g. IMAX, 2D, 4DX (optional)") { fm = it } }
            item { tf(lg, "Languages e.g. Telugu, English (optional)") { lg = it } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(n, { n = it }, label = { Text("Seats") }, modifier = Modifier.weight(1f))
                OutlinedTextField(r1, { r1 = it }, label = { Text("Row from") }, modifier = Modifier.weight(1f))
                OutlinedTextField(r2, { r2 = it }, label = { Text("Row to") }, modifier = Modifier.weight(1f)) } }
            item { Button(onClick = {
                val c = { s: String -> s.split(",").map { it.trim() }.filter { it.isNotEmpty() } }
                if (movie.isNotBlank() && url.startsWith("http") && c(th).isNotEmpty()) {
                    watches = watches + Watch(System.nanoTime().toString(), movie, url, c(th), c(fm), c(lg), n.toIntOrNull() ?: 2, r1, r2)
                    Store.save(this@MainActivity, watches)
                } }) { Text("Add to watchlist") } }
            items(watches) { w -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${w.movie}: ${w.theatres.joinToString()} x${w.seats}", Modifier.weight(1f))
                TextButton(onClick = { watches = watches - w; Store.save(this@MainActivity, watches) }) { Text("Delete") } } }
            item { HorizontalDivider() }
            item { Row { Text("Dry run (log only, no taps)", Modifier.weight(1f))
                Switch(dry, { dry = it; Bus.dryRun = it }) } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    if (running) { stopService(Intent(this@MainActivity, WatchService::class.java)); Bus.kill = true }
                    else startForegroundService(Intent(this@MainActivity, WatchService::class.java))
                    running = !running }) { Text(if (running) "Stop tracking" else "Start tracking") }
                OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Enable accessibility") }
                OutlinedButton(onClick = { Bus.kill = true }) { Text("KILL") } } }
            item { Text("Log", style = MaterialTheme.typography.titleMedium) }
            items(Bus.log) { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
