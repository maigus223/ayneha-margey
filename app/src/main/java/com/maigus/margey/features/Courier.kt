// SPDX-License-Identifier: GPL-3.0-or-later
// Margey - les « facteurs » : un message privé (texte, photo, vocal) est fermé avec la clé du
// destinataire et confié à tous les téléphones, qui le transportent sans pouvoir le lire et le
// donnent à ceux qu'ils croisent, jusqu'à ce que le destinataire le reçoive (7 jours, 100 Mo).
// Les messages de groupe et les alertes voyagent par le même relais (Relais.kt).
// Concepteur et créateur : Mahamadou Issiaka MAIGA (MAIGUS)
package com.maigus.margey.features

import android.content.Context
import android.util.Base64
import com.bitchat.android.mesh.MeshService
import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.BitchatMessageType
import com.bitchat.android.services.AppStateStore
import com.bitchat.android.services.ContactDirectory
import com.maigus.margey.tata.TataKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Date

object Courier {
    const val KEEP_MS = Relais.KEEP_MS
    private const val CARD = "\u0002MGC"                 // carte : clés Margey d'un téléphone
    private const val ACK = "\u0002MGK"                  // accusé de réception (efface le courrier partout)

    private var dir: File? = null
    private var mesh: MeshService? = null
    private var appCtx: Context? = null
    /** Le relais lui-même (null avant le démarrage). */
    @Volatile var relais: Relais? = null
        private set
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val cards = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>() // conversation -> (clé Ed25519, clé X25519)
    private val nicks = java.util.concurrent.ConcurrentHashMap<String, String>()
    private var lastCard = 0L
    private var lastFullList = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rnd = SecureRandom()

    fun init(ctx: Context) {
        if (dir != null) return
        appCtx = ctx.applicationContext
        val d = File(ctx.filesDir, "margey_courier").apply { mkdirs() }
        dir = d
        try {
            // Cartes : dans leur propre fichier (avant la 1.3.0, elles étaient dans index.json)
            val f = File(d, "cards.json").takeIf { it.exists() } ?: File(d, "index.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                o.optJSONObject("cards")?.let { a -> a.keys().forEach { k -> a.getJSONArray(k).let { cards[k] = it.getString(0) to it.getString(1) } } }
                o.optJSONObject("nicks")?.let { a -> a.keys().forEach { nicks[it] = a.getString(it) } }
            }
        } catch (_: Exception) { }
        saveCards()
        relais = Relais(d,
            control = { mesh?.sendMessage(it, emptyList(), null) },
            transmit = { h, b -> Envelope.send(mesh, h, b) },
            forMe = { tag -> tag == Relais.ALERT_TAG || tag in myTags() || (tag.startsWith(Relais.GROUP_TAG) && com.maigus.margey.group.GroupStore.group(tag.removePrefix(Relais.GROUP_TAG)) != null) },
            onReceived = ::received)
        // File d'envoi : un courrier après l'autre, sans noyer la radio
        scope.launch {
            for (x in wake) {
                while (true) {
                    val n = runCatching { relais?.pump() ?: 0 }.getOrDefault(0)
                    if (n == 0) break
                    delay(60L + (n / 440 + 1) * 24L)          // 440 octets par paquet Bluetooth, 20 ms entre deux
                }
                relais?.saveIfNeeded()
            }
        }
        // Morceaux perdus : redemandés vite, car deux personnes qui se croisent ne restent pas longtemps ensemble
        scope.launch { while (true) { delay(2_000); relais?.let { r -> if (r.wanting()) runCatching { r.askMissing() } } } }
    }

    fun kick() { wake.trySend(Unit) }

    fun attach(meshService: MeshService) { mesh = meshService }

    @Synchronized
    private fun saveCards() {
        val d = dir ?: return
        try {
            val o = JSONObject()
            o.put("cards", JSONObject().apply { cards.forEach { (k, v) -> put(k, JSONArray().put(v.first).put(v.second)) } })
            o.put("nicks", JSONObject().apply { nicks.forEach { (k, v) -> put(k, v) } })
            val tmp = File(d, "cards.tmp"); tmp.writeText(o.toString()); tmp.renameTo(File(d, "cards.json"))
        } catch (_: Exception) { }
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Code anonyme du destinataire, change chaque jour : les facteurs ne savent pas à qui est le courrier. */
    private fun tagFor(boxHex: String, day: Long) = sha("margey-tag|$boxHex|$day").take(16)
    private fun today() = System.currentTimeMillis() / 86_400_000L
    @Volatile private var tagsCache: Triple<Long, String, Set<String>>? = null
    /** Codes des 7 derniers jours, avec une marge pour les téléphones dont la date est un peu fausse. */
    private fun myTags(): Set<String> {
        val d = today(); val box = TataKeys.boxPublicHex
        tagsCache?.let { if (it.first == d && it.second == box) return it.third }
        return (-2L..9L).map { tagFor(box, d - it) }.toSet().also { tagsCache = Triple(d, box, it) }
    }

    // ---------- Cartes : relier un contact à ses clés Margey ----------

    /** Ce téléphone annonce ses clés aux téléphones proches (au plus toutes les 10 minutes). */
    fun announce(nick: String) {
        val now = System.currentTimeMillis()
        if (now - lastCard < 10 * 60_000L) return
        lastCard = now
        val o = JSONObject().apply { put("e", TataKeys.publicHex); put("x", TataKeys.boxPublicHex); put("n", nick) }
        mesh?.sendMessage(CARD + o.toString(), emptyList(), null)
    }

    fun keyFor(peerOrConversation: String): String? {
        val conv = runCatching { ContactDirectory.canonicalConversationId(peerOrConversation) }.getOrDefault(peerOrConversation).lowercase()
        return cards[conv]?.second
    }

    // ---------- Envoyer ----------

    /**
     * Confie un message privé aux facteurs. [type] : "text", "image" ou "audio" ; [data] : texte ou octets.
     * Renvoie false si la clé du destinataire n'est pas encore connue.
     */
    fun send(toPeer: String, messageId: String, myNick: String, type: String, text: String = "", data: ByteArray? = null): Boolean {
        val box = keyFor(toPeer) ?: return false
        val ackSecret = ByteArray(16).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val now = System.currentTimeMillis()
        val inner = JSONObject().apply {
            put("i", messageId); put("f", TataKeys.publicHex); put("n", myNick); put("ts", now); put("y", type); put("t", text)
            put("a", ackSecret)
            if (data != null) put("d", Base64.encodeToString(data, Base64.NO_WRAP))
        }
        inner.put("g", TataKeys.sign("courier1|$messageId|${TataKeys.publicHex}|$now|$type|$text"))
        val sealed = TataKeys.seal(box, inner.toString().toByteArray(Charsets.UTF_8))
        val ok = relais?.publish(messageId, tagFor(box, today()), sealed, sha(ackSecret)) ?: false
        kick()
        return ok || relais?.has(messageId) == true
    }

    /** Confie au relais un courrier de groupe ou d'alerte. */
    fun publish(id: String, tag: String, body: ByteArray, keepMs: Long = KEEP_MS, now: Boolean = true) {
        relais?.publish(id, tag, body, keepMs = keepMs, now = now)
        kick()
    }

    // ---------- Recevoir ----------

    fun onCourier(h: JSONObject, sealed: ByteArray) { relais?.onWhole(h, sealed); kick() }
    fun onCourierPart(h: JSONObject, part: ByteArray) { relais?.onPart(h, part); kick() }

    /** Courrier complet qui intéresse ce téléphone. Renvoie true s'il faut le garder pour les autres. */
    private fun received(it: Relais.Item, body: ByteArray): Boolean {
        try {
            when {
                it.tag == Relais.ALERT_TAG -> return Alerts.onItem(it.id, body, it.exp - System.currentTimeMillis())
                it.tag.startsWith(Relais.GROUP_TAG) -> { com.maigus.margey.group.GroupStore.onItem(it.tag.removePrefix(Relais.GROUP_TAG), it.id, body); return true }
                else -> { TataKeys.open(body)?.let { p -> deliver(JSONObject(String(p, Charsets.UTF_8))) }; return false }
            }
        } catch (_: Exception) { return it.tag == Relais.ALERT_TAG || it.tag.startsWith(Relais.GROUP_TAG) }
    }

    private fun deliver(o: JSONObject) {
        val id = o.optString("i"); val from = o.optString("f"); val ts = o.optLong("ts")
        val type = o.optString("y"); val text = o.optString("t")
        if (!TataKeys.verify(from, "courier1|$id|$from|$ts|$type|$text", o.optString("g"))) return
        // Conversation de l'expéditeur, retrouvée par sa carte
        val conv = cards.entries.firstOrNull { it.value.first == from }?.key ?: "margey_$from".take(40)
        val nick = o.optString("n")
        val content = when (type) {
            "image", "audio" -> MediaFiles.save(id, type, Base64.decode(o.optString("d"), Base64.NO_WRAP)) ?: return
            else -> text
        }
        val fresh = AppStateStore.addPrivateMessage(conv, BitchatMessage(
            id = id, sender = nick, content = content, timestamp = Date(ts), isPrivate = true, senderPeerID = conv,
            type = when (type) { "image" -> BitchatMessageType.Image; "audio" -> BitchatMessageType.Audio; else -> BitchatMessageType.Message }
        ))
        // Accusé : tous les facteurs effacent ce courrier
        val ack = JSONObject().apply { put("i", id); put("a", o.optString("a")) }
        mesh?.sendMessage(ACK + ack.toString(), emptyList(), null)
        relais?.forget(id)
        if (fresh && AppStateStore.selectedPrivateChatPeer.value != conv) Avis.message(conv, nick, type, text)
    }

    /** Messages de contrôle des facteurs (cartes, listes, demandes, accusés). */
    fun onControl(raw: String, senderPeerID: String): Boolean {
        when {
            raw.startsWith(CARD) -> runCatching {
                val o = JSONObject(raw.removePrefix(CARD))
                val conv = ContactDirectory.canonicalConversationId(senderPeerID).lowercase()
                cards[conv] = o.getString("e") to o.getString("x"); nicks[conv] = o.optString("n")
                saveCards()
            }
            raw.startsWith(ACK) -> runCatching {
                val o = JSONObject(raw.removePrefix(ACK)); val id = o.getString("i")
                val s = relais?.item(id)
                // Seul le vrai destinataire connaît le secret d'accusé
                if (s == null || sha(o.getString("a")) == s.ackHash) {
                    if (s != null) relais?.forget(id)
                    // Si c'est mon message : il est remis
                    if (s != null) runCatching { AppStateStore.updatePrivateMessageStatus(id, com.bitchat.android.model.DeliveryStatus.Delivered("", java.util.Date())) }
                }
            }
            raw.startsWith(Relais.INVENTORY) -> { runCatching { relais?.onInventory(JSONObject(raw.removePrefix(Relais.INVENTORY))) }; kick() }
            raw.startsWith(Relais.WANT) -> { runCatching { relais?.onWant(JSONObject(raw.removePrefix(Relais.WANT))) }; kick() }
            else -> return false
        }
        return true
    }

    /** Un nouveau téléphone est à portée : clés et résumé tout de suite ; liste complète toutes les 5 minutes (anciennes versions). */
    fun onPeersChanged(nick: String, newcomer: Boolean) {
        if (newcomer && System.currentTimeMillis() - lastCard > 20_000) lastCard = 0L
        announce(nick)
        val r = relais ?: return
        r.hello()
        val now = System.currentTimeMillis()
        if (now - lastFullList > 5 * 60_000L) { lastFullList = now; r.cleanup(); r.listAll() }
        kick()
    }

    /** Régulièrement, tant que des téléphones sont à portée. */
    fun tick(hello: Boolean) {
        val r = relais ?: return
        if (hello) r.hello()
        r.askMissing(); kick()
    }

    fun wipe() {
        cards.clear(); nicks.clear()
        relais?.wipe()
        dir?.listFiles()?.forEach { it.delete() }
    }
}
