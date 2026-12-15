package app.momentmal

import app.momentmal.content.BlockStyle
import app.momentmal.content.Catalog
import app.momentmal.content.Lang
import app.momentmal.content.LgCard
import app.momentmal.content.Presenter
import app.momentmal.content.Vocab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** The generic "lengua" deck format (used by the French edition). */
class LanguageDeckTest {

    private val manifest = """
        { "version": 1, "decks": [
          { "id": "voc", "name": "Vocabulario", "file": "voc.json", "weight": 0.5, "format": "lengua", "lang": "fr" },
          { "id": "lec", "name": "Lecturas", "file": "lec.json", "weight": 0.5, "format": "lengua", "lang": "fr-CA" } ] }
    """
    private val voc = """
        { "deck": "voc", "notes": [
          { "id":"fr-voc-001","type":"vocab","nivel":"A1","stufe":1,"tags":["casa"],"directions":["fr-es","es-fr"],
            "palabra":"la maison","genero":"f","nucleo":"maison","es":"la casa",
            "ejemplo":{"fr":"Notre maison est grande.","es":"Nuestra casa es grande."} },
          { "id":"fr-voc-002","type":"vocab","nivel":"A1","stufe":1,"tags":["casa"],"directions":["fr-es","es-fr"],
            "palabra":"le pont","genero":"m","nucleo":"pont","es":"el puente" },
          { "id":"fr-voc-003","type":"vocab","nivel":"A1","stufe":1,"tags":["verbos"],"directions":["fr-es"],
            "palabra":"venir","es":"venir","formas":"je viens · ils viennent" },
          { "id":"fr-voc-004","type":"vocab","nivel":"A1","stufe":1,"tags":["casa"],"directions":["fr-es"],
            "palabra":"l'eau (f.)","genero":"f","nucleo":"eau","es":"el agua" },
          { "id":"fr-gram-001","type":"gramatica","nivel":"B1","stufe":2,"tags":["subjonctif"],"directions":["cloze"],
            "tema":"Subjonctif","frase":"Il faut que tu ___ à l'heure.","solucion":["sois"],
            "distractores":[["es"],["seras"],["étais"]],"explicacion":"Il faut que + subjuntivo.","es":"Tienes que llegar a tiempo." },
          { "id":"fr-exp-001","type":"expresion","nivel":"B1","stufe":2,"tags":["quebec"],"directions":["fr-es","es-fr"],
            "fr":"Lâche pas la patate !","literal":"¡No sueltes la papa!","es":"¡No te rindas!","region":"Quebec","registro":"coloquial" } ] }
    """
    private val lec = """
        { "deck": "lec", "notes": [
          { "id":"fr-lec-001","type":"lectura","nivel":"B1","stufe":2,"tags":["montreal"],"directions":["preguntas"],
            "titulo":"Le métro","texto":"Le métro de Montréal roule sur des pneus.","es":"El metro de Montreal rueda sobre neumáticos.",
            "dato":"¿Sabías que…?",
            "preguntas":[
              {"id":"q1","pregunta":"Sur quoi roule le métro ?","respuesta":"Sur des pneus.","distractores":["Sur des rails en bois.","Sur la neige.","Sur l'eau."]},
              {"id":"q2","pregunta":"Où ?","respuesta":"À Montréal.","distractores":["À Paris.","À Lyon.","À Québec."]} ] } ] }
    """

    private val files = mapOf("manifest.json" to manifest, "voc.json" to voc, "lec.json" to lec)
    private val catalog = Catalog.load { files.getValue(it) }
    private val presenter = Presenter(catalog)

    @Test
    fun expandsDirectionsGenderAndQuestions() {
        val ids = catalog.cards.map { it.id }.toSet()
        // two directions + automatic gender card
        assertTrue(listOf("fr-voc-001#fr-es", "fr-voc-001#es-fr", "fr-voc-001#genero").all { it in ids })
        // no gender card without genero/nucleo
        assertTrue("fr-voc-003#genero" !in ids)
        assertTrue("fr-gram-001#cloze" in ids)
        assertTrue("fr-lec-001#q1" in ids && "fr-lec-001#q2" in ids)
        assertEquals("fr-CA", (catalog.byId.getValue("fr-lec-001#q1") as LgCard).lang)
    }

    @Test
    fun genderCardAsksMasculineOrFeminine() {
        val card = catalog.byId.getValue("fr-voc-004#genero")
        val mcq = presenter.mcq(card, Lang.ES, Random(1))!!
        assertEquals(2, mcq.options.size)
        assertTrue(mcq.options[mcq.correct].startsWith("femenino"))
        // the bare noun hides the elided article
        assertEquals("eau", presenter.flashcard(card, Lang.ES).front.last().text)
    }

    @Test
    fun foreignTextIsReadInTheDeckLanguage() {
        val fc = presenter.flashcard(catalog.byId.getValue("fr-voc-001#fr-es"), Lang.ES)
        val word = fc.front.first { it.style == BlockStyle.BIG }
        assertTrue(word.speak)
        assertEquals("fr", word.lang)
        val back = presenter.flashcard(catalog.byId.getValue("fr-gram-001#cloze"), Lang.ES).back
        assertEquals("Il faut que tu sois à l'heure.", back.first().text)
    }

    @Test
    fun mcqsUseTheRightAnswer() {
        val cloze = presenter.mcq(catalog.byId.getValue("fr-gram-001#cloze"), Lang.ES, Random(2))!!
        assertEquals("sois", cloze.options[cloze.correct])
        val q = presenter.mcq(catalog.byId.getValue("fr-lec-001#q1"), Lang.ES, Random(3))!!
        assertEquals("Sur des pneus.", q.options[q.correct])
        val vocab = presenter.mcq(catalog.byId.getValue("fr-voc-001#fr-es"), Lang.ES, Random(4))!!
        assertEquals("la casa", vocab.options[vocab.correct])
        assertEquals(4, vocab.options.toSet().size)
    }

    /** The real French content repo, when it is checked out next to android/. */
    @Test
    fun frenchContentRendersEveryCard() {
        val root = File("../../content-fr")
        assumeTrue(File(root, "manifest.json").exists())
        val fr = Catalog.load { File(root, it).readText() }
        val p = Presenter(fr)
        assertTrue(fr.cards.size > 500)
        assertTrue(fr.cards.all { it is LgCard })
        for (card in fr.cards) {
            val fc = p.flashcard(card, Lang.ES)
            assertTrue(card.id, fc.front.isNotEmpty() && fc.back.isNotEmpty())
            val mcq = p.mcq(card, Lang.ES, Random(card.id.hashCode()))
            assertNotNull(card.id, mcq)
            mcq!!
            assertEquals(card.id, mcq!!.options.size, mcq.options.toSet().size)
        }
        val genders = fr.cards.filterIsInstance<LgCard>().count { it.direction == "genero" && it.note is Vocab }
        assertTrue(genders > 100)
    }
}
