// SPDX-License-Identifier: GPL-3.0-or-later
// Margey - interface des alertes d'urgence
// Concepteur et créateur : Mahamadou Issiaka MAIGA (MAIGUS)
package com.maigus.margey.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maigus.margey.features.Alerts
import com.maigus.margey.text.Ay

private val AlertRed = Color(0xFFB3261E)

/**
 * Alertes des 72 dernières heures, en tête des Discussions : auteur, date et heure, texte, vocal.
 * « Pris en charge » : l'auteur ou toute personne arrivée sur place met fin à l'alerte (son pseudo est affiché).
 */
@Composable
fun AlertsBanner(nickname: String = "") {
    val alerts by Alerts.alerts.collectAsStateWithLifecycle()
    val recent = alerts.filter { !it.hidden && System.currentTimeMillis() - it.born < 72L * 3600 * 1000 }.sortedBy { it.closed }   // ouvertes d'abord
    // Au plus la moitié de l'écran : au-delà, la liste défile et les discussions restent accessibles
    val half = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp / 2).dp
    Column(Modifier.heightIn(max = half).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        recent.forEach { a ->
            val bg = if (a.closed) M.Card else AlertRed
            val fg = if (a.closed) M.Muted else Color.White
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.Warning, null, tint = fg, modifier = Modifier.size(26.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AyText(fill(Ay.N08, nom = a.nick), size = 18.sp, color = fg)
                        AyText(ayNum(Alerts.timeLabel(a.ts)), size = 15.sp, color = if (a.closed) M.Muted2 else Color(0xFFFFDAD4))
                        if (a.text.isNotBlank()) AyText(a.text, size = 20.sp, color = fg)
                    }
                    Icon(Icons.Filled.Close, null, tint = fg, modifier = Modifier.size(32.dp).clickable { Alerts.dismiss(a.id) }.padding(4.dp))
                }
                if (a.voicePath.isNotBlank()) {
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(M.Sand).padding(8.dp)) { AudioContent(a.voicePath) }
                } else if (a.voiceHash.isNotBlank()) {
                    AyText(Ay.D12 + "…", size = 17.sp, color = fg)      // vocal en route
                }
                if (a.closed) {
                    AyText(fill(Ay.N24, nom = a.closedBy) + " - " + ayNum(Alerts.timeLabel(a.closedAt)), size = 15.sp, color = M.Green)
                } else if (nickname.isNotBlank()) {
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).clickable { Alerts.close(a.id, nickname) }.padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) { AyText(Ay.N23, size = 18.sp, color = AlertRed, align = TextAlign.Center) }
                }
            }
        }
    }
}

/**
 * Envoi d'une alerte (écran Autour de moi). Le plus rapide d'abord : un gros micro à maintenir ; au
 * relâchement, l'alerte part toute seule après 5 secondes, sauf annulation. Un message écrit peut
 * être ajouté ou envoyé seul (toucher le champ ouvre le clavier).
 */
@Composable
fun AlertSender(nickname: String) {
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var voice by remember { mutableStateOf<String?>(null) }
    var keyboard by remember { mutableStateOf(false) }
    val armed by Alerts.armed.collectAsStateWithLifecycle()
    armed?.let { a -> ArmedPanel(a) { back -> text = back.text; voice = back.voicePath; open = true }; return }
    if (!open) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp).height(60.dp).clip(RoundedCornerShape(18.dp)).background(AlertRed)
                .clickable { open = true; text = ""; voice = null; keyboard = false },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Filled.Warning, null, tint = Color.White, modifier = Modifier.size(28.dp))
            Box(Modifier.padding(start = 10.dp)) { AyText(Ay.N06, size = 22.sp, color = Color.White) }
        }
        return
    }
    fun go(v: String?) { Alerts.arm(nickname, text.trim(), v); open = false; keyboard = false }
    Column(Modifier.fillMaxWidth().background(M.Bar).padding(top = 12.dp, bottom = if (keyboard) 0.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AyText(Ay.N06, size = 22.sp, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center)
            val v = voice
            // Place toujours réservée : le micro ne doit pas bouger sous le doigt pendant l'enregistrement
            if (keyboard && v == null) Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { VoiceRecordingBar() }
                MicButton(Alerts.VOICE_MAX_MS, 64, color = AlertRed, tint = Color.White) { go(it) }
            } else if (v == null) Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) { VoiceRecordingBar() }
            // Maintenir pour parler (60 secondes au plus), relâcher : l'alerte part
            if (v == null) { if (!keyboard) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                MicButton(Alerts.VOICE_MAX_MS, 128, color = AlertRed, tint = Color.White) { go(it) }
            } } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.clip(RoundedCornerShape(12.dp)).background(M.Sand).padding(8.dp)) { AudioContent(v) }
                Icon(Icons.Filled.Close, null, tint = M.Muted, modifier = Modifier.size(44.dp).clickable { voice = null }.padding(8.dp))
            }
            AyField(text, Ay.N07, Modifier.fillMaxWidth(), onKeyboard = { keyboard = !keyboard }) { keyboard = true }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelButton(Ay.C06, if (text.isNotBlank() || voice != null) AlertRed else M.Key, Modifier.weight(1f)) { if (text.isNotBlank() || voice != null) go(voice) }
                PanelButton(Ay.G08, M.Card, Modifier.weight(1f)) { open = false; voice = null; text = "" }
            }
        }
        if (keyboard) AynehaKeyboard(onChar = { text += it }, onBackspace = { text = text.dropLastCodePoint() }, onEnter = {})
    }
}

@Composable
private fun PanelButton(label: String, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(56.dp).clip(RoundedCornerShape(16.dp)).background(bg).clickable { onClick() }, contentAlignment = Alignment.Center) {
        AyText(label, size = 20.sp, color = Color.White, align = TextAlign.Center)
    }
}

/** L'alerte va partir : compte à rebours, annuler (tout est gardé pour la corriger) ou envoyer sans attendre. */
@Composable
private fun ArmedPanel(a: com.maigus.margey.features.ArmedAlert, onBack: (com.maigus.margey.features.ArmedAlert) -> Unit) {
    Column(Modifier.fillMaxWidth().background(AlertRed).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AyText(Ay.N06, size = 22.sp, color = Color.White, align = TextAlign.Center)
        AyText(ayNum(a.left.toString()), size = 54.sp, color = Color.White, align = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { Alerts.cancelArmed()?.let(onBack) }, contentAlignment = Alignment.Center) {
                AyText(Ay.G08, size = 22.sp, color = AlertRed, align = TextAlign.Center)
            }
            Box(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF7D1510)).clickable { Alerts.fireNow() }, contentAlignment = Alignment.Center) {
                AyText(Ay.C06, size = 22.sp, color = Color.White, align = TextAlign.Center)
            }
        }
    }
}
