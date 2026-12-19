package cliente;

import com.google.gson.JsonObject;
import comum.Datas;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import servidor.ServidorTCP;
import servidor.dao.BancoDAO;
import servidor.services.Aplicacao;

import static servidor.Ferramentas.array;
import static servidor.Ferramentas.check;
import static servidor.Ferramentas.pedido;
import static servidor.Ferramentas.texto;

public final class TestesInterface {
    private static ClienteGUI gui;
    private static PainelSalas painel;
    private static Aplicacao app;
    private static String token;

    public static void main(String[] args) throws Exception {
        Path pasta = Path.of(args.length == 0 ? "build/test-data" : args[0]);
        Files.createDirectories(pasta);
        BancoDAO banco = new BancoDAO("jdbc:sqlite:" + Files.createTempFile(pasta, "interface-", ".db"));
        banco.inicializar();
        app = new Aplicacao(banco, Clock.fixed(Instant.parse("2030-01-10T15:00:00Z"), Datas.FUSO));
        token = texto(resposta(pedido("login", null, "email", "admin@admin.com", "password", "admin"), "200"), "token");
        String manha = criarSala("Sala Manha", "20", "2M1", "2M2", "2M3", "2M4");
        String noite = criarSala("Sala Noite", "10", "2N1", "2N2", "2N3");
        try (ServidorTCP servidor = new ServidorTCP(0, app, 300_000, linha -> { })) {
            servidor.iniciar();
            edt(() -> {
                gui = new ClienteGUI("127.0.0.1", servidor.porta());
                gui.entrar(token, "admin");
                painel = gui.painelSalas();
                return null;
            });
            try {
                if (args.length > 1 && args[1].equals("recursos")) {
                    recursos(manha);
                    melhorias(manha, noite);
                } else {
                    filtros(manha, noite);
                    recursos(manha);
                    melhorias(manha, noite);
                }
                entrega3(manha, noite, pasta);
            } finally {
                edt(() -> {
                    for (java.awt.Window janela : gui.getOwnedWindows()) {
                        janela.dispose();
                    }
                    gui.dispose();
                    campo(gui, "comunicacao", Comunicacao.class).close();
                    return null;
                });
            }
        }
        System.out.println("Interface Swing: " + servidor.Ferramentas.verificacoes + " verificacoes aprovadas.");
    }

    private static void filtros(String manha, String noite) throws Exception {
        buscar("2030-01-14", "18:40", "21:10", "");
        edt(() -> {
            JTable tabela = campo(painel, "tabela", JTable.class);
            check(tabela.getRowCount() == 1, "Busca N1-N3 deve ocultar sala que funciona apenas em M1-M4");
            tabela.setRowSelectionInterval(0, 0);
            check(texto(painel.selecionada(), "room_id").equals(noite), "Selecao deve usar a sala visivel apos filtrar");
            check(gui.salas().size() == 2, "Ocultar indisponiveis nao deve remover salas do cache de reservas");
            JCheckBox mostrar = campo(painel, "mostrarIndisponiveis", JCheckBox.class);
            mostrar.doClick();
            check(tabela.getRowCount() == 2, "Opcao deve mostrar tambem as indisponiveis");
            tabela.getRowSorter().toggleSortOrder(1);
            tabela.getRowSorter().toggleSortOrder(1);
            tabela.setRowSelectionInterval(0, 0);
            check(texto(painel.selecionada(), "room_id").equals(tabela.getValueAt(0, 0)),
                    "Ordenacao e filtro devem preservar a sala selecionada");
            mostrar.doClick();
            return null;
        });
        buscar("2030-01-14", "07:30", "11:10", "");
        conferirSalaUnica(manha, "Busca M1-M4 deve mostrar a sala da manha, inclusive atravessando o intervalo");
        buscar("2030-01-14", "07:30", "12:00", "");
        conferirQuantidade(0, "M5 nao cadastrado deve impedir disponibilidade parcial");
        buscar("2030-01-15", "07:30", "11:10", "");
        conferirQuantidade(0, "Horarios de segunda nao valem na terca");
        buscar("2030-01-13", "07:30", "11:10", "");
        conferirQuantidade(0, "Domingo nao deve oferecer salas");
        buscar("2030-01-14", "18:40", "21:10", "15");
        conferirQuantidade(0, "Capacidade minima deve combinar com disponibilidade");
        buscar("", "", "", "15");
        conferirSalaUnica(manha, "Somente capacidade deve listar sem exigir available");

        JsonObject atualizar = pedido("update_room", token, "room_id", manha, "name", "", "capacity", "",
                "location", "", "room_status", "inactive");
        resposta(atualizar, "200");
        buscar("2030-01-14", "07:30", "11:10", "");
        conferirQuantidade(0, "Sala inativa deve ficar oculta na busca por disponibilidade");
        atualizar.addProperty("room_status", "active");
        resposta(atualizar, "200");
        String reserva = texto(resposta(pedido("create_reservation", token, "room_id", manha,
                "date", "2030-01-14", "start_time", "07:30", "end_time", "08:20",
                "topic", "Reuniao", "participants", "4"), "201"), "reservation_id");
        buscar("2030-01-14", "07:30", "11:10", "");
        conferirQuantidade(0, "Reserva sobreposta deve ocultar a sala");
        buscar("2030-01-14", "08:20", "11:10", "");
        conferirSalaUnica(manha, "Reserva que termina no inicio da consulta nao deve bloquear");
        resposta(pedido("delete_reservation", token, "reservation_id", reserva), "200");
        buscar("2030-01-14", "07:30", "11:10", "");
        conferirSalaUnica(manha, "Cancelar reserva deve restaurar a disponibilidade");
        buscar("", "", "", "");
        conferirQuantidade(2, "Limpar os filtros deve voltar a mostrar todas as salas");
    }

    private static void recursos(String salaId) throws Exception {
        JsonObject sala = resposta(pedido("read_room", token, "room_id", salaId), "200");
        DialogoSala dialogo = edt(() -> new DialogoSala(gui, sala));
        edt(() -> {
            check(campo(dialogo, "recursos", JTextField.class).getText().equals("projetor, tv"),
                    "Edicao deve preencher os recursos existentes");
            campo(dialogo, "nome", JTextField.class).setText("Sala Manha Editada");
            campo(dialogo, "salvar", JButton.class).doClick();
            return null;
        });
        aguardar(() -> !dialogo.isDisplayable(), "Salvar edicao da sala");
        JsonObject editada = resposta(pedido("read_room", token, "room_id", salaId), "200");
        check(editada.getAsJsonArray("resources").equals(array("projetor", "tv")),
                "Editar somente nome deve preservar recursos no SQLite");
        DialogoSala manter = edt(() -> new DialogoSala(gui, editada));
        edt(() -> {
            campo(manter, "recursos", JTextField.class).setText("");
            campo(manter, "grade", PainelGradeHorarios.class).limpar();
            campo(manter, "salvar", JButton.class).doClick();
            return null;
        });
        aguardar(() -> !manter.isDisplayable(), "Manter listas vazias na edição");
        JsonObject mantida = resposta(pedido("read_room", token, "room_id", salaId), "200");
        check(mantida.getAsJsonArray("resources").equals(editada.getAsJsonArray("resources")),
                "resources [] na edição deve manter os recursos, conforme o protocolo");
        check(mantida.getAsJsonArray("slots").equals(editada.getAsJsonArray("slots")),
                "slots [] na edição deve manter horários, conforme o protocolo");
        DialogoSala apagar = edt(() -> new DialogoSala(gui, editada));
        edt(() -> {
            campo(apagar, "removerRecursos", JCheckBox.class).doClick();
            check(!campo(apagar, "recursos", JTextField.class).isEnabled(), "Remoção explícita desativa o texto de recursos");
            campo(apagar, "salvar", JButton.class).doClick();
            return null;
        });
        aguardar(() -> !apagar.isDisplayable(), "Apagar recursos explicitamente");
        check(resposta(pedido("read_room", token, "room_id", salaId), "200")
                .getAsJsonArray("resources").isEmpty(), "Limpeza explicita deve enviar o sentinela e apagar recursos");
    }

    private static void melhorias(String manha, String noite) throws Exception {
        buscar("2030-01-14", "18:40", "21:10", "");
        JsonObject sala = resposta(pedido("read_room", token, "room_id", noite), "200");
        DialogoReserva reserva = edt(() -> {
            JTable tabela = campo(painel, "tabela", JTable.class);
            tabela.setRowSelectionInterval(0, 0);
            check(campo(painel, "reservar", JButton.class).isEnabled(), "Resultado atual disponível permite reservar");
            PainelSalas.Consulta contexto = painel.contextoReserva();
            check(contexto.data().equals("2030-01-14") && contexto.inicio().equals("18:40")
                    && contexto.fim().equals("21:10"), "Contexto da busca deve preservar data e intervalo");
            var construtor = DialogoReserva.class.getDeclaredConstructor(ClienteGUI.class, JsonObject.class,
                    JsonObject.class, String.class, String.class, String.class);
            construtor.setAccessible(true);
            DialogoReserva dialogo = construtor.newInstance(gui, sala, null, contexto.data(), contexto.inicio(), contexto.fim());
            check(campo(dialogo, "data", JTextField.class).getText().equals("2030-01-14"), "Reserva deve iniciar na data pesquisada");
            check(campo(dialogo, "inicio", JComboBox.class).getSelectedItem().equals("18:40")
                    && campo(dialogo, "fim", JComboBox.class).getSelectedItem().equals("21:10"),
                    "Reserva deve iniciar no intervalo pesquisado");
            campo(painel, "data", JTextField.class).setText("2030-01-15");
            check(!campo(painel, "reservar", JButton.class).isEnabled(), "Editar filtro invalida ação de reserva");
            check(painel.contextoReserva().data().equals("2030-01-14"), "Editar campo não altera contexto confirmado");
            campo(dialogo, "assunto", JTextField.class).setText("Teste interface");
            campo(dialogo, "participantes", JTextField.class).setText("3");
            campo(dialogo, "salvar", JButton.class).doClick();
            return dialogo;
        });
        aguardar(() -> !reserva.isDisplayable(), "Criar reserva com contexto da busca");
        JsonObject lista = resposta(pedido("list_reservations", token, "scope", "mine",
                "date", "2030-01-14", "room_id", noite), "200");
        check(lista.getAsJsonArray("reservations").size() == 1, "Reserva deve ser persistida na sala e data pesquisadas");
        JsonObject criada = lista.getAsJsonArray("reservations").get(0).getAsJsonObject();
        check(texto(criada, "start_time").equals("18:40") && texto(criada, "end_time").equals("21:10"),
                "Valores enviados continuam sendo os horários HH:mm, sem rótulos de apresentação");
        DialogoAgenda agenda = edt(() -> new DialogoAgenda(gui, sala, "2030-01-14"));
        aguardar(() -> campo(agenda, "dataConsultada", String.class) != null, "Consulta da agenda");
        edt(() -> {
            JTable tabela = campo(agenda, "tabela", JTable.class);
            tabela.setRowSelectionInterval(0, 0);
            check(!campo(agenda, "reservar", JButton.class).isEnabled(), "Horário ocupado não permite iniciar reserva");
            campo(agenda, "data", JTextField.class).setText("2030-01-21");
            check(tabela.getRowCount() == 0 && !campo(agenda, "reservar", JButton.class).isEnabled(),
                    "Mudar a data limpa a agenda e desativa reserva");
            campo(agenda, "consultar", JButton.class).doClick();
            return null;
        });
        aguardar(() -> "2030-01-21".equals(campo(agenda, "dataConsultada", String.class)), "Nova data da agenda");
        edt(() -> {
            campo(agenda, "tabela", JTable.class).setRowSelectionInterval(0, 0);
            check(campo(agenda, "reservar", JButton.class).isEnabled(), "Horário livre da nova data permite reservar");
            campo(agenda, "data", JTextField.class).setText("2030-01-22");
            campo(agenda, "consultar", JButton.class).doClick();
            campo(agenda, "data", JTextField.class).setText("2030-01-23");
            return null;
        });
        java.util.concurrent.atomic.AtomicBoolean barreira = new java.util.concurrent.atomic.AtomicBoolean();
        edt(() -> { gui.executar(gui.pedido("read_user"), r -> barreira.set(true), e -> barreira.set(true)); return null; });
        aguardar(barreira::get, "Conclusão das consultas pendentes");
        edt(() -> {
            check(campo(agenda, "dataConsultada", String.class) == null
                    && !campo(agenda, "reservar", JButton.class).isEnabled(), "Resposta obsoleta não torna agenda acionável");
            agenda.dispose();
            DialogoSala invalidos = new DialogoSala(gui, sala);
            JTextField capacidade = campo(invalidos, "capacidade", JTextField.class);
            capacidade.setText("0");
            campo(invalidos, "salvar", JButton.class).doClick();
            JLabel aviso = (JLabel) capacidade.getClientProperty("avisoCampo");
            check(aviso.isVisible() && aviso.getText().contains("9999"), "Capacidade inválida deve ter orientação junto ao campo");
            check(campo(invalidos, "salvar", JButton.class).isEnabled(), "Erro local não deve deixar formulário bloqueado");
            invalidos.dispose();
            DialogoLogin login = new DialogoLogin(gui);
            javax.swing.JTabbedPane abas = campo(login, "abas", javax.swing.JTabbedPane.class);
            abas.setSelectedIndex(1);
            check(login.getRootPane().getDefaultButton() == campo(login, "cadastrar", JButton.class),
                    "Enter na aba Cadastrar deve acionar cadastro");
            abas.setSelectedIndex(0);
            check(login.getRootPane().getDefaultButton() == campo(login, "entrar", JButton.class),
                    "Enter na aba Entrar deve acionar login");
            login.dispose();
            var modelo = Interface.modelo(new String[]{"ID", "Capacidade", "Estado"});
            modelo.addRow(new String[]{"10", "100", "active"});
            modelo.addRow(new String[]{"2", "2", "inactive"});
            modelo.addRow(new String[]{"100", "10", "active"});
            JTable tabela = Interface.tabela(modelo);
            tabela.getRowSorter().toggleSortOrder(0);
            check(tabela.getValueAt(0, 0).equals("2") && tabela.getValueAt(2, 0).equals("100"), "IDs devem ordenar numericamente");
            tabela.getRowSorter().toggleSortOrder(1);
            check(tabela.getValueAt(0, 1).equals("2") && tabela.getValueAt(2, 1).equals("100"), "Capacidade deve ordenar numericamente");
            check(modelo.getValueAt(0, 2).equals("active"), "Tradução não modifica valores do modelo");
            JComboBox<String> estados = new JComboBox<>(new String[]{"active", "inactive"});
            ApoioUI.estados(estados);
            check(estados.getSelectedItem().equals("active"), "Tradução não modifica enum enviado");
            PainelGradeHorarios grade = new PainelGradeHorarios();
            grade.selecionarGrupo(1, 1, true);
            check(grade.selecionados().equals(java.util.List.of("2M1", "2M2", "2M3", "2M4", "2M5", "2M6")),
                    "Seleção de segunda manhã deve manter os códigos UTFPR");
            grade.selecionarGrupo(1, 1, false);
            check(grade.selecionados().isEmpty(), "Desmarcar grupo limpa apenas seus horários");
            JTextField campo = new JTextField();
            Formulario form = new Formulario().campo("Nome:", campo);
            check(((JLabel) form.getComponent(0)).getLabelFor() == campo, "Rótulo deve estar associado ao campo");
            return null;
        });
        resposta(pedido("delete_reservation", token, "reservation_id", texto(criada, "reservation_id")), "200");
    }

    private static void buscar(String data, String inicio, String fim, String capacidade) throws Exception {
        edt(() -> {
            campo(painel, "data", JTextField.class).setText(data);
            campo(painel, "inicio", JComboBox.class).setSelectedItem(inicio);
            campo(painel, "fim", JComboBox.class).setSelectedItem(fim);
            campo(painel, "capacidade", JTextField.class).setText(capacidade);
            gui.status("Aguardando teste");
            painel.recarregar();
            return null;
        });
        aguardar(() -> campo(painel, "resultadoAtual", Boolean.class), "Resposta da busca");
    }

    private static void entrega3(String manha, String noite, Path pasta) throws Exception {
        Clock horario = Clock.fixed(Instant.parse("2030-01-14T16:20:00Z"), Datas.FUSO);
        check(DisponibilidadeUI.iniciou("2030-01-14", "13:00", horario), "Cliente reconhece aula ja iniciada hoje");
        check(!DisponibilidadeUI.iniciou("2030-01-14", "13:50", horario), "Cliente permite aula futura hoje");
        check(!DisponibilidadeUI.iniciou("2030-01-15", "07:30", horario), "Cliente permite dia futuro");
        DialogoAgenda todas = edt(() -> new DialogoAgenda(gui, null, "2030-01-21"));
        aguardar(() -> campo(todas, "dataConsultada", String.class) != null, "Agenda de todas as salas");
        edt(() -> {
            JTable tabela = campo(todas, "tabela", JTable.class);
            check(tabela.getRowCount() == 7, "Uma consulta mostra os quatro horarios da manha e tres da noite");
            todas.validate();
            servidor.Ferramentas.renderizar((javax.swing.JComponent) todas.getContentPane(), 940, 580,
                    pasta.resolve("cliente-agenda.png"));
            todas.dispose();
            return null;
        });
        String id = texto(resposta(pedido("create_reservation", token, "room_id", manha, "date", "2030-01-14",
                "start_time", "07:30", "end_time", "09:10", "topic", "Original", "participants", "4"), "201"), "reservation_id");
        JsonObject atual = resposta(pedido("read_reservation", token, "reservation_id", id), "200");
        // O cache contem apenas a sala de origem: o dialogo precisa buscar os outros destinos no servidor.
        edt(() -> { var cache = new com.google.gson.JsonArray(); cache.add(resposta(pedido("read_room", token, "room_id", manha), "200"));
            gui.atualizarSalasCache(cache); return null; });
        DialogoReserva edicao = edt(() -> {
            var c = DialogoReserva.class.getDeclaredConstructor(ClienteGUI.class, JsonObject.class,
                    JsonObject.class, String.class, String.class, String.class);
            c.setAccessible(true);
            return c.newInstance(gui, null, atual, null, null, null);
        });
        aguardar(() -> campo(edicao, "salvar", JButton.class).isEnabled(), "Carregar salas de destino");
        edt(() -> {
            JComboBox<?> sala = campo(edicao, "sala", JComboBox.class);
            check(sala.isEnabled() && sala.getItemCount() == 2, "Edicao permite trocar de sala, inclusive fora do cache");
            JTextField data = campo(edicao, "data", JTextField.class);
            check(data.isEnabled(), "Edicao permite trocar de dia");
            for (int i = 0; i < sala.getItemCount(); i++) if (sala.getItemAt(i).toString().startsWith(noite + " - ")) sala.setSelectedIndex(i);
            data.setText("2030-01-21");
            campo(edicao, "inicio", JComboBox.class).setSelectedItem("18:40");
            campo(edicao, "fim", JComboBox.class).setSelectedItem("20:20");
            campo(edicao, "assunto", JTextField.class).setText("Trocada pela interface");
            campo(edicao, "participantes", JTextField.class).setText("6");
            campo(edicao, "salvar", JButton.class).doClick();
            return null;
        });
        aguardar(() -> !edicao.isDisplayable(), "Salvar troca de sala e data");
        JsonObject movida = resposta(pedido("read_reservation", token, "reservation_id", id), "200");
        check(texto(movida, "room_id").equals(noite) && texto(movida, "date").equals("2030-01-21")
                && texto(movida, "start_time").equals("18:40") && texto(movida, "end_time").equals("20:20")
                && texto(movida, "topic").equals("Trocada pela interface") && texto(movida, "participants").equals("6"),
                "Seis campos editados pela GUI persistem no servidor, com o mesmo ID");
        resposta(pedido("delete_reservation", token, "reservation_id", id), "200");
    }

    private static void conferirQuantidade(int esperado, String mensagem) throws Exception {
        edt(() -> { check(campo(painel, "tabela", JTable.class).getRowCount() == esperado, mensagem); return null; });
    }

    private static void conferirSalaUnica(String id, String mensagem) throws Exception {
        edt(() -> {
            JTable tabela = campo(painel, "tabela", JTable.class);
            check(tabela.getRowCount() == 1 && id.equals(tabela.getValueAt(0, 0)), mensagem);
            return null;
        });
    }

    private static String criarSala(String nome, String capacidade, String... slots) {
        JsonObject criar = pedido("create_room", token, "name", nome, "capacity", capacidade, "location", "Bloco A");
        criar.add("resources", array("projetor", "tv"));
        criar.add("slots", array(slots));
        return texto(resposta(criar, "201"), "room_id");
    }

    private static JsonObject resposta(JsonObject pedido, String status) {
        JsonObject resposta = app.processar(pedido).resposta();
        check(texto(resposta, "status").equals(status), "Resposta inesperada: " + resposta);
        return resposta;
    }

    private static <T> T campo(Object objeto, String nome, Class<T> tipo) {
        try {
            Field campo = objeto.getClass().getDeclaredField(nome);
            campo.setAccessible(true);
            return tipo.cast(campo.get(objeto));
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    private static <T> T edt(Callable<T> acao) throws Exception {
        FutureTask<T> tarefa = new FutureTask<>(acao);
        SwingUtilities.invokeAndWait(tarefa);
        return tarefa.get();
    }

    private static void aguardar(BooleanSupplier condicao, String mensagem) throws Exception {
        long limite = System.nanoTime() + 10_000_000_000L;
        while (!edt(condicao::getAsBoolean)) {
            if (System.nanoTime() > limite) {
                throw new AssertionError("Tempo esgotado: " + mensagem);
            }
            Thread.sleep(20);
        }
    }
}
