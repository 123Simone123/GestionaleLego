package com.click.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.click.app.poses.Pose
import com.click.app.poses.PoseGroup
import com.click.app.poses.Poses

val Cream = Color(0xFFF1E6D3)
private val Outline = Color(0xFF3A2F26)

/**
 * Disegna la posa dentro [area] (in pixel) con i piedi in basso.
 * @param height altezza di una persona in pixel.
 * @param cx centro orizzontale in pixel.
 * @param bottom dove poggiano i piedi, in pixel.
 */
fun DrawScope.drawPose(pose: Pose, cx: Float, bottom: Float, height: Float, mirror: Boolean, fill: Color = Cream, outline: Color = Outline) {
    val bnd = Poses.bounds(pose)
    val midX = (bnd[0] + bnd[2]) / 2f
    val s = height
    fun px(x: Float, y: Float): Offset {
        val xx = (x - midX) * (if (mirror) -1f else 1f)
        return Offset(cx + xx * s, bottom - (bnd[3] - y) * s)
    }
    for (f in pose.figures) {
        val k = Poses.skeleton(f)
        for ((color, extra) in listOf(outline to 2.5.dp.toPx(), fill to 0f)) {
            fun limb(pts: List<Pair<Float, Float>>, w: Float) {
                val p = Path()
                pts.forEachIndexed { i, (x, y) -> val o = px(x, y); if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }
                drawPath(p, color, style = Stroke(w * k.s * s + extra, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            k.legs.forEach { limb(it, 0.075f) }
            k.arms.forEach { limb(it, 0.055f) }
            limb(listOf(k.torso[0].let { a -> ((a.first + k.torso[1].first) / 2) to ((a.second + k.torso[1].second) / 2) }, k.neck), 0.07f)
            val t = Path()
            k.torso.forEachIndexed { i, (x, y) -> val o = px(x, y); if (i == 0) t.moveTo(o.x, o.y) else t.lineTo(o.x, o.y) }
            t.close()
            drawPath(t, color, style = Fill)
            drawPath(t, color, style = Stroke(0.06f * k.s * s + extra, join = StrokeJoin.Round))
            drawCircle(color, k.headR * s + extra / 2f, px(k.head.first, k.head.second))
        }
    }
}

/** Altezza della posa (dai piedi alla testa) in unità-persona. */
fun poseHeight(p: Pose): Float = Poses.bounds(p).let { it[3] - it[1] }
fun poseWidth(p: Pose): Float = Poses.bounds(p).let { it[2] - it[0] }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosePicker(current: String?, onPick: (Pose?) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var group by remember { mutableStateOf(Poses.byId(current)?.group ?: PoseGroup.HER) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Color(0xFFF4EFE6)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pose", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF2A241E), modifier = Modifier.weight(1f))
                Text("Nessuna", color = Color(0xFF7A6A58), modifier = Modifier.clickable { onPick(null) }.padding(8.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(50)).background(Color(0xFFE6DED1)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PoseGroup.entries.forEach { g ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(50))
                            .background(if (g == group) Color.White else Color.Transparent)
                            .clickable { group = g }.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(g.label, fontSize = 13.sp, fontWeight = if (g == group) FontWeight.Bold else FontWeight.Normal, color = Color(0xFF2A241E))
                    }
                }
            }
            LazyVerticalGrid(
                GridCells.Fixed(3),
                Modifier.fillMaxWidth().height(460.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(Poses.all.filter { it.group == group }, key = { it.id }) { p ->
                    Column(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFEDE5D8))
                            .border(if (p.id == current) 2.dp else 0.dp, if (p.id == current) Color(0xFF2A241E) else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { onPick(p) }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Canvas(Modifier.fillMaxWidth().aspectRatio(0.8f)) {
                            val h = size.height * 0.92f / poseHeight(p)
                            val hw = size.width * 0.92f / poseWidth(p)
                            drawPose(p, size.width / 2f, size.height * 0.96f, minOf(h, hw), false, fill = Color(0xFFE3CFAF), outline = Color(0xFF9C8466))
                        }
                        Text(p.name, fontSize = 11.sp, color = Color(0xFF2A241E), textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
    }
}
