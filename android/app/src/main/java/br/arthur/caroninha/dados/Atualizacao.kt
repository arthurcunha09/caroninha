package br.arthur.caroninha.dados

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import androidx.core.content.IntentCompat
import br.arthur.caroninha.regras.Versao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Atualização dentro do app: confere a última versão publicada no GitHub e instala o APK novo.
 * O Android sempre pede uma confirmação ("Atualizar"); na primeira vez também pede para
 * permitir que o Caroninha instale apps.
 */
object Atualizacao {
    private const val API = "https://api.github.com/repos/arthurcunha09/caroninha/releases/latest"

    data class Nova(val versao: String, val apk: String, val notas: String)

    /** null = sem novidade; progresso de 0 a 1 enquanto baixa. */
    val progresso = MutableStateFlow<Float?>(null)
    val erro = MutableStateFlow<String?>(null)

    suspend fun verificar(atual: String): Nova? = withContext(Dispatchers.IO) {
        try {
            val c = (URL(API).openConnection() as HttpURLConnection).apply {
                setRequestProperty("Accept", "application/vnd.github+json")
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (c.responseCode != 200) return@withContext null
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val versao = j.optString("tag_name").removePrefix("v")
            if (!Versao.maisNova(versao, atual)) return@withContext null
            val assets = j.optJSONArray("assets") ?: return@withContext null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) {
                    return@withContext Nova(versao, a.optString("browser_download_url"), j.optString("body"))
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /** Se o Android ainda não deixa o Caroninha instalar apps, abre a tela para permitir. */
    fun precisaPermissao(ctx: Context): Boolean {
        if (ctx.packageManager.canRequestPackageInstalls()) return false
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }

    /** Baixa o APK direto para o instalador do Android e pede a confirmação. */
    suspend fun instalar(ctx: Context, nova: Nova) = withContext(Dispatchers.IO) {
        erro.value = null
        progresso.value = 0f
        try {
            val instalador = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(ctx.packageName)
            val id = instalador.createSession(params)
            instalador.openSession(id).use { sessao ->
                val c = (URL(nova.apk).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                val total = c.contentLengthLong.coerceAtLeast(1)
                c.inputStream.use { entrada ->
                    sessao.openWrite("caroninha.apk", 0, c.contentLengthLong).use { saida ->
                        val buf = ByteArray(64 * 1024)
                        var lido = 0L
                        while (true) {
                            val n = entrada.read(buf)
                            if (n < 0) break
                            saida.write(buf, 0, n)
                            lido += n
                            progresso.value = (lido.toFloat() / total).coerceAtMost(1f)
                        }
                        sessao.fsync(saida)
                    }
                }
                val retorno = PendingIntent.getBroadcast(
                    ctx, id, Intent(ctx, ReceptorInstalacao::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                sessao.commit(retorno.intentSender)
            }
        } catch (e: Exception) {
            erro.value = "Não deu para baixar a versão nova: ${e.message ?: "confira a internet"}"
        } finally {
            progresso.value = null
        }
    }
}

/** Recebe a resposta do instalador: abre a confirmação do Android ou mostra o erro. */
class ReceptorInstalacao : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> Atualizacao.erro.value =
                "A atualização não foi instalada. " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "")
        }
    }
}
