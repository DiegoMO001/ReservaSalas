package servidor;

import cliente.Comunicacao;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import comum.JsonUtil;
import comum.Mensagens;
import comum.RegistroMensagens;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import servidor.dao.BancoDAO;
import servidor.services.Aplicacao;

import static servidor.Ferramentas.array;
import static servidor.Ferramentas.check;
import static servidor.Ferramentas.pedido;
import static servidor.Ferramentas.texto;

public final class TestesIntegracao {
    private static String tokenAdmin;
    private static String tokenJoao;
    private static String salaCorrida;

    private TestesIntegracao() {
    }

    public static void main(String[] args) throws Exception {
        Path pasta = Path.of(args.length == 0 ? "build/test-data" : args[0]);
        Files.createDirectories(pasta);
        BancoDAO banco = new BancoDAO("jdbc:sqlite:" + Files.createTempFile(pasta, "integracao-", ".db"));
        banco.inicializar();
        Aplicacao app = new Aplicacao(banco, new Ferramentas.Relogio(
                java.time.Instant.parse("2030-01-10T15:00:00Z")));
        try (ServidorTCP servidor = new ServidorTCP(0, app, 300_000, linha -> {
        })) {
            servidor.iniciar();
            try (Comunicacao cliente = Ferramentas.cliente(servidor.porta())) {
                fluxo(cliente);
                protocolo(servidor.porta(), tokenAdmin);
                listagemGrande(cliente);
            }
            concorrencia(servidor.porta(), app);
            fechamentoComClienteConectado(app);
            reconexao(app);
            logSeguro(banco, pasta);
        }
        System.out.println("Integracao TCP, concorrencia e logs: " + Ferramentas.verificacoes
                + " verificacoes aprovadas.");
    }

    private static void fluxo(Comunicacao cliente) throws Exception {
        Ferramentas.esperar(cliente, pedido("register", null, "user", "joao", "email",
                "joao@email.com", "password", "senha123"), "201", Mensagens.CADASTRO);
        tokenAdmin = texto(Ferramentas.esperar(cliente, pedido("login", null, "email",
                "admin@admin.com", "password", "admin"), "200", Mensagens.LOGIN), "token");
        tokenJoao = texto(Ferramentas.esperar(cliente, pedido("login", null, "email",
                "joao@email.com", "password", "senha123"), "200", Mensagens.LOGIN), "token");

        JsonObject criar = pedido("create_room", tokenAdmin, "name", "Sala Integracao", "capacity", "10",
                "location", "Bloco A");
        criar.add("resources", array("projetor", "tv"));
        criar.add("slots", array("2M1", "2M2", "2M3", "3T1", "3T2"));
        String sala = texto(Ferramentas.esperar(cliente, criar, "201", Mensagens.SALA_CRIADA), "room_id");

        JsonObject reservar = pedido("create_reservation", tokenJoao, "room_id", sala,
                "date", "2030-01-14", "start_time", "07:30", "end_time", "09:10",
                "topic", "Reuniao", "participants", "6");
        String reserva = texto(Ferramentas.esperar(cliente, reservar, "201", Mensagens.RESERVA_CRIADA),
                "reservation_id");
        JsonObject agenda = Ferramentas.esperar(cliente, pedido("read_room", tokenJoao, "room_id", sala,
                "date", "2030-01-14"), "200", Mensagens.CONSULTA);
        check(agenda.getAsJsonArray("agenda").size() == 3, "agenda TCP com tres horarios");
        check(texto(agenda.getAsJsonArray("agenda").get(0).getAsJsonObject(), "reservation_id")
                .equals(reserva), "agenda TCP com reservation_id do dono");

        JsonObject lista = Ferramentas.esperar(cliente, pedido("list_rooms", tokenJoao, "date",
                "2030-01-14", "start_time", "07:30", "end_time", "09:10"), "200", Mensagens.CONSULTA);
        check(texto(lista.getAsJsonArray("rooms").get(0).getAsJsonObject(), "available").equals("false"),
                "list_rooms TCP com available");
        Ferramentas.esperar(cliente, pedido("read_reservation", tokenJoao, "reservation_id", reserva),
                "200", Mensagens.CONSULTA);
        Ferramentas.esperar(cliente, pedido("delete_reservation", tokenJoao, "reservation_id", reserva),
                "200", Mensagens.RESERVA_REMOVIDA);
        Ferramentas.esperar(cliente, pedido("delete_room", tokenAdmin, "room_id", sala),
                "200", Mensagens.SALA_REMOVIDA);

        JsonObject criarCorrida = pedido("create_room", tokenAdmin, "name", "Sala Corrida", "capacity", "10",
                "location", "Bloco C");
        criarCorrida.add("resources", array());
        criarCorrida.add("slots", array("2M1", "2M2"));
        salaCorrida = texto(Ferramentas.esperar(cliente, criarCorrida, "201", Mensagens.SALA_CRIADA),
                "room_id");
        System.out.println("TCP: fluxo de contas, sala, reserva, agenda e cancelamento validado.");
    }

    private static void protocolo(int porta, String token) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", porta)) {
            socket.setSoTimeout(10_000);
            BufferedReader leitor = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.UTF_8));
            for (String invalida : List.of("{", "[]", "42", "null", "{}", "{\"op\":3}", "{op:'login'}")) {
                enviar(socket, invalida);
                JsonObject resposta = JsonUtil.lerObjeto(leitor.readLine());
                check(texto(resposta, "op").equals("error") && texto(resposta, "status").equals("400")
                        && texto(resposta, "message").equals(Mensagens.E400_requisicao),
                        "linha invalida responde error: " + invalida);
            }
            for (String desconhecida : List.of("{\"op\":\"LOGIN\"}", "{\"op\":\"login_response\"}",
                    "{\"op\":\"reservar_tudo\"}")) {
                enviar(socket, desconhecida);
                JsonObject resposta = JsonUtil.lerObjeto(leitor.readLine());
                check(texto(resposta, "message").equals(Mensagens.E400_operacao),
                        "op desconhecida responde operacao: " + desconhecida);
            }

            String base = JsonUtil.escrever(pedido("read_user", token));
            int bytes = base.getBytes(StandardCharsets.UTF_8).length;
            enviar(socket, base + " ".repeat(8191 - bytes));
            check(texto(JsonUtil.lerObjeto(leitor.readLine()), "status").equals("200"),
                    "8192 bytes incluindo LF aceitos");
            enviar(socket, base + " ".repeat(8192 - bytes));
            check(texto(JsonUtil.lerObjeto(leitor.readLine()), "message").equals(Mensagens.E400_tamanho),
                    "8193 bytes rejeitados");
            socket.getOutputStream().write(new byte[]{(byte) 0xC3, 0x28, 10});
            socket.getOutputStream().flush();
            check(texto(JsonUtil.lerObjeto(leitor.readLine()), "message").equals(Mensagens.E400_requisicao),
                    "UTF-8 invalido rejeitado");

            enviar(socket, base + "\n" + base + "\n" + base);
            for (int i = 0; i < 3; i++) {
                check(texto(JsonUtil.lerObjeto(leitor.readLine()), "status").equals("200"),
                        "uma resposta por linha e conexao aberta depois de erro");
            }
            String grande = "{\"op\":\"read_user\",\"token\":\"" + token + "\",\"extra\":\""
                    + "\u00e9".repeat(4100) + "\"}";
            enviar(socket, grande);
            check(texto(JsonUtil.lerObjeto(leitor.readLine()), "message").equals(Mensagens.E400_tamanho),
                    "limite medido em bytes UTF-8, nao em caracteres");
        }
        System.out.println("TCP: framing, limite de 8192 bytes, UTF-8 e op desconhecida validados.");
    }

    private static void listagemGrande(Comunicacao cliente) throws Exception {
        for (int i = 0; i < 200; i++) {
            String nome = "u" + (char) ('a' + i / 26) + (char) ('a' + i % 26);
            Ferramentas.esperar(cliente, pedido("register", null, "user", nome, "email",
                    nome + "@email.com", "password", "abc"), "201", Mensagens.CADASTRO);
        }
        JsonObject resposta = Ferramentas.esperar(cliente, pedido("admin_list_users", tokenAdmin),
                "200", Mensagens.CONSULTA);
        check(JsonUtil.escrever(resposta).getBytes(StandardCharsets.UTF_8).length > 8192,
                "cliente recebe listagem maior que 8192 bytes");
        check(Integer.parseInt(texto(resposta, "count")) == resposta.getAsJsonArray("users").size(),
                "count corresponde a listagem");
        String anterior = "";
        for (JsonElement elemento : resposta.getAsJsonArray("users")) {
            String atual = texto(elemento.getAsJsonObject(), "user");
            check(anterior.compareTo(atual) <= 0, "usuarios ordenados por nome");
            anterior = atual;
        }
        System.out.println("TCP: resposta de listagem maior que 8192 bytes lida pelo cliente.");
    }

    private static void concorrencia(int porta, Aplicacao app) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch cadastro = new CountDownLatch(1);
            List<Future<JsonObject>> resultados = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                resultados.add(pool.submit(() -> {
                    try (Comunicacao cliente = Ferramentas.cliente(porta)) {
                        JsonObject requisicao = pedido("register", null, "user", "paralelo",
                                "email", "paralelo@email.com", "password", "abc");
                        cadastro.await();
                        return cliente.enviar(requisicao);
                    }
                }));
            }
            cadastro.countDown();
            int sucessos = contar(resultados, "201");
            check(sucessos == 1, "apenas um cadastro concorrente aceito");

            CountDownLatch autenticacao = new CountDownLatch(1);
            List<Future<JsonObject>> logins = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                logins.add(pool.submit(() -> {
                    try (Comunicacao cliente = Ferramentas.cliente(porta)) {
                        JsonObject requisicao = pedido("login", null, "email", "paralelo@email.com",
                                "password", "abc");
                        autenticacao.await();
                        return cliente.enviar(requisicao);
                    }
                }));
            }
            autenticacao.countDown();
            int autenticados = contar(logins, "200");
            check(autenticados == 1, "apenas um login concorrente aceito");

            CountDownLatch reserva = new CountDownLatch(1);
            List<Future<JsonObject>> reservas = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                reservas.add(pool.submit(() -> {
                    try (Comunicacao cliente = Ferramentas.cliente(porta)) {
                        JsonObject requisicao = pedido("create_reservation", tokenJoao, "room_id", salaCorrida,
                                "date", "2030-01-14", "start_time", "07:30", "end_time", "08:20",
                                "topic", "Corrida", "participants", "2");
                        reserva.await();
                        return cliente.enviar(requisicao);
                    }
                }));
            }
            reserva.countDown();
            int reservadas = contar(reservas, "201");
            check(reservadas == 1, "apenas uma reserva concorrente aceita");
        } finally {
            pool.shutdownNow();
            check(pool.awaitTermination(10, TimeUnit.SECONDS), "pool concorrente encerrado");
        }
        System.out.println("TCP: cadastro unico, sessao unica e reserva unica sob concorrencia.");
    }

    private static int contar(List<Future<JsonObject>> resultados, String status) throws Exception {
        int contagem = 0;
        for (Future<JsonObject> futuro : resultados) {
            JsonObject resposta = futuro.get(20, TimeUnit.SECONDS);
            String situacao = texto(resposta, "status");
            check(situacao.equals(status) || situacao.equals("409") || situacao.equals("500"),
                    "status concorrente esperado: " + resposta);
            check(!situacao.equals("500"), "sem erro interno na concorrencia");
            if (situacao.equals(status)) {
                contagem++;
            }
        }
        return contagem;
    }

    private static void fechamentoComClienteConectado(Aplicacao app) throws Exception {
        ServidorTCP servidor = new ServidorTCP(0, app, 300_000, linha -> {
        });
        servidor.iniciar();
        Comunicacao cliente = Ferramentas.cliente(servidor.porta());
        try {
            Thread fechamento = new Thread(servidor::close, "fechamento-teste");
            fechamento.setDaemon(true);
            fechamento.start();
            fechamento.join(5000);
            check(!fechamento.isAlive(), "servidor fecha mesmo com cliente conectado e ocioso");
        } finally {
            cliente.close();
            servidor.close();
        }
        System.out.println("TCP: encerramento do servidor com cliente ocioso validado.");
    }

    private static void reconexao(Aplicacao app) throws Exception {
        CountDownLatch expirou = new CountDownLatch(1);
        List<String> eventos = Collections.synchronizedList(new ArrayList<>());
        try (ServidorTCP servidor = new ServidorTCP(0, app, 150, linha -> {
            eventos.add(linha);
            if (linha.contains("inatividade")) {
                expirou.countDown();
            }
        })) {
            servidor.iniciar();
            try (Comunicacao cliente = new Comunicacao("127.0.0.1", servidor.porta(), eventos::add)) {
                cliente.conectar();
                Ferramentas.esperar(cliente, pedido("register", null, "user", "reconectar", "email",
                        "reconectar@email.com", "password", "abc"), "201", Mensagens.CADASTRO);
                String token = texto(Ferramentas.esperar(cliente, pedido("login", null, "email",
                        "reconectar@email.com", "password", "abc"), "200", Mensagens.LOGIN), "token");
                check(expirou.await(5, TimeUnit.SECONDS), "servidor fechou socket por inatividade");
                Ferramentas.esperar(cliente, pedido("read_user", token), "200", Mensagens.CONSULTA);
                check(eventos.stream().anyMatch(linha -> linha.contains("reconectando")),
                        "cliente reconecta e reenvia");
                Ferramentas.esperar(cliente, pedido("logout", token), "200", Mensagens.LOGOUT);
            }
        }
        System.out.println("TCP: reconexao e logout depois de inatividade validados.");
    }

    private static void logSeguro(BancoDAO banco, Path pasta) throws Exception {
        Path logCliente = Files.createTempFile(pasta, "cliente-log-", ".txt");
        Path logServidor = Files.createTempFile(pasta, "servidor-log-", ".txt");
        ByteArrayOutputStream telaCliente = new ByteArrayOutputStream();
        ByteArrayOutputStream telaServidor = new ByteArrayOutputStream();
        String token;
        try (PrintStream outC = new PrintStream(telaCliente, true, StandardCharsets.UTF_8);
                PrintStream outS = new PrintStream(telaServidor, true, StandardCharsets.UTF_8);
                ServidorTCP servidor = new ServidorTCP(0, new Aplicacao(banco), 300_000,
                        new RegistroMensagens(logServidor, outS, "SERVIDOR"))) {
            servidor.iniciar();
            try (Comunicacao cliente = new Comunicacao("127.0.0.1", servidor.porta(),
                    new RegistroMensagens(logCliente, outC, "CLIENTE"))) {
                cliente.conectar();
                Ferramentas.esperar(cliente, pedido("register", null, "user", "logado", "email",
                        "logado@email.com", "password", "segredo123"), "201", Mensagens.CADASTRO);
                token = texto(Ferramentas.esperar(cliente, pedido("login", null, "email",
                        "logado@email.com", "password", "segredo123"), "200", Mensagens.LOGIN), "token");
                Ferramentas.esperar(cliente, pedido("logout", token), "200", Mensagens.LOGOUT);
            }
        }
        String arquivoCliente = Files.readString(logCliente);
        String arquivoServidor = Files.readString(logServidor);
        check(arquivoCliente.equals(telaCliente.toString(StandardCharsets.UTF_8)), "arquivo e console cliente");
        check(arquivoServidor.equals(telaServidor.toString(StandardCharsets.UTF_8)), "arquivo e console servidor");
        for (String log : List.of(arquivoCliente, arquivoServidor)) {
            check(log.contains("RECEBIDO") && log.contains("ENVIADO"), "log com as duas direcoes");
            check(!log.contains("segredo123") && !log.contains(token), "log sem senha e sem token completo");
            check(log.contains("[oculto]") && log.contains("login_response"), "senha oculta no log");
        }
        JsonObject mensagem = pedido("login", null, "email", "logado@email.com", "password", "segredo123");
        String filtrada = RegistroMensagens.mensagem(mensagem);
        check(!filtrada.contains("segredo123") && filtrada.contains("[oculto]"), "filtro de senha do log");
        JsonObject sala = pedido("read_room_response", token, "room_id", "1", "password", "segredo123");
        sala.add("resources", array("projetor", "tv"));
        sala.add("slots", array("2M1", "2M2"));
        JsonObject horario = new JsonObject();
        horario.addProperty("slot", "2M1");
        horario.addProperty("slot_status", "indisponivel");
        horario.addProperty("user", "logado");
        horario.addProperty("start_time", "07:30");
        horario.addProperty("end_time", "08:20");
        horario.addProperty("reservation_id", "1");
        JsonArray agenda = new JsonArray();
        agenda.add(horario);
        sala.add("agenda", agenda);
        JsonObject logSala = JsonUtil.lerObjeto(RegistroMensagens.mensagem(sala));
        check(sala.get("slots").equals(logSala.get("slots")), "log preserva horarios da sala");
        check(sala.get("resources").equals(logSala.get("resources")), "log preserva recursos da sala");
        check(agenda.equals(logSala.get("agenda")), "log preserva agenda, status, autor e horario da reserva");
        JsonObject listagem = pedido("list_rooms_response", null);
        JsonArray salas = new JsonArray();
        salas.add(sala);
        listagem.add("rooms", salas);
        String logLista = RegistroMensagens.mensagem(listagem);
        JsonObject salaListada = JsonUtil.lerObjeto(logLista).getAsJsonArray("rooms").get(0).getAsJsonObject();
        check(sala.get("slots").equals(salaListada.get("slots")), "log preserva slots dentro de rooms");
        check(sala.get("resources").equals(salaListada.get("resources")), "log preserva recursos dentro de rooms");
        check(!logLista.contains(token) && !logLista.contains("segredo123"), "log aninhado continua ocultando segredos");
        System.out.println("Logs: senhas e tokens protegidos e arquivo igual ao console.");
    }

    private static void enviar(Socket socket, String texto) throws Exception {
        socket.getOutputStream().write((texto + "\n").getBytes(StandardCharsets.UTF_8));
        socket.getOutputStream().flush();
    }
}
