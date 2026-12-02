@file:OptIn(ExperimentalMaterial3Api::class)

package br.arthur.caroninha.ui

import android.app.TimePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.arthur.caroninha.BuildConfig
import br.arthur.caroninha.Link
import br.arthur.caroninha.dados.Contato
import br.arthur.caroninha.dados.Fechamento
import br.arthur.caroninha.dados.Grupo
import br.arthur.caroninha.dados.Membro
import br.arthur.caroninha.dados.Repo
import br.arthur.caroninha.regras.Carona
import br.arthur.caroninha.regras.Conta
import br.arthur.caroninha.regras.Custos
import br.arthur.caroninha.regras.Formato
import br.arthur.caroninha.regras.ItemManut
import br.arthur.caroninha.regras.Mensagens
import br.arthur.caroninha.regras.Sentido
import br.arthur.caroninha.regras.Situacao
import br.arthur.caroninha.regras.Vagas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToLong

/** Recado rápido na parte de baixo da tela, com "Desfazer" quando dá. */
class Recado(val msg: String, val desfazer: (suspend () -> Unit)? = null)

/** Gravações adiadas (ex.: enquanto a pessoa digita), uma por chave. */
class Adiador(private val scope: CoroutineScope) {
    private val jobs = mutableMapOf<String, Job>()
    fun depois(chave: String, ms: Long = 500, bloco: suspend () -> Unit) {
        jobs[chave]?.cancel()
        jobs[chave] = scope.launch {
            delay(ms)
            try { bloco() } catch (_: Exception) { }
        }
    }
}

/** Tudo o que as telas do grupo precisam, montado a cada mudança dos dados. */
class Ui(
    val grupo: Grupo,
    val eu: String,
    val membros: List<Membro>,
    val caronas: List<Carona>,
    val meses: Map<String, Fechamento>,
    val contatos: Map<String, Contato>,
    val snack: SnackbarHostState,
    val scope: CoroutineScope,
    val ctx: Context,
    val hoje: LocalDate,
    val adiador: Adiador,
    /** Abre a mensagem para editar antes de mandar no WhatsApp. */
    val enviar: (String) -> Unit,
) {
    val motorista = grupo.motorista == eu
    val trechos = Conta.trechos(caronas, hoje.toString())
    val mesAtual = Formato.mesDe(hoje.toString())
    private val nomes = membros.associate { it.uid to it.nome }

    fun nome(u: String) = nomes[u] ?: "Alguém"
    fun nomeOuVoce(u: String) = if (u == eu) "Você" else nome(u)
    fun ordem(l: List<String>): List<String> =
        l.sortedBy { u -> grupo.ordem.indexOf(u).let { if (it < 0) Int.MAX_VALUE else it } }
    fun kmMedia(s: Sentido) = Conta.kmMedia(trechos, s)
    fun fechamento(m: String) = meses[m] ?: Fechamento()
    fun gasolinaDoMes(m: String) = fechamento(m).gasolina ?: grupo.custos.gasolina
    fun conta(m: String): Conta.Mes =
        Conta.mes(trechos, m, grupo.custos, gasolinaDoMes(m), fechamento(m).valorFinal) { nome(it) }

    /** Mês que abre primeiro: o anterior enquanto ainda falta fechar ou receber; senão o atual. */
    fun mesPadrao(): String {
        val ant = Formato.mesVizinho(mesAtual, -1)
        val c = conta(ant)
        val f = fechamento(ant)
        val pendente = c.caronas > 0 && (!f.fechado || c.partes.keys.any { it !in f.pagos })
        return if (pendente) ant else mesAtual
    }

    fun acao(bloco: suspend () -> Recado?) {
        scope.launch {
            try {
                val r = bloco() ?: return@launch
                snack.currentSnackbarData?.dismiss()
                val res = snack.showSnackbar(r.msg, actionLabel = if (r.desfazer != null) "Desfazer" else null, duration = SnackbarDuration.Short)
                if (res == SnackbarResult.ActionPerformed) r.desfazer?.let {
                    try {
                        it()
                        snack.showSnackbar("Desfeito", duration = SnackbarDuration.Short)
                    } catch (e: Exception) {
                        snack.showSnackbar("Não deu para desfazer: ${e.message ?: "confira a internet"}")
                    }
                }
            } catch (e: Exception) {
                snack.currentSnackbarData?.dismiss()
                snack.showSnackbar("Não deu: ${e.message ?: "confira a internet"}")
            }
        }
    }
}

@Composable
fun TelaPrincipal(link: Link?, linkUsado: () -> Unit) {
    val grupoAtual by Repo.grupo.collectAsState()
    val membros by Repo.membros.collectAsState()
    val caronas by Repo.caronas.collectAsState()
    val meses by Repo.meses.collectAsState()
    val contatos by Repo.contatos.collectAsState()
    val grupo = grupoAtual ?: run { Carregando(); return }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val adiador = remember { Adiador(scope) }
    var mensagem by remember { mutableStateOf<String?>(null) }
    val u = Ui(grupo, Repo.uid, membros, caronas, meses, contatos, snack, scope, ctx, LocalDate.now(), adiador) { mensagem = it }

    var aba by rememberSaveable { mutableIntStateOf(0) }
    var aberta by rememberSaveable { mutableStateOf<String?>(null) }
    var novaCarona by remember { mutableStateOf(false) }

    LaunchedEffect(link) {
        if (link is Link.Carona) {
            aberta = link.cid
            aba = 0
        }
        if (link != null) linkUsado()
    }
    BackHandler(enabled = aberta != null) { aberta = null }

    val carona = aberta?.let { id -> caronas.firstOrNull { it.id == id } }
    val abas = if (u.motorista) listOf("Caronas" to Icons.Filled.Home, "Mês" to Icons.Filled.DateRange, "Grupo" to Icons.Filled.AccountCircle)
    else listOf("Caronas" to Icons.Filled.Home, "Mês" to Icons.Filled.DateRange)
    if (aba >= abas.size) aba = 0

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (aberta == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                abas.forEachIndexed { i, (nome, icone) ->
                    NavigationBarItem(
                        selected = aba == i,
                        onClick = { aba = i },
                        icon = { Icon(icone, contentDescription = null) },
                        label = { Text(nome) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = if (u.motorista) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            indicatorColor = if (u.motorista) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                aberta != null && carona == null ->
                    if (caronas.isEmpty()) Carregando()
                    else Column {
                        Cabecalho("Carona não encontrada", voltar = { aberta = null })
                        Box(Modifier.padding(16.dp)) { Dica("Ela pode ter sido apagada ou é de outro grupo.") }
                    }
                carona != null ->
                    if (u.motorista) DetalheMotorista(u, carona) { aberta = null }
                    else DetalhePassageiro(u, carona) { aberta = null }
                aba == 0 -> ListaCaronas(u, abrir = { aberta = it }, novaCarona = { novaCarona = true })
                aba == 1 -> if (u.motorista) MesMotorista(u) else MesPassageiro(u)
                else -> GrupoMotorista(u)
            }
        }
    }
    if (novaCarona) VouDeCarro(u) { novaCarona = false }
    mensagem?.let { EditarMensagem(u, it) { mensagem = null } }
}

/** Mostra a mensagem do grupo para ajustar antes de abrir o WhatsApp. */
@Composable
fun EditarMensagem(u: Ui, inicial: String, fechar: () -> Unit) {
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var texto by remember(inicial) { mutableStateOf(inicial) }
    ModalBottomSheet(onDismissRequest = fechar, sheetState = estado) {
        Column(
            Modifier.padding(horizontal = 18.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Mensagem para o grupo", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Dica("Edite à vontade. Mantenha os links para o pessoal reservar com um toque.")
            OutlinedTextField(value = texto, onValueChange = { texto = it }, minLines = 5, modifier = Modifier.fillMaxWidth())
            Button(onClick = { compartilhar(u.ctx, texto); fechar() }, modifier = Modifier.fillMaxWidth()) {
                Text("Enviar no WhatsApp", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(vertical = 6.dp))
            }
            BotaoSecundario("Copiar texto") { copiar(u.ctx, texto); u.acao { Recado("Texto copiado") } }
        }
    }
}

// ---------- Peças comuns ----------

@Composable
fun BoxScope.Fab(texto: String, icone: ImageVector?, motorista: Boolean, acima: Dp = 0.dp, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { if (icone != null) Icon(icone, contentDescription = null) },
        text = { Text(texto, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        containerColor = if (motorista) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        contentColor = if (motorista) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary,
        modifier = Modifier.align(Alignment.BottomEnd).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + acima),
    )
}

@Composable
fun Rolavel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun Quadro(titulo: String, texto: String, destaque: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (destaque) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = if (destaque) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(titulo, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (destaque) MaterialTheme.colorScheme.secondary else Color.Unspecified)
            Text(texto)
        }
    }
}

fun estadoDaCarona(c: Carona): String = when (c.situacao) {
    Situacao.FEITA -> "Feita · ${c.foram.size} ${if (c.foram.size == 1) "foi" else "foram"}"
    Situacao.CANCELADA -> "Cancelada"
    Situacao.ABERTA -> if (c.livres > 0) "${c.livres} ${if (c.livres == 1) "vaga" else "vagas"}" else "Lotada"
}

// ---------- Lista de caronas ----------

@Composable
fun ListaCaronas(u: Ui, abrir: (String) -> Unit, novaCarona: () -> Unit) {
    val hoje = u.hoje.toString()
    val proximas = u.caronas.filter { it.data >= hoje }.sortedWith(compareBy({ it.data }, { it.hora }))
    Box(Modifier.fillMaxSize()) {
        Column {
            Cabecalho(
                if (u.motorista) "Olá, ${u.nome(u.eu)}" else "Oi, ${u.nome(u.eu)}",
                if (u.motorista) "Toque numa carona para ver quem buscar" else "Caronas do ${u.nome(u.grupo.motorista)}",
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (proximas.isEmpty()) item {
                    Dica(if (u.motorista) "Nenhuma carona marcada. Toque em \"Vou de carro\" e avise o grupo."
                    else "Quando o ${u.nome(u.grupo.motorista)} avisar no grupo, as caronas aparecem aqui.")
                }
                proximas.groupBy { it.data }.forEach { (d, lista) ->
                    item(key = "dia$d") {
                        Text(
                            Formato.diaTitulo(d, u.hoje).uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = Cinza, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(lista, key = { it.id }) { CartaoCarona(u, it, abrir) }
                }
            }
            ResumoDoMes(u)
        }
        if (u.motorista) Fab("Vou de carro", Icons.Filled.Add, true, acima = 52.dp, onClick = novaCarona)
    }
}

/** Resumo do mês fixo logo acima das abas: quanto cada um deve contribuir, sem precisar rolar. */
@Composable
fun ResumoDoMes(u: Ui) {
    val mes = u.mesPadrao()
    val conta = u.conta(mes)
    val f = u.fechamento(mes)
    val nome = Formato.nomeMesTitulo(mes)
    val (esquerda, direita) = if (u.motorista) {
        val falta = conta.partes.filterKeys { it !in f.pagos }.values.sum()
        "$nome: ${conta.caronas} caronas" to
            if (f.fechado) "faltam ${Formato.brl(falta)} de ${Formato.brl(conta.total)}" else "${Formato.brl(conta.total)} · estimativa"
    } else {
        val n = conta.contagem[u.eu] ?: 0
        val situacao = when {
            !f.fechado -> "estimativa"
            u.eu in f.pagos || n == 0 -> "pago"
            else -> "falta pagar"
        }
        "$nome: $n ${if (n == 1) "carona" else "caronas"}" to "${Formato.brl(conta.partes[u.eu] ?: 0)} · $situacao"
    }
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(esquerda, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(direita, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun CartaoCarona(u: Ui, c: Carona, abrir: (String) -> Unit) {
    val nomes = if (c.situacao == Situacao.FEITA) c.foram.map { u.nomeOuVoce(it) } else u.ordem(c.passageiros).map { u.nomeOuVoce(it) }
    Cartao(Modifier.alpha(if (c.situacao == Situacao.ABERTA) 1f else 0.7f), onClick = { abrir(c.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(c.sentido.rotulo.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Cinza)
                    Text(Formato.hora(c.hora), fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
                    Spacer(Modifier.weight(1f))
                    Text(estadoDaCarona(c), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Cinza)
                }
                if (c.situacao == Situacao.ABERTA) Assentos(c.vagas, u.ordem(c.passageiros).map { u.nome(it) }, c.espera.size)
                Text(nomes.joinToString(", ").ifEmpty { "Ninguém ainda" }, fontSize = 14.sp, color = Cinza)
            }
            if (!u.motorista && c.situacao == Situacao.ABERTA) {
                Spacer(Modifier.width(10.dp))
                when {
                    u.eu in c.passageiros -> FilledTonalButton(onClick = { abrir(c.id) }) { Text("Vai ✓") }
                    u.eu in c.espera -> OutlinedButton(onClick = { abrir(c.id) }) { Text("Na espera") }
                    else -> Button(
                        onClick = { reservar(u, c) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    ) { Text(if (c.livres > 0) "Vou" else "Espera", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

fun reservar(u: Ui, c: Carona) = u.acao {
    when (Repo.entrar(c.id)) {
        Vagas.Resultado.VAGA -> Recado("Vaga garantida") { Repo.sair(c.id) }
        Vagas.Resultado.ESPERA -> Recado("Você entrou na espera") { Repo.sair(c.id) }
        Vagas.Resultado.JA_ESTA -> Recado("Você já está na lista")
    }
}

// ---------- Nova carona (motorista) ----------

@Composable
fun VouDeCarro(u: Ui, fechar: () -> Unit) {
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var dia by remember { mutableIntStateOf(if (LocalTime.now().hour >= 12) 1 else 0) }
    var ida by remember { mutableStateOf(true) }
    var volta by remember { mutableStateOf(true) }
    var hIda by remember { mutableStateOf(u.grupo.ultimaIda) }
    var hVolta by remember { mutableStateOf(u.grupo.ultimaVolta) }
    ModalBottomSheet(onDismissRequest = fechar, sheetState = estado) {
        Column(
            Modifier.padding(horizontal = 18.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Vou de carro", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Segmento(listOf("Hoje", "Amanhã"), dia) { dia = it }
            LinhaTrecho(u.ctx, "Ida", ida, { ida = it }, hIda) { hIda = it }
            LinhaTrecho(u.ctx, "Volta", volta, { volta = it }, hVolta) { hVolta = it }
            Dica("Os horários vêm da última vez. São 5 vagas: com a 5ª o carro vai apertado. Você revisa a mensagem antes de mandar.")
            Button(
                onClick = {
                    val data = u.hoje.plusDays(dia.toLong()).toString()
                    u.acao {
                        val novas = Repo.criarCaronas(data, if (ida) hIda else null, if (volta) hVolta else null, Carona.VAGAS)
                        u.enviar(Mensagens.anuncio(Formato.diaFalado(data, u.hoje), novas) { Repo.linkCarona(it) })
                        Recado(if (novas.size > 1) "Ida e volta criadas" else "Carona criada")
                    }
                    fechar()
                },
                enabled = ida || volta,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Avisar o grupo", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(vertical = 6.dp)) }
        }
    }
}

@Composable
fun LinhaTrecho(ctx: Context, nome: String, ligado: Boolean, onLigado: (Boolean) -> Unit, hora: String, onHora: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
        color = Color.Transparent,
    ) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(checked = ligado, onCheckedChange = onLigado)
            Text(nome, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Row(Modifier.alpha(if (ligado) 1f else 0.35f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Passo("−10", ligado) { onHora(Formato.somarMinutos(hora, -10)) }
                Text(
                    Formato.hora(hora), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.width(72.dp).clickable(enabled = ligado) {
                        val (h, m) = hora.split(":").map { it.toInt() }
                        TimePickerDialog(ctx, { _, hh, mm -> onHora("%02d:%02d".format(hh, mm)) }, h, m, true).show()
                    }.padding(vertical = 6.dp),
                )
                Passo("+10", ligado) { onHora(Formato.somarMinutos(hora, 10)) }
            }
        }
    }
}

@Composable
fun Passo(texto: String, ativo: Boolean = true, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
        color = Color.Transparent,
        modifier = Modifier.clickable(enabled = ativo, onClick = onClick),
    ) {
        Text(texto, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Cinza, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
    }
}

// ---------- Detalhe da carona: motorista ----------

@Composable
fun DetalheMotorista(u: Ui, c: Carona, voltar: () -> Unit) {
    var chegamos by remember { mutableStateOf(false) }
    var porAlguem by remember { mutableStateOf(false) }
    var cancelar by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Cabecalho("${c.sentido.rotulo} · ${Formato.hora(c.hora)}", Formato.diaTitulo(c.data, u.hoje), voltar)
            Rolavel {
                when (c.situacao) {
                    Situacao.ABERTA -> {
                        val lista = u.ordem(c.passageiros)
                        Titulo("Quem buscar", if (c.apertado) "${c.passageiros.size} pessoas · apertado" else "${c.passageiros.size} de ${c.vagas} vagas")
                        if (lista.isEmpty()) Dica("Ninguém reservou ainda. Avise o grupo.")
                        else {
                            Cartao {
                                lista.forEachIndexed { i, p ->
                                    LinhaPessoa(
                                        u, i + 1, p,
                                        subir = if (i > 0) ({ mover(u, c, p, -1) }) else null,
                                        descer = if (i < lista.lastIndex) ({ mover(u, c, p, 1) }) else null,
                                        tirar = { tirar(u, c, p) },
                                    )
                                }
                            }
                            Dica("A ordem de busca fica salva para as próximas caronas.")
                        }
                        if (c.espera.isNotEmpty()) {
                            Titulo("Espera", "entra na ordem de pedido")
                            Cartao {
                                c.espera.forEachIndexed { i, p -> LinhaPessoa(u, i + 1, p, null, null, tirar = { tirar(u, c, p) }) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotaoSecundario("+ Pôr alguém", Modifier.weight(1f)) { porAlguem = true }
                            BotaoSecundario("Avisar de novo", Modifier.weight(1f)) {
                                u.enviar(Mensagens.anuncio(Formato.diaFalado(c.data, u.hoje), listOf(c)) { Repo.linkCarona(it) })
                            }
                        }
                        BotaoSecundario("Cancelar carona") { cancelar = true }
                        Dica("Qualquer pessoa da carona pode tocar em \"Chegamos\". Se ninguém tocar, depois do dia o app conta quem estava na lista, com a km média.")
                    }
                    Situacao.FEITA -> {
                        val (g, m) = Conta.custoTrecho(c.km ?: u.kmMedia(c.sentido), u.grupo.custos)
                        Quadro("Trecho registrado", "${c.foram.size} ${if (c.foram.size == 1) "pessoa" else "pessoas"} · ${c.km ?: "?"} km · custo ${Formato.brl(g + m)}")
                        Titulo("Foram")
                        Text(u.ordem(c.foram).joinToString(", ") { u.nome(it) }.ifEmpty { "Ninguém. Não entra na conta." })
                        val faltaram = c.passageiros.filter { it !in c.foram }
                        if (faltaram.isNotEmpty()) {
                            Titulo("Não foram", "não pagam")
                            Text(faltaram.joinToString(", ") { u.nome(it) }, color = Cinza)
                        }
                        BotaoSecundario("Corrigir") { chegamos = true }
                    }
                    Situacao.CANCELADA -> {
                        Quadro("Carona cancelada", "Ninguém paga por ela.")
                        BotaoSecundario("Desfazer o cancelamento") {
                            u.acao { Repo.mudarSituacao(c.id, Situacao.ABERTA); Recado("Carona reaberta") }
                        }
                    }
                }
            }
        }
        if (c.situacao == Situacao.ABERTA) Fab("Chegamos", Icons.Filled.Check, true) { chegamos = true }
    }
    if (chegamos) Chegamos(u, c) { chegamos = false }
    if (porAlguem) PorAlguem(u, c) { porAlguem = false }
    if (cancelar) {
        AlertDialog(
            onDismissRequest = { cancelar = false },
            title = { Text("Cancelar carona?") },
            text = { Text("${c.sentido.rotulo} das ${Formato.hora(c.hora)}, ${Formato.diaFalado(c.data, u.hoje)}. Ninguém paga nada. Depois abre o WhatsApp para avisar o grupo.") },
            confirmButton = {
                TextButton(onClick = {
                    cancelar = false
                    u.acao {
                        Repo.mudarSituacao(c.id, Situacao.CANCELADA)
                        u.enviar(Mensagens.cancelamento(Formato.diaFalado(c.data, u.hoje), c))
                        Recado("Carona cancelada") { Repo.mudarSituacao(c.id, Situacao.ABERTA) }
                    }
                }) { Text("Cancelar carona") }
            },
            dismissButton = { TextButton(onClick = { cancelar = false }) { Text("Manter") } },
        )
    }
}

@Composable
fun LinhaPessoa(u: Ui, n: Int, p: String, subir: (() -> Unit)?, descer: (() -> Unit)?, tirar: () -> Unit) {
    val contato = u.contatos[p]
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(26.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text("$n", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary) }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(u.nome(p), fontWeight = FontWeight.Bold)
            if (!contato?.telefone.isNullOrBlank()) Text(contato!!.telefone, fontSize = 13.sp, color = Cinza)
        }
        if (subir != null || descer != null) {
            IconButton(onClick = { subir?.invoke() }, enabled = subir != null) { Icon(Icons.Filled.KeyboardArrowUp, "Buscar ${u.nome(p)} antes") }
            IconButton(onClick = { descer?.invoke() }, enabled = descer != null) { Icon(Icons.Filled.KeyboardArrowDown, "Buscar ${u.nome(p)} depois") }
        }
        IconButton(onClick = {
            val link = contato?.telefone?.let { Formato.linkWhats(it) }
            if (link != null) abrirLink(u.ctx, link) else u.acao { Recado("${u.nome(p)} não cadastrou o WhatsApp") }
        }) { Icon(Icons.Filled.Call, "Conversar com ${u.nome(p)}") }
        IconButton(onClick = tirar) { Icon(Icons.Filled.Close, "Tirar ${u.nome(p)}") }
    }
}

fun mover(u: Ui, c: Carona, p: String, d: Int) {
    val rs = u.ordem(c.passageiros)
    val j = rs.indexOf(p) + d
    if (j !in rs.indices) return
    val q = rs[j]
    val antes = u.grupo.ordem
    val todos = u.ordem(u.membros.map { it.uid }.filter { it != u.grupo.motorista }).toMutableList()
    val a = todos.indexOf(p)
    val b = todos.indexOf(q)
    if (a < 0 || b < 0) return
    todos[a] = q
    todos[b] = p
    u.acao {
        Repo.salvarOrdem(todos)
        Recado("${u.nome(p)} passou para o ${j + 1}º lugar da rota") { Repo.salvarOrdem(antes) }
    }
}

fun tirar(u: Ui, c: Carona, p: String) = u.acao {
    val movidos = Repo.sair(c.id, p)
    Recado("${u.nome(p)} saiu da lista" + if (movidos.isNotEmpty()) " · ${movidos.joinToString(", ") { u.nome(it) }} entrou" else "") {
        Repo.restaurarLista(c)
    }
}

fun mudarVagas(u: Ui, c: Carona, n: Int) = u.acao {
    if (n < c.passageiros.size) return@acao Recado("Tem ${c.passageiros.size} pessoas na lista: tire alguém antes")
    val movidos = Repo.mudarNumeroDeVagas(c.id, n)
    Recado((if (n == 5) "5ª vaga aberta" else "Voltou a 4 vagas") + if (movidos.isNotEmpty()) " · ${movidos.joinToString(", ") { u.nome(it) }} saiu da espera" else "") {
        Repo.restaurarLista(c)
    }
}

@Composable
fun Chegamos(u: Ui, c: Carona, fechar: () -> Unit) {
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val lista = u.ordem((c.passageiros + c.foram).distinct())
    var foram by remember { mutableStateOf(if (c.situacao == Situacao.FEITA) c.foram.toSet() else c.passageiros.toSet()) }
    var km by remember { mutableIntStateOf(c.km ?: u.kmMedia(c.sentido)) }
    var kmTexto by remember { mutableStateOf(km.toString()) }
    ModalBottomSheet(onDismissRequest = fechar, sheetState = estado) {
        Column(
            Modifier.padding(horizontal = 18.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Chegamos!", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Dica("Confira quem foi. Quem não foi não paga este trecho.")
            if (lista.isEmpty()) Dica("Ninguém na lista.")
            lista.forEach { p ->
                val foi = p in foram
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (foi) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, if (foi) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clickable { foram = if (foi) foram - p else foram + p },
                ) {
                    Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = foi, onCheckedChange = { foram = if (it) foram + p else foram - p })
                        Text(u.nome(p), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(if (foi) "foi" else "não foi", color = Cinza, modifier = Modifier.padding(end = 10.dp))
                    }
                }
            }
            Text("Quilômetros deste trecho", fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Passo("−1") { km = (km - 1).coerceAtLeast(1); kmTexto = km.toString() }
                OutlinedTextField(
                    value = kmTexto,
                    onValueChange = { t -> kmTexto = t.filter { it.isDigit() }.take(4); kmTexto.toIntOrNull()?.let { if (it > 0) km = it } },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(96.dp),
                )
                Passo("+1") { km += 1; kmTexto = km.toString() }
                Text("km")
            }
            Dica("Média das últimas ${if (c.sentido == Sentido.IDA) "idas" else "voltas"}: ${u.kmMedia(c.sentido)} km. Ajuste se a rota mudou.")
            val (g, m) = Conta.custoTrecho(km, u.grupo.custos)
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Custo deste trecho", fontSize = 13.sp, color = Cinza)
                    Text(if (foram.isEmpty()) Formato.brl(0) else Formato.brl(g + m), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            foram.isEmpty() -> "Sem passageiros, não entra na conta."
                            u.grupo.custos.manutLigada -> "gasolina ${Formato.brl(g)} + manutenção ${Formato.brl(m)}"
                            else -> "só gasolina (manutenção desligada)"
                        },
                        fontSize = 13.sp, color = Cinza,
                    )
                }
            }
            Button(
                onClick = {
                    val quem = u.ordem(foram.toList())
                    val kmFinal = km
                    u.acao {
                        Repo.chegamos(c.id, quem, kmFinal)
                        Recado("Trecho registrado · ${quem.size} ${if (quem.size == 1) "pessoa" else "pessoas"} · $kmFinal km")
                    }
                    fechar()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Confirmar", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(vertical = 6.dp)) }
        }
    }
}

@Composable
fun PorAlguem(u: Ui, c: Carona, fechar: () -> Unit) {
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fora = u.membros.map { it.uid }.filter { it != u.grupo.motorista && it !in c.passageiros && it !in c.espera }
    ModalBottomSheet(onDismissRequest = fechar, sheetState = estado) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Pôr alguém", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Dica("Para quem respondeu no grupo e não tocou no link. Conta igual.")
            if (fora.isEmpty()) Dica("Todo mundo do grupo já está na lista.")
            fora.forEach { p ->
                Cartao(onClick = {
                    fechar()
                    u.acao {
                        val r = Repo.entrar(c.id, p)
                        Recado(if (r == Vagas.Resultado.VAGA) "${u.nome(p)} vai" else "${u.nome(p)} entrou na espera") { Repo.sair(c.id, p) }
                    }
                }) {
                    Row {
                        Text(u.nome(p), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(if (c.livres > 0) "vai" else "entra na espera", color = Cinza)
                    }
                }
            }
        }
    }
}

// ---------- Detalhe da carona: passageiro ----------

@Composable
fun DetalhePassageiro(u: Ui, c: Carona, voltar: () -> Unit) {
    val motorista = u.nome(u.grupo.motorista)
    val lista = u.ordem(c.passageiros)
    val dentro = u.eu in c.passageiros
    val esperando = u.eu in c.espera
    var chegamos by remember { mutableStateOf(false) }
    var porAlguem by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Cabecalho("${c.sentido.rotulo} · ${Formato.hora(c.hora)}", "${Formato.diaTitulo(c.data, u.hoje)} · com $motorista", voltar)
            Rolavel {
                when (c.situacao) {
                    Situacao.ABERTA -> {
                        when {
                            dentro -> Quadro("Você vai ✓", "$motorista busca você em casa. Você é ${lista.indexOf(u.eu) + 1}º da rota.", destaque = true)
                            esperando -> Quadro("Você está na espera", "${c.espera.indexOf(u.eu) + 1}º da fila. Se abrir vaga, você entra.")
                            c.livres > 0 -> Quadro("${c.livres} ${if (c.livres == 1) "vaga livre" else "vagas livres"}", "$motorista busca você em casa.")
                            else -> Quadro("Carona lotada", "Entre na espera: se alguém desistir, a vaga é sua.")
                        }
                        Titulo("Quem vai", if (c.apertado) "${c.passageiros.size} · apertado" else "${c.passageiros.size} de ${c.vagas}")
                        Assentos(c.vagas, lista.map { u.nome(it) }, c.espera.size)
                        Text(lista.joinToString(", ") { u.nomeOuVoce(it) }.ifEmpty { "Ninguém ainda. Seja o primeiro." })
                        if (c.espera.isNotEmpty()) {
                            Titulo("Espera")
                            Text(c.espera.joinToString(", ") { u.nomeOuVoce(it) }, color = Cinza)
                        }
                        if (dentro || esperando) {
                            BotaoSecundario(if (dentro) "Desistir" else "Sair da espera") {
                                u.acao {
                                    val movidos = Repo.sair(c.id)
                                    Recado("Você saiu. Sem custo." + if (movidos.isNotEmpty()) " ${movidos.joinToString(", ") { u.nome(it) }} ficou com a vaga." else "") {
                                        Repo.entrar(c.id)
                                    }
                                }
                            }
                            Dica("Desistir não custa nada. Só paga quem vai no carro.")
                        }
                        Titulo("Ajudar o $motorista")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotaoSecundario("+ Pôr alguém", Modifier.weight(1f)) { porAlguem = true }
                            BotaoSecundario("Chegamos", Modifier.weight(1f)) { chegamos = true }
                        }
                        Dica("Pôr na lista quem respondeu só no grupo. Ao chegar, qualquer um confirma quem foi.")
                    }
                    Situacao.FEITA -> {
                        val foi = u.eu in c.foram
                        Quadro(if (foi) "Você foi nesta" else "Você não foi nesta", if (foi) "Conta 1 carona no mês." else "Não conta para você.", destaque = foi)
                        BotaoSecundario("Corrigir quem foi") { chegamos = true }
                    }
                    Situacao.CANCELADA -> Quadro("$motorista cancelou esta carona", "Ninguém paga por ela.")
                }
            }
        }
        if (c.situacao == Situacao.ABERTA && !dentro && !esperando) {
            Fab(if (c.livres > 0) "Vou" else "Entrar na espera", if (c.livres > 0) Icons.Filled.Check else null, false) { reservar(u, c) }
        }
    }
    if (chegamos) Chegamos(u, c) { chegamos = false }
    if (porAlguem) PorAlguem(u, c) { porAlguem = false }
}

// ---------- Mês ----------

@Composable
fun SeletorMes(mes: String, maximo: String, mudar: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = { mudar(Formato.mesVizinho(mes, -1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mês anterior") }
        Text(
            "${Formato.nomeMesTitulo(mes)} ${mes.take(4)}", fontWeight = FontWeight.Bold, fontSize = 17.sp,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { mudar(Formato.mesVizinho(mes, 1)) }, enabled = mes < maximo) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Próximo mês")
        }
    }
}

@Composable
fun Fato(rotulo: String, valor: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(rotulo, color = Cinza, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(valor, fontSize = 14.sp)
    }
}

@Composable
fun LinhasDivisao(u: Ui, mes: String, conta: Conta.Mes, comPago: Boolean) {
    if (conta.partes.isEmpty()) {
        Dica("Nenhuma carona registrada neste mês.")
        return
    }
    val f = u.fechamento(mes)
    val maximo = (conta.contagem.values.maxOrNull() ?: 1).coerceAtLeast(1)
    Cartao {
        conta.partes.forEach { (p, valor) ->
            val n = conta.contagem[p] ?: 0
            val pago = p in f.pagos
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(u.nome(p), fontWeight = FontWeight.SemiBold, modifier = Modifier.width(76.dp))
                Column(Modifier.weight(1f)) {
                    LinearProgressIndicator(
                        progress = { n.toFloat() / maximo },
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                    Text(
                        "$n ${if (n == 1) "carona" else "caronas"}" + if (comPago && p in f.avisou && !pago) " · avisou que pagou" else "",
                        fontSize = 12.sp, color = if (comPago && p in f.avisou && !pago) MaterialTheme.colorScheme.primary else Cinza,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(Formato.brl(valor), fontWeight = FontWeight.SemiBold)
                    if (comPago) {
                        FilterChip(
                            selected = pago,
                            onClick = {
                                u.acao {
                                    Repo.marcarPago(mes, p, !pago)
                                    Recado(if (!pago) "${u.nome(p)} pagou" else "${u.nome(p)} ainda não pagou") { Repo.marcarPago(mes, p, pago) }
                                }
                            },
                            label = { Text(if (pago) "Pago ✓" else "Marcar pago", fontSize = 12.sp) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MesMotorista(u: Ui) {
    var mes by rememberSaveable { mutableStateOf(u.mesPadrao()) }
    val f = u.fechamento(mes)
    val conta = u.conta(mes)
    val gasolina = u.gasolinaDoMes(mes)
    val nomeMes = Formato.nomeMes(mes)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Cabecalho("Mês", "Quem andou e quanto cada um ajuda")
            Rolavel {
                SeletorMes(mes, u.mesAtual) { mes = it }
                if (!f.fechado) {
                    Cartao {
                        Text("Valor de $nomeMes", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Cinza)
                        Text(Formato.brl(conta.total), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                        Fato("Trechos com passageiros", "${conta.trechos.size}")
                        Fato("Km rodados", "${conta.km} km")
                        Fato("Gasolina", Formato.brl(conta.gasolinaC))
                        Fato("Manutenção", if (u.grupo.custos.manutLigada) Formato.brl(conta.manutC) else "não cobrada")
                        if (conta.trechos.any { it.automatico }) Dica("Inclui caronas sem \"Chegamos\": contou quem estava na lista, com a km média.")
                        CampoNumero("Preço médio da gasolina no mês (R$/litro)", gasolina, { v ->
                            u.adiador.depois("gas$mes") { Repo.rascunhoMes(mes, v, f.valorFinal) }
                        }, casas = 2)
                        CampoNumero("Valor final (ajuste se quiser)", conta.total / 100.0, { v ->
                            val c = (v * 100).roundToLong()
                            u.adiador.depois("valor$mes") { Repo.rascunhoMes(mes, gasolina, if (c == conta.calculado) null else c) }
                        }, casas = 2)
                        if (f.valorFinal != null) TextButton(onClick = { u.acao { Repo.rascunhoMes(mes, gasolina, null); Recado("Voltou ao valor calculado") } }) {
                            Text("Usar o calculado: ${Formato.brl(conta.calculado)}")
                        }
                    }
                    Titulo("Quanto cada um paga", "${conta.caronas} caronas")
                    LinhasDivisao(u, mes, conta, comPago = false)
                    if (mes >= u.mesAtual) Dica("Fecha no fim do mês. Até lá, os valores são estimativa.")
                } else {
                    val recebido = conta.partes.filterKeys { it in f.pagos }.values.sum()
                    Cartao {
                        Text("${Formato.nomeMesTitulo(mes)} fechado", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Cinza)
                        Text("${Formato.brl(recebido)} de ${Formato.brl(conta.total)}", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Dica("recebidos até agora")
                    }
                    Titulo("Pagamentos", "toque para marcar")
                    LinhasDivisao(u, mes, conta, comPago = true)
                    TextButton(onClick = {
                        u.acao {
                            Repo.fecharMes(mes, gasolina, f.valorFinal, fechado = false)
                            Recado("${Formato.nomeMesTitulo(mes)} reaberto") { Repo.fecharMes(mes, gasolina, f.valorFinal) }
                        }
                    }) { Text("Reabrir $nomeMes") }
                }
            }
        }
        if (!f.fechado && mes < u.mesAtual && conta.caronas > 0) {
            Fab("Fechar $nomeMes", Icons.Filled.Check, true) {
                u.acao {
                    Repo.fecharMes(mes, gasolina, f.valorFinal)
                    Recado("${Formato.nomeMesTitulo(mes)} fechado") { Repo.fecharMes(mes, gasolina, f.valorFinal, fechado = false) }
                }
            }
        }
        if (f.fechado && conta.partes.keys.any { it !in f.pagos }) {
            Fab("Cobrar no grupo", Icons.Filled.Share, true) {
                val linhas = conta.partes.filterKeys { it !in f.pagos }.map { (p, v) -> Triple(u.nome(p), conta.contagem[p] ?: 0, v) }
                u.enviar(Mensagens.cobranca(mes, linhas, u.grupo.pix))
            }
        }
    }
}

@Composable
fun MesPassageiro(u: Ui) {
    var mes by rememberSaveable { mutableStateOf(u.mesPadrao()) }
    val f = u.fechamento(mes)
    val conta = u.conta(mes)
    val n = conta.contagem[u.eu] ?: 0
    val motorista = u.nome(u.grupo.motorista)
    Column(Modifier.fillMaxSize()) {
        Cabecalho("Mês", "Suas caronas e sua parte")
        Rolavel {
            SeletorMes(mes, u.mesAtual) { mes = it }
            Cartao {
                Text(if (f.fechado) "Sua parte em ${Formato.nomeMes(mes)}" else "Estimativa de ${Formato.nomeMes(mes)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Cinza)
                Text(Formato.brl(conta.partes[u.eu] ?: 0), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Dica("$n de ${conta.caronas} caronas do mês · total ${Formato.brl(conta.total)}")
                when {
                    !f.fechado -> Dica("O $motorista ainda vai fechar o mês. O valor pode mudar um pouco com o preço da gasolina.")
                    n == 0 -> Dica("Você não andou neste mês.")
                    u.eu in f.pagos -> Text("Pago ✓  O $motorista confirmou.", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                    else -> {
                        Text("Pix do $motorista", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Cinza)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(u.grupo.pix.ifBlank { "Chave não cadastrada" }, modifier = Modifier.weight(1f))
                            if (u.grupo.pix.isNotBlank()) Button(
                                onClick = { copiar(u.ctx, u.grupo.pix); u.acao { Recado("Pix copiado") } },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            ) { Text("Copiar") }
                        }
                        if (u.eu in f.avisou) Dica("Você avisou que pagou. Falta o $motorista confirmar.")
                        else BotaoSecundario("Já paguei") {
                            u.acao { Repo.aviseiQuePaguei(mes); Recado("Avisamos o $motorista") { Repo.aviseiQuePaguei(mes, false) } }
                        }
                    }
                }
            }
            Titulo("Suas caronas", "$n")
            conta.trechos.filter { u.eu in it.foram }.reversed().forEach {
                Text("${Formato.dataCurta(it.data)} · ${it.sentido.rotulo}", color = Cinza, fontSize = 14.sp)
            }
            MeusDados(u)
        }
    }
}

// ---------- Grupo (motorista) ----------

@Composable
fun GrupoMotorista(u: Ui) {
    var local by remember { mutableStateOf<Custos?>(null) }
    val custos = local ?: u.grupo.custos
    LaunchedEffect(u.grupo.custos) { if (local == u.grupo.custos) local = null }
    fun mudar(n: Custos) {
        local = n
        u.adiador.depois("custos") { Repo.salvarCustos(n) }
    }
    var detalhes by rememberSaveable { mutableStateOf(false) }
    var pix by remember { mutableStateOf(u.grupo.pix) }
    LaunchedEffect(pix) {
        delay(700)
        if (pix != u.grupo.pix) try { Repo.salvarPix(pix.trim()) } catch (_: Exception) { }
    }
    val link = Repo.linkConvite(u.grupo.convite)

    Column(Modifier.fillMaxSize()) {
        Cabecalho("Grupo", "${u.grupo.nome} · ${u.membros.size} pessoas")
        Rolavel {
            Cartao {
                Text("Convite", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Dica("Mande no grupo do WhatsApp. Quem tocar entra com a conta Google.")
                Text("Código: ${u.grupo.convite}", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { u.enviar(Mensagens.convite(u.grupo.nome, link, u.grupo.convite)) }, modifier = Modifier.weight(1f)) { Text("Mandar convite") }
                    BotaoSecundario("Copiar link", Modifier.weight(1f)) { copiar(u.ctx, link); u.acao { Recado("Link copiado") } }
                }
            }

            Cartao {
                Text("Custos do carro", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                CampoNumero("Consumo (km por litro)", custos.consumo, { mudar(custos.copy(consumo = it)) })
                CampoNumero("Gasolina hoje (R$/litro)", custos.gasolina, { mudar(custos.copy(gasolina = it)) }, casas = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = custos.manutLigada, onCheckedChange = { liga ->
                        val antes = custos
                        val novo = custos.copy(manutLigada = liga)
                        local = novo
                        u.acao {
                            Repo.salvarCustos(novo)
                            Recado(if (liga) "Manutenção volta a ser cobrada" else "Manutenção desligada: só gasolina") { local = antes; Repo.salvarCustos(antes) }
                        }
                    })
                    Text("Cobrar manutenção", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
                }
                if (!custos.manutLigada) Dica("Desligada: no fim do mês, cada um paga só a gasolina.")
                Column(Modifier.alpha(if (custos.manutLigada) 1f else 0.4f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CampoNumero("Manutenção (R$ por km)", custos.manutKm, { mudar(custos.comManutManual(it)) })
                    if (custos.manutManual) {
                        Dica("Valor digitado por você.")
                        TextButton(onClick = { mudar(custos.usarItens()) }) {
                            Text("Usar a conta dos itens (R$ ${Formato.numero(Custos.manutDosItens(custos.itens))}/km)")
                        }
                    }
                    TextButton(onClick = { detalhes = !detalhes }) {
                        Text(if (detalhes) "Esconder o cálculo da manutenção" else "Calcular a manutenção pelos gastos do carro")
                    }
                    if (detalhes) {
                        Dica("Valores sugeridos para um carro popular. Troque pelos gastos reais do seu carro: o valor por km muda na hora.")
                        custos.itens.forEachIndexed { i, it ->
                            ItemManutencao(it) { novo -> mudar(custos.comItem(i, novo)) }
                        }
                        Fato("Total por km", "R$ ${Formato.numero(Custos.manutDosItens(custos.itens))}")
                        BotaoSecundario("Voltar aos valores sugeridos") {
                            val antes = custos
                            val novo = custos.voltarAoSugerido()
                            local = novo
                            u.acao { Repo.salvarCustos(novo); Recado("Valores sugeridos de volta") { local = antes; Repo.salvarCustos(antes) } }
                        }
                    }
                }
                Dica(
                    "Cada km custa ${Formato.brl((custos.porKm() * 100).roundToLong())}: " +
                        "${Formato.brl((custos.gasolinaPorKm() * 100).roundToLong())} de gasolina" +
                        if (custos.manutLigada) " + ${Formato.brl((custos.manutKm * 100).roundToLong())} de manutenção." else ", sem manutenção."
                )
            }

            Cartao {
                Text("Pix para receber", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                CampoTexto("Sua chave Pix", pix, { pix = it })
            }

            Titulo("Pessoas", "${u.membros.size} no grupo")
            Cartao {
                u.ordem(u.membros.map { it.uid }).forEach { p ->
                    val c = u.contatos[p]
                    Column {
                        Text(u.nome(p) + if (p == u.grupo.motorista) " · motorista" else "", fontWeight = FontWeight.SemiBold)
                        Text(c?.telefone?.ifBlank { null } ?: "Sem WhatsApp cadastrado", fontSize = 13.sp, color = Cinza)
                    }
                }
            }
            Dica("O WhatsApp de cada um só aparece para você, o motorista.")
            MeusDados(u)
        }
    }
}

@Composable
fun ItemManutencao(item: ItemManut, mudar: (ItemManut) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(item.nome, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CampoNumero("R$", item.custo, { mudar(item.copy(custo = it)) }, Modifier.weight(1f), casas = 2)
            CampoNumero("a cada (km)", item.km, { mudar(item.copy(km = it)) }, Modifier.weight(1f), casas = 0)
        }
        Text("R$ ${Formato.numero(item.porKm)}/km", fontSize = 12.sp, color = Cinza, modifier = Modifier.align(Alignment.End))
    }
}

@Composable
fun MeusDados(u: Ui) {
    val meu = u.contatos[u.eu]
    var nome by remember(u.nome(u.eu)) { mutableStateOf(u.nome(u.eu)) }
    var telefone by remember(meu) { mutableStateOf(meu?.telefone ?: "") }
    var endereco by remember(meu) { mutableStateOf(meu?.endereco ?: "") }
    Titulo("Seus dados")
    Cartao {
        CampoTexto("Seu nome", nome, { nome = it })
        CampoTexto("Seu WhatsApp com DDD", telefone, { telefone = it }, KeyboardType.Phone)
        BotaoSecundario("Salvar") {
            u.acao { Repo.salvarMeusDados(nome.trim(), telefone.trim(), endereco.trim()); Recado("Dados salvos") }
        }
    }
    TextButton(onClick = { Repo.sairDaConta() }) { Text("Sair da conta") }
    Text("Caroninha v${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Cinza)
}
