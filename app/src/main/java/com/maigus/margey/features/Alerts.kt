// SPDX-License-Identifier: GPL-3.0-or-later
// Margey - alertes d'urgence : diffusées à tous les téléphones de la maille, horodatées, signées,
// et redonnées par chaque téléphone aux nouveaux venus pendant 72 heures. La prise en charge voyage
// avec l'alerte : une alerte prise en charge ou fermée ne sonne plus jamais sur ce téléphone.
// Concepteur et créateur : Mahamadou Issiaka MAIGA (MAIGUS)
package com.maigus.margey.features

import android.content.Context
import com.bitchat.android.mesh.MeshService
import com.maigus.margey.tata.TataKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class Alert(
    val id: String, val nick: String, val text: String, val ts: Long, val fp: String, val sig: String,
    val voiceHash: String = "",      // empreinte du message vocal (couverte par la signature)
    val voicePath: String = "",      // fichier du vocal sur ce téléphone
    val closedBy: String = "",       // pseudo de la personne qui a déclaré la prise en charge
    val closedAt: Long = 0,
    val closeFp: String = "", val closeSig: String = "",
    val born: Long = ts,             // moment de l'alerte à l'heure de CE téléphone (les heures peuvent différer)
    val hidden: Boolean = false,     // fermée avec la croix : plus affichée ici, mais toujours transmise
) { val closed: Boolean get() = closedAt > 0 }

/** Alerte prête à partir : quelques secondes pour l'annuler. */
data class ArmedAlert(val nick: String, val text: String, val voicePath: String?, val left: Int)

object Alerts {
    private const val PREFIX = "\u0002MGA"
    private const val CLOSE = "\u0002MGX"
    const val VOICE_MAX_MS = 60_000L
    private const val FILE = "margey_alerts.json"
    private const val KEEP_MS = 7L * 24 * 3600 * 1000      // conservées 7 jours
    private const val RELAY_MS = 72L * 3600 * 1000         // redonnées aux nouveaux venus pendant 72 h
    private const val MEMORY_MS = 30L * 24 * 3600 * 1000   // on se souvient 30 jours d'une alerte finie
    const val CANCEL_SECONDS = 5

    private val _alerts = MutableStateFlow<List<Alert>>(emptyList())
    val alerts: StateFlow<List<Alert>> = _alerts.asStateFlow()
    private var file: File? = null
    private var appContext: Context? = null
    private var mesh: MeshService? = null
    private var lastRelay = 0L
    private val closes = LinkedHashMap<String, JSONObject>()     // prises en charge reçues avant l'alerte elle-même
    private val known = LinkedHashMap<String, Long>()            // toutes les alertes déjà vues (id -> date)
    private val lastSilence = HashMap<String, Long>()
    private val _armed = MutableStateFlow<ArmedAlert?>(null)
    val armed: StateFlow<ArmedAlert?> = _armed.asStateFlow()
    private var armedJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun init(ctx: Context) {
        if (file != null) return
        appContext = ctx.applicationContext
        val f = File(ctx.filesDir, FILE); file = f
        try {
            if (f.exists()) {
                val txt = f.readText()
                val root = if (txt.trimStart().startsWith("[")) JSONObject().put("alerts", JSONArray(txt)) else JSONObject(txt)
                val a = root.optJSONArray("alerts") ?: JSONArray()
                _alerts.value = (0 until a.length()).mapNotNull { fromJson(a.getJSONObject(it), local = true) }
                    .filter { System.currentTimeMillis() - it.born < KEEP_MS }
                root.optJSONObject("known")?.let { k -> k.keys().forEach { known[it] = k.getLong(it) } }
                root.optJSONObject("closes")?.let { k -> k.keys().forEach { closes[it] = k.getJSONObject(it) } }
                _alerts.value.forEach { known.putIfAbsent(it.id, it.born) }
            }
        } catch (_: Exception) { }
    }

    fun attach(meshService: MeshService) { mesh = meshService }

    private fun signPayload(a: Alert) = "alert1|${a.id}|${a.nick}|${a.text}|${a.ts}|${a.voiceHash}"
    private fun closePayload(id: String, nick: String, at: Long) = "close1|$id|$nick|$at"

    /** Format partagé (sans le chemin local du vocal) ; la prise en charge voyage avec l'alerte. */
    private fun toJson(a: Alert) = JSONObject().apply {
        put("i", a.id); put("n", a.nick); put("t", a.text); put("ts", a.ts); put("f", a.fp); put("g", a.sig); put("vh", a.voiceHash)
        put("ag", (System.currentTimeMillis() - a.born).coerceAtLeast(0))     // âge : ne dépend pas de l'heure des téléphones
        if (a.closed) { put("cb", a.closedBy); put("ca", a.closedAt); put("cf", a.closeFp); put("cg", a.closeSig) }
    }

    /** Format enregistré sur le téléphone. */
    private fun toLocalJson(a: Alert) = toJson(a).apply { put("vp", a.voicePath); put("b", a.born); put("hd", a.hidden) }

    private fun fromJson(o: JSONObject, local: Boolean = false): Alert? = runCatching {
        val now = System.currentTimeMillis()
        val ts = o.getLong("ts")
        val born = when {
            local -> o.optLong("b", ts)
            o.has("ag") -> now - o.optLong("ag").coerceAtLeast(0)
            else -> ts.coerceAtMost(now)
        }
        Alert(o.getString("i"), o.getString("n"), o.getString("t"), ts, o.optString("f"), o.optString("g"), o.optString("vh"),
            voicePath = if (local) o.optString("vp") else "",
            closedBy = o.optString("cb"), closedAt = o.optLong("ca"), closeFp = o.optString("cf"), closeSig = o.optString("cg"),
            born = born, hidden = local && o.optBoolean("hd"))
    }.getOrNull()

    private fun sha(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun save() = scope.launch { write() }

    @Synchronized private fun write() {
        try {
            val f = file ?: return
            val o = JSONObject()
            o.put("alerts", JSONArray().apply { _alerts.value.forEach { put(toLocalJson(it)) } })
            o.put("known", JSONObject().apply { known.forEach { (k, v) -> put(k, v) } })
            o.put("closes", JSONObject().apply { closes.forEach { (k, v) -> put(k, v) } })
            val tmp = File(f.parentFile, "$FILE.tmp"); tmp.writeText(o.toString()); tmp.renameTo(f)
        } catch (_: Exception) { }
    }

    /**
     * Prépare l'envoi : l'alerte part toute seule après [CANCEL_SECONDS] secondes, même si l'on change
     * d'écran ou si l'on range le téléphone. [cancelArmed] l'annule, [fireNow] l'envoie sans attendre.
     */
    @Synchronized fun arm(nick: String, text: String, voicePath: String?) {
        armedJob?.cancel()
        _armed.value = ArmedAlert(nick, text, voicePath, CANCEL_SECONDS)
        armedJob = scope.launch {
            for (left in CANCEL_SECONDS - 1 downTo 0) {
                delay(1000)
                _armed.value = _armed.value?.copy(left = left) ?: return@launch
            }
            fireNow()
        }
    }

    @Synchronized fun cancelArmed(): ArmedAlert? {
        armedJob?.cancel(); armedJob = null
        return _armed.value.also { _armed.value = null }
    }

    fun fireNow() {
        val a = synchronized(this) { val x = _armed.value; _armed.value = null; x } ?: return
        send(a.nick, a.text, a.voicePath)
    }

    /** Envoyer une alerte à tous les téléphones (texte, vocal de 60 secondes au plus, ou les deux). */
    fun send(nick: String, text: String, voicePath: String? = null) {
        val voice = voicePath?.let { runCatching { File(it).readBytes() }.getOrNull() }?.takeIf { it.isNotEmpty() }
        val now = System.currentTimeMillis()
        val base = Alert(UUID.randomUUID().toString(), nick, text, now, TataKeys.publicHex, "",
            voiceHash = voice?.let { sha(it) } ?: "", voicePath = if (voice != null) voicePath else "", born = now)
        val a = base.copy(sig = TataKeys.sign(signPayload(base)))
        add(a, notify = false)
        broadcast(a)                                                       // tout de suite
        carry(a, now = true)
        if (voice != null) Courier.publish(voiceId(a.id), Relais.ALERT_TAG, voice, RELAY_MS)
        scope.launch {
            // Répétée : un seul paquet perdu ne doit pas faire manquer une alerte
            for (wait in longArrayOf(4_000, 15_000)) { delay(wait); _alerts.value.firstOrNull { it.id == a.id && !it.closed }?.let { broadcast(it) } }
        }
    }

    private fun voiceId(id: String) = "alv-$id"

    /** Confie l'alerte (ou sa prise en charge) au relais : redonnée à chaque téléphone croisé. */
    private fun carry(a: Alert, now: Boolean = false) {
        val left = RELAY_MS - (System.currentTimeMillis() - a.born)
        if (left <= 0) return
        Courier.publish((if (a.closed) "alc-" else "alt-") + a.id, Relais.ALERT_TAG, toJson(a).toString().toByteArray(Charsets.UTF_8), left, now)
        if (a.closed) Courier.relais?.forget("alt-" + a.id)     // la version « ouverte » ne circule plus
    }

    /** Diffusion directe, comprise aussi par les anciennes versions de Margey. */
    private fun broadcast(a: Alert) {
        mesh?.sendMessage(PREFIX + toJson(a).toString(), emptyList(), null)
        if (a.closed) sendClose(a)
    }

    private fun sendClose(a: Alert) {
        val o = JSONObject().apply { put("i", a.id); put("n", a.closedBy); put("ts", a.closedAt); put("f", a.closeFp); put("g", a.closeSig) }
        mesh?.sendMessage(CLOSE + o.toString(), emptyList(), null)
    }

    /** Déclarer la prise en charge : l'auteur ou toute personne arrivée sur place, avec son pseudo. */
    fun close(id: String, nick: String) {
        val a = _alerts.value.firstOrNull { it.id == id } ?: return
        if (a.closed) return
        val at = System.currentTimeMillis()
        val closed = a.copy(closedBy = nick, closedAt = at, closeFp = TataKeys.publicHex, closeSig = TataKeys.sign(closePayload(id, nick, at)))
        replace(closed)
        sendClose(closed)
        carry(closed, now = true)
        Avis.cancelAlert(id)
    }

    /** Fin de prise en charge reçue, signée par la personne qui l'a déclarée. */
    private fun applyClose(id: String, nick: String, at: Long, fp: String, sig: String) {
        if (at <= 0 || !TataKeys.verify(fp, closePayload(id, nick, at), sig)) return
        synchronized(this) {
            val a = _alerts.value.firstOrNull { it.id == id }
            if (a == null) {
                // L'alerte n'est pas encore arrivée : on s'en souvient pour qu'elle ne sonne pas
                if (closes.size > 500) closes.remove(closes.keys.first())
                closes[id] = JSONObject().put("n", nick).put("ts", at).put("f", fp).put("g", sig)
                save()
                return
            }
            if (a.closed) return
            replace(a.copy(closedBy = nick, closedAt = at, closeFp = fp, closeSig = sig))
        }
        _alerts.value.firstOrNull { it.id == id }?.let { carry(it) }
        Avis.cancelAlert(id)
    }

    @Synchronized private fun replace(a: Alert) { _alerts.value = _alerts.value.map { if (it.id == a.id) a else it }; save() }

    /** Vocal d'une alerte reçu : gardé seulement s'il correspond à l'empreinte signée par l'auteur. */
    fun onVoice(h: JSONObject, body: ByteArray) {
        val a = _alerts.value.firstOrNull { it.id == h.optString("i") } ?: return
        if (a.voicePath.isNotBlank() || a.voiceHash != sha(body)) return
        val path = MediaFiles.save("alert_" + a.id, "audio", body) ?: return
        replace(a.copy(voicePath = path))
    }

    private fun add(a0: Alert, notify: Boolean) {
        val a = synchronized(this) {
            if (known.containsKey(a0.id)) return
            val now = System.currentTimeMillis()
            known[a0.id] = now
            known.entries.removeAll { now - it.value > MEMORY_MS }
            val c = closes.remove(a0.id)
            val x = if (c != null && !a0.closed) a0.copy(closedBy = c.getString("n"), closedAt = c.getLong("ts"), closeFp = c.getString("f"), closeSig = c.getString("g")) else a0
            _alerts.value = (_alerts.value + x).filter { now - it.born < KEEP_MS }.sortedByDescending { it.born }
            save()
            x
        }
        // Déjà prise en charge : affichée en gris, sans sonner
        if (notify && !a.closed) Avis.alert(a)
        // Le vocal est peut-être arrivé avant l'alerte
        if (a.voiceHash.isNotBlank() && a.voicePath.isBlank()) Courier.relais?.body(voiceId(a.id))?.let { b -> onVoice(JSONObject().put("i", a.id), b) }
    }

    /** Alerte reçue (directement ou par le relais). */
    private fun receive(a: Alert): Boolean {
        // Alerte signée par son auteur : personne ne peut en envoyer au nom d'un autre
        if (!Relais.validId(a.id) || !TataKeys.verify(a.fp, signPayload(a), a.sig)) return false
        val now = System.currentTimeMillis()
        if (now - a.born > KEEP_MS) return false
        val closeOk = a.closed && TataKeys.verify(a.closeFp, closePayload(a.id, a.closedBy, a.closedAt), a.closeSig)
        val mine = _alerts.value.firstOrNull { it.id == a.id }
        if (mine == null) {
            val fresh = !known.containsKey(a.id)
            add(if (closeOk) a else a.copy(closedBy = "", closedAt = 0, closeFp = "", closeSig = ""), notify = true)
            if (fresh) _alerts.value.firstOrNull { it.id == a.id }?.let { carry(it) }
        } else if (closeOk) {
            applyClose(a.id, a.closedBy, a.closedAt, a.closeFp, a.closeSig)
        } else if (mine.closed) {
            // Quelqu'un la croit encore ouverte : on lui redit qu'elle est prise en charge
            val last = synchronized(lastSilence) { (lastSilence[a.id] ?: 0L).also { if (now - it > 30_000) lastSilence[a.id] = now } }
            if (now - last > 30_000) sendClose(mine)
        }
        return true
    }

    /** Courrier d'alerte apporté par le relais. Renvoie true s'il faut le garder pour les autres. */
    fun onItem(id: String, body: ByteArray, leftMs: Long): Boolean {
        if (id.startsWith("alv-")) { onVoice(JSONObject().put("i", id.removePrefix("alv-")), body); return true }
        if (!id.startsWith("alt-") && !id.startsWith("alc-")) return false
        // L'âge vrai se lit dans la durée restante du courrier (il a pu voyager des heures)
        val o = JSONObject(String(body, Charsets.UTF_8)).put("ag", (RELAY_MS - leftMs).coerceAtLeast(0))
        val a = fromJson(o) ?: return false
        return a.id == id.drop(4) && receive(a)
    }

    /** Message reçu du maillage. Renvoie true si c'était une alerte. */
    fun onPayload(raw: String): Boolean {
        if (raw.startsWith(CLOSE)) {
            runCatching {
                val o = JSONObject(raw.removePrefix(CLOSE))
                applyClose(o.getString("i"), o.getString("n"), o.getLong("ts"), o.getString("f"), o.getString("g"))
            }
            return true
        }
        if (!raw.startsWith(PREFIX)) return false
        runCatching { fromJson(JSONObject(raw.removePrefix(PREFIX)))?.let { receive(it) } }
        return true
    }

    /** Un nouveau téléphone est à portée : les alertes récentes lui sont redites (les anciennes versions n'ont que cela). */
    fun onPeersChanged() {
        val now = System.currentTimeMillis()
        if (now - lastRelay < 5 * 60_000L) return
        lastRelay = now
        _alerts.value.filter { now - it.born < RELAY_MS }.take(20).forEach { broadcast(it) }
    }

    /** Fermer avec la croix : elle ne revient plus sur ce téléphone, mais il continue de la transmettre aux autres. */
    fun dismiss(id: String) {
        synchronized(this) { _alerts.value.firstOrNull { it.id == id }?.let { replace(it.copy(hidden = true)) } }
        Avis.cancelAlert(id)
    }

    fun timeLabel(ts: Long): String = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT).format(Date(ts))

    fun wipe() {
        cancelArmed()
        synchronized(this) { _alerts.value = emptyList(); known.clear(); closes.clear() }
        try { file?.delete() } catch (_: Exception) { }
    }
}
