package br.arthur.caroninha.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.arthur.caroninha.regras.Formato

// Cores com papel fixo: âmbar = ações do motorista (primary); verde-azulado = ações do passageiro (secondary).
private val Claro = lightColorScheme(
    primary = Color(0xFFA85F05), onPrimary = Color.White,
    primaryContainer = Color(0xFFFBEBD2), onPrimaryContainer = Color(0xFF3A2911),
    secondary = Color(0xFF0D6F65), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9EFEB), onSecondaryContainer = Color(0xFF0B3A35),
    background = Color(0xFFF3F6F8), onBackground = Color(0xFF14202B),
    surface = Color.White, onSurface = Color(0xFF14202B),
    surfaceVariant = Color(0xFFE8ECF0), onSurfaceVariant = Color(0xFF56636F),
    outline = Color(0xFFD0D8E0), outlineVariant = Color(0xFFD8DFE6),
)
private val Escuro = darkColorScheme(
    primary = Color(0xFFF0A341), onPrimary = Color(0xFF1C1204),
    primaryContainer = Color(0xFF3A2911), onPrimaryContainer = Color(0xFFFBEBD2),
    secondary = Color(0xFF4CC6B7), onSecondary = Color(0xFF04201C),
    secondaryContainer = Color(0xFF11332F), onSecondaryContainer = Color(0xFFD9EFEB),
    background = Color(0xFF0C1217), onBackground = Color(0xFFE7EDF2),
    surface = Color(0xFF17212B), onSurface = Color(0xFFE7EDF2),
    surfaceVariant = Color(0xFF1E2A35), onSurfaceVariant = Color(0xFF9BA8B4),
    outline = Color(0xFF34424F), outlineVariant = Color(0xFF283541),
)

@Composable
fun CaroninhaTema(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Escuro else Claro, content = content)
}

val Cinza: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun Cabecalho(titulo: String, sub: String? = null, voltar: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (voltar != null) 4.dp else 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (voltar != null) {
            IconButton(onClick = voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
        }
        Column(Modifier.weight(1f)) {
            Text(titulo, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (sub != null) Text(sub, fontSize = 13.sp, color = Cinza)
        }
    }
}

@Composable
fun Cartao(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth()
    Surface(
        modifier = if (onClick != null) m.clickable(onClick = onClick) else m,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun Titulo(texto: String, direita: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(texto, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (direita != null) Text(direita, fontSize = 13.sp, color = Cinza)
    }
}

@Composable
fun Dica(texto: String) = Text(texto, fontSize = 13.sp, color = Cinza)

/** Escolha entre poucas opções (ex.: Hoje | Amanhã, 4 | 5 vagas). */
@Composable
fun Segmento(opcoes: List<String>, escolhida: Int, onEscolha: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        opcoes.forEachIndexed { i, o ->
            val sel = i == escolhida
            Box(
                Modifier.weight(1f)
                    .background(if (sel) MaterialTheme.colorScheme.surface else Color.Transparent, RoundedCornerShape(9.dp))
                    .clickable { onEscolha(i) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(o, fontWeight = FontWeight.SemiBold, color = if (sel) MaterialTheme.colorScheme.onSurface else Cinza)
            }
        }
    }
}

/** Quadradinhos das vagas, com a inicial de quem vai. A 5ª vaga aparece tracejada. */
@Composable
fun Assentos(vagas: Int, nomes: List<String>, espera: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val total = maxOf(vagas, 5)
        for (i in 0 until total) {
            val ocupado = i < nomes.size && i < vagas
            val extra = i >= 4 // 5ª vaga: existe sempre, só deixa o carro apertado
            Box(
                Modifier.size(22.dp)
                    .background(if (ocupado) MaterialTheme.colorScheme.secondary else Color.Transparent, RoundedCornerShape(7.dp))
                    .border(
                        2.dp,
                        if (ocupado) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(alpha = if (extra) 0.5f else 1f),
                        RoundedCornerShape(7.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (ocupado) Text(nomes[i].take(1), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondary)
            }
        }
        if (espera > 0) {
            Spacer(Modifier.width(2.dp))
            Text("+$espera na espera", fontSize = 12.sp, color = Cinza)
        }
    }
}

@Composable
fun CampoTexto(rotulo: String, valor: String, onValor: (String) -> Unit, teclado: KeyboardType = KeyboardType.Text, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = valor,
        onValueChange = onValor,
        label = { Text(rotulo) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = teclado),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Campo de número que aceita vírgula e só avisa quando o número é válido. */
@Composable
fun CampoNumero(rotulo: String, valor: Double, onValor: (Double) -> Unit, modifier: Modifier = Modifier, casas: Int = 3) {
    var texto by remember { mutableStateOf(Formato.numero(valor, casas)) }
    LaunchedEffect(valor) {
        if (Formato.lerNumero(texto) != valor) texto = Formato.numero(valor, casas)
    }
    OutlinedTextField(
        value = texto,
        onValueChange = { t -> texto = t; Formato.lerNumero(t)?.let { if (it >= 0) onValor(it) } },
        label = { Text(rotulo) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

// ---------- Ações do sistema ----------

/** Abre o WhatsApp com o texto pronto (ou a lista de apps, se não houver WhatsApp). */
fun compartilhar(ctx: Context, texto: String) {
    val base = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto)
    for (pacote in listOf("com.whatsapp", "com.whatsapp.w4b")) {
        try {
            ctx.startActivity(Intent(base).setPackage(pacote).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
    ctx.startActivity(Intent.createChooser(base, "Enviar para o grupo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun abrirLink(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

fun copiar(ctx: Context, texto: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Caroninha", texto))
}
