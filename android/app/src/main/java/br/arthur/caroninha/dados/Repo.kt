package br.arthur.caroninha.dados

import android.content.Context
import br.arthur.caroninha.regras.Carona
import br.arthur.caroninha.regras.Custos
import br.arthur.caroninha.regras.ItemManut
import br.arthur.caroninha.regras.Sentido
import br.arthur.caroninha.regras.Situacao
import br.arthur.caroninha.regras.Vagas
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await

// Contrato dos dados no Firestore (ver também firebase/firestore.rules):
// usuarios/{uid}            {grupo}
// convites/{codigo}         {grupo}
// grupos/{g}                {nome, motorista, convite, pix, custos{...}, ordem[], ultimo{ida, volta, vagas}}
// grupos/{g}/membros/{uid}  {nome}
// grupos/{g}/privado/{uid}  {telefone, endereco}   ← só o motorista e a própria pessoa leem
// grupos/{g}/caronas/{c}    {data, sentido, hora, vagas, passageiros[], espera[], situacao, foram[], km}
// grupos/{g}/meses/{aaaa-mm} {fechado, gasolina, valorFinal, pagos{uid:true}, avisou{uid:true}}

data class Grupo(
    val id: String,
    val nome: String,
    val motorista: String,
    val convite: String,
    val pix: String,
    val custos: Custos,
    val ordem: List<String>,
    val ultimaIda: String,
    val ultimaVolta: String,
    val ultimasVagas: Int,
)

data class Membro(val uid: String, val nome: String)
data class Contato(val telefone: String, val endereco: String)
data class Fechamento(
    val fechado: Boolean = false,
    val gasolina: Double? = null,
    val valorFinal: Long? = null,
    val pagos: Set<String> = emptySet(),
    val avisou: Set<String> = emptySet(),
)

sealed interface Estado {
    data object Carregando : Estado
    data object SemConfig : Estado
    data object Deslogado : Estado
    data class SemGrupo(val nome: String) : Estado
    data class ComGrupo(val gid: String) : Estado
    data class Erro(val msg: String) : Estado
}

object Repo {
    const val SITE = "https://arthurcunha09.github.io/caroninha"

    val estado = MutableStateFlow<Estado>(Estado.Carregando)
    val grupo = MutableStateFlow<Grupo?>(null)
    val membros = MutableStateFlow<List<Membro>>(emptyList())
    val caronas = MutableStateFlow<List<Carona>>(emptyList())
    val meses = MutableStateFlow<Map<String, Fechamento>>(emptyMap())
    val contatos = MutableStateFlow<Map<String, Contato>>(emptyMap())

    private var iniciado = false
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth
    private val escutas = mutableListOf<ListenerRegistration>()
    private var escutaContatos: ListenerRegistration? = null
    private var contatosDoMotorista: Boolean? = null
    private var gid = ""

    val uid: String get() = if (iniciado) auth.currentUser?.uid ?: "" else ""
    val nomeGoogle: String get() = if (iniciado) auth.currentUser?.displayName ?: "" else ""

    fun linkCarona(c: Carona) = "$SITE/c/?g=$gid&r=${c.id}"
    fun linkConvite(codigo: String) = "$SITE/g/?c=$codigo"

    fun iniciar(ctx: Context) {
        if (iniciado) return
        if (FirebaseApp.getApps(ctx).isEmpty()) FirebaseApp.initializeApp(ctx)
        if (FirebaseApp.getApps(ctx).isEmpty()) {
            estado.value = Estado.SemConfig
            return
        }
        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
        iniciado = true
        auth.addAuthStateListener { a ->
            val u = a.currentUser
            if (u == null) {
                parar()
                estado.value = Estado.Deslogado
            } else {
                carregarUsuario(u.uid, u.displayName ?: "")
            }
        }
    }

    private fun carregarUsuario(uid: String, nome: String) {
        estado.value = Estado.Carregando
        db.document("usuarios/$uid").get()
            .addOnSuccessListener { d ->
                val g = d.getString("grupo")
                if (g.isNullOrBlank()) estado.value = Estado.SemGrupo(nome) else escutar(g)
            }
            .addOnFailureListener { estado.value = Estado.Erro(it.message ?: "Sem conexão") }
    }

    fun tentarDeNovo() {
        val u = auth.currentUser ?: return
        carregarUsuario(u.uid, u.displayName ?: "")
    }

    private fun parar() {
        escutas.forEach { it.remove() }
        escutas.clear()
        escutaContatos?.remove()
        escutaContatos = null
        contatosDoMotorista = null
        grupo.value = null
        membros.value = emptyList()
        caronas.value = emptyList()
        meses.value = emptyMap()
        contatos.value = emptyMap()
    }

    private fun g(): DocumentReference = db.collection("grupos").document(gid)

    private fun escutar(novo: String) {
        parar()
        gid = novo
        val ref = g()
        escutas += ref.addSnapshotListener { s, e ->
            if (e != null) {
                estado.value = Estado.Erro(e.message ?: "Não deu para abrir o grupo")
                return@addSnapshotListener
            }
            if (s == null || !s.exists()) return@addSnapshotListener
            val gr = lerGrupo(s)
            grupo.value = gr
            escutarContatos(gr.motorista == uid)
        }
        escutas += ref.collection("membros").addSnapshotListener { s, _ ->
            if (s != null) membros.value = s.documents.map { Membro(it.id, it.getString("nome") ?: "Alguém") }
        }
        escutas += ref.collection("caronas").addSnapshotListener { s, _ ->
            if (s != null) caronas.value = s.documents.map { lerCarona(it) }
        }
        escutas += ref.collection("meses").addSnapshotListener { s, _ ->
            if (s != null) meses.value = s.documents.associate { it.id to lerFechamento(it) }
        }
        estado.value = Estado.ComGrupo(novo)
    }

    private fun escutarContatos(souMotorista: Boolean) {
        if (contatosDoMotorista == souMotorista) return
        contatosDoMotorista = souMotorista
        escutaContatos?.remove()
        val col = g().collection("privado")
        escutaContatos = if (souMotorista) {
            col.addSnapshotListener { s, _ ->
                if (s != null) contatos.value = s.documents.associate { it.id to lerContato(it) }
            }
        } else {
            col.document(uid).addSnapshotListener { s, _ ->
                if (s != null && s.exists()) contatos.value = mapOf(s.id to lerContato(s))
            }
        }
    }

    // ---------- Leitura e escrita (sempre por mapas: sem reflexão) ----------

    private fun lista(d: DocumentSnapshot, k: String): List<String> =
        (d.get(k) as? List<*>)?.filterIsInstance<String>() ?: emptyList()

    private fun num(m: Map<*, *>, k: String, p: Double) = (m[k] as? Number)?.toDouble() ?: p

    private fun lerGrupo(s: DocumentSnapshot): Grupo {
        val c = s.get("custos") as? Map<*, *> ?: emptyMap<String, Any>()
        val itens = (c["itens"] as? List<*>)?.mapNotNull { x ->
            (x as? Map<*, *>)?.let { ItemManut(it["nome"] as? String ?: "", num(it, "custo", 0.0), num(it, "km", 0.0)) }
        }?.takeIf { it.isNotEmpty() } ?: Custos.ITENS_PADRAO
        val custos = Custos(
            consumo = num(c, "consumo", 12.0),
            gasolina = num(c, "gasolina", 6.29),
            manutKm = num(c, "manutKm", Custos.manutDosItens(itens)),
            manutManual = c["manutManual"] as? Boolean ?: false,
            manutLigada = c["manutLigada"] as? Boolean ?: true,
            itens = itens,
        )
        val ult = s.get("ultimo") as? Map<*, *> ?: emptyMap<String, Any>()
        return Grupo(
            id = s.id,
            nome = s.getString("nome") ?: "",
            motorista = s.getString("motorista") ?: "",
            convite = s.getString("convite") ?: "",
            pix = s.getString("pix") ?: "",
            custos = custos,
            ordem = lista(s, "ordem"),
            ultimaIda = ult["ida"] as? String ?: "07:10",
            ultimaVolta = ult["volta"] as? String ?: "18:00",
            ultimasVagas = (ult["vagas"] as? Number)?.toInt() ?: 4,
        )
    }

    private fun custosMapa(c: Custos): Map<String, Any> = mapOf(
        "consumo" to c.consumo,
        "gasolina" to c.gasolina,
        "manutKm" to c.manutKm,
        "manutManual" to c.manutManual,
        "manutLigada" to c.manutLigada,
        "itens" to c.itens.map { mapOf("nome" to it.nome, "custo" to it.custo, "km" to it.km) },
    )

    private fun lerCarona(d: DocumentSnapshot) = Carona(
        id = d.id,
        data = d.getString("data") ?: "",
        sentido = Sentido.de(d.getString("sentido")),
        hora = d.getString("hora") ?: "07:00",
        vagas = (d.getLong("vagas") ?: 4L).toInt(),
        passageiros = lista(d, "passageiros"),
        espera = lista(d, "espera"),
        situacao = Situacao.de(d.getString("situacao")),
        foram = lista(d, "foram"),
        km = d.getLong("km")?.toInt(),
    )

    private fun caronaMapa(c: Carona): Map<String, Any?> = mapOf(
        "data" to c.data,
        "sentido" to c.sentido.chave,
        "hora" to c.hora,
        "vagas" to c.vagas,
        "passageiros" to c.passageiros,
        "espera" to c.espera,
        "situacao" to c.situacao.chave,
        "foram" to c.foram,
        "km" to c.km,
    )

    private fun chaves(d: DocumentSnapshot, k: String): Set<String> =
        (d.get(k) as? Map<*, *>)?.filterValues { it == true }?.keys?.filterIsInstance<String>()?.toSet() ?: emptySet()

    private fun lerFechamento(d: DocumentSnapshot) = Fechamento(
        fechado = d.getBoolean("fechado") ?: false,
        gasolina = d.getDouble("gasolina"),
        valorFinal = d.getLong("valorFinal"),
        pagos = chaves(d, "pagos"),
        avisou = chaves(d, "avisou"),
    )

    private fun lerContato(d: DocumentSnapshot) = Contato(d.getString("telefone") ?: "", d.getString("endereco") ?: "")

    // ---------- Conta e grupo ----------

    suspend fun entrarComGoogle(idToken: String) {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    fun sairDaConta() {
        if (iniciado) auth.signOut()
    }

    private fun novoCodigo(): String {
        val letras = "abcdefghjkmnpqrstuvwxyz23456789"
        return (1..6).map { letras.random() }.joinToString("")
    }

    suspend fun criarGrupo(nomeGrupo: String, meuNome: String, telefone: String, pix: String) {
        val ref = db.collection("grupos").document()
        val codigo = novoCodigo()
        val b = db.batch()
        b.set(
            ref, mapOf(
                "nome" to nomeGrupo, "motorista" to uid, "convite" to codigo, "pix" to pix,
                "custos" to custosMapa(Custos()), "ordem" to emptyList<String>(),
                "ultimo" to mapOf("ida" to "07:10", "volta" to "18:00", "vagas" to 4),
            )
        )
        b.set(db.document("convites/$codigo"), mapOf("grupo" to ref.id))
        b.set(ref.collection("membros").document(uid), mapOf("nome" to meuNome))
        b.set(ref.collection("privado").document(uid), mapOf("telefone" to telefone, "endereco" to ""))
        b.set(db.document("usuarios/$uid"), mapOf("grupo" to ref.id))
        b.commit().await()
        escutar(ref.id)
    }

    suspend fun entrarNoGrupo(codigo: String, nome: String, telefone: String, endereco: String) {
        val conv = db.document("convites/${codigo.trim().lowercase()}").get().await()
        val novo = conv.getString("grupo") ?: throw IllegalStateException("Convite não encontrado. Confira o código.")
        val ref = db.collection("grupos").document(novo)
        val b = db.batch()
        b.set(ref.collection("membros").document(uid), mapOf("nome" to nome))
        b.set(ref.collection("privado").document(uid), mapOf("telefone" to telefone, "endereco" to endereco))
        b.set(db.document("usuarios/$uid"), mapOf("grupo" to novo))
        b.commit().await()
        escutar(novo)
    }

    suspend fun salvarMeusDados(nome: String, telefone: String, endereco: String) {
        val b = db.batch()
        b.set(g().collection("membros").document(uid), mapOf("nome" to nome))
        b.set(g().collection("privado").document(uid), mapOf("telefone" to telefone, "endereco" to endereco))
        b.commit().await()
    }

    suspend fun salvarCustos(c: Custos) {
        g().update("custos", custosMapa(c)).await()
    }

    suspend fun salvarPix(pix: String) {
        g().update("pix", pix).await()
    }

    suspend fun salvarOrdem(ordem: List<String>) {
        g().update("ordem", ordem).await()
    }

    // ---------- Caronas ----------

    suspend fun criarCaronas(data: String, ida: String?, volta: String?, vagas: Int): List<Carona> {
        val b = db.batch()
        val novas = mutableListOf<Carona>()
        listOfNotNull(ida?.let { Sentido.IDA to it }, volta?.let { Sentido.VOLTA to it }).forEach { (s, h) ->
            val ref = g().collection("caronas").document()
            val c = Carona(ref.id, data, s, h, vagas, emptyList(), emptyList(), Situacao.ABERTA)
            b.set(ref, caronaMapa(c))
            novas += c
        }
        val ultimo = mutableMapOf<String, Any>("ultimo.vagas" to vagas)
        ida?.let { ultimo["ultimo.ida"] = it }
        volta?.let { ultimo["ultimo.volta"] = it }
        b.update(g(), ultimo)
        b.commit().await()
        return novas
    }

    /** Muda passageiros, espera e vagas numa transação (duas pessoas reservando ao mesmo tempo). */
    private suspend fun <T> mudarVagas(id: String, f: (Carona) -> Pair<Carona, T>): T {
        val ref = g().collection("caronas").document(id)
        return db.runTransaction { tx ->
            val (depois, r) = f(lerCarona(tx.get(ref)))
            tx.update(ref, mapOf("passageiros" to depois.passageiros, "espera" to depois.espera, "vagas" to depois.vagas))
            r
        }.await()
    }

    suspend fun entrar(id: String, quem: String = uid): Vagas.Resultado = mudarVagas(id) { Vagas.entrar(it, quem) }
    suspend fun sair(id: String, quem: String = uid): List<String> = mudarVagas(id) { Vagas.sair(it, quem) }
    suspend fun mudarNumeroDeVagas(id: String, n: Int): List<String> = mudarVagas(id) { Vagas.mudarVagas(it, n) }

    /** Desfaz uma mudança voltando a lista exatamente como estava. */
    suspend fun restaurarLista(c: Carona) {
        g().collection("caronas").document(c.id)
            .update(mapOf("passageiros" to c.passageiros, "espera" to c.espera, "vagas" to c.vagas)).await()
    }

    suspend fun mudarSituacao(id: String, s: Situacao) {
        g().collection("caronas").document(id).update("situacao", s.chave).await()
    }

    suspend fun chegamos(id: String, foram: List<String>, km: Int) {
        g().collection("caronas").document(id)
            .update(mapOf("situacao" to Situacao.FEITA.chave, "foram" to foram, "km" to km)).await()
    }

    // ---------- Mês ----------

    private fun mes(m: String) = g().collection("meses").document(m)

    suspend fun rascunhoMes(m: String, gasolina: Double, valorFinal: Long?) {
        mes(m).set(mapOf("gasolina" to gasolina, "valorFinal" to valorFinal), SetOptions.merge()).await()
    }

    suspend fun fecharMes(m: String, gasolina: Double, valorFinal: Long?, fechado: Boolean = true) {
        mes(m).set(mapOf("fechado" to fechado, "gasolina" to gasolina, "valorFinal" to valorFinal), SetOptions.merge()).await()
    }

    suspend fun marcarPago(m: String, quem: String, pago: Boolean) {
        mes(m).set(mapOf("pagos" to mapOf(quem to if (pago) true else FieldValue.delete())), SetOptions.merge()).await()
    }

    suspend fun aviseiQuePaguei(m: String, avisei: Boolean = true) {
        mes(m).update("avisou.$uid", if (avisei) true else FieldValue.delete()).await()
    }
}
