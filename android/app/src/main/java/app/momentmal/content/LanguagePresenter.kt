package app.momentmal.content

import kotlin.random.Random

/**
 * Cards of "lengua" decks (a foreign language explained in Spanish, e.g. French).
 * Labels are Spanish because the explanations are; the foreign text is read aloud in the deck's language.
 */
class LanguagePresenter(private val catalog: Catalog) {

    private val notesByDeck: Map<String, List<LgNote>> = catalog.cards.filterIsInstance<LgCard>()
        .distinctBy { it.note.id }.groupBy({ it.deckId }, { it.note })

    /** Other notes of type [T], same deck first (so engineering terms compete with engineering terms). */
    private inline fun <reified T : LgNote> pool(card: LgCard, rnd: Random): List<T> {
        val same = notesByDeck[card.deckId].orEmpty().filterIsInstance<T>().filter { it.id != card.note.id }.shuffled(rnd)
        val rest = notesByDeck.filterKeys { it != card.deckId }.values.flatten().filterIsInstance<T>().shuffled(rnd)
        return same + rest
    }

    // ---------------- flashcards ----------------

    fun flashcard(card: LgCard): Flashcard {
        val n = card.note
        val lang = card.lang
        fun fr(text: String, style: BlockStyle = BlockStyle.BIG) = Block(text, style, speak = true, lang = lang)
        val toEs = card.direction == "fr-es"
        return when (n) {
            is Vocab -> {
                val foreign = listOfNotNull(fr(n.palabra), n.formas?.let { fr(it, BlockStyle.BODY) })
                val extra = buildList {
                    n.quebec?.let { add(Block("En Quebec: $it", BlockStyle.HINT)) }
                    n.ejemplo?.let { addExample(it, lang) }
                    n.notes?.let { add(Block(it, BlockStyle.HINT)) }
                }
                when (card.direction) {
                    "genero" -> Flashcard(
                        front = listOf(label("${deckName(card)} · ¿Masculino o femenino?"), fr(n.nucleo ?: n.palabra)),
                        back = listOf(fr(n.palabra), Block(generoLabel(n.genero), BlockStyle.BODY), Block(n.es, BlockStyle.MUTED)),
                    )
                    else -> if (toEs) Flashcard(
                        front = listOf(label("${deckName(card)} · ¿Qué significa?")) + foreign,
                        back = listOf(Block(n.es, BlockStyle.BIG)) + extra,
                    ) else Flashcard(
                        front = listOf(label("${deckName(card)} · ¿En francés?"), Block(n.es, BlockStyle.BIG)),
                        back = foreign + extra,
                    )
                }
            }
            is Expresion -> {
                val kind = listOfNotNull("Expresión", n.region, n.registro).joinToString(" · ")
                val foreign = listOf(fr(n.fr), Block("Literal: ${n.literal}", BlockStyle.MUTED))
                val extra = buildList {
                    n.ejemplo?.let { addExample(it, lang) }
                    n.notes?.let { add(Block(it, BlockStyle.HINT)) }
                }
                if (toEs) Flashcard(listOf(label("$kind · ¿Qué significa?")) + foreign, listOf(Block(n.es, BlockStyle.BIG)) + extra)
                else Flashcard(listOf(label("$kind · ¿Cómo se dice?"), Block(n.es, BlockStyle.BIG)), foreign + extra)
            }
            is Gramatica -> Flashcard(
                front = listOf(label(listOfNotNull("Gramática", n.tema, n.nivel).joinToString(" · ")), Block(n.frase, BlockStyle.BIG)),
                back = buildList {
                    add(fr(Presenter.fill(n.frase, n.solucion)))
                    add(Block(n.explicacion, BlockStyle.BODY))
                    add(Block(n.es, BlockStyle.MUTED))
                    n.notes?.let { add(Block(it, BlockStyle.HINT)) }
                },
            )
            is Concepto -> Flashcard(
                front = listOf(label(listOfNotNull("Gramática", n.tema, n.nivel).joinToString(" · ")), Block(n.pregunta, BlockStyle.BIG)),
                back = buildList {
                    add(Block(n.respuesta, BlockStyle.BODY))
                    n.ejemplo?.let { addExample(it, lang) }
                    n.notes?.let { add(Block(it, BlockStyle.HINT)) }
                },
            )
            is Lectura -> {
                val q = card.pregunta!!
                Flashcard(
                    front = listOf(label("Lectura · ${n.titulo}"), fr(n.texto, BlockStyle.BODY), Block(q.pregunta, BlockStyle.BIG)),
                    back = buildList {
                        add(fr(q.respuesta))
                        n.dato?.let { add(Block(it, BlockStyle.HINT)) }
                        add(Block(n.es, BlockStyle.MUTED))
                    },
                )
            }
        }
    }

    // ---------------- multiple choice ----------------

    fun mcq(card: LgCard, flash: Flashcard, rnd: Random): Mcq? {
        val n = card.note
        val toEs = card.direction == "fr-es"
        return when (n) {
            is Vocab -> if (card.direction == "genero") {
                val opts = listOf(generoLabel("m"), generoLabel("f"))
                Mcq(flash.front, opts, if (n.genero == "f") 1 else 0, flash.back)
            } else {
                val right = if (toEs) n.es else n.palabra
                val others = pool<Vocab>(card, rnd).map { if (toEs) it.es else it.palabra }
                build(flash.front, right, pickDistinct(others, right, 3), flash.back, rnd)
            }
            is Expresion -> {
                val right = if (toEs) n.es else n.fr
                val others = pool<Expresion>(card, rnd).map { if (toEs) it.es else it.fr }
                build(flash.front, right, pickDistinct(others, right, 3), flash.back, rnd)
            }
            is Gramatica -> build(flash.front, n.solucion.joinToString(" … "), n.distractores.map { it.joinToString(" … ") }, flash.back, rnd)
            is Concepto -> build(flash.front, n.corto, n.distractores, flash.back, rnd)
            is Lectura -> {
                val q = card.pregunta!!
                build(flash.front, q.respuesta, q.distractores, flash.back, rnd)
            }
        }
    }

    // ---------------- helpers ----------------

    private fun deckName(card: LgCard) = catalog.decks.firstOrNull { it.id == card.deckId }?.name.orEmpty()

    private fun label(t: String) = Block(t, BlockStyle.LABEL)

    private fun MutableList<Block>.addExample(e: Ejemplo, lang: String) {
        add(Block(e.fr, BlockStyle.EXAMPLE_DE, speak = true, lang = lang))
        add(Block(e.es, BlockStyle.EXAMPLE_ES))
    }

    private fun build(prompt: List<Block>, right: String, wrong: List<String>, explanation: List<Block>, rnd: Random): Mcq? {
        if (wrong.size < 2) return null
        val opts = (wrong.take(3) + right).shuffled(rnd)
        return Mcq(prompt, opts, opts.indexOf(right), explanation)
    }

    private fun pickDistinct(candidates: List<String>, right: String, n: Int) =
        candidates.filter { it != right }.distinct().take(n)

    companion object {
        fun generoLabel(g: String?) = if (g == "f") "femenino · la / une" else "masculino · le / un"
    }
}
