// SPDX-License-Identifier: GPL-3.0-or-later
// Margey - le « relais » : chaque téléphone garde les courriers (messages privés fermés, messages de
// groupe fermés, alertes) et les redonne à ceux qui ne les ont pas. Une ronde de deux ou trois
// personnes transporte ainsi les messages d'un groupe de téléphones à un autre.
//
// Quand deux téléphones se croisent, chacun envoie un résumé (16 empreintes). Si une empreinte est
// différente, il envoie la liste des courriers de cette partie ; l'autre demande ce qui lui manque.
// Un gros courrier (photo, vocal) voyage en morceaux : on ne redemande que les morceaux perdus,
// même à un autre téléphone. Les petits courriers et les alertes passent toujours en premier.
// Concepteur et créateur : Mahamadou Issiaka MAIGA (MAIGUS)
package com.maigus.margey.features

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

class Relais(
    private val dir: File,
    /** Petit message de contrôle, à tous les téléphones proches. */
    private val control: (String) -> Unit,
    /** Envoi d'un courrier ou d'un morceau (en-tête, octets). */
    private val transmit: (JSONObject, ByteArray) -> Unit,
    /** Ce courrier intéresse-t-il ce téléphone (destinataire, membre du groupe, alerte) ? */
    private val forMe: (String) -> Boolean,
    /** Courrier complet reçu. Renvoie true s'il faut aussi le garder pour les autres. */
    private val onReceived: (Item, ByteArray) -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Item(val id: String, val tag: String, val exp: Long, val ackHash: String, val size: Int, val sum: String = "")

    private class Partial(val item: Item, val parts: Array<ByteArray?>, var last: Long) {
        fun missing() = parts.indices.filter { parts[it] == null }
        fun bytes() = parts.sumOf { it?.size ?: 0 }
    }
    private class Offer(val tag: String, val size: Int, val byParts: Boolean, var seen: Long, var asked: Long = 0)
    private data class Job(val id: String, val part: Int, val prio: Int, val size: Int, val order: Long)

    companion object {
        const val KEEP_MS = 7L * 24 * 3600 * 1000            // 7 jours
        const val MAX_BYTES = 100L * 1024 * 1024             // 100 Mo par téléphone
        const val PART = 8_000                               // un morceau : une demi-seconde d'envoi, 19 paquets Bluetooth
        const val MAX_ITEM = 1_000_000
        const val INVENTORY = "\u0002MGI"                    // liste des courriers qu'un téléphone porte
        const val WANT = "\u0002MGW"                         // demande de courriers
        const val ALERT_TAG = "A"
        const val GROUP_TAG = "G:"
        private const val BUCKETS = 16
        private const val PARTIAL_BYTES = 8 * 1024 * 1024
        private val ID = Regex("[A-Za-z0-9-]{1,64}")
        fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        fun validId(id: String) = ID.matches(id)
    }

    private val index = LinkedHashMap<String, Item>()
    private val acks = LinkedHashMap<String, Long>()           // courriers finis (id -> fin de mémoire)
    private val partials = LinkedHashMap<String, Partial>()
    private val offers = LinkedHashMap<String, Offer>()
    private val queue = ArrayList<Job>()
    private var order = 0L
    private var dirty = false
    private var total = 0L
    private val lastListed = LongArray(BUCKETS)

    // ---------- Enregistrement ----------

    init { dir.mkdirs(); load() }

    private fun load() {
        try {
            val f = File(dir, "index.json")
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            o.optJSONArray("items")?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { x ->
                val id = x.getString("i")
                val file = File(dir, "$id.bin")
                if (validId(id) && file.exists()) index[id] = Item(id, x.getString("t"), x.getLong("e"), x.optString("h"), file.length().toInt(), x.optString("x"))
            } }
            o.optJSONObject("acks")?.let { a -> a.keys().forEach { acks[it] = a.getLong(it) } }
        } catch (_: Exception) { }
        total = index.values.sumOf { it.size.toLong() }
        cleanup()
    }

    @Synchronized fun saveIfNeeded() {
        if (!dirty) return
        dirty = false
        try {
            val o = JSONObject()
            o.put("items", JSONArray().apply { index.values.forEach { put(JSONObject().apply { put("i", it.id); put("t", it.tag); put("e", it.exp); put("h", it.ackHash); put("s", it.size); put("x", it.sum) }) } })
            o.put("acks", JSONObject().apply { acks.forEach { (k, v) -> put(k, v) } })
            val tmp = File(dir, "index.tmp"); tmp.writeText(o.toString()); tmp.renameTo(File(dir, "index.json"))
        } catch (_: Exception) { dirty = true }
    }

    @Synchronized fun cleanup() {
        val now = clock()
        index.values.filter { it.exp < now }.map { it.id }.forEach { drop(it) }
        if (acks.entries.removeAll { it.value < now }) dirty = true
        offers.entries.removeAll { now - it.value.seen > 5 * 60_000L }
        partials.entries.removeAll { now - it.value.last > KEEP_MS }
        makeRoom()
    }

    /** Place maximale : on retire d'abord les plus gros courriers proches de leur fin, jamais une alerte avant le reste. */
    private fun makeRoom() {
        if (total <= MAX_BYTES) return
        for (s in index.values.sortedWith(compareBy({ it.tag == ALERT_TAG }, { it.size < 4096 }, { it.exp }))) {
            if (total <= MAX_BYTES) break
            drop(s.id)
        }
    }

    private fun drop(id: String) {
        index.remove(id)?.let { total -= it.size; dirty = true }
        File(dir, "$id.bin").delete()
        queue.removeAll { it.id == id }
    }

    @Synchronized fun has(id: String) = index.containsKey(id)
    @Synchronized fun item(id: String) = index[id]
    @Synchronized fun isDone(id: String) = acks.containsKey(id)
    @Synchronized fun body(id: String): ByteArray? = if (index.containsKey(id)) runCatching { File(dir, "$id.bin").readBytes() }.getOrNull() else null
    @Synchronized fun withTag(tag: String): List<Item> = index.values.filter { it.tag == tag }

    /** Courrier fini (remis à son destinataire, ou message effacé) : ne plus le garder ni le redemander. */
    @Synchronized fun forget(id: String) {
        if (!validId(id)) return
        acks[id] = clock() + KEEP_MS + 24 * 3600_000L
        drop(id); partials.remove(id); offers.remove(id)
        dirty = true
    }

    // ---------- Envoyer ----------

    /** Confie un courrier au relais : il part tout de suite, puis à chaque téléphone qui ne l'a pas. */
    @Synchronized fun publish(id: String, tag: String, body: ByteArray, ackHash: String = "", keepMs: Long = KEEP_MS, now: Boolean = true): Boolean {
        if (!validId(id) || body.isEmpty() || body.size > MAX_ITEM) return false
        val it = Item(id, tag, clock() + keepMs, ackHash, body.size, sha(body).take(16))
        if (!store(it, body)) return false
        if (now) enqueue(it, null)                 // sinon : seulement donné aux téléphones à qui il manque
        return true
    }

    private fun store(it: Item, body: ByteArray): Boolean {
        if (index.containsKey(it.id) || acks.containsKey(it.id)) return false
        try { File(dir, it.id + ".bin").writeBytes(body) } catch (_: Exception) { return false }
        index[it.id] = it; total += it.size; dirty = true
        makeRoom()
        return true
    }

    private fun partsOf(size: Int) = (size + PART - 1) / PART

    private fun enqueue(it: Item, parts: List<Int>?) {
        val n = partsOf(it.size)
        val list = if (n <= 1) listOf(-1) else (parts ?: (0 until n).toList())
        val prio = when { it.tag == ALERT_TAG && it.size <= PART -> 0; it.size < 4096 -> 1; it.tag == ALERT_TAG -> 2; else -> 3 }
        for (p in list) if (p < n && queue.none { q -> q.id == it.id && q.part == p }) queue += Job(it.id, p, prio, it.size, order++)
        queue.sortWith(compareBy({ q -> q.prio }, { q -> q.size }, { q -> q.order }))
    }

    @Synchronized fun pending() = queue.size

    /** Envoie le prochain courrier (ou morceau) de la file ; renvoie le nombre d'octets partis, 0 si la file est vide. */
    fun pump(): Int {
        val (h, bytes) = synchronized(this) { next() } ?: return 0
        transmit(h, bytes)
        return bytes.size
    }

    private fun next(): Pair<JSONObject, ByteArray>? {
        while (queue.isNotEmpty()) {
            val j = queue.removeAt(0)
            val it = index[j.id] ?: continue
            val all = body(j.id) ?: continue
            val h = JSONObject().apply {
                put("i", it.id); put("t", it.tag); put("e", it.exp); put("h", it.ackHash)
                put("r", (it.exp - clock()).coerceAtLeast(0))   // durée restante : ne dépend pas de l'heure du téléphone
            }
            if (j.part < 0) return h.put("k", "c") to all
            val from = j.part * PART
            if (from >= all.size) continue
            h.put("k", "cp"); h.put("s", all.size); h.put("p", j.part); h.put("x", it.sum.ifBlank { sha(all).take(16) })
            return h to all.copyOfRange(from, minOf(from + PART, all.size))
        }
        return null
    }

    // ---------- Recevoir ----------

    private fun itemFrom(h: JSONObject, size: Int): Item? {
        val id = h.optString("i"); if (!validId(id) || size !in 1..MAX_ITEM) return null
        val now = clock()
        val exp = if (h.has("r")) now + h.optLong("r").coerceIn(0, KEEP_MS) else h.optLong("e").coerceAtMost(now + KEEP_MS)
        if (exp <= now) return null
        return Item(id, h.optString("t").take(80), exp, h.optString("h"), size, h.optString("x"))
    }

    /** Courrier entier. */
    fun onWhole(h: JSONObject, body: ByteArray) {
        val it = itemFrom(h, body.size)?.copy(sum = sha(body).take(16)) ?: return
        synchronized(this) {
            queue.removeAll { q -> q.id == it.id && q.part < 0 }      // un autre vient de l'envoyer : inutile de le répéter
            if (index.containsKey(it.id) || acks.containsKey(it.id)) return
        }
        complete(it, body)
    }

    /** Morceau d'un gros courrier. */
    fun onPart(h: JSONObject, body: ByteArray) {
        val size = h.optInt("s"); val p = h.optInt("p", -1)
        val it = itemFrom(h, size) ?: return
        val n = partsOf(size)
        if (p !in 0 until n || body.size != minOf(PART, size - p * PART)) return
        val whole = synchronized(this) {
            queue.removeAll { q -> q.id == it.id && q.part == p }
            if (index.containsKey(it.id) || acks.containsKey(it.id)) return
            if (!forMe(it.tag) && total + size > MAX_BYTES) return
            val x = partials[it.id]?.takeIf { x -> x.item.sum == it.sum && x.item.size == size }
                ?: Partial(it, arrayOfNulls(n), 0L).also { x -> partials[it.id] = x }
            x.parts[p] = body; x.last = clock()
            while (partials.size > 1 && partials.values.sumOf { v -> v.bytes() } > PARTIAL_BYTES) {
                partials.remove(partials.values.filter { v -> v !== x }.minByOrNull { v -> v.last }!!.item.id)
            }
            if (x.parts.any { b -> b == null }) {
                // Noter tout de suite ce qui manque : un morceau perdu est redemandé en quelques secondes
                (offers[it.id] ?: Offer(it.tag, size, true, clock()).also { f -> offers[it.id] = f }).seen = clock()
                return
            }
            partials.remove(it.id)
            val out = ByteArray(size); var at = 0
            x.parts.forEach { b -> b!!.copyInto(out, at); at += b.size }
            out
        }
        if (sha(whole).take(16) != it.sum) return                      // morceau abîmé : il sera redemandé
        complete(it, whole)
    }

    private fun complete(it: Item, body: ByteArray) {
        synchronized(this) { offers.remove(it.id); partials.remove(it.id) }
        val keep = if (forMe(it.tag)) onReceived(it, body) else true
        synchronized(this) { if (keep) store(it, body) }
    }

    // ---------- Se mettre d'accord avec les téléphones croisés ----------

    private fun bucket(id: String) = (id.hashCode() and 0x7fffffff) % BUCKETS

    private fun digests(): List<String> {
        val b = Array(BUCKETS) { ArrayList<String>() }
        index.keys.forEach { b[bucket(it)].add(it) }
        return b.map { l -> if (l.isEmpty()) "" else sha(l.sorted().joinToString("|").toByteArray()).take(6) }
    }

    /** Bonjour : résumé de ce que porte ce téléphone. */
    fun hello() {
        val d = synchronized(this) { digests() }
        control(INVENTORY + JSONObject().put("v", 2).put("d", JSONArray(d)).toString())
    }

    private fun list(buckets: Collection<Int>) {
        val out = ArrayList<String>()
        synchronized(this) {
            // Alertes et petits messages d'abord, puis les plus récents
            val items = index.values.filter { bucket(it.id) in buckets }
                .sortedWith(compareBy<Item>({ it.tag != ALERT_TAG }, { it.size >= 4096 }).thenByDescending { it.exp }).take(400)
            items.chunked(4).forEach { c ->
                out += INVENTORY + JSONObject().put("v", 2).put("c", JSONArray().apply {
                    c.forEach { put(JSONObject().put("i", it.id).put("t", it.tag).put("s", it.size)) }
                }).toString()
            }
            // Accusés des messages privés déjà remis
            acks.keys.filter { bucket(it) in buckets }.toList().takeLast(80).chunked(8).forEach { c ->
                out += INVENTORY + JSONObject().put("v", 2).put("a", JSONArray(c)).toString()
            }
        }
        out.forEach(control)
    }

    /** Liste complète, comprise aussi par les anciennes versions de Margey. */
    fun listAll() = list((0 until BUCKETS).toList())

    fun onInventory(o: JSONObject) {
        val now = clock()
        val v2 = o.optInt("v") >= 2
        val differ = ArrayList<Int>()
        synchronized(this) {
            o.optJSONArray("d")?.let { d ->
                val mine = digests()
                for (b in 0 until minOf(BUCKETS, d.length())) {
                    if (mine[b].isNotEmpty() && mine[b] != d.optString(b) && now - lastListed[b] > 8_000) { lastListed[b] = now; differ += b }
                }
            }
            o.optJSONArray("a")?.let { a ->
                for (i in 0 until minOf(a.length(), 200)) {
                    val id = a.optString(i); val s = index[id]
                    // Seuls les messages privés s'effacent par accusé : jamais une alerte ni un message de groupe
                    if (validId(id) && s != null && !isPublic(s.tag)) { acks[id] = now + KEEP_MS; drop(id); dirty = true }
                }
            }
            o.optJSONArray("c")?.let { c ->
                for (i in 0 until minOf(c.length(), 200)) {
                    val x = c.optJSONObject(i) ?: continue
                    val id = x.optString("i"); val size = x.optInt("s"); val tag = x.optString("t")
                    if (!validId(id) || size !in 1..MAX_ITEM || index.containsKey(id) || acks.containsKey(id)) continue
                    if (!forMe(tag) && total + size > MAX_BYTES) continue
                    val f = offers[id]
                    if (f == null) { if (offers.size < 2000) offers[id] = Offer(tag, size, v2, now) } else f.seen = now
                }
            }
        }
        if (differ.isNotEmpty()) list(differ)
        askMissing()
    }

    private fun isPublic(tag: String) = tag == ALERT_TAG || tag.startsWith(GROUP_TAG)

    /** Demande ce qui manque (et le redemande tant que ce n'est pas arrivé). */
    fun askMissing() {
        val now = clock()
        val whole = ArrayList<String>(); val parts = ArrayList<Pair<String, List<Int>>>()
        synchronized(this) {
            val todo = offers.entries
                .filter { (id, f) -> now - f.seen < 3 * 60_000L && now - f.asked > 5_000L + left(id, f) / 12 && now - (partials[id]?.last ?: 0L) > 2_500L }
                .sortedWith(compareBy({ it.value.tag != ALERT_TAG }, { !forMe(it.value.tag) }, { it.value.size }))
            // Peu de gros courriers à la fois, pour ne pas occuper toute la radio
            var big = 0
            for ((id, f) in todo) {
                if (whole.size >= 40) break
                if (f.size <= PART || !f.byParts) { if (f.size > PART && ++big > 3) continue; f.asked = now; whole += id }
                else { if (++big > 3) continue; f.asked = now; parts += id to (partials[id]?.missing() ?: emptyList()) }
            }
        }
        whole.chunked(8).forEach { control(WANT + JSONObject().put("w", JSONArray(it)).toString()) }
        parts.forEach { (id, p) -> control(WANT + JSONObject().put("w", JSONArray()).put("p", JSONObject().put(id, JSONArray(p))).toString()) }
    }

    private fun left(id: String, f: Offer) = f.size - (partials[id]?.bytes() ?: 0)

    /** Reste-t-il quelque chose à redemander ? */
    @Synchronized fun wanting(): Boolean { val now = clock(); return offers.values.any { now - it.seen < 3 * 60_000L } }

    fun onWant(o: JSONObject) {
        synchronized(this) {
            o.optJSONArray("w")?.let { w -> for (i in 0 until minOf(w.length(), 60)) index[w.optString(i)]?.let { enqueue(it, null) } }
            o.optJSONObject("p")?.let { p ->
                p.keys().forEach { id ->
                    val it = index[id] ?: return@forEach
                    val a = p.optJSONArray(id)
                    val list = if (a == null || a.length() == 0) null else (0 until minOf(a.length(), 200)).map { i -> a.optInt(i, -1) }.filter { x -> x >= 0 }
                    enqueue(it, list)
                }
            }
        }
    }

    @Synchronized fun wipe() {
        index.clear(); acks.clear(); partials.clear(); offers.clear(); queue.clear(); total = 0; dirty = false
        dir.listFiles()?.forEach { it.delete() }
    }
}
