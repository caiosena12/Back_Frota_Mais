package br.com.frotamais.viagem;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Só o valor efetivamente pago; sem desconto de tag, eixos ou horário.
 *
 * praca: nome da praça de pedágio (contratos 1.3), gravado sem os espaços das
 * pontas. Obrigatória em todo pedágio novo (RegrasLancamento.validarPedagio);
 * só a correção de um pedágio antigo, gravado sem ela, pode mantê-la nula.
 */
public record PedagioRequest(
        @Size(max = 120) String praca,
        @NotNull LocalDate data,
        @NotNull @Positive @Digits(integer = 13, fraction = 2) BigDecimal valor) {
}
