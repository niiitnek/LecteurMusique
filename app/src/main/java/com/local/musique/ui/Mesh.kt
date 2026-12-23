package com.local.musique.ui

import android.graphics.RuntimeShader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb

/** Couleurs utilisées quand le titre n'a pas de pochette. */
val DefaultMeshColors = listOf(
    Color(0xFF3A3F6B), Color(0xFF2A5A6B), Color(0xFF5A2F6B), Color(0xFF1C1C2B)
)

// 4 taches de couleur qui se déplacent lentement et se fondent entre elles
private const val MESH_SHADER = """
uniform float2 resolution;
uniform float time;
layout(color) uniform half4 c1;
layout(color) uniform half4 c2;
layout(color) uniform half4 c3;
layout(color) uniform half4 c4;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p1 = float2(0.25 + 0.20 * sin(time * 0.30), 0.25 + 0.20 * cos(time * 0.23));
    float2 p2 = float2(0.75 + 0.18 * cos(time * 0.27 + 1.0), 0.30 + 0.22 * sin(time * 0.31 + 2.0));
    float2 p3 = float2(0.30 + 0.22 * sin(time * 0.21 + 3.0), 0.75 + 0.18 * cos(time * 0.29 + 1.5));
    float2 p4 = float2(0.75 + 0.20 * cos(time * 0.25 + 4.0), 0.80 + 0.18 * sin(time * 0.33));
    float2 d1 = (uv - p1) * float2(aspect, 1.0);
    float2 d2 = (uv - p2) * float2(aspect, 1.0);
    float2 d3 = (uv - p3) * float2(aspect, 1.0);
    float2 d4 = (uv - p4) * float2(aspect, 1.0);
    float w1 = exp(-dot(d1, d1) * 6.0);
    float w2 = exp(-dot(d2, d2) * 6.0);
    float w3 = exp(-dot(d3, d3) * 6.0);
    float w4 = exp(-dot(d4, d4) * 6.0);
    half3 col = (c1.rgb * w1 + c2.rgb * w2 + c3.rgb * w3 + c4.rgb * w4) / (w1 + w2 + w3 + w4 + 0.0001);
    return half4(col, 1.0);
}
"""

@Composable
fun MeshBackground(colors: List<Color>, modifier: Modifier = Modifier) {
    val shader = remember { RuntimeShader(MESH_SHADER) }
    val brush = remember(shader) { ShaderBrush(shader) }

    // Transition douce quand les couleurs changent (changement de morceau)
    val a = animateColorAsState(colors.getOrElse(0) { Color.Black }, tween(1200), label = "mesh0")
    val b = animateColorAsState(colors.getOrElse(1) { Color.Black }, tween(1200), label = "mesh1")
    val c = animateColorAsState(colors.getOrElse(2) { Color.Black }, tween(1200), label = "mesh2")
    val d = animateColorAsState(colors.getOrElse(3) { Color.Black }, tween(1200), label = "mesh3")

    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1_000_000_000f }
    }

    Canvas(modifier) {
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", time)
        shader.setColorUniform("c1", a.value.toArgb())
        shader.setColorUniform("c2", b.value.toArgb())
        shader.setColorUniform("c3", c.value.toArgb())
        shader.setColorUniform("c4", d.value.toArgb())
        drawRect(brush)
        drawRect(Color.Black.copy(alpha = 0.30f)) // voile : garde le texte lisible
    }
}