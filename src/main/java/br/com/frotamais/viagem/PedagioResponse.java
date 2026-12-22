package br.com.frotamais.viagem;

import java.math.BigDecimal;
import java.time.LocalDate;

/** praca nula: pedágio lançado antes da V13, sem a informação. */
public record PedagioResponse(Long id, String praca, LocalDate data, BigDecimal valor) {

    public static PedagioResponse de(Despesa d) {
        return new PedagioResponse(d.getId(), d.getPraca(), d.getData(), d.getValor());
    }
}
