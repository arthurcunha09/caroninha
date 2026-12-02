package br.arthur.caroninha

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import br.arthur.caroninha.dados.Repo
import br.arthur.caroninha.ui.App
import br.arthur.caroninha.ui.CaroninhaTema

/** Link vindo do WhatsApp (pela página do projeto): uma carona ou um convite. */
sealed interface Link {
    data class Carona(val gid: String, val cid: String) : Link
    data class Convite(val codigo: String) : Link

    companion object {
        fun de(u: Uri?): Link? {
            if (u == null) return null
            // Link do site (https://arthurcunha09.github.io/caroninha/c/?g=…&r=… ou /g/?c=…)
            if (u.scheme == "https") {
                val seg = u.pathSegments
                return when (seg.getOrNull(1)) {
                    "c" -> {
                        val g = u.getQueryParameter("g")
                        val r = u.getQueryParameter("r")
                        if (g.isNullOrBlank() || r.isNullOrBlank()) null else Carona(g, r)
                    }
                    "g" -> u.getQueryParameter("c")?.takeIf { it.isNotBlank() }?.let { Convite(it) }
                    else -> null
                }
            }
            if (u.scheme != "caroninha") return null
            val p = u.pathSegments
            return when (u.host) {
                "c" -> if (p.size >= 2) Carona(p[0], p[1]) else null
                "g" -> p.firstOrNull()?.let { Convite(it) }
                else -> null
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val link = mutableStateOf<Link?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Repo.iniciar(applicationContext)
        link.value = Link.de(intent?.data)
        setContent {
            CaroninhaTema {
                App(link = link.value, linkUsado = { link.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Link.de(intent.data)?.let { link.value = it }
    }
}
