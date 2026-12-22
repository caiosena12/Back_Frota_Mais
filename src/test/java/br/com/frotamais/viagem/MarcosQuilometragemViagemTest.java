package br.com.frotamais.viagem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import jakarta.persistence.EntityManager;
import tools.jackson.databind.JsonNode;

/**
 * Os três marcos de odômetro da viagem, pelo fluxo real: kmInicialVazio na
 * abertura (saída vazia), kmInicialCarregado no carregamento (abertura ou PUT
 * da viagem em andamento) e kmFinalCarregado na finalização (descarga).
 *
 * Confere persistência, validações, viagens antigas sem os campos, perfis,
 * isolamento entre empresas, cancelamento e a independência em relação à
 * quilometragem dos abastecimentos. As regras já existiam (P4); este teste
 * as fixa de ponta a ponta.
 */
class MarcosQuilometragemViagemTest extends ApiViagemTeste {

    @Autowired
    private EntityManager em;

    @Autowired
    private JdbcTemplate jdbc;

    private String dono;
    private long caminhaoId;

    @BeforeEach
    void preparar() throws Exception {
        dono = registrar().token();
        caminhaoId = criarCaminhao(dono);
    }

    private long abrirComSaidaVazia(String token) throws Exception {
        return criarViagem(token, corpo("caminhaoId", caminhaoId, "dataInicio", "2025-06-01",
                "origem", "Campinas", "destino", "Santos", "valorFrete", "5000.00", "kmInicialVazio", 150000,
                "consumoMedioVazio", "3.00"));
    }

    /** PUT completo da viagem em andamento, registrando o km do carregamento. */
    private static Map<String, Object> carregamento(Object kmCarregamento) {
        return corpo("dataInicio", "2025-06-01", "origem", "Campinas", "destino", "Santos",
                "valorFrete", "5000.00", "kmInicialVazio", 150000, "kmInicialCarregado", kmCarregamento,
                "consumoMedioVazio", "3.00");
    }

    private static Map<String, Object> finalizacao(Object kmFinal) {
        return corpo("dataFim", "2025-06-03", "kmFinalCarregado", kmFinal, "consumoMedioCarregado", "2.50");
    }

    private Map<String, Object> linha(long id) {
        em.flush();
        em.clear();
        return jdbc.queryForMap("SELECT status, km_inicial_vazio, km_inicial_carregado, km_final_carregado"
                + " FROM viagens WHERE id = ?", id);
    }

    private void erro(JsonNode resposta, String trecho) {
        assertTrue(resposta.get("detalhes").toString().contains(trecho), resposta::toString);
    }

    private void kms(JsonNode v, Integer inicial, Integer carregamento, Integer fim) {
        assertEquals(inicial == null ? "null" : inicial.toString(), v.get("kmInicialVazio").toString(), v::toString);
        assertEquals(carregamento == null ? "null" : carregamento.toString(), v.get("kmInicialCarregado").toString(),
                v::toString);
        assertEquals(fim == null ? "null" : fim.toString(), v.get("kmFinalCarregado").toString(), v::toString);
    }

    // ---------- fluxo completo ----------

    @Test
    void registraCadaMarcoNoSeuMomentoEDevolveOsTres() throws Exception {
        Motorista m = criarMotorista(dono, caminhaoId);
        long id = abrirComSaidaVazia(m.token());
        JsonNode v = buscarViagem(m.token(), id);
        kms(v, 150000, null, null);
        assertTrue(v.get("kmFinalVazio").isNull(), v::toString);

        // Carregamento: o motorista vinculado registra pelo PUT da viagem em andamento.
        v = chamar(PUT(VIAGENS + "/" + id), m.token(), carregamento(150120), 200);
        kms(v, 150000, 150120, null);
        assertEquals(150120, v.get("kmFinalVazio").asInt());

        v = finalizar(m.token(), id, finalizacao(150620), 200);
        assertEquals("FINALIZADA", v.get("status").asString());
        kms(v, 150000, 150120, 150620);

        Map<String, Object> l = linha(id);
        assertEquals(150000, l.get("km_inicial_vazio"));
        assertEquals(150120, l.get("km_inicial_carregado"));
        assertEquals(150620, l.get("km_final_carregado"));

        JsonNode r = buscarViagem(dono, id).get("rentabilidade");
        assertEquals(120, r.get("kmVazio").asInt());
        assertEquals(500, r.get("kmCarregado").asInt());
        JsonNode resumo = chamar(GET(VIAGENS), dono, null, 200).get(0);
        assertEquals(120, resumo.get("kmVazio").asInt());
        assertEquals(500, resumo.get("kmCarregado").asInt());
    }

    @Test
    void freteSemDeslocamentoVazioComecaNoCarregamento() throws Exception {
        long id = criarViagem(dono, corpo("caminhaoId", caminhaoId, "dataInicio", "2025-06-01",
                "origem", "A", "destino", "B", "valorFrete", "5000.00", "kmInicialCarregado", 150000));
        JsonNode v = finalizar(dono, id, finalizacao(150400), 200);
        kms(v, null, 150000, 150400);
        assertTrue(v.get("kmFinalVazio").isNull(), v::toString);
        assertEquals(0, v.get("rentabilidade").get("kmVazio").asInt());
    }

    // ---------- validações ----------

    @Test
    void recusaQuilometragemNegativaEmCadaMomento() throws Exception {
        chamar(POST(VIAGENS), dono, corpo("caminhaoId", caminhaoId, "dataInicio", "2025-06-01",
                "kmInicialVazio", -1), 400);
        long id = abrirComSaidaVazia(dono);
        chamar(PUT(VIAGENS + "/" + id), dono, carregamento(-1), 400);
        chamar(PUT(VIAGENS + "/" + id), dono, carregamento(150120), 200);
        chamar(POST(VIAGENS + "/" + id + "/finalizar"), dono, finalizacao(-1), 400);
        assertEquals("EM_ANDAMENTO", linha(id).get("status"));
    }

    @Test
    void recusaCarregamentoAntesDaSaidaEFinalAntesDoCarregamento() throws Exception {
        long id = abrirComSaidaVazia(dono);
        erro(chamar(PUT(VIAGENS + "/" + id), dono, carregamento(149999), 400), "carregamento deve ser maior");
        erro(chamar(PUT(VIAGENS + "/" + id), dono, carregamento(150000), 400), "carregamento deve ser maior");
        assertEquals(null, linha(id).get("km_inicial_carregado"));

        chamar(PUT(VIAGENS + "/" + id), dono, carregamento(150120), 200);
        erro(finalizar(dono, id, finalizacao(150119), 400), "final deve ser maior");
        erro(finalizar(dono, id, finalizacao(150120), 400), "final deve ser maior");
        Map<String, Object> l = linha(id);
        assertEquals("EM_ANDAMENTO", l.get("status"));
        assertEquals(null, l.get("km_final_carregado"));
    }

    @Test
    void naoFinalizaSemKmFinalNemSemKmDoCarregamento() throws Exception {
        long id = abrirComSaidaVazia(dono);
        chamar(POST(VIAGENS + "/" + id + "/finalizar"), dono,
                corpo("dataFim", "2025-06-03", "consumoMedioCarregado", "2.50"), 400);
        erro(finalizar(dono, id, finalizacao(150620), 400), "carregamento antes da quilometragem final");
        assertEquals("EM_ANDAMENTO", linha(id).get("status"));
    }

    @Test
    void kmFinalNaoEntraPeloPutDaViagemEmAndamento() throws Exception {
        long id = abrirComSaidaVazia(dono);
        Map<String, Object> c = carregamento(150120);
        c.put("kmFinalCarregado", 150620);
        erro(chamar(PUT(VIAGENS + "/" + id), dono, c, 400), "finalização");
        assertEquals(null, linha(id).get("km_inicial_carregado"));
    }

    // ---------- viagens antigas ----------

    @Test
    void viagensAntigasSemOsMarcosContinuamConsultaveis() throws Exception {
        long finalizada = criarViagem(dono, corpo("caminhaoId", caminhaoId, "dataInicio", "2025-05-01",
                "origem", "A", "destino", "B", "valorFrete", "3000.00", "kmInicialCarregado", 100000));
        finalizar(dono, finalizada, corpo("dataFim", "2025-05-02", "kmFinalCarregado", 100300,
                "consumoMedioCarregado", "2.50"), 200);
        long aberta = criarViagem(dono, corpo("caminhaoId", caminhaoId, "dataInicio", "2025-06-01",
                "kmInicialVazio", 150000));
        em.flush();
        // Simula registros gravados sem os marcos (nada é inventado para eles).
        jdbc.update("UPDATE viagens SET km_inicial_carregado = NULL, km_final_carregado = NULL WHERE id = ?",
                finalizada);
        jdbc.update("UPDATE viagens SET km_inicial_vazio = NULL WHERE id = ?", aberta);
        em.clear();

        JsonNode v = buscarViagem(dono, finalizada);
        kms(v, null, null, null);
        // Frete encerrado devolve a fotografia gravada na finalização, sem recalcular.
        assertEquals(300, v.get("rentabilidade").get("kmCarregado").asInt());
        kms(buscarViagem(dono, aberta), null, null, null);
        assertEquals(2, chamar(GET(VIAGENS), dono, null, 200).size());
    }

    // ---------- perfis, correção e isolamento ----------

    @Test
    void motoristaNaoCorrigeKmDeViagemFinalizadaEDonoCorrigeComAuditoria() throws Exception {
        Motorista m = criarMotorista(dono, caminhaoId);
        long id = abrirComSaidaVazia(m.token());
        chamar(PUT(VIAGENS + "/" + id), m.token(), carregamento(150120), 200);
        finalizar(m.token(), id, finalizacao(150620), 200);

        Map<String, Object> correcao = carregamento(150120);
        correcao.put("dataFim", "2025-06-03");
        correcao.put("kmFinalCarregado", 150700);
        correcao.put("consumoMedioCarregado", "2.50");
        correcao.put("motoristaId", m.id());
        chamar(PUT(VIAGENS + "/" + id), m.token(), correcao, 403);
        assertEquals(150620, linha(id).get("km_final_carregado"));

        correcao.put("kmFinalCarregado", 150100);
        erro(chamar(PUT(VIAGENS + "/" + id), dono, correcao, 400), "final deve ser maior");

        correcao.put("kmFinalCarregado", 150700);
        JsonNode v = chamar(PUT(VIAGENS + "/" + id), dono, correcao, 200);
        assertEquals(150700, v.get("kmFinalCarregado").asInt());
        assertEquals(580, v.get("rentabilidade").get("kmCarregado").asInt());

        JsonNode alteracoes = chamar(GET(VIAGENS + "/" + id + "/alteracoes"), dono, null, 200);
        assertEquals(1, alteracoes.size(), alteracoes::toString);
        assertEquals("kmFinalCarregado", alteracoes.get(0).get("campo").asString());
        assertEquals("150620", alteracoes.get(0).get("valorAnterior").asString());
        assertEquals("150700", alteracoes.get(0).get("valorNovo").asString());
    }

    @Test
    void outraEmpresaEMotoristaSemVinculoNaoRegistramMarcos() throws Exception {
        long id = abrirComSaidaVazia(dono);
        String outraEmpresa = registrar().token();
        Motorista semVinculo = criarMotorista(dono, criarCaminhao(dono));

        for (String token : new String[] {outraEmpresa, semVinculo.token()}) {
            chamar(PUT(VIAGENS + "/" + id), token, carregamento(150120), 404);
            chamar(POST(VIAGENS + "/" + id + "/finalizar"), token, finalizacao(150620), 404);
        }
        Map<String, Object> l = linha(id);
        assertEquals("EM_ANDAMENTO", l.get("status"));
        assertEquals(null, l.get("km_inicial_carregado"));
    }

    // ---------- cancelamento e abastecimentos ----------

    @Test
    void cancelamentoNaoExigeKmFinalMasValidaSeInformado() throws Exception {
        long id = abrirComSaidaVazia(dono);
        chamar(PUT(VIAGENS + "/" + id), dono, carregamento(150120), 200);
        String url = VIAGENS + "/" + id + "/cancelar";
        erro(chamar(POST(url), dono, corpo("motivo", "Cliente desistiu", "dataFim", "2025-06-02",
                "kmFinalCarregado", 150100), 400), "final deve ser maior");
        assertEquals("EM_ANDAMENTO", linha(id).get("status"));

        JsonNode v = chamar(POST(url), dono, corpo("motivo", "Cliente desistiu", "dataFim", "2025-06-02"), 200);
        assertEquals("CANCELADA", v.get("status").asString());
        kms(v, 150000, 150120, null);
    }

    @Test
    void quilometragemDoAbastecimentoNaoAlteraOsMarcosDaViagem() throws Exception {
        long id = abrirComSaidaVazia(dono);
        chamar(POST(VIAGENS + "/" + id + "/abastecimentos"), dono, corpo("tipo", "DIESEL", "data", "2025-06-01",
                "quilometragem", 150050, "litros", "100", "valorTotal", "600.00"), 201);
        JsonNode v = buscarViagem(dono, id);
        kms(v, 150000, null, null);
        assertEquals(150050, v.get("abastecimentosDiesel").get(0).get("quilometragem").asInt());
    }
}
