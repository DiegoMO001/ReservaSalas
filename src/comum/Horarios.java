package comum;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Grade de horarios da UTFPR (protocolo, secao 8): dia + turno + aula.
 * Um codigo completo tem 3 caracteres, por exemplo "2M1" (segunda, manha,
 * primeira aula) e "4T3" (quarta, tarde, terceira aula).
 */
public final class Horarios {
    public record Aula(String periodo, String inicio, String fim) {
        public String rotulo() {
            return periodo + " " + inicio + "-" + fim;
        }
    }

    public static final List<Aula> TABELA = List.of(
            new Aula("M1", "07:30", "08:20"),
            new Aula("M2", "08:20", "09:10"),
            new Aula("M3", "09:10", "10:00"),
            new Aula("M4", "10:20", "11:10"),
            new Aula("M5", "11:10", "12:00"),
            new Aula("M6", "12:00", "12:50"),
            new Aula("T1", "13:00", "13:50"),
            new Aula("T2", "13:50", "14:40"),
            new Aula("T3", "14:40", "15:30"),
            new Aula("T4", "15:50", "16:40"),
            new Aula("T5", "16:40", "17:30"),
            new Aula("T6", "17:30", "18:20"),
            new Aula("N1", "18:40", "19:30"),
            new Aula("N2", "19:30", "20:20"),
            new Aula("N3", "20:20", "21:10"),
            new Aula("N4", "21:20", "22:10"),
            new Aula("N5", "22:10", "23:00"));

    public static final List<String> INICIOS = List.copyOf(tabelaPorColuna(true));
    public static final List<String> FINS = List.copyOf(tabelaPorColuna(false));

    private static final Map<String, Aula> POR_PERIODO = new LinkedHashMap<>();
    private static final Set<String> INICIOS_CONJUNTO = Set.copyOf(INICIOS);
    private static final Set<String> FINS_CONJUNTO = Set.copyOf(FINS);
    private static final Map<String, String> INICIO_POR_VALOR = new LinkedHashMap<>();
    private static final Map<String, String> FIM_POR_VALOR = new LinkedHashMap<>();

    static {
        for (Aula aula : TABELA) {
            POR_PERIODO.put(aula.periodo(), aula);
            INICIO_POR_VALOR.putIfAbsent(aula.inicio(), aula.periodo());
            FIM_POR_VALOR.putIfAbsent(aula.fim(), aula.periodo());
        }
    }

    private Horarios() {
    }

    private static List<String> tabelaPorColuna(boolean inicio) {
        List<String> valores = new ArrayList<>();
        for (Aula aula : TABELA) {
            String valor = inicio ? aula.inicio() : aula.fim();
            if (!valores.contains(valor)) {
                valores.add(valor);
            }
        }
        return valores;
    }

    public static boolean inicioValido(String valor) {
        return valor != null && INICIOS_CONJUNTO.contains(valor);
    }

    public static boolean fimValido(String valor) {
        return valor != null && FINS_CONJUNTO.contains(valor);
    }

    public static boolean slotValido(String valor) {
        if (valor == null || !valor.matches("^[2-7](M[1-6]|T[1-6]|N[1-5])$")) {
            return false;
        }
        return POR_PERIODO.containsKey(valor.substring(1));
    }

    public static String periodo(String slot) {
        return slot.substring(1);
    }

    public static String inicio(String periodo) {
        Aula aula = POR_PERIODO.get(periodo);
        return aula == null ? null : aula.inicio();
    }

    public static String fim(String periodo) {
        Aula aula = POR_PERIODO.get(periodo);
        return aula == null ? null : aula.fim();
    }

    public static Aula aula(String periodo) {
        return POR_PERIODO.get(periodo);
    }

    /** Aulas cobertas por um intervalo que comeca e termina em limites da tabela. */
    public static List<String> periodosEntre(String inicio, String fim) {
        List<String> periodos = new ArrayList<>();
        if (!inicioValido(inicio) || !fimValido(fim) || inicio.compareTo(fim) >= 0) {
            return periodos;
        }
        for (Aula aula : TABELA) {
            if (aula.inicio().compareTo(inicio) >= 0 && aula.fim().compareTo(fim) <= 0) {
                periodos.add(aula.periodo());
            }
        }
        return periodos;
    }

    /** Dia da semana no codigo da UTFPR: 2 segunda ... 7 sabado; domingo = 1. */
    public static int dia(LocalDate data) {
        int iso = data.getDayOfWeek().getValue();
        return iso == 7 ? 1 : iso + 1;
    }

    public static String diaNome(int dia) {
        return switch (dia) {
            case 2 -> "Segunda";
            case 3 -> "Terca";
            case 4 -> "Quarta";
            case 5 -> "Quinta";
            case 6 -> "Sexta";
            case 7 -> "Sabado";
            default -> "Domingo";
        };
    }

    public static String codigo(int dia, String periodo) {
        return Integer.toString(dia) + periodo;
    }

    /** Horarios da sala que funcionam no dia da semana, na ordem da tabela. */
    public static List<String> doDia(List<String> slots, int dia) {
        List<String> codigos = new ArrayList<>();
        if (dia < 2 || dia > 7) {
            return codigos;
        }
        for (Aula aula : TABELA) {
            String codigo = codigo(dia, aula.periodo());
            if (slots.contains(codigo)) {
                codigos.add(codigo);
            }
        }
        return codigos;
    }

    public static boolean funciona(List<String> slots, LocalDate data, String inicio, String fim) {
        int dia = dia(data);
        if (dia < 2 || dia > 7) {
            return false;
        }
        List<String> periodos = periodosEntre(inicio, fim);
        if (periodos.isEmpty()) {
            return false;
        }
        for (String periodo : periodos) {
            if (!slots.contains(codigo(dia, periodo))) {
                return false;
            }
        }
        return true;
    }

    public static String gradeTexto() {
        StringBuilder texto = new StringBuilder();
        for (Aula aula : TABELA) {
            if (!texto.isEmpty()) {
                texto.append("  ");
            }
            texto.append(aula.rotulo());
        }
        return texto.toString().toUpperCase(Locale.ROOT);
    }
}
