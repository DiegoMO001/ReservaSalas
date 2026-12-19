package servidor.dao;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cliente.PainelGradeHorarios;
import comum.ErroProtocolo;
import comum.Horarios;
import comum.JsonUtil;
import comum.Mensagens;
import comum.Validacao;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import servidor.modelo.Sala;
import servidor.modelo.SenhaHash;
import servidor.modelo.Sessao;
import servidor.modelo.Usuario;

public final class TestesUsuarios {
    private static int verificacoes;
    private static final Instant INSTANTE = Instant.parse("2030-01-10T15:00:00Z");
    private static final LocalDateTime AGORA = LocalDateTime.of(2030, 1, 10, 12, 0);
    private static final String TOKEN = "a".repeat(64);

    private TestesUsuarios() {
    }

    public static void main(String[] args) throws Exception {
        validarProtocolo();
        validarGrade();
        validarGradeGui();
        validarSeguranca();
        Path pasta = Path.of(args.length == 0 ? "build/test-data" : args[0]).toAbsolutePath();
        Files.createDirectories(pasta);
        Path arquivo = Files.createTempFile(pasta, "usuarios-", ".db");
        BancoDAO banco = new BancoDAO("jdbc:sqlite:" + arquivo);
        banco.inicializar();
        validarBanco(banco);
        validarPersistencia(banco);
        validarConcorrencia(banco);
        validarMigracao(pasta);
        validarAdminInicialConflitante(pasta);
        System.out.println("Usuarios, salas e persistencia: " + verificacoes + " verificacoes aprovadas.");
    }

    private static void validarProtocolo() {
        for (String invalido : List.of("", "null", "[]", "true", "1", "{} {}", "{op:'login'}",
                "{\"op\":\"login\",}", "/* comentario */ {}", "{\"op\":\"login\"")) {
            erro(() -> JsonUtil.lerObjeto(invalido), "error", Mensagens.E400_requisicao);
        }
        erro(() -> Validacao.validar(JsonUtil.lerObjeto("{}")), "error", Mensagens.E400_requisicao);
        erro(() -> Validacao.validar(JsonUtil.lerObjeto("{\"op\":4}")), "error", Mensagens.E400_requisicao);
        erro(() -> Validacao.validar(JsonUtil.requisicao("LOGIN")), "error", Mensagens.E400_operacao);
        erro(() -> Validacao.validar(JsonUtil.requisicao("login_response")), "error", Mensagens.E400_operacao);

        check(Validacao.campo("email", "joao.silva@email.com", false), "email valido");
        for (String email : List.of("joao@empresa.com.br", "maria@alunos.utfpr.edu.br", "ana@meu-provedor.com.br",
                "joao_silva@alunos.utfpr.edu.br", "ana-silva@nivel2.meu-provedor.edu.br")) {
            check(Validacao.campo("email", email, false), "email v2.1: " + email);
        }
        for (String email : List.of("joao@email.c", "joao@@email.com", "joao@dominio_com.br",
                "@email.com", "joao@email..com")) {
            check(!Validacao.campo("email", email, false), "email invalido: " + email);
        }
        check(!Validacao.campo("email", "Joao@email.com", false), "email maiusculo");
        check(!Validacao.campo("email", "a".repeat(91) + "@email.com", false), "email com mais de 100");
        check(Validacao.campo("email", "a".repeat(90) + "@email.com", false), "email com 100 caracteres");
        check(!Validacao.campo("user", "joao1", false), "user numerico");
        check(!Validacao.campo("password", "a!", false), "senha com simbolo");
        check(Validacao.campo("password", "", true), "senha vazia em atualizacao");
        check(!Validacao.campo("password", "", false), "senha vazia em criacao");
        check(!Validacao.campo("user", "joao\n", false), "quebra de linha no campo");
        check(Validacao.campo("date", "2032-02-29", false), "29 de fevereiro bissexto");
        check(!Validacao.campo("date", "2030-02-29", false), "29 de fevereiro nao bissexto");
        check(!Validacao.campo("date", "2026-02-30", false), "dia inexistente");
        check(!Validacao.campo("date", "2026-13-01", false), "mes 13");
        check(!Validacao.campo("created_at", "2030-02-30 10:00:00", false), "created_at invalido");
        check(Validacao.campo("created_at", "2032-02-29 10:00:00", false), "created_at valido");

        for (String op : List.of("logout", "read_user", "admin_list_users", "delete_user")) {
            JsonObject correto = pedido(op);
            if (op.equals("delete_user")) {
                correto.addProperty("password", "abc");
            }
            valido(correto);
            JsonObject semToken = pedido(op);
            semToken.remove("token");
            erroValidacao(semToken, Mensagens.E400_token);
            semToken.add("token", null);
            erroValidacao(semToken, Mensagens.E400_token);
            semToken.addProperty("token", "X".repeat(64));
            erroValidacao(semToken, Mensagens.E400_token);
        }
        JsonObject semTokenUpdate = pedido("update_user", "user", "", "password", "");
        semTokenUpdate.remove("token");
        erroValidacao(semTokenUpdate, Mensagens.E400_dados);
        JsonObject semTokenSala = pedido("create_room", "name", "Sala", "capacity", "5", "location", "L");
        semTokenSala.remove("token");
        semTokenSala.add("resources", array());
        semTokenSala.add("slots", array("2M1"));
        erroValidacao(semTokenSala, Mensagens.E400_sala);
        JsonObject semTokenFiltros = pedido("list_rooms");
        semTokenFiltros.remove("token");
        erroValidacao(semTokenFiltros, Mensagens.E400_filtros);
        JsonObject semTokenReserva = pedido("create_reservation", "room_id", "1", "date", "2030-01-14",
                "start_time", "07:30", "end_time", "08:20", "topic", "T", "participants", "2");
        semTokenReserva.remove("token");
        erroValidacao(semTokenReserva, Mensagens.E400_reserva);

        JsonObject register = pedido("register", "user", "joao", "email", "joao@email.com", "password", "abc123");
        register.addProperty("role", "admin");
        valido(register);
        register.addProperty("password", 123);
        erroValidacao(register, Mensagens.E400_cadastro);
        valido(pedido("login", "email", "joao@email.com", "password", "abc"));

        JsonObject update = pedido("update_user", "user", "", "password", "");
        erroValidacao(update, Mensagens.E400_nada_para_atualizar);
        update.add("email", null);
        erroValidacao(update, Mensagens.E400_dados);
        update.remove("email");
        update.add("password", null);
        erroValidacao(update, Mensagens.E400_dados);
        erroValidacao(pedido("admin_update_user", "target_user", "maria", "user", "", "password", "", "role", ""),
                Mensagens.E400_nada_para_atualizar);
        valido(pedido("admin_read_user", "target_user", "maria"));
        valido(pedido("admin_delete_user", "target_user", "maria"));
        valido(pedido("delete_user", "password", "abc"));
        erroValidacao(pedido("delete_user", "password", "!"), Mensagens.E400_senha);

        JsonObject criarSala = pedido("create_room", "name", "Sala 1", "capacity", "10", "location", "Bloco");
        criarSala.add("resources", array());
        criarSala.add("slots", array("2M1", "2M2"));
        valido(criarSala);
        JsonObject salaSemSlots = pedido("create_room", "name", "Sala 2", "capacity", "10", "location", "Bloco");
        salaSemSlots.add("resources", array());
        erroValidacao(salaSemSlots, Mensagens.E400_sala);
        JsonObject salaSlotsRepetidos = pedido("create_room", "name", "Sala 3", "capacity", "10",
                "location", "Bloco");
        salaSlotsRepetidos.add("resources", array());
        salaSlotsRepetidos.add("slots", array("2M1", "2M1"));
        erroValidacao(salaSlotsRepetidos, Mensagens.E400_sala);
        JsonObject salaRecursoZero = pedido("create_room", "name", "Sala 4", "capacity", "10",
                "location", "Bloco");
        salaRecursoZero.add("resources", array("0"));
        salaRecursoZero.add("slots", array("2M1"));
        erroValidacao(salaRecursoZero, Mensagens.E400_sala);
        JsonObject salaVazia = pedido("update_room", "room_id", "1", "name", "", "capacity", "",
                "location", "", "room_status", "");
        salaVazia.add("resources", array());
        salaVazia.add("slots", array());
        erroValidacao(salaVazia, Mensagens.E400_nada_para_atualizar);
        JsonObject salaSoRecursos = pedido("update_room", "room_id", "1", "name", "", "capacity", "",
                "location", "", "room_status", "");
        salaSoRecursos.add("resources", array("0"));
        valido(salaSoRecursos);
        JsonObject salaSoSlots = pedido("update_room", "room_id", "1", "name", "", "capacity", "",
                "location", "", "room_status", "");
        salaSoSlots.add("slots", array("2M1"));
        valido(salaSoSlots);

        JsonObject reserva = pedido("create_reservation", "room_id", "1", "date", "2030-01-14",
                "start_time", "07:30", "end_time", "08:20", "topic", "T", "participants", "2");
        valido(reserva);
        JsonObject horarioInvalido = pedido("create_reservation", "room_id", "1", "date", "2030-01-14",
                "start_time", "07:35", "end_time", "08:20", "topic", "T", "participants", "2");
        erroValidacao(horarioInvalido, Mensagens.E400_reserva);
        JsonObject fimInvalido = pedido("create_reservation", "room_id", "1", "date", "2030-01-14",
                "start_time", "07:30", "end_time", "08:25", "topic", "T", "participants", "2");
        erroValidacao(fimInvalido, Mensagens.E400_reserva);
        JsonObject invertido = pedido("create_reservation", "room_id", "1", "date", "2030-01-14",
                "start_time", "09:10", "end_time", "08:20", "topic", "T", "participants", "2");
        erroValidacao(invertido, Mensagens.E400_reserva);
        JsonObject passado = pedido("create_reservation", "room_id", "1", "date", "2020-01-14",
                "start_time", "07:30", "end_time", "08:20", "topic", "T", "participants", "2");
        erroValidacao(passado, Mensagens.E400_reserva);

        JsonObject updateReserva = pedido("update_reservation", "reservation_id", "1",
                "start_time", "", "end_time", "", "topic", "", "participants", "");
        erroValidacao(updateReserva, Mensagens.E400_nada_para_atualizar);
        JsonObject updateComSala = pedido("update_reservation", "reservation_id", "1",
                "start_time", "", "end_time", "", "topic", "X", "participants", "", "room_id", "1");
        valido(updateComSala);
        JsonObject updateComData = pedido("update_reservation", "reservation_id", "1",
                "start_time", "", "end_time", "", "topic", "X", "participants", "", "date", "2030-01-14");
        valido(updateComData);
        JsonObject updateHorario = pedido("update_reservation", "reservation_id", "1",
                "start_time", "07:35", "end_time", "", "topic", "", "participants", "");
        erroValidacao(updateHorario, Mensagens.E400_reserva);

        JsonObject trioParcial = pedido("list_rooms", "date", "2030-01-14");
        erroValidacao(trioParcial, Mensagens.E400_filtros);
        JsonObject trioInvertido = pedido("list_rooms", "date", "2030-01-14",
                "start_time", "09:10", "end_time", "08:20");
        erroValidacao(trioInvertido, Mensagens.E400_filtros);
        JsonObject filtroVazio = pedido("list_reservations", "date", "");
        erroValidacao(filtroVazio, Mensagens.E400_filtros);
        JsonObject dataVazia = pedido("read_room", "room_id", "1", "date", "");
        erroValidacao(dataVazia, Mensagens.E400_dados);
        JsonObject consultaInvertida = pedido("check_availability", "room_id", "1", "date", "2030-01-14",
                "start_time", "09:10", "end_time", "08:20");
        erroValidacao(consultaInvertida, Mensagens.E400_dados);

        JsonObject desconhecido = pedido("read_user");
        desconhecido.add("ignorado", new JsonArray());
        valido(desconhecido);
        String resposta = JsonUtil.escrever(JsonUtil.resposta("read_user", "200", Mensagens.CONSULTA));
        check(resposta.startsWith("{\"op\":\"read_user_response\""), "op primeiro");
        check(!resposta.contains("\n") && !resposta.contains("\r"), "JSON compacto");
        check(JsonUtil.ehString(JsonUtil.lerObjeto(resposta).get("status")), "status string");
    }

    private static void validarGrade() {
        check(Horarios.INICIOS.size() == 17 && Horarios.FINS.size() == 17, "17 inicios e 17 fins");
        check(Horarios.inicioValido("07:30") && Horarios.inicioValido("22:10"), "inicios validos");
        check(!Horarios.inicioValido("10:00") && !Horarios.inicioValido("07:31"), "inicio invalido");
        check(Horarios.fimValido("10:00") && Horarios.fimValido("23:00"), "fins validos");
        check(Horarios.fimValido("08:20"), "08:20 e inicio e fim");
        check(Horarios.periodosEntre("09:10", "11:10").equals(List.of("M3", "M4")), "intervalo com gap");
        check(Horarios.periodosEntre("09:10", "10:00").equals(List.of("M3")), "uma aula");
        check(Horarios.periodosEntre("13:00", "14:40").equals(List.of("T1", "T2")), "T1 e T2");
        check(Horarios.periodosEntre("10:00", "11:10").isEmpty(), "10:00 nao e inicio");
        check(Horarios.dia(LocalDate.parse("2030-01-14")) == 2, "segunda = 2");
        check(Horarios.dia(LocalDate.parse("2030-01-19")) == 7, "sabado = 7");
        check(Horarios.dia(LocalDate.parse("2030-01-20")) == 1, "domingo = 1");
        check(Horarios.funciona(List.of("2M1", "2M2"), LocalDate.parse("2030-01-14"), "07:30", "09:10"),
                "funciona segunda de manha");
        check(!Horarios.funciona(List.of("2M1"), LocalDate.parse("2030-01-14"), "07:30", "09:10"),
                "fora do funcionamento");
        check(!Horarios.funciona(List.of("2M1", "2M2"), LocalDate.parse("2030-01-20"), "07:30", "09:10"),
                "domingo nunca funciona");
        check(Horarios.doDia(List.of("2M2", "2M1"), 2).equals(List.of("2M1", "2M2")), "ordem da tabela");
    }

    private static void validarGradeGui() {
        cliente.PainelGradeHorarios grade = new PainelGradeHorarios();
        grade.selecionar(List.of("2M1", "4T3", "7N5"));
        check(grade.selecionados().equals(List.of("2M1", "4T3", "7N5")),
                "grade Swing marca e le os horarios escolhidos");
        grade.limpar();
        check(grade.selecionados().isEmpty(), "grade Swing limpa os horarios");
        grade.selecionar(List.of("1M1", "2M7", "texto"));
        check(grade.selecionados().isEmpty(), "grade Swing ignora codigos invalidos");
    }

    private static void validarSeguranca() {
        SenhaHash primeira = SenhaHash.criar("abc123");
        SenhaHash segunda = SenhaHash.criar("abc123");
        check(primeira.confere("abc123") && !primeira.confere("abc124"), "verificar hash");
        check(!primeira.hash().equals(segunda.hash()) && !primeira.salt().equals(segunda.salt()), "salt aleatorio");
        check(primeira.hash().matches("[a-f0-9]{64}") && primeira.salt().matches("[a-f0-9]{64}"),
                "hash e salt em hexadecimal");
        check(!primeira.toString().contains(primeira.hash()), "hash protegido em toString");
        String token = SenhaHash.novoToken();
        check(Validacao.campo("token", token, false), "token seguro no formato correto");
        check(!token.equals(SenhaHash.novoToken()), "tokens distintos");
    }

    private static void validarBanco(BancoDAO banco) throws Exception {
        try (Connection conexao = banco.abrir(); Statement comando = conexao.createStatement()) {
            try (ResultSet resultado = comando.executeQuery(
                    "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name")) {
                List<String> tabelas = new ArrayList<>();
                while (resultado.next()) {
                    tabelas.add(resultado.getString(1));
                }
                check(tabelas.equals(List.of("reservations", "rooms", "sessions", "users")),
                        "banco novo contem usuarios, salas, reservas e sessoes");
            }
            for (String[] pragma : new String[][]{{"foreign_keys", "1"}, {"busy_timeout", "5000"},
                    {"journal_mode", "wal"}}) {
                try (ResultSet resultado = comando.executeQuery("PRAGMA " + pragma[0])) {
                    check(resultado.next() && resultado.getString(1).equals(pragma[1]),
                            "PRAGMA " + pragma[0]);
                }
            }
            try (ResultSet resultado = comando.executeQuery("PRAGMA table_info(rooms)")) {
                boolean slots = false;
                while (resultado.next()) {
                    slots |= "slots".equals(resultado.getString("name"));
                }
                check(slots, "tabela rooms tem a coluna slots");
            }
        }
        UserDAO usuarios = new UserDAO(banco);
        Usuario admin = usuarios.buscarPorUser("admin").orElseThrow();
        check(admin.admin() && admin.senha().confere("admin"), "admin inicial");
        check(admin.email().equals("admin@admin.com"), "email admin");
        check(banco.inicializar().isEmpty(), "inicializacao idempotente sem aviso");
        check(usuarios.listar().size() == 1, "inicializacao idempotente");
        usuarios.atualizar(admin.id(), "administrador", admin.senha(), "admin");
        banco.inicializar();
        check(usuarios.listar().size() == 1 && usuarios.buscarPorUser("admin").isEmpty(),
                "admin renomeado preservado");

        RoomDAO salas = new RoomDAO(banco);
        long id = salas.criar("Sala Teste", 10, "Bloco A", List.of("projetor"),
                List.of("2M1", "2M2"));
        Sala sala = salas.buscarPorId(id).orElseThrow();
        check(sala.slots().equals(List.of("2M1", "2M2")) && sala.resources().equals(List.of("projetor")),
                "sala salva slots e recursos");
        check(JsonUtil.escrever(sala.publico()).contains("\"slots\""), "publico devolve slots");
    }

    private static void validarPersistencia(BancoDAO banco) throws Exception {
        UserDAO usuarios = new UserDAO(banco);
        SessionDAO sessoes = new SessionDAO(banco);
        ReservationDAO reservas = new ReservationDAO(banco);
        RoomDAO salas = new RoomDAO(banco);
        long joao = usuarios.cadastrar("joao", "joao@email.com", SenhaHash.criar("abc"), AGORA);
        long maria = usuarios.cadastrar("maria", "maria@email.com", SenhaHash.criar("abc"), AGORA);
        Usuario usuario = usuarios.buscarPorId(joao).orElseThrow();
        check(!usuario.admin(), "cadastro nasce user");
        somenteStrings(usuario.publico(true));
        check(!JsonUtil.escrever(usuario.publico(true)).contains("password"), "sem senha em resposta");
        check(!usuario.publico(true).has("salt"), "sem salt em resposta");
        falhaUnica(() -> usuarios.cadastrar("joao", "outro@email.com", SenhaHash.criar("abc"), AGORA));
        falhaUnica(() -> usuarios.cadastrar("outro", "joao@email.com", SenhaHash.criar("abc"), AGORA));

        Sessao sessao = sessoes.criarSeLivre(joao, INSTANTE).orElseThrow();
        check(sessoes.criarSeLivre(joao, INSTANTE.plusSeconds(1)).isEmpty(), "sessao unica");
        check(sessoes.autenticarERenovar(sessao.token(), INSTANTE.plusSeconds(1799)).isPresent(),
                "renovacao antes de expirar");
        check(sessoes.autenticarERenovar(sessao.token(), INSTANTE.plusSeconds(1800)).isPresent(),
                "renovacao estende validade");
        usuarios.atualizar(joao, "joaonovo", usuario.senha(), "admin");
        Usuario atual = sessoes.autenticarERenovar(sessao.token(), INSTANTE.plusSeconds(1801)).orElseThrow();
        check(atual.admin() && atual.user().equals("joaonovo"), "role e user atuais sem perder sessao");
        check(usuarios.contarAdmins() == 2, "contagem admins");
        check(sessoes.tokenAtivoDoUsuario(joao, INSTANTE.plusSeconds(1801)).isPresent(), "token ativo por usuario");
        check(sessoes.autenticarERenovar(sessao.token(), INSTANTE.plusSeconds(3602)).isEmpty(),
                "expira exatamente em 30 minutos");
        check(sessoes.buscar(sessao.token()).orElseThrow().invalidated(), "expiracao invalida token");
        Sessao nova = sessoes.criarSeLivre(joao, INSTANTE.plusSeconds(3603)).orElseThrow();
        check(!nova.token().equals(sessao.token()), "token expirado nao reutilizado");
        check(sessoes.invalidar(nova.token()) && !sessoes.invalidar(nova.token()), "logout nao repetivel");
        check(sessoes.autenticarERenovar(nova.token(), INSTANTE.plusSeconds(3604)).isEmpty(), "logout persiste");

        Sessao excluir = sessoes.criarSeLivre(maria, INSTANTE).orElseThrow();
        long sala = salas.criar("Sala Remocao", 8, "Bloco", List.of(), List.of("2M1", "2M2"));
        long reserva = reservas.criar(sala, maria, LocalDate.parse("2030-01-14"), LocalTime.parse("07:30"),
                LocalTime.parse("08:20"), "Reuniao", 4, AGORA);
        usuarios.remover(maria);
        check(sessoes.buscar(excluir.token()).isEmpty(), "sessao apagada apos exclusao");
        check(sessoes.autenticarERenovar(excluir.token(), INSTANTE).isEmpty(), "excluido nao autentica");
        check(reservas.buscarPorId(reserva).isEmpty(), "reservas apagadas com a conta");
        long recriado = usuarios.cadastrar("maria", "maria@email.com", SenhaHash.criar("nova"), AGORA);
        check(recriado != maria && usuarios.buscarPorId(recriado).isPresent(),
                "nome e email livres com nova identidade");

        Sessao expiradaSemUso = sessoes.criarSeLivre(joao, INSTANTE.plusSeconds(5000)).orElseThrow();
        Sessao aposExpirar = sessoes.criarSeLivre(joao, INSTANTE.plusSeconds(6800)).orElseThrow();
        check(sessoes.buscar(expiradaSemUso.token()).orElseThrow().invalidated(),
                "login expira sessao anterior sem consulta");
        check(sessoes.invalidarDoUsuario(joao) == 1
                && sessoes.buscar(aposExpirar.token()).orElseThrow().invalidated(),
                "invalidar sessoes por usuario");
        check(!aposExpirar.toString().contains(aposExpirar.token()), "log oculta token completo");

        check(reservas.maiorParticipacaoAtiva(sala, LocalDateTime.parse("2030-01-10T12:00:00")) == 0,
                "reserva removida nao conta como ativa");
    }

    private static void validarConcorrencia(BancoDAO banco) throws Exception {
        UserDAO usuarios = new UserDAO(banco);
        SessionDAO sessoes = new SessionDAO(banco);
        long id = usuarios.cadastrar("concorrente", "concorrente@email.com", SenhaHash.criar("abc"), AGORA);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch inicio = new CountDownLatch(1);
            List<Future<Boolean>> resultados = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                resultados.add(pool.submit(() -> {
                    inicio.await();
                    return sessoes.criarSeLivre(id, INSTANTE).isPresent();
                }));
            }
            inicio.countDown();
            int criadas = 0;
            for (Future<Boolean> resultado : resultados) {
                criadas += resultado.get(15, TimeUnit.SECONDS) ? 1 : 0;
            }
            check(criadas == 1, "8 logins simultaneos criam apenas 1 sessao");
            CountDownLatch cadastro = new CountDownLatch(1);
            resultados.clear();
            for (int i = 0; i < 8; i++) {
                resultados.add(pool.submit(() -> {
                    cadastro.await();
                    try {
                        usuarios.cadastrar("duplicado", "duplicado@email.com", SenhaHash.criar("abc"), AGORA);
                        return true;
                    } catch (SQLException ex) {
                        if (!BancoDAO.violacaoUnicidade(ex)) {
                            throw ex;
                        }
                        return false;
                    }
                }));
            }
            cadastro.countDown();
            int cadastrados = 0;
            for (Future<Boolean> resultado : resultados) {
                cadastrados += resultado.get(15, TimeUnit.SECONDS) ? 1 : 0;
            }
            check(cadastrados == 1, "8 cadastros simultaneos respeitam unicidade");
        } finally {
            pool.shutdownNow();
            check(pool.awaitTermination(10, TimeUnit.SECONDS), "threads encerradas");
        }
    }

    private static void validarMigracao(Path pasta) throws Exception {
        Path arquivo = Files.createTempFile(pasta, "antigo-", ".db");
        String url = "jdbc:sqlite:" + arquivo.toAbsolutePath();
        try (Connection conexao = DriverManager.getConnection(url); Statement comando = conexao.createStatement()) {
            comando.executeUpdate("""
                    CREATE TABLE users (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        user TEXT NOT NULL COLLATE NOCASE UNIQUE,
                        email TEXT NOT NULL COLLATE NOCASE UNIQUE,
                        password_hash TEXT NOT NULL,
                        salt TEXT NOT NULL,
                        role TEXT NOT NULL,
                        created_at TEXT NOT NULL)
                    """);
            comando.executeUpdate("""
                    CREATE TABLE rooms (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        name TEXT NOT NULL COLLATE NOCASE UNIQUE,
                        capacity INTEGER NOT NULL,
                        location TEXT NOT NULL,
                        resources TEXT NOT NULL,
                        room_status TEXT NOT NULL)
                    """);
            comando.executeUpdate("""
                    CREATE TABLE reservations (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        room_id INTEGER NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
                        user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                        date TEXT NOT NULL,
                        start_time TEXT NOT NULL,
                        end_time TEXT NOT NULL,
                        topic TEXT NOT NULL,
                        participants INTEGER NOT NULL,
                        created_at TEXT NOT NULL)
                    """);
            comando.executeUpdate("""
                    CREATE TABLE sessions (
                        token TEXT PRIMARY KEY NOT NULL,
                        user_id INTEGER,
                        last_used INTEGER NOT NULL,
                        invalidated INTEGER NOT NULL DEFAULT 0)
                    """);
            comando.executeUpdate("""
                    INSERT INTO users(user, email, password_hash, salt, role, created_at)
                    VALUES ('legado', 'legado@email.com', '""" + "h".repeat(64) + "', '"
                    + "s".repeat(64) + "', 'user', '2030-01-01 10:00:00')");
            comando.executeUpdate("""
                    INSERT INTO rooms(name, capacity, location, resources, room_status)
                    VALUES ('Sala Antiga', 10, 'Bloco', '[]', 'active')
                    """);
            comando.executeUpdate("INSERT INTO sessions VALUES ('" + "f".repeat(64) + "', NULL, 0, 1)");
        }
        BancoDAO banco = new BancoDAO(url);
        Optional<String> aviso = banco.inicializar();
        check(aviso.isPresent() && aviso.get().contains("admin"), "migracao cria admin inicial");
        try (Connection conexao = banco.abrir(); Statement comando = conexao.createStatement();
                ResultSet resultado = comando.executeQuery("PRAGMA table_info(rooms)")) {
            boolean slots = false;
            while (resultado.next()) {
                slots |= "slots".equals(resultado.getString("name"));
            }
            check(slots, "migracao adiciona coluna slots");
        }
        Sala antiga = new RoomDAO(banco).buscarPorId(1).orElseThrow();
        check(antiga.slots().isEmpty(), "sala antiga ganha slots vazios");
        check(new SessionDAO(banco).buscar("f".repeat(64)).isEmpty(), "migracao limpa sessoes orfas");
    }

    private static void validarAdminInicialConflitante(Path pasta) throws Exception {
        Path arquivo = Files.createTempFile(pasta, "conflito-", ".db");
        String url = "jdbc:sqlite:" + arquivo.toAbsolutePath();
        try (Connection conexao = DriverManager.getConnection(url); Statement comando = conexao.createStatement()) {
            comando.executeUpdate("""
                    CREATE TABLE users (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        user TEXT NOT NULL COLLATE NOCASE UNIQUE,
                        email TEXT NOT NULL COLLATE NOCASE UNIQUE,
                        password_hash TEXT NOT NULL,
                        salt TEXT NOT NULL,
                        role TEXT NOT NULL,
                        created_at TEXT NOT NULL)
                    """);
            comando.executeUpdate("""
                    INSERT INTO users(user, email, password_hash, salt, role, created_at)
                    VALUES ('admin', 'admin@admin.com', '""" + "h".repeat(64) + "', '"
                    + "s".repeat(64) + "', 'user', '2030-01-01 10:00:00')");
        }
        BancoDAO banco = new BancoDAO(url);
        Optional<String> aviso = banco.inicializar();
        check(aviso.isPresent() && aviso.get().contains("nao criado"),
                "admin inicial conflitante gera aviso e nao promove");
        UserDAO usuarios = new UserDAO(banco);
        check(usuarios.contarAdmins() == 0, "conta admin antiga nao e promovida");
        check(usuarios.buscarPorUser("admin").orElseThrow().role().equals("user"), "role preservado");
    }

    private static JsonObject pedido(String op, String... campos) {
        JsonObject objeto = JsonUtil.requisicao(op);
        if (!op.equals("register") && !op.equals("login")) {
            objeto.addProperty("token", TOKEN);
        }
        for (int i = 0; i < campos.length; i += 2) {
            objeto.addProperty(campos[i], campos[i + 1]);
        }
        return objeto;
    }

    private static JsonArray array(String... valores) {
        JsonArray array = new JsonArray();
        for (String valor : valores) {
            array.add(valor);
        }
        return array;
    }

    private static void valido(JsonObject pedido) {
        check(Validacao.validar(pedido).equals(JsonUtil.texto(pedido, "op")), "pedido valido");
    }

    private static void erroValidacao(JsonObject pedido, String mensagem) {
        erro(() -> Validacao.validar(pedido), JsonUtil.texto(pedido, "op") + "_response", mensagem);
    }

    private static void erro(Runnable acao, String op, String mensagem) {
        try {
            acao.run();
            throw new AssertionError("Erro esperado: " + mensagem);
        } catch (ErroProtocolo ex) {
            check(JsonUtil.texto(ex.resposta(), "op").equals(op)
                    && JsonUtil.texto(ex.resposta(), "status").equals("400")
                    && ex.getMessage().equals(mensagem), "precedencia e mensagem de erro");
        }
    }

    private static void somenteStrings(JsonElement elemento) {
        if (elemento.isJsonObject()) {
            elemento.getAsJsonObject().entrySet().forEach(entrada -> somenteStrings(entrada.getValue()));
        } else if (elemento.isJsonArray()) {
            elemento.getAsJsonArray().forEach(TestesUsuarios::somenteStrings);
        } else {
            check(JsonUtil.ehString(elemento), "valor do protocolo deve ser string");
        }
    }

    private static void falhaUnica(AcaoSQL acao) throws Exception {
        try {
            acao.executar();
            throw new AssertionError("Violacao de unicidade esperada");
        } catch (SQLException ex) {
            check(BancoDAO.violacaoUnicidade(ex), "constraint UNIQUE");
        }
    }

    private static void check(boolean condicao, String mensagem) {
        if (!condicao) {
            throw new AssertionError(mensagem);
        }
        verificacoes++;
    }

    @FunctionalInterface
    private interface AcaoSQL {
        void executar() throws SQLException;
    }
}
