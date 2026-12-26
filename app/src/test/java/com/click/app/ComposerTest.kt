package com.click.app

import com.click.app.engine.Box
import com.click.app.engine.Composer
import com.click.app.engine.Guidance
import com.click.app.engine.Saliency
import com.click.app.engine.Subject
import com.click.app.engine.Suggestion
import com.click.app.engine.SuggestionTracker
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs

class ComposerTest {
    private val w = 36
    private val h = 48
    private val rnd = Random(1)

    private fun base(v: Float = 60f, noise: Double = 2.0) =
        FloatArray(w * h) { (v + rnd.nextGaussian() * noise).toFloat() }

    private fun blob(l: FloatArray, cx: Float, cy: Float, r: Float, v: Float = 230f): FloatArray {
        for (y in 0 until h) for (x in 0 until w) {
            val dx = (x + 0.5f) / w - cx
            val dy = (y + 0.5f) / h - cy
            if (dx * dx + dy * dy < r * r) l[y * w + x] = v
        }
        return l
    }

    private fun run(l: FloatArray, subjects: List<Subject> = emptyList()): Suggestion? =
        Composer().best(Saliency.compute(l, w, h, subjects), subjects)

    @Test fun scenaPiattaNessunConsiglio() {
        assertNull(run(base()))
    }

    @Test fun soggettoGiaSulTerzoVaBene() {
        val s = run(blob(base(), 1f / 3f, 1f / 3f, 0.07f))!!
        assertTrue("dovrebbe tenere tutto il quadro: ${s.crop}", Guidance.of(s.crop).aligned)
    }

    @Test fun soggettoAlBordoSpostaIlRettangolo() {
        val s = run(blob(base(), 0.12f, 0.5f, 0.07f))!!
        assertTrue("il rettangolo va verso sinistra: ${s.crop}", s.crop.cx < 0.45f)
        assertTrue(s.crop.contains(Box(0.05f, 0.43f, 0.19f, 0.57f), tol = 0.02f))
        assertTrue(Guidance.of(s.crop).wantsMove)
    }

    @Test fun voltoDecentratoNonVieneTagliato() {
        val face = Subject(Box(0.05f, 0.45f, 0.30f, 0.62f), 1.3f, isFace = true)
        val s = run(base(120f, 6.0), listOf(face))!!
        assertTrue("volto intero nel ritaglio: ${s.crop}", s.crop.contains(face.box, tol = 0.01f))
        assertTrue(s.crop.cx < 0.45f)
        assertTrue(s.score > s.frameScore)
    }

    @Test fun orizzonteAMetaVaSulTerzo() {
        val l = base(200f)
        for (y in h / 2 until h) for (x in 0 until w) l[y * w + x] = (80 + rnd.nextGaussian() * 25).toFloat()
        val map = Saliency.compute(l, w, h, emptyList())
        assertNotNull(map.horizon)
        assertTrue(abs(map.horizon!! - 0.5f) < 0.05f)
        val s = Composer().best(map, emptyList())!!
        val hv = (map.horizon!! - s.crop.t) / s.crop.h
        assertTrue("orizzonte vicino a un terzo: $hv", abs(hv - 1f / 3f) < 0.08f || abs(hv - 2f / 3f) < 0.08f)
    }

    @Test fun trackerNonSaltella() {
        val t = SuggestionTracker()
        val a = Box(0f, 0f, 0.8f, 0.8f)
        t.update(Suggestion(a, 0.5f, 0.3f)) { 0.5f }
        // un rettangolo appena migliore non deve far cambiare idea
        val r = t.update(Suggestion(Box(0.2f, 0.2f, 1f, 1f), 0.51f, 0.3f)) { 0.5f }
        assertTrue(r == a)
    }
}

class DetailTest {
    @Test fun trovaIlSoggettoIsolato() {
        val w = 36; val h = 48
        val rnd = Random(3)
        val l = FloatArray(w * h) { i -> if (i / w < 26) (150 + rnd.nextGaussian() * 2).toFloat() else (90 + rnd.nextGaussian() * 12).toFloat() }
        for (y in 28 until 36) for (x in 6 until 11) l[y * w + x] = 40f
        val b = Composer().detail(Saliency.compute(l, w, h, emptyList()), emptyList())!!
        assertTrue("riquadro sul soggetto: $b", b.cx in 0.1f..0.4f && b.cy in 0.45f..0.8f && b.w <= 0.5f)
    }
}
