package br.arthur.caroninha.regras

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Regras do Caroninha em Kotlin puro (sem Android), cobertas por testes de unidade.

enum class Sentido(val chave: String, val rotulo: String) {
    IDA("ida", "Ida"), VOLTA("volta", "Volta");

    companion object {
        fun de(s: String?) = if (s == "volta") VOLTA else IDA
    }
}

enum class Situacao(val chave: String) {
    ABERTA("aberta"), FEITA("feita"), CANCELADA("cancelada");

    companion object {
        fun de(s: String?) = entries.firstOrNull { it.chave == s } ?: ABERTA
    }
}

/** Uma carona (um trecho: ida ou volta). [data] = "aaaa-mm-dd", [hora] = "hh:mm". */
data class Carona(
    val id: String,
    val data: String,
    val sentido: Sentido,
    val hora: String,
    val vagas: Int,
    val passageiros: List<String>,
    val espera: List<String>,
    val situacao: Situacao,
    val foram: List<String> = emptyList(),
    val km: Int? = null,
) {
    val livres: Int get() = (vagas - passageiros.size).coerceAtLeast(0)

    /** Com 5 pessoas o carro vai apertado (a 5ª vaga existe sempre, só avisa). */
    val apertado: Boolean get() = passageiros.size >= VAGAS_CONFORTAVEIS + 1

    companion object {
        /** Toda carona tem 5 vagas; até 4 vai confortável, a 5ª deixa o carro apertado. */
        const val VAGAS = 5
        const val VAGAS_CONFORTAVEIS = 4
    }
}

/** Um trecho que entra na conta do mês: quem foi e quantos km. */
data class Trecho(
    val data: String,
    val sentido: Sentido,
    val km: Int,
    val foram: List<String>,
    val automatico: Boolean = false,
)

/** Reservas: vaga para quem pede primeiro; lotou, entra na espera. Desistir nunca custa nada. */
object Vagas {
    enum class Resultado { VAGA, ESPERA, JA_ESTA }

    /** Passa quem está na espera para as vagas livres, na ordem de pedido. */
    fun promover(c: Carona): Pair<Carona, List<String>> {
        val p = c.passageiros.toMutableList()
        val e = c.espera.toMutableList()
        val movidos = mutableListOf<String>()
        while (p.size < c.vagas && e.isNotEmpty()) {
            val x = e.removeAt(0)
            p += x
            movidos += x
        }
        return c.copy(passageiros = p, espera = e) to movidos
    }

    fun entrar(c: Carona, quem: String): Pair<Carona, Resultado> = when {
        quem in c.passageiros || quem in c.espera -> c to Resultado.JA_ESTA
        c.passageiros.size < c.vagas -> c.copy(passageiros = c.passageiros + quem) to Resultado.VAGA
        else -> c.copy(espera = c.espera + quem) to Resultado.ESPERA
    }

    /** Tira [quem] da lista ou da espera e devolve quem ganhou a vaga. */
    fun sair(c: Carona, quem: String): Pair<Carona, List<String>> =
        promover(c.copy(passageiros = c.passageiros - quem, espera = c.espera - quem))

    /** Muda o número de vagas (4 ou 5). Não deixa ficar com menos vagas que passageiros. */
    fun mudarVagas(c: Carona, n: Int): Pair<Carona, List<String>> {
        if (n < 1 || c.passageiros.size > n) return c to emptyList()
        return promover(c.copy(vagas = n))
    }
}

data class ItemManut(val nome: String, val custo: Double, val km: Double) {
    val porKm: Double get() = if (km > 0) custo / km else 0.0
}

/** Custos do carro. Manutenção pode vir da conta dos itens, ser digitada à mão ou ser desligada. */
data class Custos(
    val consumo: Double = 12.0,
    val gasolina: Double = 6.29,
    val manutKm: Double = manutDosItens(ITENS_PADRAO),
    val manutManual: Boolean = false,
    val manutLigada: Boolean = true,
    val itens: List<ItemManut> = ITENS_PADRAO,
) {
    val manutEfetiva: Double get() = if (manutLigada) manutKm else 0.0
    fun gasolinaPorKm(preco: Double = gasolina): Double = if (consumo > 0) preco / consumo else 0.0
    fun porKm(preco: Double = gasolina): Double = gasolinaPorKm(preco) + manutEfetiva

    fun comItem(i: Int, item: ItemManut): Custos {
        val novos = itens.toMutableList().also { it[i] = item }
        return copy(itens = novos, manutKm = if (manutManual) manutKm else manutDosItens(novos))
    }

    fun comManutManual(v: Double) = copy(manutKm = v, manutManual = true)
    fun usarItens() = copy(manutManual = false, manutKm = manutDosItens(itens))
    fun voltarAoSugerido() = copy(itens = ITENS_PADRAO, manutManual = false, manutKm = manutDosItens(ITENS_PADRAO))

    companion object {
        /** Valores sugeridos para um carro popular (somam R$ 0,15 por km). */
        val ITENS_PADRAO = listOf(
            ItemManut("Óleo e filtros", 350.0, 10000.0),
            ItemManut("Pneus", 1600.0, 40000.0),
            ItemManut("Freios", 600.0, 30000.0),
            ItemManut("Revisões e outros", 1100.0, 20000.0),
        )

        fun manutDosItens(itens: List<ItemManut>): Double = itens.sumOf { it.porKm }
    }
}

object Conta {
    const val KM_PADRAO = 22

    /**
     * Divide [total] (em centavos) na proporção das caronas de cada um.
     * Os centavos que sobram vão, um a um, para quem mais andou. A soma sempre fecha no total.
     */
    fun dividir(total: Long, contagem: Map<String, Int>, desempate: (String) -> String = { it }): Map<String, Long> {
        val ids = contagem.filterValues { it > 0 }.keys
            .sortedWith(compareByDescending<String> { contagem.getValue(it) }.thenBy { desempate(it) })
        val unidades = ids.sumOf { contagem.getValue(it).toLong() }
        val partes = LinkedHashMap<String, Long>()
        if (ids.isEmpty()) return partes
        if (total <= 0 || unidades == 0L) return ids.associateWithTo(partes) { 0L }
        var dado = 0L
        for (i in ids) {
            val p = total * contagem.getValue(i) / unidades
            partes[i] = p
            dado += p
        }
        var sobra = total - dado
        var k = 0
        while (sobra > 0) {
            val i = ids[k % ids.size]
            partes[i] = partes.getValue(i) + 1
            sobra--
            k++
        }
        return partes
    }

    /** Média de km dos últimos 5 trechos no mesmo sentido (22 km se ainda não houver). */
    fun kmMedia(anteriores: List<Trecho>, sentido: Sentido): Int {
        val u = anteriores.filter { it.sentido == sentido }.takeLast(5)
        return if (u.isEmpty()) KM_PADRAO else (u.sumOf { it.km }.toDouble() / u.size).roundToInt()
    }

    /**
     * Trechos que entram na conta, em ordem.
     * - Só conta quem foi no carro (cancelada ou sem ninguém não entra).
     * - Carona de um dia que já passou e ficou sem "Chegamos": conta quem estava na lista, com a km média.
     */
    fun trechos(caronas: List<Carona>, hoje: String): List<Trecho> {
        val saida = mutableListOf<Trecho>()
        for (c in caronas.sortedWith(compareBy({ it.data }, { it.hora }, { it.sentido.ordinal }))) {
            when {
                c.situacao == Situacao.FEITA && c.foram.isNotEmpty() ->
                    saida += Trecho(c.data, c.sentido, c.km ?: kmMedia(saida, c.sentido), c.foram)
                c.situacao == Situacao.ABERTA && c.data < hoje && c.passageiros.isNotEmpty() ->
                    saida += Trecho(c.data, c.sentido, kmMedia(saida, c.sentido), c.passageiros, automatico = true)
            }
        }
        return saida
    }

    data class Mes(
        val trechos: List<Trecho>,
        val km: Int,
        val gasolinaC: Long,
        val manutC: Long,
        val calculado: Long,
        val total: Long,
        val contagem: Map<String, Int>,
        val partes: Map<String, Long>,
    ) {
        val caronas: Int get() = contagem.values.sum()
    }

    /** Conta de um mês ("aaaa-mm"). [valorFinal] (centavos) substitui o calculado, se o motorista ajustou. */
    fun mes(
        todos: List<Trecho>,
        mes: String,
        custos: Custos,
        gasolina: Double = custos.gasolina,
        valorFinal: Long? = null,
        desempate: (String) -> String = { it },
    ): Mes {
        val t = todos.filter { it.data.startsWith(mes) }
        val km = t.sumOf { it.km }
        val g = (km * custos.gasolinaPorKm(gasolina) * 100).roundToLong()
        val m = (km * custos.manutEfetiva * 100).roundToLong()
        val contagem = LinkedHashMap<String, Int>()
        t.forEach { tr -> tr.foram.forEach { contagem[it] = (contagem[it] ?: 0) + 1 } }
        val total = valorFinal ?: (g + m)
        return Mes(t, km, g, m, g + m, total, contagem, dividir(total, contagem, desempate))
    }

    /** Custo de um trecho em centavos: (gasolina, manutenção). */
    fun custoTrecho(km: Int, custos: Custos): Pair<Long, Long> =
        (km * custos.gasolinaPorKm() * 100).roundToLong() to (km * custos.manutEfetiva * 100).roundToLong()
}

object Formato {
    private val dias = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")
    private val meses = listOf(
        "janeiro", "fevereiro", "março", "abril", "maio", "junho",
        "julho", "agosto", "setembro", "outubro", "novembro", "dezembro",
    )

    fun brl(centavos: Long): String =
        NumberFormat.getCurrencyInstance(Locale("pt", "BR")).format(centavos / 100.0)
            .replace(' ', ' ').replace(' ', ' ')

    /** "3 vagas" / "1 vaga (apertado)" / "lotada": a 5ª vaga só avisa que o carro fica apertado. */
    fun vagas(c: Carona): String {
        val n = c.livres
        if (n == 0) return "lotada"
        val conforto = (Carona.VAGAS_CONFORTAVEIS - c.passageiros.size).coerceAtLeast(0)
        return when {
            conforto == 0 -> "1 vaga (apertado)"
            n > conforto -> "$conforto ${if (conforto == 1) "vaga" else "vagas"} (+1 apertado)"
            else -> "$n ${if (n == 1) "vaga" else "vagas"}"
        }
    }

    /** "07:10" → "7h10"; "18:00" → "18h". */
    fun hora(h: String): String {
        val p = h.split(":")
        val hh = p.getOrNull(0)?.toIntOrNull() ?: return h
        val mm = p.getOrNull(1) ?: "00"
        return "${hh}h" + if (mm == "00") "" else mm
    }

    fun somarMinutos(h: String, m: Int): String {
        val p = h.split(":")
        val total = ((p[0].toInt() * 60 + p[1].toInt() + m) % 1440 + 1440) % 1440
        return "%02d:%02d".format(total / 60, total % 60)
    }

    /** "2026-12-02" → "qua 2/12". */
    fun dataCurta(d: String): String {
        val x = LocalDate.parse(d)
        return "${dias[x.dayOfWeek.value - 1]} ${x.dayOfMonth}/${x.monthValue}"
    }

    fun diaFalado(d: String, hoje: LocalDate): String = when (LocalDate.parse(d)) {
        hoje -> "hoje"
        hoje.plusDays(1) -> "amanhã"
        else -> dataCurta(d)
    }

    fun diaTitulo(d: String, hoje: LocalDate): String = when (LocalDate.parse(d)) {
        hoje -> "Hoje · ${dataCurta(d)}"
        hoje.plusDays(1) -> "Amanhã · ${dataCurta(d)}"
        else -> dataCurta(d)
    }

    /** "2026-11" → "novembro". */
    fun nomeMes(ym: String): String = meses[ym.substring(5, 7).toInt() - 1]

    fun nomeMesTitulo(ym: String): String = nomeMes(ym).replaceFirstChar { it.uppercase() }

    fun mesDe(d: String): String = d.substring(0, 7)

    fun mesVizinho(ym: String, delta: Long): String = LocalDate.parse("$ym-01").plusMonths(delta).toString().substring(0, 7)

    /** Número para mostrar num campo: 0.15 → "0.15", 12.0 → "12". */
    fun numero(v: Double, casas: Int = 3): String =
        BigDecimal(v).setScale(casas, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    fun lerNumero(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

    /** Link do WhatsApp para um telefone brasileiro digitado de qualquer jeito. */
    fun linkWhats(telefone: String): String? {
        val d = telefone.filter { it.isDigit() }
        if (d.length < 10) return null
        return "https://wa.me/" + if (d.length <= 11) "55$d" else d
    }
}

object Versao {
    /** "0.10.0" é mais nova que "0.9.3"; aceita "v0.2.0". */
    fun maisNova(candidata: String, atual: String): Boolean {
        fun partes(v: String) = v.trim().removePrefix("v").split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = partes(candidata)
        val b = partes(atual)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}

/** Textos que vão para o grupo do WhatsApp. */
object Mensagens {
    fun anuncio(dia: String, caronas: List<Carona>, link: (Carona) -> String): String = buildString {
        appendLine("🚗 Vou de carro $dia!")
        caronas.forEach { c ->
            appendLine("${c.sentido.rotulo} às ${Formato.hora(c.hora)} · ${Formato.vagas(c)}")
            appendLine(link(c))
        }
        append("Toque no link para garantir a sua.")
    }

    fun cancelamento(dia: String, c: Carona): String =
        "😕 Não vou mais de carro $dia.\n${c.sentido.rotulo} das ${Formato.hora(c.hora)} cancelada. Ninguém paga nada."

    fun cobranca(mes: String, linhas: List<Triple<String, Int, Long>>, pix: String): String = buildString {
        appendLine("💸 Caronas de ${Formato.nomeMes(mes)}")
        linhas.forEach { (nome, n, v) ->
            appendLine("$nome: $n ${if (n == 1) "carona" else "caronas"} · ${Formato.brl(v)}")
        }
        if (pix.isNotBlank()) appendLine("Pix: $pix")
        append("Obrigado por ajudarem com a gasolina!")
    }

    fun convite(grupo: String, link: String, codigo: String): String =
        "Entre no grupo de caronas \"$grupo\" no Caroninha: $link\n(código do convite: $codigo)"
}
