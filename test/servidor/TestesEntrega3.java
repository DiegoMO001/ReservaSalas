package servidor;

import cliente.Comunicacao;
import com.google.gson.JsonObject;
import com.google.gson.JsonNull;
import comum.Mensagens;
import comum.RegistroMensagens;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import servidor.dao.BancoDAO;
import servidor.dao.SessionDAO;
import servidor.services.Aplicacao;
import static servidor.Ferramentas.*;

public final class TestesEntrega3 {
    private final Aplicacao app;
    private final BancoDAO banco;
    private final Relogio relogio = new Relogio(Instant.parse("2030-01-14T15:50:00Z"));
    private String admin;
    private String alice;
    private String bob;
    private String origem;
    private String destino;

    private TestesEntrega3(Path pasta) throws Exception {
        banco = new BancoDAO("jdbc:sqlite:" + Files.createTempFile(pasta, "entrega3-", ".db"));
        banco.inicializar();
        app = new Aplicacao(banco, relogio);
        admin = login("admin@admin.com", "admin");
        for (String nome : List.of("alice", "bob")) {
            resposta(pedido("register", null, "user", nome, "email", nome + "@alunos.utfpr.edu.br",
                    "password", "abc"), "201", Mensagens.CADASTRO);
        }
        alice = login("alice@alunos.utfpr.edu.br", "abc");
        bob = login("bob@alunos.utfpr.edu.br", "abc");
    }

    public static void main(String[] args) throws Exception {
        Path pasta = Path.of(args.length == 0 ? "build/test-data" : args[0]);
        Files.createDirectories(pasta);
        if (args.length > 1 && args[1].equals("--oficial")) {
            BancoDAO banco = new BancoDAO("jdbc:sqlite:" + Files.createTempFile(pasta, "oficial-", ".db"));
            banco.inicializar();
            List<String> horarios = new ArrayList<>();
            for (int dia = 2; dia <= 7; dia++) for (var aula : comum.Horarios.TABELA) horarios.add(dia + aula.periodo());
            new servidor.dao.RoomDAO(banco).criar("Destino do testador", 9999, "Teste", List.of(), horarios);
            try (ServidorTCP servidor = new ServidorTCP(0, new Aplicacao(banco), 300_000, linha -> { })) {
                servidor.iniciar();
                System.out.println("PORTA=" + servidor.porta());
                System.out.flush();
                System.in.read();
            }
            return;
        }
        TestesEntrega3 teste = new TestesEntrega3(pasta);
        teste.consultasETrocas();
        teste.concorrencia();
        teste.sessoesETempo();
        System.out.println("Entrega 3 / protocolo 2.11.0: " + Ferramentas.verificacoes + " verificacoes aprovadas.");
    }

    private JsonObject resposta(JsonObject p, String status, String mensagem) {
        JsonObject r = app.processar(p).resposta();
        check(texto(r, "status").equals(status), p + " esperado " + status + " recebido " + r);
        check(texto(r, "op").equals(texto(p, "op") + "_response"), "Uma resposta da mesma operacao");
        if (mensagem != null) check(texto(r, "message").equals(mensagem), "Mensagem exata: " + r);
        strings(r);
        return r;
    }

    private String login(String email, String senha) {
        return texto(resposta(pedido("login", null, "email", email, "password", senha), "200", Mensagens.LOGIN), "token");
    }

    private String sala(String nome, String capacidade, String... slots) {
        JsonObject p = pedido("create_room", admin, "name", nome, "capacity", capacidade, "location", "Bloco A");
        p.add("resources", array("tv"));
        p.add("slots", array(slots));
        return texto(resposta(p, "201", Mensagens.SALA_CRIADA), "room_id");
    }

    private JsonObject criar(String token, String sala, String dia, String inicio, String fim) {
        return pedido("create_reservation", token, "room_id", sala, "date", dia,
                "start_time", inicio, "end_time", fim, "topic", "Reuniao", "participants", "5");
    }

    private String reservar(String token, String sala, String dia, String inicio, String fim) {
        return texto(resposta(criar(token, sala, dia, inicio, fim), "201", Mensagens.RESERVA_CRIADA), "reservation_id");
    }

    private JsonObject alterar(String token, String id, String... campos) {
        JsonObject p = pedido("update_reservation", token, "reservation_id", id, "start_time", "", "end_time", "",
                "topic", "", "participants", "");
        for (int i = 0; i < campos.length; i += 2) p.addProperty(campos[i], campos[i + 1]);
        return p;
    }

    private JsonObject ler(String id) {
        return resposta(pedido("read_reservation", alice, "reservation_id", id), "200", Mensagens.CONSULTA);
    }

    private void livre(String sala, String dia, String inicio, String fim, boolean esperado) {
        JsonObject r = resposta(pedido("check_availability", alice, "room_id", sala, "date", dia,
                "start_time", inicio, "end_time", fim), "200", Mensagens.CONSULTA);
        check(texto(r, "available").equals(Boolean.toString(esperado)), "Disponibilidade: " + r);
    }

    private void estado(String sala, String estado) {
        resposta(pedido("update_room", admin, "room_id", sala, "name", "", "capacity", "", "location", "",
                "room_status", estado), "200", Mensagens.SALA_ATUALIZADA);
    }

    private void consultasETrocas() {
        check(texto(resposta(pedido("read_room", alice), "200", Mensagens.CONSULTA), "count").equals("0"),
                "Sem salas, read_room sem ID responde lista vazia");
        origem = sala("Origem", "20", "2T1", "2T2", "2T3", "3T1", "3T2", "3T3");
        destino = sala("Destino", "10", "2T1", "2T2", "2T3", "3T1", "3T2", "3T3");
        String pequena = sala("Pequena", "3", "2T1", "2T2");
        String restrita = sala("Restrita", "10", "2N1");
        for (String campo : List.of("room_id", "date")) {
            JsonObject p = pedido("read_room", alice, campo, "");
            resposta(p, "400", Mensagens.E400_dados);
            p.add(campo, JsonNull.INSTANCE);
            resposta(p, "400", Mensagens.E400_dados);
            p.addProperty(campo, 1);
            resposta(p, "400", Mensagens.E400_dados);
        }
        String id = reservar(alice, origem, "2030-01-14", "13:00", "13:50");
        for (String token : List.of(alice, bob, admin)) {
            JsonObject r = resposta(pedido("read_room", token, "date", "2030-01-14"), "200", Mensagens.CONSULTA);
            check(r.getAsJsonArray("rooms").size() == 4 && texto(r, "count").equals("4"), "Todas as salas");
            for (var elemento : r.getAsJsonArray("rooms")) {
                JsonObject s = elemento.getAsJsonObject();
                check(s.has("agenda") && !s.has("op"), "Objeto sala com agenda, sem envelope de resposta");
                if (texto(s, "room_id").equals(origem)) {
                    JsonObject ocupado = s.getAsJsonArray("agenda").get(0).getAsJsonObject();
                    check(texto(ocupado, "user").equals("alice"), "Agenda informa quem reservou");
                    check(ocupado.has("reservation_id") == !token.equals(bob), "ID somente dono ou admin");
                }
            }
            String log = RegistroMensagens.mensagem(r);
            check(log.contains("agenda") && log.contains("slot_status"), "Log inclui agenda aninhada");
        }
        resposta(alterar(alice, id, "room_id", destino, "date", "2030-01-15", "start_time", "13:50",
                "end_time", "15:30", "topic", "Mudou", "participants", "8"), "200", Mensagens.RESERVA_ATUALIZADA);
        JsonObject movida = ler(id);
        check(texto(movida, "room_id").equals(destino) && texto(movida, "date").equals("2030-01-15")
                && texto(movida, "participants").equals("8") && texto(movida, "topic").equals("Mudou"), "Troca completa no mesmo ID");
        livre(origem, "2030-01-14", "13:00", "13:50", true);
        livre(destino, "2030-01-15", "13:50", "15:30", false);
        resposta(alterar(alice, id, "room_id", "", "date", "", "topic", "Mudou"), "200", Mensagens.RESERVA_ATUALIZADA);
        resposta(alterar(alice, id, "room_id", "", "date", ""), "400", Mensagens.E400_nada_para_atualizar);
        for (String campo : List.of("room_id", "date")) {
            JsonObject p = alterar(alice, id, "topic", "X");
            p.add(campo, JsonNull.INSTANCE);
            resposta(p, "400", Mensagens.E400_reserva);
            p.addProperty(campo, 2);
            resposta(p, "400", Mensagens.E400_reserva);
        }
        resposta(alterar(bob, id, "room_id", "999999"), "404", Mensagens.E404_sala);
        resposta(alterar(bob, "999999", "room_id", "999999"), "404", Mensagens.E404_reserva);
        resposta(alterar(bob, id, "room_id", origem), "403", Mensagens.E403_permissao);
        resposta(alterar(admin, id, "room_id", origem), "403", Mensagens.E403_permissao);
        resposta(alterar(alice, id, "room_id", pequena), "400", Mensagens.E400_reserva);
        resposta(alterar(alice, id, "room_id", restrita), "409", Mensagens.E409_fora_funcionamento);
        estado(origem, "inactive");
        resposta(alterar(alice, id, "room_id", origem), "409", Mensagens.E409_sala_indisponivel);
        estado(origem, "active");
        String outra = reservar(bob, origem, "2030-01-15", "13:00", "15:30");
        resposta(alterar(alice, id, "room_id", origem), "409", Mensagens.E409_periodo);
        check(ler(id).equals(movida), "Falhas de troca preservam todos os dados originais");
        resposta(pedido("delete_reservation", bob, "reservation_id", outra), "200", Mensagens.RESERVA_REMOVIDA);
        estado(destino, "inactive");
        resposta(alterar(alice, id, "room_id", origem), "200", Mensagens.RESERVA_ATUALIZADA);
        estado(destino, "active");
        resposta(alterar(alice, id, "end_time", "14:40"), "200", Mensagens.RESERVA_ATUALIZADA);
        livre(origem, "2030-01-15", "14:40", "15:30", true);
        resposta(alterar(alice, id, "end_time", "15:30"), "200", Mensagens.RESERVA_ATUALIZADA);
        resposta(pedido("delete_reservation", alice, "reservation_id", id), "200", Mensagens.RESERVA_REMOVIDA);
        livre(origem, "2030-01-15", "13:50", "15:30", true);
    }

    private List<JsonObject> simultaneas(int porta, JsonObject... pedidos) throws Exception {
        var pool = Executors.newFixedThreadPool(pedidos.length);
        CountDownLatch prontos = new CountDownLatch(pedidos.length);
        CountDownLatch iniciar = new CountDownLatch(1);
        try {
            var futuros = new ArrayList<java.util.concurrent.Future<JsonObject>>();
            for (JsonObject p : pedidos) futuros.add(pool.submit(() -> {
                try (Comunicacao c = cliente(porta)) {
                    prontos.countDown();
                    iniciar.await();
                    return c.enviar(p);
                }
            }));
            check(prontos.await(10, TimeUnit.SECONDS), "Clientes conectados para disputar o lock");
            iniciar.countDown();
            List<JsonObject> respostas = new ArrayList<>();
            for (var futuro : futuros) respostas.add(futuro.get(15, TimeUnit.SECONDS));
            return respostas;
        } finally { iniciar.countDown(); pool.shutdownNow(); }
    }

    private void concorrencia() throws Exception {
        try (ServidorTCP s = new ServidorTCP(0, app, 300_000, linha -> { })) {
            s.iniciar();
            var r = simultaneas(s.porta(), criar(alice, origem, "2030-01-21", "13:00", "13:50"),
                    criar(bob, origem, "2030-01-21", "13:00", "13:50"));
            check(r.stream().filter(x -> texto(x, "status").equals("201")).count() == 1
                    && r.stream().filter(x -> texto(x, "status").equals("409")).count() == 1, "Criacao duplicada: 201 e 409");
            var duas = simultaneas(s.porta(), criar(alice, origem, "2030-01-22", "13:00", "13:50"),
                    criar(alice, destino, "2030-01-22", "13:00", "13:50"));
            check(duas.stream().allMatch(x -> texto(x, "status").equals("201")), "Mesmo usuario pode reservar salas diferentes");
            String terceira = sala("Terceira", "20", "2T1", "2T2", "2T3", "3T1", "3T2", "3T3");
            for (int rodada = 0; rodada < 8; rodada++) {
                String dia = java.time.LocalDate.parse("2030-01-28").plusWeeks(rodada).toString();
                String a = reservar(alice, origem, dia, "13:00", "13:50");
                String b = reservar(bob, destino, dia, "13:00", "13:50");
                var disputas = simultaneas(s.porta(), alterar(alice, a, "room_id", terceira), alterar(bob, b, "room_id", terceira));
                check(disputas.stream().filter(x -> texto(x, "status").equals("200")).count() == 1
                        && disputas.stream().filter(x -> texto(x, "status").equals("409")).count() == 1,
                        "Duas trocas para o mesmo destino: apenas uma vence");
                String diaOposto = java.time.LocalDate.parse(dia).plusDays(1).toString();
                String c = reservar(alice, origem, diaOposto, "13:00", "13:50");
                String d = reservar(bob, destino, diaOposto, "14:40", "15:30");
                var opostas = simultaneas(s.porta(), alterar(alice, c, "room_id", destino), alterar(bob, d, "room_id", origem));
                check(opostas.stream().allMatch(x -> texto(x, "status").equals("200")), "Trocas opostas sem deadlock ou perda");
                // Duas alteracoes da MESMA reserva precisam reler a origem depois de obter os locks.
                var mesma = simultaneas(s.porta(), alterar(alice, c, "room_id", origem), alterar(alice, c, "room_id", terceira));
                check(mesma.stream().allMatch(x -> texto(x, "status").equals("200")), "Origem revalidada em trocas concorrentes da mesma reserva");
            }
        }
    }

    private void sessoesETempo() throws Exception {
        SessionDAO sessoes = new SessionDAO(banco);
        check(sessoes.listarLogados(relogio.instant()).size() == 3, "Logados contem tres sessoes validas");
        Instant uso = sessoes.buscar(alice).orElseThrow().lastUsed();
        sessoes.listarLogados(relogio.instant().plusSeconds(60));
        check(sessoes.buscar(alice).orElseThrow().lastUsed().equals(uso), "Lista local nao renova sessoes");
        resposta(pedido("logout", bob), "200", Mensagens.LOGOUT);
        check(sessoes.listarLogados(relogio.instant()).size() == 2, "Logout sai da lista");
        bob = login("bob@alunos.utfpr.edu.br", "abc");
        resposta(pedido("update_user", bob, "user", "roberto", "password", ""), "200", Mensagens.USUARIO_ATUALIZADO);
        check(sessoes.listarLogados(relogio.instant()).stream().anyMatch(u -> u.user().equals("roberto")), "Lista acompanha nome atual");
        resposta(pedido("delete_user", bob, "password", "abc"), "200", null);
        check(sessoes.listarLogados(relogio.instant()).size() == 2, "Exclusao sai da lista");
        String id = reservar(alice, origem, "2030-01-14", "13:00", "15:30");
        relogio.avancar(80 * 60); // 14:10: reserva em andamento, sessoes expiradas.
        check(sessoes.listarLogados(relogio.instant()).isEmpty(), "Expiracao aparece sem depender de novo pedido");
        alice = login("alice@alunos.utfpr.edu.br", "abc");
        resposta(alterar(alice, id, "end_time", "14:40"), "200", Mensagens.RESERVA_ATUALIZADA);
        livre(origem, "2030-01-14", "14:40", "15:30", true);
        resposta(alterar(alice, id, "end_time", "13:50"), "400", Mensagens.E400_reserva);
        resposta(alterar(alice, id, "start_time", "13:50"), "400", Mensagens.E400_reserva);
        resposta(alterar(alice, id, "room_id", destino), "400", Mensagens.E400_reserva);
        resposta(alterar(alice, id, "topic", "Em andamento"), "200", Mensagens.RESERVA_ATUALIZADA);
        resposta(pedido("delete_reservation", alice, "reservation_id", id), "200", Mensagens.RESERVA_REMOVIDA);
        livre(origem, "2030-01-14", "13:00", "14:40", true);
        // Agenda conserva livre no passado; o filtro do cliente e testado na suite Swing.
        JsonObject agenda = resposta(pedido("read_room", alice, "room_id", origem, "date", "2030-01-14"), "200", Mensagens.CONSULTA);
        check(texto(agenda.getAsJsonArray("agenda").get(0).getAsJsonObject(), "slot_status").equals("livre"),
                "Servidor nao esconde nem marca ocupado o horario passado sem reserva");
    }
}
