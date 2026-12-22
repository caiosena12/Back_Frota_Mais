package br.com.frotamais.viagem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import jakarta.persistence.EntityManager;
import tools.jackson.databind.JsonNode;

/**
 * Praça do pedágio, contratos 1.3 (V13): obrigatória nos pedágios novos
 * (lançamento e viagem histórica), sem os espaços das pontas, gravada e
 * devolvida no lançamento e no detalhe da viagem; pedágios antigos continuam
 * sem ela (nula, nunca inventada). Também confere auditoria, isolamento entre
 * empresas, perfil MOTORISTA e as restrições do banco.
 *
 * O EntityManager é esvaziado antes de ler o banco com SQL, para que a consulta
 * veja o que foi de fato gravado, e não só o objeto em memória.
 */
class PracaPedagioTest extends ApiViagemTeste {

    @Autowired
    private EntityManager em;

    @Autowired
    private JdbcTemplate jdbc;

    private String dono;
    private long caminhaoId;
    private long viagemId;
    private String url;

    @BeforeEach
    void preparar() throws Exception {
        dono = registrar().token();
        caminhaoId = criarCaminhao(dono);
        viagemId = criarViagem(dono, corpo("caminhaoId", caminhaoId, "dataInicio", "2025-06-01",
                "origem", "Campinas", "destino", "Santos", "valorFrete", "5000.00", "kmInicialCarregado", 150000));
        url = VIAGENS + "/" + viagemId;
    }

    private static Map<String, Object> pedagio(Object praca, String data, String valor) {
        return corpo("praca", praca, "data", data, "valor", valor);
    }

    private Map<String, Object> linha(long id) {
        em.flush();
        em.clear();
        return jdbc.queryForMap("SELECT * FROM despesas_viagem WHERE id = ?", id);
    }

    private int pedagiosGravados() {
        em.flush();
        return jdbc.queryForObject("SELECT count(*) FROM despesas_viagem WHERE viagem_id = ? AND tipo = 'PEDAGIO'",
                Integer.class, viagemId);
    }

    private void erro(JsonNode resposta, String trecho) {
        assertTrue(resposta.get("detalhes").toString().contains(trecho), resposta::toString);
    }

    /** Simula um pedágio gravado antes da V13: sem praça. */
    private long pedagioAntigo() throws Exception {
        long id = chamar(POST(url + "/pedagios"), dono, pedagio("Palmital", "2025-06-02", "18.90"), 201)
                .get("id").asLong();
        em.flush();
        jdbc.update("UPDATE despesas_viagem SET praca = NULL WHERE id = ?", id);
        em.clear();
        return id;
    }

    // ---------- cadastro, persistência e consulta ----------

    @Test
    void gravaAPracaSemEspacosDasPontasEDevolveNoLancamentoENoDetalhe() throws Exception {
        JsonNode p = chamar(POST(url + "/pedagios"), dono, pedagio("  Palmital  ", "2025-06-02", "18.90"), 201);
        assertEquals("Palmital", p.get("praca").asString());
        dinheiro("18.90", p.get("valor"));
        assertEquals("2025-06-02", p.get("data").asString());

        Map<String, Object> l = linha(p.get("id").asLong());
        assertEquals("Palmital", l.get("praca"));
        assertEquals("PEDAGIO", l.get("tipo"));
        assertNull(l.get("descricao"));

        JsonNode detalhe = buscarViagem(dono, viagemId).get("pedagios").get(0);
        assertEquals(p.get("id").asLong(), detalhe.get("id").asLong());
        assertEquals("Palmital", detalhe.get("praca").asString());
        dinheiro("18.90", detalhe.get("valor"));
    }

    @Test
    void pedagioNovoSemPracaERecusadoENadaEGravado() throws Exception {
        erro(chamar(POST(url + "/pedagios"), dono, corpo("data", "2025-06-02", "valor", "18.90"), 400), "praça");
        erro(chamar(POST(url + "/pedagios"), dono, pedagio(null, "2025-06-02", "18.90"), 400), "praça");
        erro(chamar(POST(url + "/pedagios"), dono, pedagio("", "2025-06-02", "18.90"), 400), "praça");
        erro(chamar(POST(url + "/pedagios"), dono, pedagio("   ", "2025-06-02", "18.90"), 400), "praça");
        assertEquals(0, pedagiosGravados());
    }

    @Test
    void pracaRespeitaOLimiteDe120Caracteres() throws Exception {
        erro(chamar(POST(url + "/pedagios"), dono, pedagio("P".repeat(121), "2025-06-02", "18.90"), 400),
                "praca: deve ter no máximo 120 caracteres");
        assertEquals(0, pedagiosGravados());
        JsonNode p = chamar(POST(url + "/pedagios"), dono, pedagio("P".repeat(120), "2025-06-02", "18.90"), 201);
        assertEquals(120, p.get("praca").asString().length());
    }

    @Test
    void correcaoTrocaAPracaMasNaoApaga() throws Exception {
        long id = chamar(POST(url + "/pedagios"), dono, pedagio("Palmital", "2025-06-02", "18.90"), 201)
                .get("id").asLong();
        JsonNode p = chamar(PUT(url + "/pedagios/" + id), dono, pedagio(" Ourinhos ", "2025-06-02", "21.40"), 200);
        assertEquals("Ourinhos", p.get("praca").asString());
        assertEquals("Ourinhos", linha(id).get("praca"));

        erro(chamar(PUT(url + "/pedagios/" + id), dono, corpo("data", "2025-06-02", "valor", "21.40"), 400), "praça");
        erro(chamar(PUT(url + "/pedagios/" + id), dono, pedagio("  ", "2025-06-02", "21.40"), 400), "praça");
        assertEquals("Ourinhos", linha(id).get("praca"));
    }

    // ---------- registros antigos ----------

    @Test
    void pedagioAntigoSemPracaContinuaConsultavelComNulo() throws Exception {
        pedagioAntigo();
        JsonNode p = buscarViagem(dono, viagemId).get("pedagios").get(0);
        assertTrue(p.has("praca"), p::toString);
        assertTrue(p.get("praca").isNull(), p::toString);
        dinheiro("18.90", p.get("valor"));
        dinheiro("18.90", buscarViagem(dono, viagemId).get("rentabilidade").get("pedagios"));
    }

    @Test
    void correcaoDePedagioAntigoPodeManterAPracaDesconhecidaOuInformala() throws Exception {
        long id = pedagioAntigo();
        JsonNode p = chamar(PUT(url + "/pedagios/" + id), dono, corpo("data", "2025-06-02", "valor", "20.00"), 200);
        assertTrue(p.get("praca").isNull(), p::toString);
        assertNull(linha(id).get("praca"));
        dinheiro("20.00", p.get("valor"));

        // Texto em branco nunca vale como praça, nem no registro antigo.
        chamar(PUT(url + "/pedagios/" + id), dono, pedagio(" ", "2025-06-02", "20.00"), 400);

        p = chamar(PUT(url + "/pedagios/" + id), dono, pedagio("Palmital", "2025-06-02", "20.00"), 200);
        assertEquals("Palmital", p.get("praca").asString());
        // Depois de informada, a praça não volta a ser desconhecida.
        chamar(PUT(url + "/pedagios/" + id), dono, corpo("data", "2025-06-02", "valor", "20.00"), 400);
        assertEquals("Palmital", linha(id).get("praca"));
    }

    // ---------- viagem histórica ----------

    @Test
    void viagemHistoricaExigeAPracaEmCadaPedagio() throws Exception {
        long outro = criarCaminhao(dono);
        Map<String, Object> h = corpo("caminhaoId", outro, "dataInicio", "2025-03-01", "dataFim", "2025-03-03",
                "origem", "A", "destino", "B", "valorFrete", "2000.00", "kmInicialCarregado", 140000,
                "kmFinalCarregado", 140500, "consumoMedioCarregado", "2.50");
        h.put("pedagios", List.of(pedagio("Palmital", "2025-03-01", "18.90"),
                corpo("data", "2025-03-02", "valor", "10.00")));
        erro(chamar(POST(VIAGENS + "/historicas"), dono, h, 400), "praça");
        h.put("pedagios", List.of(pedagio("  ", "2025-03-02", "10.00")));
        chamar(POST(VIAGENS + "/historicas"), dono, h, 400);
        em.flush();
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM viagens WHERE caminhao_id = ?", Integer.class, outro));

        h.put("pedagios", List.of(pedagio(" Palmital ", "2025-03-01", "18.90")));
        JsonNode v = chamar(POST(VIAGENS + "/historicas"), dono, h, 201);
        assertEquals("Palmital", v.get("pedagios").get(0).get("praca").asString());
        assertEquals("Palmital", linha(v.get("pedagios").get(0).get("id").asLong()).get("praca"));
    }

    // ---------- auditoria ----------

    @Test
    void correcaoEmViagemFinalizadaAuditaAPraca() throws Exception {
        long id = chamar(POST(url + "/pedagios"), dono, pedagio("Palmital", "2025-06-02", "18.90"), 201)
                .get("id").asLong();
        finalizar(dono, viagemId, corpo("dataFim", "2025-06-03", "kmFinalCarregado", 150500,
                "consumoMedioCarregado", "2.50"), 200);
        chamar(PUT(url + "/pedagios/" + id), dono, pedagio("Ourinhos", "2025-06-02", "18.90"), 200);

        JsonNode lista = chamar(GET(url + "/alteracoes"), dono, null, 200);
        assertEquals(1, lista.size(), lista::toString);
        JsonNode a = lista.get(0);
        assertEquals("PEDAGIO", a.get("entidade").asString());
        assertEquals(id, a.get("registroId").asLong());
        assertEquals("praca", a.get("campo").asString());
        assertEquals("Palmital", a.get("valorAnterior").asString());
        assertEquals("Ourinhos", a.get("valorNovo").asString());
    }

    @Test
    void inclusaoEmViagemCanceladaAuditaAPraca() throws Exception {
        chamar(POST(url + "/cancelar"), dono, corpo("motivo", "Cliente desistiu", "dataFim", "2025-06-03"), 200);
        long id = chamar(POST(url + "/pedagios"), dono, pedagio("Palmital", "2025-06-02", "18.90"), 201)
                .get("id").asLong();

        boolean auditada = false;
        for (JsonNode a : chamar(GET(url + "/alteracoes"), dono, null, 200)) {
            if (a.get("registroId").asLong() == id && a.get("campo").asString().equals("praca")) {
                assertTrue(a.get("valorAnterior").isNull(), a::toString);
                assertEquals("Palmital", a.get("valorNovo").asString());
                auditada = true;
            }
        }
        assertTrue(auditada);
    }

    // ---------- perfis e isolamento ----------

    @Test
    void motoristaVinculadoLancaComPracaEViagemDeOutraEmpresaResponde404() throws Exception {
        Motorista m = criarMotorista(dono, caminhaoId);
        JsonNode p = chamar(POST(url + "/pedagios"), m.token(), pedagio("Palmital", "2025-06-02", "18.90"), 201);
        assertEquals("Palmital", p.get("praca").asString());
        assertEquals("Palmital", buscarViagem(m.token(), viagemId).get("pedagios").get(0).get("praca").asString());

        String outraEmpresa = registrar().token();
        long id = p.get("id").asLong();
        chamar(GET(url), outraEmpresa, null, 404);
        chamar(POST(url + "/pedagios"), outraEmpresa, pedagio("Intrusa", "2025-06-02", "1.00"), 404);
        chamar(PUT(url + "/pedagios/" + id), outraEmpresa, pedagio("Intrusa", "2025-06-02", "1.00"), 404);
        assertEquals("Palmital", linha(id).get("praca"));
        assertEquals(1, pedagiosGravados());
    }

    // ---------- despesa extra e banco ----------

    @Test
    void despesaExtraNaoTemPraca() throws Exception {
        JsonNode d = despesaExtra(dono, viagemId, "Lavagem", "2025-06-02", "50.00");
        assertFalse(d.has("praca"), d::toString);
        assertNull(linha(d.get("id").asLong()).get("praca"));
        // Leitura estrita do JSON: praca não é campo da despesa extra.
        chamar(POST(url + "/despesas-extras"), dono, corpo("descricao", "Lavagem", "praca", "Palmital",
                "data", "2025-06-02", "valor", "50.00"), 400);
    }

    // Um teste por violação: o erro do CHECK aborta a transação do PostgreSQL.

    @Test
    void bancoRecusaPracaEmBranco() throws Exception {
        long pedagio = chamar(POST(url + "/pedagios"), dono, pedagio("Palmital", "2025-06-02", "18.90"), 201)
                .get("id").asLong();
        em.flush();
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE despesas_viagem SET praca = '   ' WHERE id = ?", pedagio));
    }

    @Test
    void bancoRecusaPracaEmDespesaExtra() throws Exception {
        long extra = despesaExtra(dono, viagemId, "Lavagem", "2025-06-02", "50.00").get("id").asLong();
        em.flush();
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE despesas_viagem SET praca = 'Palmital' WHERE id = ?", extra));
    }
}
