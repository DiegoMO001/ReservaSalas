package servidor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import comum.Mensagens;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import servidor.dao.BancoDAO;
import servidor.services.Aplicacao;

import static servidor.Ferramentas.array;
import static servidor.Ferramentas.check;
import static servidor.Ferramentas.pedido;
import static servidor.Ferramentas.texto;

public final class TestesProtocolo291 {
    private static Aplicacao app;
    private static Ferramentas.Relogio relogio;
    private static String admin;
    private static String joao;
    private static String maria;
    private static String salaA;
    private static String salaB;
    private static String salaC;

    private TestesProtocolo291() {
    }

    public static void main(String[] args) throws Exception {
        Path pasta = Path.of(args.length == 0 ? "build/test-data" : args[0]);
        Files.createDirectories(pasta);
        BancoDAO banco = new BancoDAO("jdbc:sqlite:" + Files.createTempFile(pasta, "protocolo291-", ".db"));
        banco.inicializar();
        relogio = new Ferramentas.Relogio(Instant.parse("2030-01-10T15:00:00Z"));
        app = new Aplicacao(banco, relogio);

        prepararContas();
        formato();
        contas();
        salas();
        agendaEListagem();
        reservas();
        ordem();
        tempo(pasta);
        System.out.println("Protocolo 2.9.1: " + Ferramentas.verificacoes + " verificacoes aprovadas.");
    }

    private static JsonObject ok(JsonObject pedido, String status, String mensagem) {
        JsonObject resposta = app.processar(pedido).resposta();
        check(texto(resposta, "status").equals(status),
                texto(pedido, "op") + " esperado " + status + " recebido " + resposta);
        if (mensagem != null) {
            check(texto(resposta, "message").equals(mensagem),
                    texto(pedido, "op") + " mensagem esperada " + mensagem + " recebida " + resposta);
        }
        check(texto(resposta, "op").equals(texto(pedido, "op") + "_response")
                || texto(resposta, "op").equals("error"), "nome da resposta: " + resposta);
        Ferramentas.strings(resposta);
        return resposta;
    }

    private static void erro(JsonObject pedido, String status, String mensagem) {
        JsonObject resposta = app.processar(pedido).resposta();
        check(texto(resposta, "status").equals(status), "esperado " + status + " recebido " + resposta);
        check(texto(resposta, "message").equals(mensagem),
                "mensagem esperada " + mensagem + " recebida " + resposta);
        Ferramentas.strings(resposta);
    }

    private static String login(String email, String senha) {
        return texto(ok(pedido("login", null, "email", email, "password", senha), "200", Mensagens.LOGIN),
                "token");
    }

    private static void prepararContas() {
        admin = login("admin@admin.com", "admin");
        ok(pedido("register", null, "user", "joao", "email", "joao@email.com", "password", "senha123"),
                "201", Mensagens.CADASTRO);
        ok(pedido("register", null, "user", "maria", "email", "maria@email.com", "password", "senha123"),
                "201", Mensagens.CADASTRO);
        joao = login("joao@email.com", "senha123");
        maria = login("maria@email.com", "senha123");
    }

    private static String criarSala(String nome, String capacidade, String local,
            List<String> recursos, List<String> slots) {
        JsonObject pedido = pedido("create_room", admin, "name", nome, "capacity", capacidade, "location", local);
        pedido.add("resources", array(recursos.toArray(String[]::new)));
        pedido.add("slots", array(slots.toArray(String[]::new)));
        JsonObject resposta = ok(pedido, "201", Mensagens.SALA_CRIADA);
        return texto(resposta, "room_id");
    }

    private static JsonObject atualizarSala(String id, String nome, String capacidade, String local,
            String status) {
        return pedido("update_room", admin, "room_id", id, "name", nome, "capacity", capacidade,
                "location", local, "room_status", status);
    }

    private static JsonObject comRecursos(JsonObject pedido, String... recursos) {
        pedido.add("resources", array(recursos));
        return pedido;
    }

    private static JsonObject comSlots(JsonObject pedido, String... slots) {
        pedido.add("slots", array(slots));
        return pedido;
    }

    private static void formato() {
        erro(pedido("op_desconhecida", admin), "400", Mensagens.E400_operacao);
        JsonObject semOp = new JsonObject();
        erro(semOp, "400", Mensagens.E400_requisicao);
        JsonObject opNumero = new JsonObject();
        opNumero.addProperty("op", 3);
        erro(opNumero, "400", Mensagens.E400_requisicao);
        erro(pedido("login_response", admin), "400", Mensagens.E400_operacao);

        for (String op : List.of("logout", "read_user", "admin_list_users", "delete_user")) {
            JsonObject semToken = pedido(op, null, "password", "abc");
            erro(semToken, "400", Mensagens.E400_token);
            JsonObject tokenNulo = pedido(op, admin);
            tokenNulo.add("token", com.google.gson.JsonNull.INSTANCE);
            erro(tokenNulo, "400", Mensagens.E400_token);
            erro(pedido(op, "X".repeat(64)), "400", Mensagens.E400_token);
        }
        erro(pedido("update_user", null, "user", "", "password", ""), "400", Mensagens.E400_dados);
        erro(pedido("create_room", null, "name", "X", "capacity", "2", "location", "L"),
                "400", Mensagens.E400_sala);
        erro(pedido("list_rooms", null), "400", Mensagens.E400_filtros);
        erro(pedido("create_reservation", null, "room_id", "1", "date", "2030-01-14",
                "start_time", "07:30", "end_time", "08:20", "topic", "T", "participants", "2"),
                "400", Mensagens.E400_reserva);
        erro(pedido("read_reservation", null, "reservation_id", "1"), "400", Mensagens.E400_dados);

        erro(pedido("register", null, "user", "abc", "email", "a@email.com",
                "password", "x".repeat(21)), "400", Mensagens.E400_cadastro);
        erro(pedido("register", null, "user", "abc", "email", "a".repeat(95) + "@email.com",
                "password", "abc"), "400", Mensagens.E400_cadastro);
        erro(pedido("register", null, "user", "ABC", "email", "a@email.com",
                "password", "abc"), "400", Mensagens.E400_cadastro);
    }

    private static void contas() {
        ok(pedido("register", null, "user", "joao", "email", "outro@email.com", "password", "abc"),
                "409", Mensagens.E409_cadastrado);
        ok(pedido("register", null, "user", "outro", "email", "joao@email.com", "password", "abc"),
                "409", Mensagens.E409_cadastrado);
        JsonObject comRole = pedido("register", null, "user", "comrole", "email", "comrole@email.com",
                "password", "abc");
        comRole.addProperty("role", "admin");
        ok(comRole, "201", Mensagens.CADASTRO);
        String tokenComRole = login("comrole@email.com", "abc");
        JsonObject dadosComRole = ok(pedido("read_user", tokenComRole), "200", Mensagens.CONSULTA);
        check(texto(dadosComRole, "role").equals("user"), "register ignora role enviada pelo cliente");
        ok(pedido("logout", tokenComRole), "200", Mensagens.LOGOUT);

        ok(pedido("login", null, "email", "joao@email.com", "password", "errada"),
                "401", Mensagens.E401_credenciais);
        ok(pedido("login", null, "email", "inexistente@email.com", "password", "abc"),
                "401", Mensagens.E401_credenciais);
        ok(pedido("login", null, "email", "joao@email.com", "password", "senha123"),
                "409", Mensagens.E409_sessao_ativa);

        JsonObject dados = ok(pedido("read_user", joao), "200", Mensagens.CONSULTA);
        check(texto(dados, "user").equals("joao") && texto(dados, "email").equals("joao@email.com")
                && texto(dados, "role").equals("user") && !dados.has("password"), "read_user pelo token");

        ok(pedido("update_user", joao, "user", "", "password", "nova123"), "200", Mensagens.USUARIO_ATUALIZADO);
        ok(pedido("update_user", joao, "user", "joao", "password", ""), "200", Mensagens.USUARIO_ATUALIZADO);
        ok(pedido("update_user", joao, "user", "", "password", ""), "400", Mensagens.E400_nada_para_atualizar);
        ok(pedido("update_user", joao, "user", "maria", "password", ""), "409", Mensagens.E409_usuario_em_uso);
        JsonObject comEmail = pedido("update_user", joao, "user", "", "password", "");
        comEmail.addProperty("email", "x@email.com");
        ok(comEmail, "400", Mensagens.E400_dados);
        ok(pedido("update_user", joao, "user", "joao", "password", ""), "200", Mensagens.USUARIO_ATUALIZADO);

        JsonObject lista = ok(pedido("admin_list_users", admin), "200", Mensagens.CONSULTA);
        check(Integer.parseInt(texto(lista, "count")) == lista.getAsJsonArray("users").size()
                && lista.getAsJsonArray("users").size() >= 3, "admin_list_users count e itens");
        ok(pedido("admin_list_users", joao), "403", Mensagens.E403_permissao);
        ok(pedido("admin_read_user", admin, "target_user", "maria"), "200", Mensagens.CONSULTA);
        ok(pedido("admin_read_user", admin, "target_user", "ninguem"), "404", Mensagens.E404_usuario);
        ok(pedido("admin_read_user", joao, "target_user", "ninguem"), "403", Mensagens.E403_permissao);
        ok(pedido("admin_read_user", admin), "400", Mensagens.E400_dados);

        ok(pedido("admin_update_user", admin, "target_user", "maria", "user", "",
                "password", "", "role", "admin"), "200", Mensagens.USUARIO_ATUALIZADO);
        ok(pedido("admin_list_users", maria), "200", Mensagens.CONSULTA);
        ok(pedido("admin_update_user", admin, "target_user", "maria", "user", "",
                "password", "", "role", "user"), "200", Mensagens.USUARIO_ATUALIZADO);
        ok(pedido("admin_list_users", maria), "403", Mensagens.E403_permissao);
        ok(pedido("read_user", maria), "200", Mensagens.CONSULTA);

        ok(pedido("admin_update_user", admin, "target_user", "admin", "user", "",
                "password", "", "role", "user"), "403", Mensagens.E403_ultimo_admin);
        ok(pedido("admin_delete_user", admin, "target_user", "admin"), "403", Mensagens.E403_ultimo_admin);
        ok(pedido("delete_user", admin, "password", "errada"), "403", Mensagens.E403_senha_incorreta);
        ok(pedido("delete_user", admin, "password", "admin"), "403", Mensagens.E403_ultimo_admin);
        ok(pedido("delete_user", joao, "password", "errada"), "403", Mensagens.E403_senha_incorreta);
        ok(pedido("read_user", joao), "200", Mensagens.CONSULTA);

        ok(pedido("register", null, "user", "temporario", "email", "temporario@email.com",
                "password", "abc"), "201", Mensagens.CADASTRO);
        String tokenTemp = login("temporario@email.com", "abc");
        ok(pedido("admin_delete_user", admin, "target_user", "temporario"), "200", Mensagens.USUARIO_REMOVIDO);
        ok(pedido("read_user", tokenTemp), "401", Mensagens.E401_token);

        ok(pedido("logout", maria), "200", Mensagens.LOGOUT);
        ok(pedido("logout", maria), "401", Mensagens.E401_token);
        ok(pedido("read_user", maria), "401", Mensagens.E401_token);
        String anterior = maria;
        maria = login("maria@email.com", "senha123");
        check(!maria.equals(anterior), "token novo depois do logout");
    }

    private static void salas() {
        salaA = criarSala("Sala A", "12", "Bloco A", List.of("projetor", "tv"),
                List.of("2M1", "2M2", "2M3", "3T1", "3T2"));
        salaB = criarSala("Sala B", "4", "Bloco B", List.of(), List.of("2M1", "2M2", "2M3"));
        salaC = criarSala("Sala C", "20", "Bloco C", List.of("ar"), List.of("4T1"));

        JsonObject duplicada = pedido("create_room", admin, "name", "Sala A", "capacity", "5",
                "location", "Bloco A");
        duplicada.add("resources", array());
        duplicada.add("slots", array("2M1"));
        ok(duplicada, "409", Mensagens.E409_sala_cadastrada);

        JsonObject semSlots = pedido("create_room", admin, "name", "Sem slots", "capacity", "5",
                "location", "L");
        semSlots.add("resources", array());
        ok(semSlots, "400", Mensagens.E400_sala);

        JsonObject slotsVazios = pedido("create_room", admin, "name", "Slots vazios", "capacity", "5",
                "location", "L");
        slotsVazios.add("resources", array());
        slotsVazios.add("slots", array());
        ok(slotsVazios, "400", Mensagens.E400_sala);

        JsonObject repetidos = pedido("create_room", admin, "name", "Repetidos", "capacity", "5",
                "location", "L");
        repetidos.add("resources", array());
        repetidos.add("slots", array("2M1", "2M1"));
        ok(repetidos, "400", Mensagens.E400_sala);

        for (String slot : List.of("1M1", "2M7", "8M1", "2X1", "2M1 ")) {
            JsonObject invalido = pedido("create_room", admin, "name", "Invalido " + slot.length(),
                    "capacity", "5", "location", "L");
            invalido.add("resources", array());
            invalido.add("slots", array(slot));
            ok(invalido, "400", Mensagens.E400_sala);
        }

        JsonObject recursoZero = pedido("create_room", admin, "name", "Recurso zero", "capacity", "5",
                "location", "L");
        recursoZero.add("resources", array("0"));
        recursoZero.add("slots", array("2M1"));
        ok(recursoZero, "400", Mensagens.E400_sala);

        JsonObject recursoInvalido = pedido("create_room", admin, "name", "Recurso invalido",
                "capacity", "5", "location", "L");
        recursoInvalido.add("resources", array("a!"));
        recursoInvalido.add("slots", array("2M1"));
        ok(recursoInvalido, "400", Mensagens.E400_sala);

        JsonObject dadosA = ok(pedido("read_room", joao, "room_id", salaA), "200", Mensagens.CONSULTA);
        check(texto(dadosA, "room_status").equals("active"), "sala nasce active");
        check(dadosA.getAsJsonArray("slots").size() == 5, "read_room devolve slots");
        check(!dadosA.has("agenda") && !dadosA.has("date"), "sem date nao ha agenda");

        JsonObject todas = ok(pedido("list_rooms", joao), "200", Mensagens.CONSULTA);
        check(Integer.parseInt(texto(todas, "count")) == 3, "tres salas");
        for (var item : todas.getAsJsonArray("rooms")) {
            check(!item.getAsJsonObject().has("available"), "sem trio de horario nao ha available");
            check(item.getAsJsonObject().has("slots"), "list_rooms devolve slots");
        }
        JsonObject capacidade = ok(pedido("list_rooms", joao, "min_capacity", "5"), "200", Mensagens.CONSULTA);
        check(Integer.parseInt(texto(capacidade, "count")) == 2, "min_capacity filtra salas");
        ok(pedido("list_rooms", joao, "date", "2030-01-14"), "400", Mensagens.E400_filtros);
        ok(pedido("list_rooms", joao, "date", "2030-02-30", "start_time", "07:30",
                "end_time", "08:20"), "400", Mensagens.E400_filtros);
        ok(pedido("read_room", joao, "room_id", salaA, "date", ""), "400", Mensagens.E400_dados);
        ok(pedido("read_room", joao, "room_id", "999999"), "404", Mensagens.E404_sala);

        ok(comRecursos(atualizarSala(salaA, "", "", "", ""), "0"), "200", Mensagens.SALA_ATUALIZADA);
        check(ok(pedido("read_room", joao, "room_id", salaA), "200", Mensagens.CONSULTA)
                .getAsJsonArray("resources").isEmpty(), "resources [\"0\"] apaga todos");
        ok(comRecursos(atualizarSala(salaA, "", "12", "", "")), "200", Mensagens.SALA_ATUALIZADA);
        check(ok(pedido("read_room", joao, "room_id", salaA), "200", Mensagens.CONSULTA)
                .getAsJsonArray("resources").isEmpty(), "resources [] mantem");
        ok(comRecursos(atualizarSala(salaA, "", "", "", ""), "quadro"), "200", Mensagens.SALA_ATUALIZADA);
        JsonObject comQuadro = ok(pedido("read_room", joao, "room_id", salaA), "200", Mensagens.CONSULTA);
        check(comQuadro.getAsJsonArray("resources").size() == 1
                && comQuadro.getAsJsonArray("resources").get(0).getAsString().equals("quadro"),
                "resources substitui a lista");

        JsonObject semNada = atualizarSala(salaA, "", "", "", "");
        semNada.add("resources", array());
        semNada.add("slots", array());
        ok(semNada, "400", Mensagens.E400_nada_para_atualizar);
        ok(atualizarSala(salaA, "Sala B", "", "", ""), "409", Mensagens.E409_sala_cadastrada);
        ok(atualizarSala(salaA, "", "0", "", ""), "400", Mensagens.E400_sala);
        ok(comSlots(atualizarSala(salaC, "", "", "", ""), "4T1", "4T2"), "200", Mensagens.SALA_ATUALIZADA);
        check(ok(pedido("read_room", joao, "room_id", salaC), "200", Mensagens.CONSULTA)
                .getAsJsonArray("slots").size() == 2, "slots substitui a lista");
        ok(pedido("delete_room", admin, "room_id", salaC), "200", Mensagens.SALA_REMOVIDA);
        ok(pedido("read_room", joao, "room_id", salaC), "404", Mensagens.E404_sala);
        ok(pedido("delete_room", admin, "room_id", salaC), "404", Mensagens.E404_sala);

        JsonObject criarSemNome = pedido("create_room", joao, "capacity", "5", "location", "L");
        criarSemNome.add("resources", array());
        criarSemNome.add("slots", array("2M1"));
        ok(criarSemNome, "400", Mensagens.E400_sala);
        JsonObject criarValido = pedido("create_room", joao, "name", "Sem permissao", "capacity", "5",
                "location", "L");
        criarValido.add("resources", array());
        criarValido.add("slots", array("2M1"));
        ok(criarValido, "403", Mensagens.E403_permissao);
    }

    private static void agendaEListagem() {
        JsonObject segunda = ok(pedido("read_room", joao, "room_id", salaA, "date", "2030-01-14"),
                "200", Mensagens.CONSULTA);
        JsonArray agenda = segunda.getAsJsonArray("agenda");
        check(texto(segunda, "date").equals("2030-01-14") && agenda.size() == 3,
                "agenda de segunda tem 3 horarios");
        check(agenda.get(0).getAsJsonObject().get("slot").getAsString().equals("2M1")
                && agenda.get(2).getAsJsonObject().get("slot").getAsString().equals("2M3"),
                "agenda na ordem da tabela");
        for (var item : agenda) {
            check(item.getAsJsonObject().get("slot_status").getAsString().equals("livre"), "agenda livre");
        }
        JsonObject terca = ok(pedido("read_room", joao, "room_id", salaA, "date", "2030-01-15"),
                "200", Mensagens.CONSULTA);
        check(terca.getAsJsonArray("agenda").size() == 2, "agenda de terca tem 2 horarios");
        JsonObject domingo = ok(pedido("read_room", joao, "room_id", salaA, "date", "2030-01-20"),
                "200", Mensagens.CONSULTA);
        check(domingo.getAsJsonArray("agenda").isEmpty(), "domingo nao tem funcionamento");
        JsonObject passado = ok(pedido("read_room", joao, "room_id", salaA, "date", "2020-01-14"),
                "200", Mensagens.CONSULTA);
        check(passado.getAsJsonArray("agenda").size() == 2, "consulta aceita data passada");
        JsonObject passadoLista = ok(pedido("list_rooms", joao, "date", "2020-01-14",
                "start_time", "13:00", "end_time", "14:40"), "200", Mensagens.CONSULTA);
        check(texto(sala(passadoLista, salaA), "available").equals("true"),
                "list_rooms aceita data passada");
        JsonObject passadoCheck = ok(pedido("check_availability", joao, "room_id", salaA,
                "date", "2020-01-14", "start_time", "13:00", "end_time", "14:40"),
                "200", Mensagens.CONSULTA);
        check(texto(passadoCheck, "available").equals("true"), "check_availability aceita data passada");

        JsonObject reserva = pedido("create_reservation", joao, "room_id", salaA, "date", "2030-01-14",
                "start_time", "07:30", "end_time", "08:20", "topic", "Reuniao", "participants", "6");
        JsonObject criada = ok(reserva, "201", Mensagens.RESERVA_CRIADA);
        String idReserva = texto(criada, "reservation_id");

        JsonObject agendaJoao = ok(pedido("read_room", joao, "room_id", salaA, "date", "2030-01-14"),
                "200", Mensagens.CONSULTA);
        JsonObject primeiro = agendaJoao.getAsJsonArray("agenda").get(0).getAsJsonObject();
        check(texto(primeiro, "slot").equals("2M1") && texto(primeiro, "slot_status").equals("indisponivel")
                && texto(primeiro, "user").equals("joao") && texto(primeiro, "reservation_id").equals(idReserva),
                "dono ve user e reservation_id na agenda");
        check(texto(agendaJoao.getAsJsonArray("agenda").get(1).getAsJsonObject(), "slot_status").equals("livre"),
                "horario seguinte livre");

        JsonObject agendaMaria = ok(pedido("read_room", maria, "room_id", salaA, "date", "2030-01-14"),
                "200", Mensagens.CONSULTA);
        JsonObject primeiroMaria = agendaMaria.getAsJsonArray("agenda").get(0).getAsJsonObject();
        check(texto(primeiroMaria, "user").equals("joao") && !primeiroMaria.has("reservation_id"),
                "outro usuario ve o user mas nao o reservation_id");

        JsonObject agendaAdmin = ok(pedido("read_room", admin, "room_id", salaA, "date", "2030-01-14"),
                "200", Mensagens.CONSULTA);
        check(agendaAdmin.getAsJsonArray("agenda").get(0).getAsJsonObject().has("reservation_id"),
                "admin ve o reservation_id");

        JsonObject listagem = ok(pedido("list_rooms", joao, "date", "2030-01-14",
                "start_time", "07:30", "end_time", "08:20"), "200", Mensagens.CONSULTA);
        check(texto(sala(listagem, salaA), "available").equals("false"), "sala A ocupada");
        check(texto(sala(listagem, salaB), "available").equals("true"), "sala B livre");
        JsonObject fora = ok(pedido("list_rooms", joao, "date", "2030-01-14",
                "start_time", "13:00", "end_time", "14:40"), "200", Mensagens.CONSULTA);
        check(texto(sala(fora, salaA), "available").equals("false"), "fora do funcionamento = false");
        JsonObject domingoLista = ok(pedido("list_rooms", joao, "date", "2030-01-20",
                "start_time", "07:30", "end_time", "08:20"), "200", Mensagens.CONSULTA);
        check(texto(sala(domingoLista, salaB), "available").equals("false"), "domingo = false");

        JsonObject disponivel = ok(pedido("check_availability", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "08:20", "end_time", "09:10"),
                "200", Mensagens.CONSULTA);
        check(texto(disponivel, "available").equals("true"), "check_availability livre");
        JsonObject ocupado = ok(pedido("check_availability", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "07:30", "end_time", "08:20"),
                "200", Mensagens.CONSULTA);
        check(texto(ocupado, "available").equals("false"), "check_availability ocupado");
        JsonObject foraHorario = ok(pedido("check_availability", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "13:00", "end_time", "14:40"),
                "200", Mensagens.CONSULTA);
        check(texto(foraHorario, "available").equals("false"), "check_availability fora do funcionamento");

        ok(atualizarSala(salaA, "", "", "", "inactive"), "200", Mensagens.SALA_ATUALIZADA);
        JsonObject inativa = ok(pedido("check_availability", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "08:20", "end_time", "09:10"),
                "200", Mensagens.CONSULTA);
        check(texto(inativa, "available").equals("false"), "sala inactive = false");
        JsonObject agendaInativa = ok(pedido("read_room", joao, "room_id", salaA, "date", "2030-01-14"),
                "200", Mensagens.CONSULTA);
        check(texto(agendaInativa.getAsJsonArray("agenda").get(1).getAsJsonObject(), "slot_status")
                .equals("indisponivel"), "agenda da sala inactive indisponivel");
        JsonObject reservaInativa = pedido("create_reservation", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "08:20", "end_time", "09:10",
                "topic", "X", "participants", "2");
        ok(reservaInativa, "409", Mensagens.E409_sala_indisponivel);
        ok(atualizarSala(salaA, "", "", "", "active"), "200", Mensagens.SALA_ATUALIZADA);
    }

    private static JsonObject sala(JsonObject listagem, String id) {
        for (var item : listagem.getAsJsonArray("rooms")) {
            if (texto(item.getAsJsonObject(), "room_id").equals(id)) {
                return item.getAsJsonObject();
            }
        }
        throw new AssertionError("Sala " + id + " nao encontrada na listagem");
    }

    private static void reservas() {
        JsonObject adjacente = pedido("create_reservation", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "08:20", "end_time", "09:10",
                "topic", "Adjacente", "participants", "4");
        ok(adjacente, "201", Mensagens.RESERVA_CRIADA);

        JsonObject sobreposto = pedido("create_reservation", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "07:30", "end_time", "09:10",
                "topic", "Sobreposto", "participants", "4");
        ok(sobreposto, "409", Mensagens.E409_periodo);
        JsonObject repetido = pedido("create_reservation", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "07:30", "end_time", "08:20",
                "topic", "Repetido", "participants", "4");
        ok(repetido, "409", Mensagens.E409_periodo);

        JsonObject grande = pedido("create_reservation", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "08:20", "end_time", "09:10",
                "topic", "Grande", "participants", "13");
        ok(grande, "400", Mensagens.E400_reserva);

        JsonObject fora = pedido("create_reservation", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "13:00", "end_time", "14:40",
                "topic", "Fora", "participants", "4");
        ok(fora, "409", Mensagens.E409_fora_funcionamento);
        JsonObject domingo = pedido("create_reservation", joao, "room_id", salaA,
                "date", "2030-01-20", "start_time", "13:00", "end_time", "14:40",
                "topic", "Domingo", "participants", "4");
        ok(domingo, "409", Mensagens.E409_fora_funcionamento);

        JsonObject terca = pedido("create_reservation", maria, "room_id", salaA,
                "date", "2030-01-15", "start_time", "13:00", "end_time", "14:40",
                "topic", "Terca", "participants", "5");
        String reservaMaria = texto(ok(terca, "201", Mensagens.RESERVA_CRIADA), "reservation_id");

        JsonObject minhasJoao = ok(pedido("list_reservations", joao, "scope", "mine"),
                "200", Mensagens.CONSULTA);
        check(Integer.parseInt(texto(minhasJoao, "count")) == 2, "duas reservas do joao");
        JsonObject minhasMaria = ok(pedido("list_reservations", maria, "scope", "mine"),
                "200", Mensagens.CONSULTA);
        check(Integer.parseInt(texto(minhasMaria, "count")) == 1, "uma reserva da maria");
        ok(pedido("list_reservations", joao, "scope", "all"), "403", Mensagens.E403_permissao);
        JsonObject todasAdmin = ok(pedido("list_reservations", admin, "scope", "all"),
                "200", Mensagens.CONSULTA);
        check(Integer.parseInt(texto(todasAdmin, "count")) == 3, "admin lista todas");
        JsonObject porData = ok(pedido("list_reservations", joao, "date", "2030-01-14"),
                "200", Mensagens.CONSULTA);
        check(Integer.parseInt(texto(porData, "count")) == 2, "filtro por data");
        JsonObject porSala = ok(pedido("list_reservations", admin, "scope", "all", "room_id", salaA),
                "200", Mensagens.CONSULTA);
        check(Integer.parseInt(texto(porSala, "count")) == 3, "filtro por sala");
        JsonObject salaFantasma = ok(pedido("list_reservations", admin, "scope", "all",
                "room_id", "999999"), "200", Mensagens.CONSULTA);
        check(texto(salaFantasma, "count").equals("0"), "sala inexistente no filtro = 0");
        ok(pedido("list_reservations", joao, "date", ""), "400", Mensagens.E400_filtros);

        JsonObject listaJoao = ok(pedido("list_reservations", joao), "200", Mensagens.CONSULTA);
        String reservaJoao = "";
        for (var item : listaJoao.getAsJsonArray("reservations")) {
            JsonObject reserva = item.getAsJsonObject();
            if (texto(reserva, "start_time").equals("07:30")) {
                reservaJoao = texto(reserva, "reservation_id");
                check(!reserva.has("created_at"), "list_reservations sem created_at");
            }
        }
        check(!reservaJoao.isEmpty(), "reserva do joao encontrada");

        JsonObject lida = ok(pedido("read_reservation", joao, "reservation_id", reservaJoao),
                "200", Mensagens.CONSULTA);
        check(texto(lida, "user").equals("joao") && lida.has("created_at"), "read_reservation detalhado");
        ok(pedido("read_reservation", maria, "reservation_id", reservaJoao), "403", Mensagens.E403_permissao);
        ok(pedido("read_reservation", admin, "reservation_id", reservaJoao), "200", Mensagens.CONSULTA);
        ok(pedido("read_reservation", joao, "reservation_id", "999999"), "404", Mensagens.E404_reserva);

        JsonObject atualizarTopico = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "", "topic", "Novo assunto", "participants", "");
        ok(atualizarTopico, "200", Mensagens.RESERVA_ATUALIZADA);
        check(texto(ok(pedido("read_reservation", joao, "reservation_id", reservaJoao),
                "200", Mensagens.CONSULTA), "topic").equals("Novo assunto"), "topico atualizado");

        JsonObject adminAtualiza = pedido("update_reservation", admin, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "", "topic", "Admin", "participants", "");
        ok(adminAtualiza, "403", Mensagens.E403_permissao);

        JsonObject comSala = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "", "topic", "X", "participants", "", "room_id", salaA);
        ok(comSala, "200", Mensagens.RESERVA_ATUALIZADA);
        JsonObject comData = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "", "topic", "X", "participants", "", "date", "2030-01-14");
        ok(comData, "200", Mensagens.RESERVA_ATUALIZADA);
        ok(pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "", "topic", "", "participants", ""),
                "400", Mensagens.E400_nada_para_atualizar);

        JsonObject conflito = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "09:10", "topic", "", "participants", "");
        ok(conflito, "409", Mensagens.E409_periodo);
        JsonObject participantesGrande = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "", "topic", "", "participants", "13");
        ok(participantesGrande, "400", Mensagens.E400_reserva);
        JsonObject invertidoUpdate = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "09:10", "end_time", "08:20", "topic", "", "participants", "");
        ok(invertidoUpdate, "400", Mensagens.E400_reserva);
        JsonObject foraHorario = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "13:00", "end_time", "14:40", "topic", "", "participants", "");
        ok(foraHorario, "409", Mensagens.E409_fora_funcionamento);

        ok(atualizarSala(salaA, "", "", "", "inactive"), "200", Mensagens.SALA_ATUALIZADA);
        JsonObject topicoInativa = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "", "topic", "So topico", "participants", "");
        ok(topicoInativa, "200", Mensagens.RESERVA_ATUALIZADA);
        JsonObject horarioInativo = pedido("update_reservation", joao, "reservation_id", reservaJoao,
                "start_time", "", "end_time", "09:10", "topic", "", "participants", "");
        ok(horarioInativo, "409", Mensagens.E409_sala_indisponivel);
        ok(atualizarSala(salaA, "", "", "", "active"), "200", Mensagens.SALA_ATUALIZADA);

        JsonObject capacidadeBaixa = atualizarSala(salaA, "", "5", "", "");
        ok(capacidadeBaixa, "409", Mensagens.E409_capacidade);
        ok(atualizarSala(salaA, "", "12", "", ""), "200", Mensagens.SALA_ATUALIZADA);

        ok(pedido("delete_reservation", joao, "reservation_id", reservaMaria), "403", Mensagens.E403_permissao);
        ok(pedido("delete_reservation", admin, "reservation_id", reservaMaria), "200", Mensagens.RESERVA_REMOVIDA);
        ok(pedido("read_reservation", admin, "reservation_id", reservaMaria), "404", Mensagens.E404_reserva);
        ok(pedido("delete_reservation", joao, "reservation_id", reservaJoao), "200", Mensagens.RESERVA_REMOVIDA);
        ok(pedido("read_reservation", joao, "reservation_id", reservaJoao), "404", Mensagens.E404_reserva);

        JsonObject reservaB = pedido("create_reservation", joao, "room_id", salaB,
                "date", "2030-01-14", "start_time", "08:20", "end_time", "09:10",
                "topic", "Ativa", "participants", "4");
        String idB = texto(ok(reservaB, "201", Mensagens.RESERVA_CRIADA), "reservation_id");
        ok(pedido("delete_room", admin, "room_id", salaB), "409", Mensagens.E409_reservas_ativas);
        ok(pedido("delete_reservation", joao, "reservation_id", idB), "200", Mensagens.RESERVA_REMOVIDA);
        ok(pedido("delete_room", admin, "room_id", salaB), "200", Mensagens.SALA_REMOVIDA);

        ok(pedido("register", null, "user", "tempdois", "email", "tempdois@email.com", "password", "abc"),
                "201", Mensagens.CADASTRO);
        String tokenTemp = login("tempdois@email.com", "abc");
        JsonObject reservaTemp = pedido("create_reservation", tokenTemp, "room_id", salaA,
                "date", "2030-01-14", "start_time", "09:10", "end_time", "10:00",
                "topic", "Temp", "participants", "2");
        String idTemp = texto(ok(reservaTemp, "201", Mensagens.RESERVA_CRIADA), "reservation_id");
        ok(pedido("admin_delete_user", admin, "target_user", "tempdois"), "200", Mensagens.USUARIO_REMOVIDO);
        ok(pedido("read_reservation", admin, "reservation_id", idTemp), "404", Mensagens.E404_reserva);

        JsonObject reservaA1 = pedido("create_reservation", joao, "room_id", salaA,
                "date", "2030-01-14", "start_time", "07:30", "end_time", "08:20",
                "topic", "Final", "participants", "2");
        ok(reservaA1, "201", Mensagens.RESERVA_CRIADA);
    }

    private static void ordem() {
        JsonObject semNome = pedido("create_room", joao, "capacity", "5", "location", "L");
        semNome.add("resources", array());
        semNome.add("slots", array("2M1"));
        ok(semNome, "400", Mensagens.E400_sala);

        JsonObject salaFantasma = pedido("create_reservation", joao, "room_id", "999999",
                "date", "2030-01-14", "start_time", "07:30", "end_time", "08:20",
                "topic", "X", "participants", "0");
        ok(salaFantasma, "400", Mensagens.E400_reserva);
        JsonObject salaFantasmaOk = pedido("create_reservation", joao, "room_id", "999999",
                "date", "2030-01-14", "start_time", "08:20", "end_time", "09:10",
                "topic", "X", "participants", "2");
        ok(salaFantasmaOk, "404", Mensagens.E404_sala);

        ok(pedido("read_reservation", joao, "reservation_id", "999999"), "404", Mensagens.E404_reserva);

        JsonObject nomeEcapacidade = atualizarSala(salaA, "Sala A", "1", "", "");
        ok(nomeEcapacidade, "409", Mensagens.E409_capacidade);
        JsonObject nomeRepetido = atualizarSala(salaA, "Sala A", "", "", "");
        ok(nomeRepetido, "200", Mensagens.SALA_ATUALIZADA);

        JsonObject semNadaInvalido = atualizarSala(salaA, "a!", "", "", "");
        ok(semNadaInvalido, "400", Mensagens.E400_sala);

        ok(pedido("update_reservation", joao, "reservation_id", "999999",
                "start_time", "", "end_time", "", "topic", "X", "participants", ""),
                "404", Mensagens.E404_reserva);
        salaB = criarSala("Sala B2", "4", "Bloco B", List.of(), List.of("2M1", "2M2", "2M3"));
        JsonObject b1 = pedido("create_reservation", joao, "room_id", salaB,
                "date", "2030-01-14", "start_time", "07:30", "end_time", "08:20",
                "topic", "B1", "participants", "2");
        ok(b1, "201", Mensagens.RESERVA_CRIADA);
        ok(comSlots(atualizarSala(salaB, "", "", "", ""), "2M1"), "200", Mensagens.SALA_ATUALIZADA);
        JsonObject sobrepostoEFora = pedido("create_reservation", joao, "room_id", salaB,
                "date", "2030-01-14", "start_time", "07:30", "end_time", "09:10",
                "topic", "X", "participants", "2");
        ok(sobrepostoEFora, "409", Mensagens.E409_fora_funcionamento);
        ok(comSlots(atualizarSala(salaB, "", "", "", ""), "2M1", "2M2", "2M3"),
                "200", Mensagens.SALA_ATUALIZADA);

        JsonObject semNadaReserva = pedido("update_reservation", joao, "reservation_id", "1",
                "start_time", "", "end_time", "", "topic", "", "participants", "");
        ok(semNadaReserva, "400", Mensagens.E400_nada_para_atualizar);
    }

    private static void tempo(Path pasta) throws Exception {
        BancoDAO banco = new BancoDAO("jdbc:sqlite:" + Files.createTempFile(pasta, "tempo-", ".db"));
        banco.inicializar();
        Ferramentas.Relogio relogioTempo = new Ferramentas.Relogio(Instant.parse("2030-01-10T15:00:00Z"));
        Aplicacao appTempo = new Aplicacao(banco, relogioTempo);
        Aplicacao anterior = app;
        app = appTempo;
        relogio = relogioTempo;
        String adminTempo = login("admin@admin.com", "admin");
        ok(pedido("register", null, "user", "tempo", "email", "tempo@email.com", "password", "abc"),
                "201", Mensagens.CADASTRO);
        String token = login("tempo@email.com", "abc");
        JsonObject criar = pedido("create_room", adminTempo, "name", "Sala Tempo", "capacity", "10",
                "location", "L");
        criar.add("resources", array());
        criar.add("slots", array("5T1", "5T2", "5T3", "6T3", "6T4"));
        String sala = texto(ok(criar, "201", Mensagens.SALA_CRIADA), "room_id");
        JsonObject reserva = pedido("create_reservation", token, "room_id", sala,
                "date", "2030-01-10", "start_time", "13:00", "end_time", "14:40",
                "topic", "Hoje", "participants", "2");
        String id = texto(ok(reserva, "201", Mensagens.RESERVA_CRIADA), "reservation_id");

        relogioTempo.avancar(3 * 3600);
        ok(pedido("read_user", token), "401", Mensagens.E401_token);
        token = login("tempo@email.com", "abc");
        adminTempo = login("admin@admin.com", "admin");
        ok(pedido("delete_reservation", token, "reservation_id", id), "409", Mensagens.E409_encerrada);
        JsonObject encerradaAdmin = pedido("update_reservation", adminTempo, "reservation_id", id,
                "start_time", "", "end_time", "", "topic", "X", "participants", "");
        ok(encerradaAdmin, "403", Mensagens.E403_permissao);
        ok(pedido("delete_reservation", adminTempo, "reservation_id", id), "409", Mensagens.E409_encerrada);
        JsonObject encerrada = pedido("update_reservation", token, "reservation_id", id,
                "start_time", "", "end_time", "14:40", "topic", "X", "participants", "");
        ok(encerrada, "409", Mensagens.E409_encerrada);
        ok(pedido("delete_room", adminTempo, "room_id", sala), "200", Mensagens.SALA_REMOVIDA);
        ok(pedido("read_reservation", adminTempo, "reservation_id", id), "404", Mensagens.E404_reserva);

        // Renovacao: 30 minutos exatos sem uso expiram; 1799 s ainda valem.
        relogioTempo.avancar(1800);
        ok(pedido("read_user", token), "401", Mensagens.E401_token);
        token = login("tempo@email.com", "abc");
        relogioTempo.avancar(1799);
        ok(pedido("read_user", token), "200", Mensagens.CONSULTA);
        adminTempo = login("admin@admin.com", "admin");

        JsonObject criarSala = pedido("create_room", adminTempo, "name", "Sala Passado", "capacity", "10",
                "location", "L");
        criarSala.add("resources", array());
        criarSala.add("slots", array("6T3", "6T4"));
        String sala2 = texto(ok(criarSala, "201", Mensagens.SALA_CRIADA), "room_id");
        JsonObject proxima = pedido("create_reservation", token, "room_id", sala2,
                "date", "2030-01-11", "start_time", "14:40", "end_time", "16:40",
                "topic", "Amanha", "participants", "2");
        String id2 = texto(ok(proxima, "201", Mensagens.RESERVA_CRIADA), "reservation_id");
        relogioTempo.avancar(24 * 3600 + 600);
        token = login("tempo@email.com", "abc");
        JsonObject passado = pedido("update_reservation", token, "reservation_id", id2,
                "start_time", "13:50", "end_time", "16:40", "topic", "", "participants", "");
        ok(passado, "400", Mensagens.E400_reserva);
        ok(pedido("check_availability", token, "room_id", sala2, "date", "2030-01-11",
                "start_time", "14:40", "end_time", "16:40"), "200", Mensagens.CONSULTA);
        app = anterior;
    }
}
