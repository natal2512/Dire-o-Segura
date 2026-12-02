package br.com.direcaosegura

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Paleta própria do Direção Segura: grafite/azul-marinho com verde-esmeralda e ciano. */
object Pal {
    val Bg = Color(0xFF0F172A)
    val Card = Color(0xFF1E293B)
    val Line = Color(0xFF334155)
    val Ok = Color(0xFF10B981)
    val Cyan = Color(0xFF06B6D4)
    val Warn = Color(0xFFF59E0B)
    val Bad = Color(0xFFEF4444)
    val Text = Color(0xFFE2E8F0)
    val Sub = Color(0xFF94A3B8)
}

@Composable
fun DSTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.Ok, onPrimary = Color(0xFF04201A),
            secondary = Pal.Cyan, secondaryContainer = Color(0xFF134E4A), onSecondaryContainer = Pal.Text,
            background = Pal.Bg, onBackground = Pal.Text,
            surface = Pal.Card, onSurface = Pal.Text,
            surfaceVariant = Pal.Card, onSurfaceVariant = Pal.Sub,
            outline = Pal.Line, outlineVariant = Pal.Line, error = Pal.Bad
        ),
        content = content
    )
}

@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier, shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Pal.Card),
        border = BorderStroke(1.dp, Pal.Line)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}
