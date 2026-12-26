package com.click.app.poses

import kotlin.math.cos
import kotlin.math.sin

/**
 * Un manichino descritto da posizione del bacino e angoli delle ossa.
 * Angoli in gradi sullo schermo: 0 = verso il basso, 90 = verso destra, -90 = verso sinistra, 180 = in alto.
 * Unità: 1 = altezza di una persona in piedi.
 */
data class Figure(
    val x: Float,
    val y: Float,
    /** Inclinazione del busto (positivo = verso destra). */
    val lean: Float = 0f,
    val head: Float = 0f,
    val lArm: Float = -8f, val lFore: Float = -4f,
    val rArm: Float = 8f, val rFore: Float = 4f,
    val lThigh: Float = -4f, val lShin: Float = -2f,
    val rThigh: Float = 4f, val rShin: Float = 2f,
    val scale: Float = 1f,
) {
    /** La stessa figura vista allo specchio. */
    fun mirrored() = copy(
        x = -x, lean = -lean, head = -head,
        lArm = -rArm, lFore = -rFore, rArm = -lArm, rFore = -lFore,
        lThigh = -rThigh, lShin = -rShin, rThigh = -lThigh, rShin = -lShin,
    )
}

enum class PoseGroup(val label: String) { HER("Lei"), HIM("Lui"), COUPLE("Coppie"), FRIENDS("Amici") }

data class Pose(val id: String, val name: String, val group: PoseGroup, val figures: List<Figure>)

/** Segmenti pronti da disegnare, in unità-persona. */
class Skeleton(
    val head: Pair<Float, Float>,
    val headR: Float,
    val neck: Pair<Float, Float>,
    val torso: List<Pair<Float, Float>>,
    val arms: List<List<Pair<Float, Float>>>,
    val legs: List<List<Pair<Float, Float>>>,
    val s: Float,
)

object Poses {
    private const val TORSO = 0.30f
    private const val NECK = 0.05f
    private const val HEAD_R = 0.065f
    private const val UPPER = 0.165f
    private const val FORE = 0.15f
    private const val THIGH = 0.23f
    private const val SHIN = 0.22f
    private const val SHOULDER = 0.095f
    private const val HIP = 0.055f

    private fun dir(deg: Float): Pair<Float, Float> {
        val r = Math.toRadians(deg.toDouble())
        return sin(r).toFloat() to cos(r).toFloat()
    }

    private fun Pair<Float, Float>.plus(d: Pair<Float, Float>, len: Float) = (first + d.first * len) to (second + d.second * len)

    fun skeleton(f: Figure): Skeleton {
        val s = f.scale
        val hip = f.x to f.y
        val up = dir(180f - f.lean)
        val leanRad = Math.toRadians(f.lean.toDouble())
        val perp = cos(leanRad).toFloat() to sin(leanRad).toFloat()
        val chest = hip.plus(up, TORSO * s)
        val lSh = chest.plus(perp, -SHOULDER * s)
        val rSh = chest.plus(perp, SHOULDER * s)
        val lHip = hip.plus(perp, -HIP * s)
        val rHip = hip.plus(perp, HIP * s)
        val neckTop = chest.plus(dir(180f - f.lean - f.head), NECK * s)
        val head = neckTop.plus(dir(180f - f.lean - f.head), HEAD_R * 0.9f * s)

        fun limb(start: Pair<Float, Float>, a: Float, b: Float, l1: Float, l2: Float): List<Pair<Float, Float>> {
            val mid = start.plus(dir(a), l1 * s)
            return listOf(start, mid, mid.plus(dir(b), l2 * s))
        }
        return Skeleton(
            head = head,
            headR = HEAD_R * s,
            neck = neckTop,
            torso = listOf(lSh, rSh, rHip, lHip),
            arms = listOf(limb(lSh, f.lArm, f.lFore, UPPER, FORE), limb(rSh, f.rArm, f.rFore, UPPER, FORE)),
            legs = listOf(limb(lHip, f.lThigh, f.lShin, THIGH, SHIN), limb(rHip, f.rThigh, f.rShin, THIGH, SHIN)),
            s = s,
        )
    }

    /** Bordi della posa (minX, minY, maxX, maxY), per centrarla e scalarla. */
    fun bounds(p: Pose): FloatArray {
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (f in p.figures) {
            val k = skeleton(f)
            val pts = k.torso + k.arms.flatten() + k.legs.flatten() + listOf(k.neck)
            for ((x, y) in pts) { minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y) }
            minX = minOf(minX, k.head.first - k.headR); maxX = maxOf(maxX, k.head.first + k.headR)
            minY = minOf(minY, k.head.second - k.headR); maxY = maxOf(maxY, k.head.second + k.headR)
        }
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    // ---- pezzi ricorrenti ----
    private fun standing(x: Float, lean: Float = 0f) = Figure(x, 0.55f, lean)

    private fun walking(x: Float, flip: Boolean = false): Figure {
        val f = Figure(0f, 0.56f, lean = 2f,
            lArm = 22f, lFore = 30f, rArm = -20f, rFore = -10f,
            lThigh = -22f, lShin = -30f, rThigh = 18f, rShin = 4f)
        return (if (flip) f.mirrored() else f).copy(x = x)
    }

    private fun floor(x: Float, faceLeft: Boolean = true): Figure {
        val f = Figure(0f, 0.92f, lean = 12f, lArm = -125f, lFore = -70f, rArm = -110f, rFore = -60f,
            lThigh = -135f, lShin = -15f, rThigh = -118f, rShin = -5f)
        return (if (faceLeft) f else f.mirrored()).copy(x = x)
    }

    private fun chair(x: Float, faceLeft: Boolean = true): Figure {
        val k = if (faceLeft) -1f else 1f
        return Figure(x, 0.78f, lean = -4f * k,
            lArm = 25f * k, lFore = 70f * k, rArm = 20f * k, rFore = 75f * k,
            lThigh = 88f * k, lShin = 0f, rThigh = 84f * k, rShin = 6f * k)
    }

    val all: List<Pose> = listOf(
        // --- Lei ---
        Pose("her_hip", "Mano sul fianco", PoseGroup.HER, listOf(
            Figure(0f, 0.55f, lean = -4f, lArm = -42f, lFore = 58f, rArm = 10f, rFore = 6f, lThigh = -2f, lShin = 0f, rThigh = 10f, rShin = -4f))),
        Pose("her_walk", "Passeggiata", PoseGroup.HER, listOf(walking(0f))),
        Pose("her_hair", "Mano tra i capelli", PoseGroup.HER, listOf(
            Figure(0f, 0.55f, lean = 5f, head = -8f, lArm = -10f, lFore = -2f, rArm = 150f, rFore = -125f, lThigh = -8f, lShin = 4f, rThigh = 2f, rShin = 0f))),
        Pose("her_sit", "Seduta elegante", PoseGroup.HER, listOf(
            Figure(0f, 0.78f, lean = 4f, lArm = -10f, lFore = -70f, rArm = -15f, rFore = -60f, lThigh = -86f, lShin = 4f, rThigh = -78f, rShin = -12f))),
        Pose("her_lean", "Appoggiata al muro", PoseGroup.HER, listOf(
            Figure(0f, 0.55f, lean = -7f, head = 6f, lArm = -18f, lFore = 95f, rArm = 18f, rFore = -95f, lThigh = 2f, lShin = 10f, rThigh = -10f, rShin = -2f))),
        Pose("her_look", "Sguardo indietro", PoseGroup.HER, listOf(
            Figure(0f, 0.55f, lean = 3f, head = 20f, lArm = -6f, lFore = 10f, rArm = 25f, rFore = -20f, lThigh = -6f, lShin = 0f, rThigh = 12f, rShin = 8f))),
        // --- Lui ---
        Pose("him_arms", "Braccia conserte", PoseGroup.HIM, listOf(
            Figure(0f, 0.55f, lArm = -14f, lFore = 100f, rArm = 14f, rFore = -100f, lThigh = -10f, lShin = -6f, rThigh = 10f, rShin = 6f))),
        Pose("him_pockets", "Mani in tasca", PoseGroup.HIM, listOf(
            Figure(0f, 0.55f, lean = 3f, lArm = -14f, lFore = 28f, rArm = 14f, rFore = -28f, lThigh = -3f, lShin = 0f, rThigh = 9f, rShin = 3f))),
        Pose("him_walk", "In cammino", PoseGroup.HIM, listOf(walking(0f, flip = true))),
        Pose("him_floor", "Seduto a terra", PoseGroup.HIM, listOf(floor(0f))),
        Pose("him_squat", "Accovacciato", PoseGroup.HIM, listOf(
            Figure(0f, 0.80f, lean = 0f, lArm = -30f, lFore = 25f, rArm = 30f, rFore = -25f, lThigh = -125f, lShin = -8f, rThigh = 125f, rShin = 8f))),
        Pose("him_chair", "Sulla sedia", PoseGroup.HIM, listOf(chair(0f))),
        // --- Coppie ---
        Pose("c_hands", "Mano nella mano", PoseGroup.COUPLE, listOf(
            Figure(-0.24f, 0.55f, lean = 2f, rArm = 32f, rFore = 48f),
            Figure(0.24f, 0.55f, lean = -2f, lArm = -32f, lFore = -48f))),
        Pose("c_hug", "Abbraccio", PoseGroup.COUPLE, listOf(
            Figure(-0.12f, 0.55f, lean = 6f, head = 8f, rArm = 80f, rFore = 120f, lArm = -10f, lFore = 20f),
            Figure(0.12f, 0.56f, lean = -6f, head = -10f, scale = 0.94f, lArm = -78f, lFore = -125f, rArm = 12f, rFore = -20f))),
        Pose("c_forehead", "Fronte a fronte", PoseGroup.COUPLE, listOf(
            Figure(-0.15f, 0.55f, lean = 9f, head = 10f, rArm = 70f, rFore = 85f, lArm = 40f, lFore = 75f),
            Figure(0.15f, 0.57f, lean = -9f, head = -10f, scale = 0.93f, lArm = -125f, lFore = -95f, rArm = -115f, rFore = -80f))),
        Pose("c_twirl", "La giravolta", PoseGroup.COUPLE, listOf(
            Figure(-0.26f, 0.55f, lean = 4f, rArm = 150f, rFore = 175f, lArm = -12f, lFore = -6f),
            Figure(0.12f, 0.57f, lean = -3f, scale = 0.94f, lArm = -165f, lFore = 170f, rArm = 70f, rFore = 50f, lThigh = -18f, lShin = -30f, rThigh = 10f, rShin = 2f))),
        Pose("c_walk", "Camminando insieme", PoseGroup.COUPLE, listOf(
            walking(-0.2f).copy(rArm = 28f, rFore = 40f),
            walking(0.2f).copy(lArm = -28f, lFore = -40f, scale = 0.95f))),
        Pose("c_sit", "Seduti insieme", PoseGroup.COUPLE, listOf(
            chair(-0.24f), chair(0.22f).copy(lean = 10f, head = 10f, scale = 0.95f))),
        // --- Amici ---
        Pose("f_row", "Abbracciati in fila", PoseGroup.FRIENDS, listOf(
            Figure(-0.42f, 0.55f, rArm = 100f, rFore = 90f),
            Figure(0f, 0.56f, scale = 0.97f, lArm = -100f, lFore = -90f, rArm = 100f, rFore = 90f),
            Figure(0.42f, 0.55f, lArm = -100f, lFore = -90f))),
        Pose("f_jump", "Salto", PoseGroup.FRIENDS, listOf(
            Figure(-0.42f, 0.42f, lArm = -160f, lFore = -170f, rArm = 150f, rFore = 165f, lThigh = -40f, lShin = 30f, rThigh = 30f, rShin = -35f),
            Figure(0f, 0.38f, lArm = -150f, lFore = -160f, rArm = 160f, rFore = 170f, lThigh = -25f, lShin = 40f, rThigh = 45f, rShin = -30f),
            Figure(0.42f, 0.44f, lArm = -140f, lFore = -165f, rArm = 155f, rFore = 175f, lThigh = -35f, lShin = 25f, rThigh = 25f, rShin = -40f))),
        Pose("f_group", "Gruppo misto", PoseGroup.FRIENDS, listOf(
            floor(-0.42f, faceLeft = false),
            Figure(0f, 0.55f, lArm = -30f, lFore = 60f, rArm = 30f, rFore = -60f),
            floor(0.42f))),
        Pose("f_selfie", "Selfie di gruppo", PoseGroup.FRIENDS, listOf(
            Figure(-0.2f, 0.55f, lean = 5f, head = 8f, rArm = 140f, rFore = 160f, lArm = -10f, lFore = 0f),
            Figure(0.2f, 0.56f, lean = -6f, head = -8f, scale = 0.96f, lArm = -95f, lFore = -80f))),
    )

    fun byId(id: String?) = all.firstOrNull { it.id == id }
}
