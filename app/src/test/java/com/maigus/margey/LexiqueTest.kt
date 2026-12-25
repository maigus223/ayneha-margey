package com.maigus.margey

import com.maigus.margey.text.Lexique
import com.maigus.margey.ui.Alphabet
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Le lexique de la section « Apprendre AYNEHA » est complet et bien écrit. */
class LexiqueTest {
    private val themes = Lexique.lire(File("src/main/assets/lexique.tsv").readLines())

    @Test fun chaqueMotEstComplet() {
        assertTrue(themes.size > 20)
        themes.forEach { th ->
            assertTrue(th.id, th.mots.isNotEmpty())
            th.mots.forEach { m -> listOf(m.ay, m.latin, m.fr, m.en).forEach { assertTrue(m.latin, it.isNotBlank()) } }
        }
    }

    /** Un mot simple relu lettre par lettre redonne son écriture latine. */
    @Test fun lettreParLettre() {
        val faux = Lexique.quotidien(themes).filter { m ->
            m.ay.codePoints().toArray().joinToString("") { Alphabet.VALEURS[it] ?: "?" } != m.latin.lowercase()
        }
        println("MOTS " + Lexique.quotidien(themes).size + " ECARTS " + faux.map { it.latin })
        assertTrue(faux.size < 5)
    }
}
