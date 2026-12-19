package comum;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validacao das requisicoes conforme o protocolo 2.11.0.
 *
 * <p>A ordem da secao 4 e respeitada: o que da para decidir apenas com os
 * campos da requisicao (formato) sai daqui como 400; token sem sessao (401),
 * perfil (403), existencia (404) e conflitos (409) ficam nos servicos.</p>
 */
public final class Validacao {
    public static final Set<String> OPERACOES = Set.of(
            "register", "login", "logout", "read_user", "update_user", "delete_user",
            "admin_list_users", "admin_read_user", "admin_update_user", "admin_delete_user",
            "create_room", "list_rooms", "read_room", "update_room", "delete_room",
            "check_availability", "create_reservation", "list_reservations",
            "read_reservation", "update_reservation", "delete_reservation");

    private static final Set<String> SEM_TOKEN = Set.of("register", "login");
    private static final Set<String> TOKEN_COM_MENSAGEM_PROPRIA =
            Set.of("logout", "read_user", "admin_list_users", "delete_user");

    private static final Map<String, String> REGEX = Map.ofEntries(
            Map.entry("op", "^[a-z_]{3,30}$"),
            Map.entry("status", "^[0-9]{3}$"),
            Map.entry("token", "^[a-f0-9]{64}$"),
            Map.entry("user", "^[a-z]{1,30}$"),
            Map.entry("target_user", "^[a-z]{1,30}$"),
            Map.entry("password", "^[A-Za-z0-9]{1,20}$"),
            Map.entry("email", "^[a-z0-9._-]+@[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,}$"),
            Map.entry("role", "^(user|admin)$"),
            Map.entry("room_id", "^[0-9]{1,10}$"),
            Map.entry("reservation_id", "^[0-9]{1,10}$"),
            Map.entry("name", "^[A-Za-z0-9 -]{1,30}$"),
            Map.entry("capacity", "^[1-9][0-9]{0,3}$"),
            Map.entry("location", "^[A-Za-z0-9 ,.-]{1,60}$"),
            Map.entry("room_status", "^(active|inactive)$"),
            Map.entry("date", "^[0-9]{4}-(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])$"),
            Map.entry("topic", "^[A-Za-z0-9 ,.-]{1,60}$"),
            Map.entry("participants", "^[1-9][0-9]{0,3}$"),
            Map.entry("available", "^(true|false)$"),
            Map.entry("count", "^[0-9]{1,10}$"),
            Map.entry("created_at", "^[0-9]{4}-[0-9]{2}-[0-9]{2} ([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]$"),
            Map.entry("scope", "^(mine|all)$"),
            Map.entry("min_capacity", "^[1-9][0-9]{0,3}$"),
            Map.entry("resource", "^[A-Za-z0-9 -]{1,30}$"),
            Map.entry("slot", "^[2-7](M[1-6]|T[1-6]|N[1-5])$"));

    private static final Map<String, Pattern> PADROES = REGEX.entrySet().stream().collect(
            java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> Pattern.compile(e.getValue())));

    /** Mensagem de formato de cada operacao, usada tambem no token fora do formato (regra 4.2). */
    private static final Map<String, String> FORMATO = Map.ofEntries(
            Map.entry("update_user", Mensagens.E400_dados),
            Map.entry("admin_read_user", Mensagens.E400_dados),
            Map.entry("admin_update_user", Mensagens.E400_dados),
            Map.entry("admin_delete_user", Mensagens.E400_dados),
            Map.entry("create_room", Mensagens.E400_sala),
            Map.entry("update_room", Mensagens.E400_sala),
            Map.entry("read_room", Mensagens.E400_dados),
            Map.entry("delete_room", Mensagens.E400_dados),
            Map.entry("list_rooms", Mensagens.E400_filtros),
            Map.entry("check_availability", Mensagens.E400_dados),
            Map.entry("create_reservation", Mensagens.E400_reserva),
            Map.entry("list_reservations", Mensagens.E400_filtros),
            Map.entry("read_reservation", Mensagens.E400_dados),
            Map.entry("update_reservation", Mensagens.E400_reserva),
            Map.entry("delete_reservation", Mensagens.E400_dados));

    private Validacao() {
    }

    public static String validar(JsonObject pedido) {
        return validar(pedido, Datas.RELOGIO);
    }

    public static String validar(JsonObject pedido, Clock relogio) {
        if (pedido == null || !JsonUtil.ehString(pedido.get("op"))) {
            throw new ErroProtocolo(null, "400", Mensagens.E400_requisicao);
        }
        String op = JsonUtil.texto(pedido, "op");
        if (!OPERACOES.contains(op)) {
            throw new ErroProtocolo(null, "400", Mensagens.E400_operacao);
        }
        if (!SEM_TOKEN.contains(op)) {
            exigirToken(pedido, op);
        }
        switch (op) {
            case "register" -> {
                exigir(pedido, op, Mensagens.E400_cadastro, false, "user", "email", "password");
            }
            case "login" -> exigir(pedido, op, Mensagens.E400_credenciais, false, "email", "password");
            case "delete_user" -> exigir(pedido, op, Mensagens.E400_senha, false, "password");
            case "update_user" -> {
                String erro = Mensagens.E400_dados;
                proibir(pedido, op, erro, "email");
                exigir(pedido, op, erro, true, "user", "password");
                if (vazio(pedido, "user") && vazio(pedido, "password")) {
                    falhar(op, Mensagens.E400_nada_para_atualizar);
                }
            }
            case "admin_update_user" -> {
                String erro = Mensagens.E400_dados;
                proibir(pedido, op, erro, "email");
                exigir(pedido, op, erro, false, "target_user");
                exigir(pedido, op, erro, true, "user", "password", "role");
                if (vazio(pedido, "user") && vazio(pedido, "password") && vazio(pedido, "role")) {
                    falhar(op, Mensagens.E400_nada_para_atualizar);
                }
            }
            case "admin_read_user", "admin_delete_user" ->
                exigir(pedido, op, Mensagens.E400_dados, false, "target_user");
            case "create_room" -> {
                String erro = Mensagens.E400_sala;
                exigir(pedido, op, erro, false, "name", "capacity", "location");
                exigirLista(pedido, op, erro, "resources", false);
                exigirLista(pedido, op, erro, "slots", false);
            }
            case "update_room" -> validarAtualizacaoSala(pedido, op);
            case "list_rooms" -> {
                String erro = Mensagens.E400_filtros;
                opcionais(pedido, op, erro, "date", "start_time", "end_time", "min_capacity");
                int trio = (pedido.has("date") ? 1 : 0) + (pedido.has("start_time") ? 1 : 0)
                        + (pedido.has("end_time") ? 1 : 0);
                if (trio != 0 && trio != 3) {
                    falhar(op, erro);
                }
                if (trio == 3) {
                    periodo(pedido, op, erro);
                }
            }
            case "read_room" -> {
                opcionais(pedido, op, Mensagens.E400_dados, "room_id", "date");
            }
            case "delete_room" -> exigir(pedido, op, Mensagens.E400_dados, false, "room_id");
            case "check_availability" -> {
                exigir(pedido, op, Mensagens.E400_dados, false, "room_id", "date", "start_time", "end_time");
                periodo(pedido, op, Mensagens.E400_dados);
            }
            case "create_reservation" -> {
                String erro = Mensagens.E400_reserva;
                exigir(pedido, op, erro, false, "room_id", "date", "start_time", "end_time", "topic", "participants");
                periodo(pedido, op, erro);
                LocalDateTime inicio = Datas.combinar(JsonUtil.texto(pedido, "date"),
                        JsonUtil.texto(pedido, "start_time"));
                if (inicio.isBefore(LocalDateTime.now(relogio))) {
                    falhar(op, erro);
                }
            }
            case "list_reservations" -> opcionais(pedido, op, Mensagens.E400_filtros, "scope", "date", "room_id");
            case "read_reservation", "delete_reservation" ->
                exigir(pedido, op, Mensagens.E400_dados, false, "reservation_id");
            case "update_reservation" -> validarAtualizacaoReserva(pedido, op);
            default -> {
            }
        }
        return op;
    }

    private static void validarAtualizacaoSala(JsonObject pedido, String op) {
        String erro = Mensagens.E400_sala;
        exigir(pedido, op, erro, false, "room_id");
        exigir(pedido, op, erro, true, "name", "capacity", "location", "room_status");
        exigirLista(pedido, op, erro, "resources", true);
        exigirLista(pedido, op, erro, "slots", true);
        boolean stringsVazias = vazio(pedido, "name") && vazio(pedido, "capacity")
                && vazio(pedido, "location") && vazio(pedido, "room_status");
        boolean listasVazias = listaVaziaOuAusente(pedido, "resources") && listaVaziaOuAusente(pedido, "slots");
        if (stringsVazias && listasVazias) {
            falhar(op, Mensagens.E400_nada_para_atualizar);
        }
    }

    private static void validarAtualizacaoReserva(JsonObject pedido, String op) {
        String erro = Mensagens.E400_reserva;
        exigir(pedido, op, erro, false, "reservation_id");
        for (String campo : List.of("room_id", "date")) {
            if (pedido.has(campo)) exigir(pedido, op, erro, true, campo);
        }
        exigir(pedido, op, erro, true, "start_time", "end_time", "topic", "participants");
        if (vazio(pedido, "start_time") && vazio(pedido, "end_time")
                && vazio(pedido, "topic") && vazio(pedido, "participants")
                && (!pedido.has("room_id") || vazio(pedido, "room_id"))
                && (!pedido.has("date") || vazio(pedido, "date"))) {
            falhar(op, Mensagens.E400_nada_para_atualizar);
        }
    }

    private static void exigirToken(JsonObject pedido, String op) {
        String mensagem = TOKEN_COM_MENSAGEM_PROPRIA.contains(op) ? Mensagens.E400_token : FORMATO.get(op);
        JsonElement token = pedido.get("token");
        if (!JsonUtil.ehString(token) || !campo("token", token.getAsString(), false)) {
            falhar(op, mensagem);
        }
    }

    private static void exigir(JsonObject pedido, String op, String erro, boolean aceitaVazio, String... campos) {
        for (String nome : campos) {
            JsonElement valor = pedido.get(nome);
            if (!JsonUtil.ehString(valor) || !campo(nome, valor.getAsString(), aceitaVazio)) {
                falhar(op, erro);
            }
        }
    }

    private static void proibir(JsonObject pedido, String op, String erro, String... chaves) {
        for (String chave : chaves) {
            if (pedido.has(chave)) {
                falhar(op, erro);
            }
        }
    }

    private static void opcionais(JsonObject pedido, String op, String erro, String... campos) {
        for (String nome : campos) {
            if (pedido.has(nome)) {
                exigir(pedido, op, erro, false, nome);
            }
        }
    }

    private static void exigirLista(JsonObject pedido, String op, String erro, String campo, boolean opcional) {
        JsonElement valor = pedido.get(campo);
        if (valor == null) {
            if (!opcional) {
                falhar(op, erro);
            }
            return;
        }
        boolean valida = campo.equals("resources") ? recursos(valor, op.equals("update_room")) : slots(valor, opcional);
        if (!valida) {
            falhar(op, erro);
        }
    }

    private static void periodo(JsonObject pedido, String op, String erro) {
        String inicio = JsonUtil.texto(pedido, "start_time");
        String fim = JsonUtil.texto(pedido, "end_time");
        if (inicio.compareTo(fim) >= 0) {
            falhar(op, erro);
        }
    }

    private static boolean vazio(JsonObject pedido, String campo) {
        JsonElement valor = pedido.get(campo);
        return JsonUtil.ehString(valor) && valor.getAsString().isEmpty();
    }

    private static boolean listaVaziaOuAusente(JsonObject pedido, String campo) {
        JsonElement valor = pedido.get(campo);
        return valor == null || (valor.isJsonArray() && valor.getAsJsonArray().isEmpty());
    }

    private static void falhar(String op, String erro) {
        throw new ErroProtocolo(op, "400", erro);
    }

    /** Valida um campo pelo dicionario do protocolo; "" e aceito so onde a regra permite. */
    public static boolean campo(String nome, String valor, boolean aceitaVazio) {
        if (valor == null) {
            return false;
        }
        if (aceitaVazio && valor.isEmpty()) {
            return true;
        }
        if (nome.equals("start_time")) {
            return Horarios.inicioValido(valor);
        }
        if (nome.equals("end_time")) {
            return Horarios.fimValido(valor);
        }
        if (nome.equals("slot")) {
            return Horarios.slotValido(valor);
        }
        Pattern padrao = PADROES.get(nome);
        if (padrao == null || !padrao.matcher(valor).matches()) {
            return false;
        }
        if (nome.equals("email") && valor.length() > 100) {
            return false;
        }
        try {
            if (nome.equals("date")) {
                LocalDate.parse(valor);
            } else if (nome.equals("created_at")) {
                Datas.combinar(valor.substring(0, 10), valor.substring(11));
            }
            return true;
        } catch (DateTimeException ex) {
            return false;
        }
    }

    /**
     * Lista de recursos. Em update_room, ["0"] apaga todos (regra 9.7);
     * nos demais casos "0" e um recurso invalido, como qualquer item fora da regex.
     */
    public static boolean recursos(JsonElement elemento, boolean permiteApagarTodos) {
        if (elemento == null || !elemento.isJsonArray()) {
            return false;
        }
        JsonArray lista = elemento.getAsJsonArray();
        if (permiteApagarTodos && lista.size() == 1 && JsonUtil.ehString(lista.get(0))
                && "0".equals(lista.get(0).getAsString())) {
            return true;
        }
        for (JsonElement item : lista) {
            if (!JsonUtil.ehString(item)) {
                return false;
            }
            String recurso = item.getAsString();
            if (recurso.equals("0") || !campo("resource", recurso, false)) {
                return false;
            }
        }
        return true;
    }

    /** Lista de slots: pelo menos um item unico, salvo quando [] significa "nao alterar". */
    public static boolean slots(JsonElement elemento, boolean aceitaVazio) {
        if (elemento == null || !elemento.isJsonArray()) {
            return false;
        }
        JsonArray lista = elemento.getAsJsonArray();
        if (lista.isEmpty()) {
            return aceitaVazio;
        }
        Set<String> vistos = new HashSet<>();
        for (JsonElement item : lista) {
            if (!JsonUtil.ehString(item)) {
                return false;
            }
            String slot = item.getAsString();
            if (!Horarios.slotValido(slot) || !vistos.add(slot)) {
                return false;
            }
        }
        return true;
    }

    public static boolean exigeAdmin(String op) {
        return op.startsWith("admin_") || List.of("create_room", "update_room", "delete_room").contains(op);
    }
}
