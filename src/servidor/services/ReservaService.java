package servidor.services;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import comum.ErroProtocolo;
import comum.Horarios;
import comum.JsonUtil;
import comum.Mensagens;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.locks.Lock;
import servidor.Locks;
import servidor.dao.BancoDAO;
import servidor.dao.ReservationDAO;
import servidor.dao.RoomDAO;
import servidor.modelo.Reserva;
import servidor.modelo.Sala;
import servidor.modelo.Usuario;

public final class ReservaService {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private final RoomDAO salas;
    private final ReservationDAO reservas;
    private final Locks locks;
    private final Clock relogio;

    public ReservaService(BancoDAO banco, Locks locks, Clock relogio) {
        salas = new RoomDAO(banco);
        reservas = new ReservationDAO(banco);
        this.locks = locks;
        this.relogio = relogio;
    }

    public JsonObject executar(String op, JsonObject pedido, Usuario autor, boolean admin) throws SQLException {
        return switch (op) {
            case "create_room" -> criarSala(pedido);
            case "list_rooms" -> listarSalas(pedido);
            case "read_room" -> pedido.has("room_id")
                ? operarSala(op, pedido, autor, admin) : consultarTodasSalas(pedido, autor, admin);
            case "update_room", "delete_room", "check_availability", "create_reservation" ->
                operarSala(op, pedido, autor, admin);
            case "list_reservations" -> listarReservas(pedido, autor, admin);
            case "read_reservation", "update_reservation", "delete_reservation" ->
                operarReserva(op, pedido, autor, admin);
            default -> throw new IllegalArgumentException(Mensagens.E400_operacao);
        };
    }

    private JsonObject criarSala(JsonObject pedido) throws SQLException {
        try {
            long id = salas.criar(texto(pedido, "name"), Integer.parseInt(texto(pedido, "capacity")),
                    texto(pedido, "location"), JsonUtil.strings(pedido.getAsJsonArray("resources")),
                    JsonUtil.strings(pedido.getAsJsonArray("slots")));
            JsonObject resposta = JsonUtil.resposta("create_room", "201", Mensagens.SALA_CRIADA);
            resposta.addProperty("room_id", Long.toString(id));
            return resposta;
        } catch (SQLException ex) {
            if (BancoDAO.violacaoUnicidade(ex)) {
                throw new ErroProtocolo("create_room", "409", Mensagens.E409_sala_cadastrada);
            }
            throw ex;
        }
    }

    private JsonObject listarSalas(JsonObject pedido) throws SQLException {
        Integer capacidade = pedido.has("min_capacity") ? Integer.valueOf(texto(pedido, "min_capacity")) : null;
        LocalDate data = pedido.has("date") ? LocalDate.parse(texto(pedido, "date")) : null;
        LocalTime inicio = pedido.has("start_time") ? LocalTime.parse(texto(pedido, "start_time")) : null;
        LocalTime fim = pedido.has("end_time") ? LocalTime.parse(texto(pedido, "end_time")) : null;
        JsonArray lista = new JsonArray();
        for (Sala sala : salas.listar(capacidade)) {
            JsonObject item = sala.publico();
            if (data != null) {
                item.addProperty("available", Boolean.toString(disponivel(sala, data, inicio, fim)));
            }
            lista.add(item);
        }
        return listagem("list_rooms", "rooms", lista);
    }

    private JsonObject operarSala(String op, JsonObject pedido, Usuario autor, boolean admin) throws SQLException {
        long id = Long.parseLong(texto(pedido, "room_id"));
        Lock lock = locks.sala(id);
        lock.lock();
        try {
            Sala sala = salas.buscarPorId(id).orElseThrow(() -> erro(op, "404", Mensagens.E404_sala));
            return switch (op) {
                case "read_room" -> consultarSala(op, sala, pedido, autor, admin);
                case "update_room" -> atualizarSala(pedido, sala);
                case "delete_room" -> {
                    if (reservas.possuiAtivas(id, LocalDateTime.now(relogio))) {
                        throw erro(op, "409", Mensagens.E409_reservas_ativas);
                    }
                    salas.remover(id);
                    yield JsonUtil.resposta(op, "200", Mensagens.SALA_REMOVIDA);
                }
                case "check_availability" -> {
                    JsonObject resposta = JsonUtil.resposta(op, "200", Mensagens.CONSULTA);
                    resposta.addProperty("room_id", Long.toString(id));
                    for (String campo : List.of("date", "start_time", "end_time")) {
                        resposta.addProperty(campo, texto(pedido, campo));
                    }
                    resposta.addProperty("available", Boolean.toString(disponivel(sala,
                            LocalDate.parse(texto(pedido, "date")),
                            LocalTime.parse(texto(pedido, "start_time")),
                            LocalTime.parse(texto(pedido, "end_time")))));
                    yield resposta;
                }
                case "create_reservation" -> criarReserva(pedido, autor, sala);
                default -> throw new IllegalArgumentException(Mensagens.E400_operacao);
            };
        } finally {
            lock.unlock();
        }
    }

    private JsonObject consultarSala(String op, Sala sala, JsonObject pedido, Usuario autor, boolean admin)
            throws SQLException {
        JsonObject resposta = dados(op, sala.publico());
        if (pedido.has("date")) {
            LocalDate data = LocalDate.parse(texto(pedido, "date"));
            resposta.addProperty("date", data.toString());
            resposta.add("agenda", agenda(sala, data, autor.id(), admin));
        }
        return resposta;
    }

    private JsonObject consultarTodasSalas(JsonObject pedido, Usuario autor, boolean admin) throws SQLException {
        JsonArray lista = new JsonArray();
        LocalDate data = pedido.has("date") ? LocalDate.parse(texto(pedido, "date")) : null;
        for (Sala inicial : salas.listar(null)) {
            Lock lock = locks.sala(inicial.id());
            lock.lock();
            try {
                // Uma sala removida durante a consulta deixa de fazer parte da listagem.
                var atual = salas.buscarPorId(inicial.id());
                if (atual.isEmpty()) continue;
                Sala sala = atual.get();
                JsonObject item = sala.publico();
                if (data != null) item.add("agenda", agenda(sala, data, autor.id(), admin));
                lista.add(item);
            } finally {
                lock.unlock();
            }
        }
        JsonObject resposta = listagem("read_room", "rooms", lista);
        if (data != null) resposta.addProperty("date", data.toString());
        return resposta;
    }

    /** Agenda do dia (regra 8.5): um item por horario da sala, na ordem da tabela. */
    private JsonArray agenda(Sala sala, LocalDate data, long autorId, boolean admin) throws SQLException {
        JsonArray agenda = new JsonArray();
        List<Reserva> doDia = reservas.listarDaSalaNaData(sala.id(), data);
        for (String codigo : Horarios.doDia(sala.slots(), Horarios.dia(data))) {
            String periodo = Horarios.periodo(codigo);
            String inicio = Horarios.inicio(periodo);
            String fim = Horarios.fim(periodo);
            JsonObject item = new JsonObject();
            item.addProperty("slot", codigo);
            item.addProperty("start_time", inicio);
            item.addProperty("end_time", fim);
            Reserva ocupante = null;
            for (Reserva reserva : doDia) {
                String reservaInicio = reserva.startTime().format(HORA);
                String reservaFim = reserva.endTime().format(HORA);
                if (reservaInicio.compareTo(inicio) <= 0 && reservaFim.compareTo(fim) >= 0) {
                    ocupante = reserva;
                    break;
                }
            }
            if (ocupante != null) {
                item.addProperty("slot_status", "indisponivel");
                item.addProperty("user", ocupante.user());
                if (admin || ocupante.userId() == autorId) {
                    item.addProperty("reservation_id", Long.toString(ocupante.id()));
                }
            } else if (!sala.ativa()) {
                item.addProperty("slot_status", "indisponivel");
            } else {
                item.addProperty("slot_status", "livre");
            }
            agenda.add(item);
        }
        return agenda;
    }

    private JsonObject atualizarSala(JsonObject pedido, Sala anterior) throws SQLException {
        String op = "update_room";
        String nome = ContaService.valor(pedido, "name", anterior.name());
        int capacidade = Integer.parseInt(ContaService.valor(pedido, "capacity", Integer.toString(anterior.capacity())));
        if (salas.nomeEmUso(nome, anterior.id())) {
            throw erro(op, "409", Mensagens.E409_sala_cadastrada);
        }
        if (capacidade < reservas.maiorParticipacaoAtiva(anterior.id(), LocalDateTime.now(relogio))) {
            throw erro(op, "409", Mensagens.E409_capacidade);
        }
        Sala nova = new Sala(anterior.id(), nome, capacidade,
                ContaService.valor(pedido, "location", anterior.location()),
                recursos(pedido, anterior.resources()),
                ContaService.valor(pedido, "room_status", anterior.roomStatus()),
                slots(pedido, anterior.slots()));
        try {
            salas.atualizar(nova);
        } catch (SQLException ex) {
            if (BancoDAO.violacaoUnicidade(ex)) {
                throw erro(op, "409", Mensagens.E409_sala_cadastrada);
            }
            throw ex;
        }
        return JsonUtil.resposta(op, "200", Mensagens.SALA_ATUALIZADA);
    }

    /** Ausente ou [] mantem; ["0"] apaga todos; lista nova substitui (regra 9.7). */
    private static List<String> recursos(JsonObject pedido, List<String> anteriores) {
        if (!pedido.has("resources")) {
            return anteriores;
        }
        JsonArray lista = pedido.getAsJsonArray("resources");
        if (lista.isEmpty()) {
            return anteriores;
        }
        if (lista.size() == 1 && "0".equals(lista.get(0).getAsString())) {
            return List.of();
        }
        return JsonUtil.strings(lista);
    }

    /** Ausente ou [] mantem; lista nova substitui a antiga inteira (regra 8.7). */
    private static List<String> slots(JsonObject pedido, List<String> anteriores) {
        if (!pedido.has("slots")) {
            return anteriores;
        }
        JsonArray lista = pedido.getAsJsonArray("slots");
        return lista.isEmpty() ? anteriores : JsonUtil.strings(lista);
    }

    private JsonObject criarReserva(JsonObject pedido, Usuario autor, Sala sala) throws SQLException {
        String op = "create_reservation";
        int participantes = Integer.parseInt(texto(pedido, "participants"));
        LocalDate data = LocalDate.parse(texto(pedido, "date"));
        LocalTime inicio = LocalTime.parse(texto(pedido, "start_time"));
        LocalTime fim = LocalTime.parse(texto(pedido, "end_time"));
        if (participantes > sala.capacity()) {
            throw erro(op, "400", Mensagens.E400_reserva);
        }
        if (!sala.ativa()) {
            throw erro(op, "409", Mensagens.E409_sala_indisponivel);
        }
        if (!funciona(sala, data, inicio, fim)) {
            throw erro(op, "409", Mensagens.E409_fora_funcionamento);
        }
        if (reservas.existeSobreposicao(sala.id(), data, inicio, fim, 0)) {
            throw erro(op, "409", Mensagens.E409_periodo);
        }
        long id = reservas.criar(sala.id(), autor.id(), data, inicio, fim,
                texto(pedido, "topic"), participantes, LocalDateTime.now(relogio));
        JsonObject resposta = JsonUtil.resposta(op, "201", Mensagens.RESERVA_CRIADA);
        resposta.addProperty("reservation_id", Long.toString(id));
        return resposta;
    }

    private JsonObject listarReservas(JsonObject pedido, Usuario autor, boolean admin) throws SQLException {
        boolean todas = pedido.has("scope") && texto(pedido, "scope").equals("all");
        if (todas && !admin) {
            throw erro("list_reservations", "403", Mensagens.E403_permissao);
        }
        LocalDate data = pedido.has("date") ? LocalDate.parse(texto(pedido, "date")) : null;
        Long sala = pedido.has("room_id") ? Long.valueOf(texto(pedido, "room_id")) : null;
        JsonArray lista = new JsonArray();
        for (Reserva reserva : reservas.listar(todas ? null : autor.id(), data, sala)) {
            lista.add(reserva.publico(false));
        }
        return listagem("list_reservations", "reservations", lista);
    }

    private JsonObject operarReserva(String op, JsonObject pedido, Usuario autor, boolean admin) throws SQLException {
        long id = Long.parseLong(texto(pedido, "reservation_id"));
        boolean atualizar = op.equals("update_reservation");
        while (true) {
            Reserva inicial = reservas.buscarPorId(id).orElseThrow(() -> erro(op, "404", Mensagens.E404_reserva));
            long destino = atualizar && preenchido(pedido, "room_id")
                    ? Long.parseLong(texto(pedido, "room_id")) : inicial.roomId();
            Lock primeiro = locks.sala(Math.min(inicial.roomId(), destino));
            Lock segundo = locks.sala(Math.max(inicial.roomId(), destino));
            // Regra 5.6: a mesma ordem nas duas salas impede deadlock em trocas opostas.
            primeiro.lock();
            if (segundo != primeiro) segundo.lock();
            try {
                Reserva reserva = reservas.buscarPorId(id).orElseThrow(() -> erro(op, "404", Mensagens.E404_reserva));
                // Outra troca pode ter terminado enquanto aguardavamos os locks. Releia a origem.
                if (reserva.roomId() != inicial.roomId()) continue;
                Sala salaDestino = atualizar ? salas.buscarPorId(destino)
                        .orElseThrow(() -> erro(op, "404", Mensagens.E404_sala)) : null;
                boolean dono = reserva.userId() == autor.id();
                if (atualizar ? !dono : !dono && !admin) {
                    throw erro(op, "403", Mensagens.E403_permissao);
                }
                if (op.equals("read_reservation")) return dados(op, reserva.publico(true));
                if (reserva.encerrada(LocalDateTime.now(relogio))) {
                    throw erro(op, "409", Mensagens.E409_encerrada);
                }
                if (op.equals("delete_reservation")) {
                    reservas.remover(id);
                    return JsonUtil.resposta(op, "200", Mensagens.RESERVA_REMOVIDA);
                }
                return atualizarReserva(pedido, reserva, salaDestino);
            } finally {
                if (segundo != primeiro) segundo.unlock();
                primeiro.unlock();
            }
        }
    }

    private JsonObject atualizarReserva(JsonObject pedido, Reserva reserva, Sala sala) throws SQLException {
        String op = "update_reservation";
        LocalDate data = preenchido(pedido, "date") ? LocalDate.parse(texto(pedido, "date")) : reserva.date();
        String inicioTexto = texto(pedido, "start_time");
        String fimTexto = texto(pedido, "end_time");
        LocalTime inicio = inicioTexto.isEmpty() ? reserva.startTime() : LocalTime.parse(inicioTexto);
        LocalTime fim = fimTexto.isEmpty() ? reserva.endTime() : LocalTime.parse(fimTexto);
        int participantes = texto(pedido, "participants").isEmpty()
                ? reserva.participants() : Integer.parseInt(texto(pedido, "participants"));
        boolean mudouInicio = !inicio.equals(reserva.startTime()) || !data.equals(reserva.date())
                || sala.id() != reserva.roomId();
        boolean horarioInformado = !inicioTexto.isEmpty() || !fimTexto.isEmpty()
                || preenchido(pedido, "date") || preenchido(pedido, "room_id");
        if (!fim.isAfter(inicio)) {
            throw erro(op, "400", Mensagens.E400_reserva);
        }
        LocalDateTime agora = LocalDateTime.now(relogio);
        // A regra 9.3 permite encurtar a reserva em andamento mantendo o inicio original.
        if ((mudouInicio && LocalDateTime.of(data, inicio).isBefore(agora))
                || !LocalDateTime.of(data, fim).isAfter(agora)) {
            throw erro(op, "400", Mensagens.E400_reserva);
        }
        if (participantes > sala.capacity()) {
            throw erro(op, "400", Mensagens.E400_reserva);
        }
        if (horarioInformado && !sala.ativa()) {
            throw erro(op, "409", Mensagens.E409_sala_indisponivel);
        }
        if (horarioInformado && !funciona(sala, data, inicio, fim)) {
            throw erro(op, "409", Mensagens.E409_fora_funcionamento);
        }
        if (reservas.existeSobreposicao(sala.id(), data, inicio, fim, reserva.id())) {
            throw erro(op, "409", Mensagens.E409_periodo);
        }
        reservas.atualizar(reserva.id(), sala.id(), data, inicio, fim,
                ContaService.valor(pedido, "topic", reserva.topic()), participantes);
        return JsonUtil.resposta(op, "200", Mensagens.RESERVA_ATUALIZADA);
    }

    private boolean disponivel(Sala sala, LocalDate data, LocalTime inicio, LocalTime fim) throws SQLException {
        return sala.ativa() && funciona(sala, data, inicio, fim)
                && !reservas.existeSobreposicao(sala.id(), data, inicio, fim, 0);
    }

    private static boolean funciona(Sala sala, LocalDate data, LocalTime inicio, LocalTime fim) {
        return Horarios.funciona(sala.slots(), data, inicio.format(HORA), fim.format(HORA));
    }

    private static JsonObject dados(String op, JsonObject dados) {
        JsonObject resposta = JsonUtil.resposta(op, "200", Mensagens.CONSULTA);
        dados.entrySet().forEach(e -> resposta.add(e.getKey(), e.getValue()));
        return resposta;
    }

    private static JsonObject listagem(String op, String chave, JsonArray lista) {
        JsonObject resposta = JsonUtil.resposta(op, "200", Mensagens.CONSULTA);
        resposta.addProperty("count", Integer.toString(lista.size()));
        resposta.add(chave, lista);
        return resposta;
    }

    private static String texto(JsonObject pedido, String campo) {
        return JsonUtil.texto(pedido, campo);
    }

    private static boolean preenchido(JsonObject pedido, String campo) {
        return pedido.has(campo) && !texto(pedido, campo).isEmpty();
    }

    private static ErroProtocolo erro(String op, String status, String mensagem) {
        return new ErroProtocolo(op, status, mensagem);
    }
}
