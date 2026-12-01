package br.arthur.caroninha.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.arthur.caroninha.BuildConfig
import br.arthur.caroninha.Link
import br.arthur.caroninha.dados.Estado
import br.arthur.caroninha.dados.Repo
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.launch

@Composable
fun App(link: Link?, linkUsado: () -> Unit) {
    val estado by Repo.estado.collectAsState()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when (val e = estado) {
            Estado.Carregando -> Carregando()
            Estado.SemConfig -> Aviso(
                "Firebase não configurado",
                "Este APK foi montado sem o arquivo google-services.json. Siga o guia docs/configurar-firebase.md do projeto e gere o APK de novo.",
            )
            Estado.Deslogado -> TelaLogin()
            is Estado.Erro -> Aviso("Não deu para abrir", e.msg, "Tentar de novo") { Repo.tentarDeNovo() }
            is Estado.SemGrupo -> TelaEntrada(e.nome, (link as? Link.Convite)?.codigo)
            is Estado.ComGrupo -> TelaPrincipal(link, linkUsado)
        }
    }
}

@Composable
fun Carregando() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun Aviso(titulo: String, texto: String, botao: String? = null, acao: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(titulo, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(texto, color = Cinza)
        if (botao != null) Button(onClick = acao) { Text(botao) }
    }
}

@Composable
fun TelaLogin() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var erro by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    val entrar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode != Activity.RESULT_OK && r.data == null) {
            ocupado = false
            return@rememberLauncherForActivityResult
        }
        try {
            val conta = GoogleSignIn.getSignedInAccountFromIntent(r.data).getResult(ApiException::class.java)
            val token = conta.idToken ?: throw IllegalStateException("O Google não mandou o token.")
            scope.launch {
                try {
                    Repo.entrarComGoogle(token)
                } catch (e: Exception) {
                    erro = e.message
                    ocupado = false
                }
            }
        } catch (e: ApiException) {
            erro = "Não deu para entrar com o Google (código ${e.statusCode}). Confira o SHA-1 no Firebase."
            ocupado = false
        } catch (e: Exception) {
            erro = e.message
            ocupado = false
        }
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Text("Caroninha", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text("As caronas do grupo, sem enquete: quem vai, quem buscar e quanto cada um ajuda no fim do mês.", color = Cinza)
        Button(
            onClick = {
                @Suppress("DiscouragedApi")
                val id = ctx.resources.getIdentifier("default_web_client_id", "string", ctx.packageName)
                if (id == 0) {
                    erro = "Falta o login do Google no Firebase (default_web_client_id). Veja o guia de configuração."
                } else {
                    ocupado = true
                    erro = null
                    val opcoes = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(ctx.getString(id)).requestEmail().build()
                    entrar.launch(GoogleSignIn.getClient(ctx, opcoes).signInIntent)
                }
            },
            enabled = !ocupado,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (ocupado) "Entrando…" else "Entrar com o Google", modifier = Modifier.padding(vertical = 6.dp)) }
        erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text("Caroninha v${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Cinza)
    }
}

/** Primeiro uso: entrar num grupo pelo convite ou criar o grupo (motorista). */
@Composable
fun TelaEntrada(nomeGoogle: String, codigoDoLink: String?) {
    val scope = rememberCoroutineScope()
    var modo by remember { mutableStateOf(0) } // 0 = tenho convite, 1 = sou o motorista
    var codigo by remember(codigoDoLink) { mutableStateOf(codigoDoLink ?: "") }
    var nome by remember { mutableStateOf(nomeGoogle.substringBefore(' ')) }
    var telefone by remember { mutableStateOf("") }
    var endereco by remember { mutableStateOf("") }
    var grupo by remember { mutableStateOf("Carona da facul") }
    var pix by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Bem-vindo", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Segmento(listOf("Tenho um convite", "Sou o motorista"), modo) { modo = it }
        if (modo == 0) {
            Dica("O código está no link que o motorista mandou no grupo.")
            CampoTexto("Código do convite", codigo, { codigo = it })
        } else {
            Dica("Você cria o grupo e manda o convite no WhatsApp.")
            CampoTexto("Nome do grupo", grupo, { grupo = it })
        }
        CampoTexto("Seu nome (como o grupo te chama)", nome, { nome = it })
        CampoTexto("Seu WhatsApp com DDD", telefone, { telefone = it }, KeyboardType.Phone)
        if (modo == 0) {
            CampoTexto("Seu endereço (só o motorista vê)", endereco, { endereco = it })
        } else {
            CampoTexto("Sua chave Pix (para receber)", pix, { pix = it })
        }
        val pronto = nome.isNotBlank() && (if (modo == 0) codigo.isNotBlank() else grupo.isNotBlank())
        Button(
            onClick = {
                ocupado = true
                erro = null
                scope.launch {
                    try {
                        if (modo == 0) Repo.entrarNoGrupo(codigo, nome.trim(), telefone.trim(), endereco.trim())
                        else Repo.criarGrupo(grupo.trim(), nome.trim(), telefone.trim(), pix.trim())
                    } catch (e: Exception) {
                        erro = e.message ?: "Não deu. Confira a internet e tente de novo."
                        ocupado = false
                    }
                }
            },
            enabled = pronto && !ocupado,
            modifier = Modifier.fillMaxWidth(),
            colors = if (modo == 0) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary) else ButtonDefaults.buttonColors(),
        ) { Text(if (modo == 0) "Entrar no grupo" else "Criar grupo", modifier = Modifier.padding(vertical = 6.dp)) }
        erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextButton(onClick = { Repo.sairDaConta() }) { Text("Usar outra conta do Google") }
    }
}

@Composable
fun BotaoSecundario(texto: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Text(texto, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp))
    }
}
