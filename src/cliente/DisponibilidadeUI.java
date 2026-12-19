package cliente;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDateTime;

/** Regra 9.15: a agenda do servidor e historica; o cliente filtra o que pode oferecer. */
final class DisponibilidadeUI {
    private DisponibilidadeUI() { }

    static boolean iniciou(String data, String inicio, Clock relogio) {
        try {
            return LocalDateTime.parse(data + "T" + inicio).isBefore(LocalDateTime.now(relogio));
        } catch (DateTimeException | NullPointerException ex) {
            return false; // O formulario ainda incompleto sera validado antes de enviar.
        }
    }
}
