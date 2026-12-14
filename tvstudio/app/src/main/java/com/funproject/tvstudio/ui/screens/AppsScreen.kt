package com.funproject.tvstudio.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.install.AppInstaller
import com.funproject.tvstudio.ui.AppViewModel
import com.funproject.tvstudio.ui.components.Clickable
import com.funproject.tvstudio.ui.components.Monogram
import com.funproject.tvstudio.ui.components.Panel
import com.funproject.tvstudio.ui.components.PressButton
import com.funproject.tvstudio.ui.components.SectionLabel
import com.funproject.tvstudio.ui.theme.Palette
import com.funproject.tvstudio.ui.theme.Type

@Composable
fun AppsScreen(vm: AppViewModel, onPickApk: () -> Unit, onGoDevices: () -> Unit) {
    val d by vm.selected.collectAsState()
    val link by vm.selectedLink.collectAsState()
    val apps by vm.apps.collectAsState()
    val busy by vm.appsBusy.collectAsState()
    val stage by vm.installStage.collectAsState()
    var storeId by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }

    val dev = d ?: run {
        EmptyState("No TV selected", "Pick a TV to see its apps and install new ones.", "Find a TV", onGoDevices)
        return
    }
    LaunchedEffect(dev.id, link) { if (link == LinkState.Connected && apps.isEmpty()) vm.loadApps() }

    val route = vm.storeRoute(dev)
    val shown = apps.filter { filter.isBlank() || it.name.contains(filter, true) || it.id.contains(filter, true) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 120.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Apps", style = Type.display)
                    Text(dev.name, style = Type.body)
                }
                PressButton("", icon = Icons.Rounded.Refresh, enabled = !busy) { vm.loadApps() }
            }
            Spacer(Modifier.height(16.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    Text("Install", style = Type.title)
                    Spacer(Modifier.height(4.dp))
                    Text(vm.storeHint(dev), style = Type.body)
                    if (route != AppInstaller.Route.NONE) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Field(
                                when (route) {
                                    AppInstaller.Route.ROKU_STORE -> "Channel ID"
                                    AppInstaller.Route.LG_STORE -> "App ID (optional)"
                                    else -> "Package name"
                                },
                                storeId, modifier = Modifier.weight(1f),
                            ) { storeId = it }
                            Spacer(Modifier.width(8.dp))
                            PressButton("", icon = Icons.AutoMirrored.Rounded.OpenInNew, primary = true,
                                enabled = storeId.isNotBlank() || route == AppInstaller.Route.LG_STORE) { vm.openStore(storeId) }
                        }
                    }
                    if (vm.canSideload(dev)) {
                        Spacer(Modifier.height(12.dp))
                        PressButton("Sideload an APK over ADB", icon = Icons.Rounded.InstallMobile, enabled = stage == null, onClick = onPickApk)
                        AnimatedVisibility(stage != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                            Column(Modifier.padding(top = 10.dp)) {
                                Text(stage ?: "", style = Type.mono)
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Palette.Ember, trackColor = Palette.Lift)
                            }
                        }
                    }
                }
            }
            SectionLabel(if (busy) "Loading apps…" else "Installed (${apps.size})")
            if (apps.size > 8) {
                Field("Filter", filter) { filter = it }
                Spacer(Modifier.height(8.dp))
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Palette.Ember, trackColor = Palette.Lift)
            if (!busy && apps.isEmpty()) {
                Text(
                    if (link == LinkState.Connected) "This TV doesn't share its app list over the network. Turn on ADB in device settings if it's an Android/Google TV."
                    else "Connect to the TV to see its apps.",
                    style = Type.body,
                )
            }
        }
        items(shown, key = { it.id }) { a ->
            Clickable(Modifier.fillMaxWidth().padding(vertical = 2.dp), onClick = { vm.launch(a) }) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Monogram(a.name, tint = monogramTint(a.name))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = Type.label, maxLines = 1)
                        Text(a.id, style = Type.caption, maxLines = 1)
                    }
                    Icon(Icons.Rounded.PlayArrow, "Launch", tint = Palette.Muted)
                }
            }
        }
    }
}

private fun monogramTint(name: String) = listOf(Palette.Ember, Palette.Teal, Palette.Amber, Palette.Rose, Palette.Cream)[(name.hashCode() and 0x7fffffff) % 5]
