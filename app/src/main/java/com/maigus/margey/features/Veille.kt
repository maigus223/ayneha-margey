// SPDX-License-Identifier: GPL-3.0-or-later
// Margey - la « veille » : tout ce qui se passe quand un téléphone apparaît à portée. Elle vit avec
// l'application, pas avec l'écran : le relais marche écran éteint, téléphone en poche ou verrouillé.
// Concepteur et créateur : Mahamadou Issiaka MAIGA (MAIGUS)
package com.maigus.margey.features

import android.content.Context
import android.os.PowerManager
import com.bitchat.android.mesh.MeshService
import com.bitchat.android.service.MeshServiceHolder
import com.bitchat.android.services.AppStateStore
import com.bitchat.android.services.NicknameProvider
import com.maigus.margey.group.GroupStore
import com.maigus.margey.salon.SalonDirectory
import com.maigus.margey.salon.SalonTata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object Veille {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var started = false
    private var attached: MeshService? = null
    private var known = emptySet<String>()

    fun start(ctx: Context) {
        if (started) return
        started = true
        val app = ctx.applicationContext
        val lock = runCatching {
            (app.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "margey:relais").apply { setReferenceCounted(false) }
        }.getOrNull()
        scope.launch {
            AppStateStore.peers.collect { peers ->
                val now = peers.toSet()
                val newcomer = (now - known).isNotEmpty()
                known = now
                if (now.isEmpty()) return@collect
                // Une rencontre peut être courte : garder le processeur éveillé le temps de l'échange (60 s au plus)
                if (newcomer) runCatching { lock?.acquire(60_000L) }
                delay(400)                                   // le temps que l'annonce du téléphone soit vérifiée
                runCatching { meet(app, peers, newcomer) }
            }
        }
        scope.launch {
            var n = 0
            while (isActive) {
                delay(10_000)
                n++
                val m = mesh() ?: continue
                if (known.isEmpty()) continue
                runCatching {
                    Courier.tick(hello = n % 3 == 0)          // résumé toutes les 30 secondes, demandes toutes les 10
                    if (n % 6 == 0) PendingOutbox.onPeers(app, m, AppStateStore.peers.value, nick(app, m))
                }
            }
        }
        scope.launch {
            // Chaque message privé en attente pour un absent est confié aux autres téléphones
            AppStateStore.privateMessages.collect { runCatching { mesh()?.let { m -> PendingOutbox.courierize(AppStateStore.peers.value, nick(app, m)) } } }
        }
    }

    private fun nick(ctx: Context, m: MeshService) = NicknameProvider.getNickname(ctx, m.myPeerID)

    private fun mesh(): MeshService? {
        val m = MeshServiceHolder.unifiedMeshService ?: return null
        if (attached !== m) {
            attached = m
            val fp = runCatching { m.getIdentityFingerprint() }.getOrDefault("")
            GroupStore.attach(m, fp); SalonTata.attach(m, fp, m.myPeerID); SalonDirectory.attach(m)
            GroupStore.infoText = { com.maigus.margey.ui.tataInfo(it) }
            SalonTata.infoText = { com.maigus.margey.ui.tataInfo(it) }
            Alerts.attach(m); Courier.attach(m)
        }
        return m
    }

    private fun meet(ctx: Context, peers: List<String>, newcomer: Boolean) {
        val m = mesh() ?: return
        val me = nick(ctx, m)
        if (newcomer) {
            Alerts.onPeersChanged()
            Courier.onPeersChanged(me, true)
            GroupStore.onPeersChanged(newcomer)
            SalonDirectory.onPeersChanged()
        }
        PendingOutbox.onPeers(ctx, m, peers, me)
        PendingOutbox.courierize(peers, me)
    }
}
