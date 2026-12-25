// SPDX-License-Identifier: GPL-3.0-or-later
// Lexique songhay de la section « Apprendre AYNEHA » : assets/lexique.tsv, tiré du lexique 04 de
// Mahamadou Issiaka MAIGA (MAIGUS) par tools/lexique/gen_lexique.js. Ne pas corriger un mot ici :
// corriger le lexique, puis relancer l'outil.
package com.maigus.margey.text

import android.content.Context

/** Un mot : AYNEHA (ordre logique), songhay en lettres latines, français, anglais. */
data class Mot(val ay: String, val latin: String, val fr: String, val en: String) {
    val sens: String get() = if (Lang.current == Lang.EN) en else fr
}

data class ThemeMots(val id: String, val fr: String, val en: String, val mots: List<Mot>) {
    val nom: String get() = if (Lang.current == Lang.EN) en else fr
}

object Lexique {
    /** Thèmes du quotidien : mot du jour, exemples et quiz. */
    private val QUOTIDIEN = setOf(
        "famille", "maison", "vetements", "nourriture", "animaux", "nature", "eau", "agriculture",
        "village", "transport", "couleurs", "temps", "points", "ecole", "loisirs"
    )

    @Volatile private var charge: List<ThemeMots>? = null

    fun themes(ctx: Context): List<ThemeMots> = charge ?: synchronized(this) {
        charge ?: lire(ctx.assets.open("lexique.tsv").bufferedReader(Charsets.UTF_8).use { it.readLines() }).also { charge = it }
    }

    fun lire(lignes: List<String>): List<ThemeMots> {
        val themes = mutableListOf<ThemeMots>()
        var mots = mutableListOf<Mot>()
        for (l in lignes) {
            if (l.isBlank()) continue
            if (l.startsWith("#")) {
                val c = l.drop(1).split('\t')
                mots = mutableListOf()
                themes += ThemeMots(c[0], c[1], c[2], mots)
            } else {
                val c = l.split('\t')
                mots += Mot(c[0], c[1], c[2], c[3])
            }
        }
        return themes
    }

    /** Mots simples du quotidien (un seul mot, une seule forme). */
    fun quotidien(themes: List<ThemeMots>): List<Mot> =
        themes.filter { it.id in QUOTIDIEN }.flatMap { it.mots }.filter { m -> m.ay.codePoints().allMatch { it in 0x10FF86..0x10FFDA } }

    /** Jusqu'à [n] mots qui contiennent [glyphe] ; ceux qui commencent par lui d'abord, puis les plus courts. */
    fun exemples(mots: List<Mot>, glyphe: String, n: Int): List<Mot> =
        mots.filter { glyphe in it.ay }.distinctBy { it.ay }
            .sortedWith(compareBy({ !it.ay.startsWith(glyphe) }, { it.ay.length })).take(n)
}
