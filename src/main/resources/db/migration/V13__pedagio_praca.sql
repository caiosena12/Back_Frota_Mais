-- V13: nome da praça de pedágio, guardado no próprio lançamento como
-- informação histórica (texto, sem cadastro de praças nem chave estrangeira).
--
-- Registros antigos: a praça fica nula. Não é conhecida e não é inventada. A
-- aplicação exige a praça em pedágios novos; a correção de um pedágio antigo
-- pode mantê-la desconhecida, mas depois de informada ela não é apagada.
--
-- Só pedágio tem praça (despesa extra continua com descrição), e a praça
-- gravada nunca é texto em branco. Linhas antigas (praca nula) satisfazem o
-- CHECK, então a migration não falha em banco com dados.

ALTER TABLE despesas_viagem ADD COLUMN praca VARCHAR(120);

ALTER TABLE despesas_viagem ADD CONSTRAINT ck_despesas_viagem_praca
    CHECK (praca IS NULL OR (tipo = 'PEDAGIO' AND btrim(praca) <> ''));
