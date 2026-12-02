package br.arthur.caroninha.regras

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class RegrasTest {

    private fun carona(
        id: String = "c",
        data: String = "2026-12-02",
        sentido: Sentido = Sentido.IDA,
        vagas: Int = 4,
        passageiros: List<String> = emptyList(),
        espera: List<String> = emptyList(),
        situacao: Situacao = Situacao.ABERTA,
        foram: List<String> = emptyList(),
        km: Int? = null,
    ) = Carona(id, data, sentido, if (sentido == Sentido.IDA) "07:10" else "18:00", vagas, passageiros, espera, situacao, foram, km)

    // ---------- Divisão ----------

    @Test
    fun divisaoSempreFechaNoTotal_100CasosAleatorios() {
        val r = Random(42)
        repeat(100) {
            val total = r.nextLong(0, 200_000)
            val contagem = (1..r.nextInt(1, 10)).associate { "p$it" to r.nextInt(0, 40) }
            val partes = Conta.dividir(total, contagem)
            if (contagem.values.sum() > 0) assertEquals(total, partes.values.sum())
            partes.values.forEach { assertTrue(it >= 0) }
        }
    }

    @Test
    fun centavosQueSobramVaoParaQuemMaisAndou() {
        val partes = Conta.dividir(100, mapOf("ana" to 2, "bia" to 1, "caio" to 1, "duda" to 1, "gabi" to 1, "leo" to 1))
        // 100/7 por carona: ana 28, demais 14 → soma 98; sobram 2 centavos: ana e o próximo na ordem.
        assertEquals(29L, partes["ana"])
        assertEquals(100L, partes.values.sum())
    }

    @Test
    fun divisaoProporcional() {
        val partes = Conta.dividir(30000, mapOf("ana" to 20, "bia" to 10))
        assertEquals(20000L, partes["ana"])
        assertEquals(10000L, partes["bia"])
    }

    @Test
    fun divisaoSemCaronasFicaVazia() {
        assertTrue(Conta.dividir(5000, emptyMap()).isEmpty())
        assertTrue(Conta.dividir(5000, mapOf("ana" to 0)).isEmpty())
    }

    // ---------- Vagas e espera ----------

    @Test
    fun reservaPorOrdemDePedidoEEspera() {
        var c = carona(vagas = 4, passageiros = listOf("a", "b", "c"))
        val (c1, r1) = Vagas.entrar(c, "d"); c = c1
        assertEquals(Vagas.Resultado.VAGA, r1)
        val (c2, r2) = Vagas.entrar(c, "e"); c = c2
        assertEquals(Vagas.Resultado.ESPERA, r2)
        val (c3, r3) = Vagas.entrar(c, "f"); c = c3
        assertEquals(Vagas.Resultado.ESPERA, r3)
        assertEquals(listOf("e", "f"), c.espera)
        assertEquals(Vagas.Resultado.JA_ESTA, Vagas.entrar(c, "a").second)
    }

    @Test
    fun desistirPassaAVagaParaOPrimeiroDaEspera() {
        val c = carona(vagas = 4, passageiros = listOf("a", "b", "c", "d"), espera = listOf("e", "f"))
        val (depois, movidos) = Vagas.sair(c, "b")
        assertEquals(listOf("a", "c", "d", "e"), depois.passageiros)
        assertEquals(listOf("f"), depois.espera)
        assertEquals(listOf("e"), movidos)
    }

    @Test
    fun sairDaEsperaNaoMexeNasVagas() {
        val c = carona(vagas = 4, passageiros = listOf("a", "b", "c", "d"), espera = listOf("e", "f"))
        val (depois, movidos) = Vagas.sair(c, "f")
        assertEquals(c.passageiros, depois.passageiros)
        assertEquals(listOf("e"), depois.espera)
        assertTrue(movidos.isEmpty())
    }

    @Test
    fun quintaVagaPuxaDaEsperaEVoltarA4SoSeCouber() {
        val c = carona(vagas = 4, passageiros = listOf("a", "b", "c", "d"), espera = listOf("e"))
        val (cinco, movidos) = Vagas.mudarVagas(c, 5)
        assertEquals(5, cinco.vagas)
        assertEquals(listOf("e"), movidos)
        val (igual, _) = Vagas.mudarVagas(cinco, 4)
        assertEquals(5, igual.vagas) // 5 passageiros não cabem em 4 vagas
    }

    // ---------- Custos e manutenção ----------

    @Test
    fun manutencaoSugeridaSomaQuinzeCentavos() {
        assertEquals(0.15, Custos.manutDosItens(Custos.ITENS_PADRAO), 1e-9)
        assertEquals(0.15, Custos().manutKm, 1e-9)
    }

    @Test
    fun editarItemRecalculaEVoltarAoSugeridoRestaura() {
        val c = Custos().comItem(1, ItemManut("Pneus", 2000.0, 40000.0))
        assertEquals(0.16, c.manutKm, 1e-9)
        val d = c.voltarAoSugerido()
        assertEquals(Custos.ITENS_PADRAO, d.itens)
        assertEquals(0.15, d.manutKm, 1e-9)
    }

    @Test
    fun valorManualNaoMudaComOsItensAteUsarAConta() {
        val c = Custos().comManutManual(0.2).comItem(0, ItemManut("Óleo e filtros", 700.0, 10000.0))
        assertEquals(0.2, c.manutKm, 1e-9)
        assertEquals(0.185, c.usarItens().manutKm, 1e-9)
    }

    @Test
    fun manutencaoDesligadaCobraSoGasolina() {
        val c = Custos(consumo = 12.0, gasolina = 6.0, manutLigada = false)
        assertEquals(0.5, c.porKm(), 1e-9)
        val (g, m) = Conta.custoTrecho(20, c)
        assertEquals(1000L, g)
        assertEquals(0L, m)
    }

    // ---------- Trechos e mês ----------

    @Test
    fun soContaQuemFoiEIdaEVoltaValem2() {
        val caronas = listOf(
            carona("1", "2026-11-03", Sentido.IDA, passageiros = listOf("a", "b"), situacao = Situacao.FEITA, foram = listOf("a"), km = 20),
            carona("2", "2026-11-03", Sentido.VOLTA, passageiros = listOf("a"), situacao = Situacao.FEITA, foram = listOf("a"), km = 22),
            carona("3", "2026-11-04", Sentido.IDA, passageiros = listOf("b"), situacao = Situacao.CANCELADA),
            carona("4", "2026-11-05", Sentido.IDA, passageiros = listOf("c"), situacao = Situacao.FEITA, foram = emptyList(), km = 20),
        )
        val m = Conta.mes(Conta.trechos(caronas, "2026-12-01"), "2026-11", Custos())
        assertEquals(mapOf("a" to 2), m.contagem)
        assertEquals(42, m.km)
    }

    @Test
    fun caronaEsquecidaContaQuemEstavaNaListaComKmMedia() {
        val caronas = listOf(
            carona("1", "2026-11-03", Sentido.IDA, situacao = Situacao.FEITA, foram = listOf("a"), km = 20),
            carona("2", "2026-11-04", Sentido.IDA, situacao = Situacao.FEITA, foram = listOf("a"), km = 24),
            carona("3", "2026-11-05", Sentido.IDA, passageiros = listOf("a", "b")),     // passou e ficou aberta
            carona("4", "2026-12-01", Sentido.IDA, passageiros = listOf("a")),          // hoje: ainda não conta
        )
        val t = Conta.trechos(caronas, "2026-12-01")
        assertEquals(3, t.size)
        assertEquals(22, t[2].km)
        assertTrue(t[2].automatico)
        assertEquals(listOf("a", "b"), t[2].foram)
    }

    @Test
    fun valorDoMesCalculadoEAjustado() {
        val caronas = listOf(
            carona("1", "2026-11-03", situacao = Situacao.FEITA, foram = listOf("a", "b", "c"), km = 24),
        )
        val custos = Custos(consumo = 12.0, gasolina = 6.0)
        val t = Conta.trechos(caronas, "2026-12-01")
        val m = Conta.mes(t, "2026-11", custos)
        assertEquals(1200L, m.gasolinaC) // 24 km × 0,50
        assertEquals(360L, m.manutC)     // 24 km × 0,15
        assertEquals(1560L, m.total)
        assertEquals(1560L, m.partes.values.sum())
        val ajustado = Conta.mes(t, "2026-11", custos, valorFinal = 3000)
        assertEquals(1000L, ajustado.partes["a"])
    }

    @Test
    fun kmMediaUsaUltimos5NoMesmoSentido() {
        val t = (1..7).map { Trecho("2026-11-0$it", Sentido.IDA, 10 * it, listOf("a")) } +
            Trecho("2026-11-08", Sentido.VOLTA, 100, listOf("a"))
        assertEquals(50, Conta.kmMedia(t, Sentido.IDA)) // 30..70
        assertEquals(100, Conta.kmMedia(t, Sentido.VOLTA))
        assertEquals(Conta.KM_PADRAO, Conta.kmMedia(emptyList(), Sentido.IDA))
    }

    // ---------- Formatos e mensagens ----------

    @Test
    fun formatos() {
        assertEquals("7h10", Formato.hora("07:10"))
        assertEquals("18h", Formato.hora("18:00"))
        assertEquals("07:00", Formato.somarMinutos("07:10", -10))
        assertEquals("00:05", Formato.somarMinutos("23:55", 10))
        assertEquals("qua 2/12", Formato.dataCurta("2026-12-02"))
        assertEquals("amanhã", Formato.diaFalado("2026-12-02", LocalDate.parse("2026-12-01")))
        assertEquals("R$ 434,12", Formato.brl(43412))
        assertEquals("novembro", Formato.nomeMes("2026-11"))
        assertEquals("2026-01", Formato.mesVizinho("2025-12", 1))
        assertEquals("0.15", Formato.numero(0.15))
        assertEquals("12", Formato.numero(12.0))
        assertEquals(6.29, Formato.lerNumero("6,29")!!, 1e-9)
        assertEquals("https://wa.me/5531999990000", Formato.linkWhats("(31) 99999-0000"))
    }

    @Test
    fun mensagemDoGrupo() {
        val c = carona("x", sentido = Sentido.IDA, vagas = Carona.VAGAS, passageiros = listOf("a"))
        val txt = Mensagens.anuncio("amanhã", listOf(c)) { "https://site/c/?r=${it.id}" }
        assertTrue(txt.startsWith("🚗 Vou de carro amanhã!"))
        assertTrue(txt.contains("Ida às 7h10 · 3 vagas (+1 apertado)"))
        assertTrue(txt.contains("https://site/c/?r=x"))
    }

    @Test
    fun comparaVersoes() {
        assertTrue(Versao.maisNova("0.3.0", "0.2.0"))
        assertTrue(Versao.maisNova("v0.10.0", "0.9.3"))
        assertTrue(Versao.maisNova("1.0", "0.9.9"))
        assertTrue(!Versao.maisNova("0.2.0", "0.2.0"))
        assertTrue(!Versao.maisNova("0.1.9", "0.2.0"))
    }

    @Test
    fun quintaVagaSempreAbertaSoAvisaApertado() {
        fun c(n: Int) = carona(vagas = Carona.VAGAS, passageiros = (1..n).map { "p$it" })
        assertEquals("4 vagas (+1 apertado)", Formato.vagas(c(0)))
        assertEquals("1 vaga (+1 apertado)", Formato.vagas(c(3)))
        assertEquals("1 vaga (apertado)", Formato.vagas(c(4)))
        assertEquals("lotada", Formato.vagas(c(5)))
        assertTrue(c(5).apertado)
        assertEquals(Vagas.Resultado.VAGA, Vagas.entrar(c(4), "x").second) // 5ª entra sem precisar abrir
        assertEquals(Vagas.Resultado.ESPERA, Vagas.entrar(c(5), "x").second)
    }
}
