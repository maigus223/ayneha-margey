// SPDX-License-Identifier: GPL-3.0-or-later
// Margey - apprendre AYNEHA : lettre et mot du jour, alphabet et formes, mots par thème (lexique 04), quiz
// Concepteur et créateur de AYNEHA : Mahamadou Issiaka MAIGA (MAIGUS)
package com.maigus.margey.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maigus.margey.text.Ay
import com.maigus.margey.text.Lang
import com.maigus.margey.text.Lexique
import com.maigus.margey.text.Mot
import com.maigus.margey.text.ThemeMots

/** L'apprentissage se fait en français ou en anglais (AYNEHA n'est pas encore connu de tous). */
private fun t(fr: String, en: String) = if (Lang.current == Lang.EN) en else fr
private val L_TITLE get() = t("Apprendre AYNEHA", "Learn AYNEHA")
private val L_ALPHA get() = t("Alphabet", "Alphabet")
private val L_TODAY get() = t("Aujourd'hui", "Today")
private val L_DAY get() = t("Lettre du jour", "Letter of the day")
private val L_WORD get() = t("Mot du jour", "Word of the day")
private val L_QUIZ get() = t("Quelle est cette lettre ?", "Which letter is this?")
private val L_OK get() = t("Bonne réponse !", "Correct!")
private val L_NO get() = t("Ce n'est pas ça", "Not quite")
private val L_WORDS get() = t("Mots", "Words")
private val L_QUIZ_TAB get() = t("Quiz", "Quiz")
private val L_EXAMPLES get() = t("Exemples", "Examples")
private val L_FORMS get() = t("Les formes d'une lettre", "The forms of a letter")
private val L_Q_LETTERS get() = t("Lettres", "Letters")
private val L_Q_READ get() = t("Lire", "Read")
private val L_Q_FIND get() = t("Trouver", "Find")
private val L_ASK_READ get() = t("Que veut dire ce mot ?", "What does this word mean?")
private val L_ASK_FIND get() = t("Comment s'écrit ce mot en AYNEHA ?", "How is this word written in AYNEHA?")
private val L_SCORE get() = t("Score", "Score")
private val L_NEXT get() = t("Suivant", "Next")
/** Titre de l'entrée « Apprendre » (toujours en français ou en anglais). */
val LEARN_TITLE: String get() = L_TITLE

/** Une lettre de l'alphabet AYNEHA : glyphe, valeur latine, variantes (glyphe, sorte). */
data class AyLetter(val glyph: String, val latin: String, val variants: List<Pair<String, Int>>)

/** Alphabet AYNEHA (plan 16) : 23 consonnes puis 5 voyelles, et leurs formes précombinées. */
object Alphabet {
    private fun cp(c: Int) = String(Character.toChars(c))
    private val NAMES = listOf("B", "P", "M", "F", "W", "D", "T", "N", "L", "R", "S", "Z", "SH", "TS", "J", "DJ", "GN", "Y", "G", "K", "H", "NG", "A", "E", "I", "O", "U")
    private val LATIN = listOf("b", "p", "m", "f", "w", "d", "t", "n", "l", "r", "s", "z", "sh", "c", "j", "dj", "ɲ", "y", "g", "k", "h", "ŋ", "a", "e", "i", "o", "u")
    private val COMBOS = listOf("A_D", "A_N", "E_D", "E_N", "E_O", "I_D", "I_N", "O_D", "O_N", "O_O", "U_D", "U_N",
        "B_D", "B_M", "P_D", "P_M", "M_D", "M_M", "F_D", "F_M", "W_D", "W_M", "D_D", "D_M", "T_D", "T_M", "N_D", "N_M", "L_D", "L_M", "R_D", "R_M", "S_D", "S_M", "Z_D", "Z_M",
        "SH_D", "TS_D", "J_D", "DJ_D", "DJ_M", "GN_D", "Y_D", "Y_M", "G_D", "G_M", "K_D", "K_M", "NG_D", "NG_M")
    /** 0 = double, 1 = muette, 2 = nasale, 3 = ouverte */
    private fun kind(k: String) = when (k) { "D" -> 0; "M" -> 1; "N" -> 2; else -> 3 }

    val LETTERS: List<AyLetter> = NAMES.mapIndexed { i, n ->
        val vars = COMBOS.withIndex().filter { it.value.substringBefore('_') == n }
            .map { cp(0x10FFA1 + it.index) to kind(it.value.substringAfter('_')) }
        AyLetter(cp(0x10FF86 + i), LATIN[i], vars)
    }
    val DIGITS: List<Pair<String, String>> = (0..9).map { cp(0x10FF7C + it) to it.toString() }

    fun kindName(k: Int) = when (k) { 0 -> t("double", "double"); 1 -> t("muette", "silent"); 2 -> t("nasale", "nasal"); else -> t("ouverte", "open") }

    /** Comment se lit chaque forme. */
    fun kindHelp(k: Int) = when (k) {
        0 -> t("La lettre compte deux fois.", "The letter counts twice.")
        1 -> t("Consonne qui n'est pas suivie d'une voyelle.", "Consonant not followed by a vowel.")
        2 -> t("Voyelle prononcée par le nez.", "Vowel pronounced through the nose.")
        else -> t("Voyelle ouverte : ɛ comme dans « mère », ɔ comme dans « port ».", "Open vowel: ɛ as in \"bed\", ɔ as in \"port\".")
    }

    private val NASALES = mapOf("a" to "ã", "e" to "ẽ", "i" to "ĩ", "o" to "õ", "u" to "ũ")
    /** Valeur latine de chaque caractère AYNEHA, comme dans le lexique. */
    val VALEURS: Map<Int, String> = buildMap {
        LETTERS.forEach { l ->
            put(l.glyph.codePointAt(0), l.latin)
            l.variants.forEach { (g, k) ->
                put(g.codePointAt(0), when (k) { 0 -> l.latin + l.latin; 1 -> l.latin; 2 -> NASALES.getValue(l.latin); else -> if (l.latin == "e") "ɛ" else "ɔ" })
            }
        }
    }

    private fun day() = (System.currentTimeMillis() / 86_400_000L).toInt()
    fun letterOfDay() = LETTERS[Math.floorMod(day(), LETTERS.size)]
    fun wordOfDay(mots: List<Mot>): Mot = mots[Math.floorMod(day() * 7 + 3, mots.size)]
}

@Composable
private fun Glyph(s: String, size: Float, color: androidx.compose.ui.graphics.Color = M.Fg) {
    Text(rtl(s), style = TextStyle(fontFamily = AynehaFont, fontSize = (size * AY_SCALE).sp, color = color))
}

@Composable
private fun LearnCard(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(M.Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AyText(title, size = 20.sp, color = M.Orange)
        content()
    }
}

@Composable
fun LearnScreen(onBack: () -> Unit) {
    // Toujours de gauche à droite (français / anglais), même si l'interface est en AYNEHA
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        LearnContent(onBack)
    }
}

@Composable
private fun LearnContent(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val themes = remember { Lexique.themes(ctx) }
    val quotidien = remember { Lexique.quotidien(themes) }
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<AyLetter?>(null) }
    var theme by remember { mutableStateOf<ThemeMots?>(null) }
    val inTheme = tab == 2 && theme != null
    BackHandler(enabled = inTheme) { theme = null }
    Column(Modifier.fillMaxSize()) {
        SubHeader(title = L_TITLE, onBack = { if (inTheme) theme = null else onBack() })
        Tabs(listOf(L_TODAY, L_ALPHA, L_WORDS, L_QUIZ_TAB), tab, Modifier.padding(12.dp)) { if (it == 2) theme = null; tab = it }
        if (tab == 2) {
            Box(Modifier.weight(1f)) { theme?.let { WordList(it) } ?: ThemeList(themes) { theme = it } }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (tab) {
                    0 -> TodayTab(quotidien)
                    1 -> AlphabetTab(selected, quotidien) { selected = it }
                    else -> QuizTab(quotidien)
                }
                Box(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun Tabs(labels: List<String>, current: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (current == i) M.Orange else M.Key)
                    .clickable { onSelect(i) }.padding(horizontal = 4.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) { AyText(label, size = 15.sp, color = if (current == i) M.Ink else M.Fg, align = TextAlign.Center, maxLines = 2) }
        }
    }
}

/** Un mot du lexique : AYNEHA, songhay en lettres latines, sens. */
@Composable
private fun WordLines(m: Mot, size: Float = 28f) {
    Glyph(m.ay, size, M.Orange)
    Text(m.latin, style = TextStyle(fontSize = 19.sp, color = M.Fg))
    Text(m.sens, style = TextStyle(fontSize = 16.sp, color = M.Muted))
}

/** Le mot lettre par lettre, de droite à gauche comme on le lit en AYNEHA. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Spelling(m: Mot) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            m.ay.codePoints().toArray().forEach { cp ->
                val v = Alphabet.VALEURS[cp]
                if (v == null) Box(Modifier.padding(horizontal = 4.dp)) else Column(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(M.Key).padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Glyph(String(Character.toChars(cp)), 22f)
                    Text(v, style = TextStyle(fontSize = 14.sp, color = M.Muted))
                }
            }
        }
    }
}

@Composable
private fun LetterDetail(l: AyLetter, mots: List<Mot>) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Glyph(l.glyph, 54f, M.Orange)
        Text(l.latin, style = TextStyle(fontSize = 34.sp, color = M.Fg))
    }
    l.variants.forEach { (g, k) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Glyph(g, 34f)
            AyText(Alphabet.kindName(k), size = 17.sp, color = M.Muted)
        }
    }
    val ex = remember(l) { Lexique.exemples(mots, l.glyph, 3) }
    if (ex.isNotEmpty()) {
        AyText(L_EXAMPLES, size = 17.sp, color = M.Orange)
        ex.forEach { ExampleRow(it) }
    }
}

@Composable
private fun ExampleRow(m: Mot) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(m.latin, style = TextStyle(fontSize = 17.sp, color = M.Fg))
            Text(m.sens, style = TextStyle(fontSize = 15.sp, color = M.Muted))
        }
        Glyph(m.ay, 24f)
    }
}

@Composable
private fun TodayTab(mots: List<Mot>) {
    val l = Alphabet.letterOfDay()
    LearnCard(L_DAY) { LetterDetail(l, mots) }
    val w = remember { Alphabet.wordOfDay(mots) }
    LearnCard(L_WORD) {
        WordLines(w, 34f)
        Spelling(w)
    }
}

@Composable
private fun AlphabetTab(selected: AyLetter?, mots: List<Mot>, onSelect: (AyLetter?) -> Unit) {
    if (selected != null) {
        LearnCard(L_ALPHA) { LetterDetail(selected, mots) }
    }
    // Grille : 5 lettres par ligne, toujours de droite à gauche comme l'écriture AYNEHA
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (Alphabet.LETTERS.map { it.glyph to it.latin } + Alphabet.DIGITS).chunked(5).forEachIndexed { row, chunk ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    chunk.forEachIndexed { col, (g, latin) ->
                        val letter = Alphabet.LETTERS.getOrNull(row * 5 + col)
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (letter != null && letter == selected) M.Orange else M.Card)
                                .clickable { onSelect(letter) }.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Glyph(g, 26f)
                            Text(latin, style = TextStyle(fontSize = 14.sp, color = M.Muted))
                        }
                    }
                    repeat(5 - chunk.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
    // Les quatre formes, chacune avec un mot du lexique
    LearnCard(L_FORMS) {
        (0..3).forEach { k ->
            val ex = remember(k) {
                Alphabet.LETTERS.flatMap { it.variants }.filter { it.second == k }.flatMap { Lexique.exemples(mots, it.first, 1) }.minByOrNull { it.ay.length }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AyText(Alphabet.kindName(k), size = 18.sp)
                Text(Alphabet.kindHelp(k), style = TextStyle(fontSize = 15.sp, color = M.Muted))
            }
            ex?.let { ExampleRow(it) }
        }
    }
}

@Composable
private fun ThemeList(themes: List<ThemeMots>, onOpen: (ThemeMots) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(themes, key = { it.id }) { th ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(M.Card).clickable { onOpen(th) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AyText(th.nom, Modifier.weight(1f), size = 18.sp)
                Text(th.mots.size.toString(), style = TextStyle(fontSize = 16.sp, color = M.Orange))
            }
        }
    }
}

/** Les mots d'un thème ; toucher un mot l'épelle lettre par lettre. */
@Composable
private fun WordList(theme: ThemeMots) {
    var open by remember(theme) { mutableIntStateOf(-1) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { AyText(theme.nom, size = 20.sp, color = M.Orange) }
        items(theme.mots.size) { i ->
            val m = theme.mots[i]
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(M.Card).clickable { open = if (open == i) -1 else i }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                WordLines(m)
                if (open == i) Spelling(m)
            }
        }
    }
}

@Composable
private fun QuizTab(mots: List<Mot>) {
    var game by remember { mutableIntStateOf(0) }
    Tabs(listOf(L_Q_LETTERS, L_Q_READ, L_Q_FIND), game) { game = it }
    when (game) {
        0 -> LetterQuiz()
        1 -> androidx.compose.runtime.key(1) { WordQuiz(mots, find = false) }
        else -> androidx.compose.runtime.key(2) { WordQuiz(mots, find = true) }
    }
}

/** Quatre mots dont l'écriture et le sens sont tous différents ; le premier est la réponse. */
private fun drawWords(mots: List<Mot>): List<Mot> =
    mots.shuffled().distinctBy { it.ay }.distinctBy { it.fr }.distinctBy { it.en }.take(4)

/** Lire : le mot en AYNEHA, choisir son sens. Trouver ([find]) : le sens, choisir le mot en AYNEHA. */
@Composable
private fun WordQuiz(mots: List<Mot>, find: Boolean) {
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var answered by remember { mutableStateOf<Mot?>(null) }
    val four = remember(round) { drawWords(mots) }
    val options = remember(round) { four.shuffled() }
    val target = four.first()
    LearnCard(if (find) L_ASK_FIND else L_ASK_READ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            if (find) Text(target.sens, style = TextStyle(fontSize = 26.sp, color = M.Orange, textAlign = TextAlign.Center))
            else Glyph(target.ay, 40f, M.Orange)
        }
        options.forEach { opt ->
            val bg = when {
                answered == null -> M.Key
                opt == target -> M.Green
                opt == answered -> M.Red
                else -> M.Key
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg).clickable(enabled = answered == null) {
                    answered = opt; total++; if (opt == target) score++
                }.padding(horizontal = 12.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                if (find) Glyph(opt.ay, 26f)
                else Text(opt.sens, style = TextStyle(fontSize = 18.sp, color = M.Fg, textAlign = TextAlign.Center))
            }
        }
        answered?.let { a ->
            AyText(if (a == target) L_OK else L_NO, size = 20.sp, color = if (a == target) M.Green else M.Red)
            WordLines(target, 26f)
            Spelling(target)
            OrangeButton(L_NEXT) { answered = null; round++ }
        }
        AyText(L_SCORE + " : $score/$total", size = 17.sp, color = M.Muted)
    }
}

@Composable
private fun LetterQuiz() {
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var answered by remember { mutableStateOf<Int?>(null) }
    val q = remember(round) {
        val letters = Alphabet.LETTERS.shuffled()
        val target = letters[0]
        Triple(target, (letters.take(4)).shuffled(), round)
    }
    val target = q.first
    LearnCard(L_QUIZ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Glyph(target.glyph, 72f, M.Orange) }
        q.second.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { opt ->
                    val idx = q.second.indexOf(opt)
                    val bg = when {
                        answered == null -> M.Key
                        opt == target -> M.Green
                        idx == answered -> M.Red
                        else -> M.Key
                    }
                    Box(
                        Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(14.dp)).background(bg).clickable(enabled = answered == null) {
                            answered = idx; total++; if (opt == target) score++
                        },
                        contentAlignment = Alignment.Center
                    ) { Text(opt.latin, style = TextStyle(fontSize = 24.sp, color = M.Fg)) }
                }
            }
        }
        answered?.let { a ->
            AyText(if (q.second[a] == target) L_OK else L_NO, size = 20.sp, color = if (q.second[a] == target) M.Green else M.Red)
            OrangeButton(L_NEXT) { answered = null; round++ }
        }
        AyText(L_SCORE + " : $score/$total", size = 17.sp, color = M.Muted)
    }
}
