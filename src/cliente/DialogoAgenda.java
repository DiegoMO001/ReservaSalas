package cliente;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import comum.Datas;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

public final class DialogoAgenda extends JDialog {
    private static final long serialVersionUID = 1L;
    private static final String[] COLUNAS = {"ID sala", "Sala", "Horario", "Inicio", "Fim", "Situacao", "Usuario", "Reserva"};

    private final ClienteGUI gui;
    private final JsonObject sala;
    private final JTextField data = new JTextField(10);
    private final DefaultTableModel modelo = Interface.modelo(COLUNAS);
    private final JTable tabela = Interface.tabela(modelo);
    private final List<JsonObject> agenda = new ArrayList<>();
    private final List<JsonObject> salasDaAgenda = new ArrayList<>();
    private final javax.swing.table.TableRowSorter<DefaultTableModel> ordenador = ApoioUI.ordenador(modelo);
    private final javax.swing.Timer atualizarHorarios = new javax.swing.Timer(1000, evento -> filtrarHorarios());
    private final JLabel situacao = new JLabel(" ");

    private final JButton consultar = new JButton("Consultar");
    private final JButton reservar = new JButton("Reservar horário");
    private String dataConsultada;
    private long consulta;
    private boolean encerrado;
    private boolean carregando;

    public DialogoAgenda(ClienteGUI gui, JsonObject sala) {
        this(gui, sala, null);
    }

    public DialogoAgenda(ClienteGUI gui, JsonObject sala, String dataSugerida) {
        super(gui, sala == null ? "Agenda de todas as salas" : "Agenda - " + Interface.texto(sala, "name"), true);
        this.gui = gui;
        this.sala = sala;
        montar();
        data.setText(dataSugerida == null || dataSugerida.isBlank() ? LocalDate.now(Datas.RELOGIO).toString() : dataSugerida);
        ApoioUI.observar(data, () -> {
            consulta++;
            dataConsultada = null;
            carregando = false;
            consultar.setEnabled(true);
            limparAgenda();
            situacao.setText("Data alterada. Consulte para carregar a agenda deste dia.");
        });
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(940, 580);
        ApoioUI.dialogo(this, () -> true);
        setLocationRelativeTo(gui);
        consultar();
        atualizarHorarios.start();
    }

    private void montar() {
        JPanel topo = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 6, 4));
        topo.add(ApoioUI.rotulo("Data (AAAA-MM-DD):", data));
        topo.add(ApoioUI.data(data));
        consultar.setMnemonic('C');
        consultar.addActionListener(evento -> consultar());
        topo.add(consultar);
        topo.add(Interface.dica(sala == null ? "Todas as salas em uma consulta."
                : "Sala " + Interface.texto(sala, "room_id")
                + " - estado: " + ApoioUI.estado(Interface.texto(sala, "room_status"))));

        add(topo, BorderLayout.NORTH);

        tabela.setRowSorter(ordenador);
        int[] larguras = {50, 170, 70, 60, 60, 100, 100, 70};
        for (int i = 0; i < larguras.length; i++) {
            tabela.getColumnModel().getColumn(i).setPreferredWidth(larguras[i]);
        }
        tabela.getSelectionModel().addListSelectionListener(e -> atualizarReserva());
        ApoioUI.enter(tabela, this::reservar);
        tabela.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent evento) {
                if (evento.getClickCount() == 2) {
                    reservar();
                }
            }
        });
        add(new javax.swing.JScrollPane(tabela), BorderLayout.CENTER);

        JPanel rodape = new JPanel(new BorderLayout());
        JPanel botoes = new JPanel(ApoioUI.fluxo(FlowLayout.RIGHT, 5, 5));
        reservar.setEnabled(false);
        reservar.setMnemonic('R');
        reservar.addActionListener(evento -> reservar());
        JButton fechar = new JButton("Fechar");
        fechar.addActionListener(evento -> dispose());
        botoes.add(reservar);
        botoes.add(fechar);
        rodape.add(botoes, BorderLayout.SOUTH);
        situacao.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        rodape.add(situacao, BorderLayout.NORTH);
        add(rodape, BorderLayout.SOUTH);
    }

    private void limparAgenda() {
        tabela.clearSelection();
        agenda.clear();
        salasDaAgenda.clear();
        modelo.setRowCount(0);
        reservar.setEnabled(false);
    }

    private void atualizarReserva() {
        int linha = tabela.getSelectedRow();
        int indice = linha < 0 || linha >= tabela.getRowCount() ? -1 : tabela.convertRowIndexToModel(linha);
        reservar.setEnabled(!encerrado && !carregando && dataConsultada != null && indice >= 0
                && indice < agenda.size() && "livre".equals(Interface.texto(agenda.get(indice), "slot_status")));
        if (reservar.isEnabled() && DisponibilidadeUI.iniciou(dataConsultada,
                Interface.texto(agenda.get(indice), "start_time"), Datas.RELOGIO)) reservar.setEnabled(false);
    }

    @Override public void dispose() {
        encerrado = true;
        atualizarHorarios.stop();
        consulta++;
        super.dispose();
    }

    private void consultar() {
        if (encerrado || carregando) return;
        dataConsultada = null;
        limparAgenda();
        JsonObject pedido = gui.pedido("read_room");
        if (sala != null) pedido.addProperty("room_id", Interface.texto(sala, "room_id"));
        String dataSolicitada = data.getText().trim();
        pedido.addProperty("date", dataSolicitada);
        if (!gui.validar(pedido, this)) return;
        long atual = ++consulta;
        carregando = true;
        consultar.setEnabled(false);
        situacao.setText("Consultando…");
        gui.executar(pedido, resposta -> {
            if (encerrado || atual != consulta) return;
            carregando = false;
            consultar.setEnabled(true);
            String status = Interface.texto(resposta, "status");
            if (!status.equals("200")) {
                situacao.setText(Interface.mensagem(resposta));
                if (status.equals("401")) {
                    dispose();
                    gui.encerrarSessao();
                }
                return;
            }
            dataConsultada = dataSolicitada;
            agenda.clear();
            salasDaAgenda.clear();
            modelo.setRowCount(0);
            if (sala == null) {
                for (JsonElement item : resposta.getAsJsonArray("rooms")) adicionarAgenda(item.getAsJsonObject());
            } else {
                adicionarAgenda(resposta);
            }
            situacao.setText(ApoioUI.dia(dataConsultada)
                    + (agenda.isEmpty() ? " · Sem horários de funcionamento neste dia."
                    : " · Hoje, horários vagos já iniciados ficam ocultos. Selecione um horário para reservar."));
            filtrarHorarios();
            atualizarReserva();
        }, falha -> {
            if (encerrado || atual != consulta) return;
            carregando = false;
            consultar.setEnabled(true);
            limparAgenda();
            situacao.setText("Não foi possível carregar a agenda. Clique em Consultar para tentar novamente.");
        });
    }

    private void reservar() {
        atualizarReserva();
        if (!reservar.isEnabled()) return;
        int indice = tabela.convertRowIndexToModel(tabela.getSelectedRow());
        JsonObject item = agenda.get(indice);
        DialogoReserva.criar(gui, salasDaAgenda.get(indice), dataConsultada,
                Interface.texto(item, "start_time"), Interface.texto(item, "end_time"));
        consultar();
    }

    private void adicionarAgenda(JsonObject dadosSala) {
        JsonArray itens = dadosSala.getAsJsonArray("agenda");
        if (itens == null) return;
        for (JsonElement elemento : itens) {
            JsonObject item = elemento.getAsJsonObject();
            agenda.add(item);
            salasDaAgenda.add(dadosSala);
            modelo.addRow(new Object[]{Interface.texto(dadosSala, "room_id"), Interface.texto(dadosSala, "name"),
                    Interface.texto(item, "slot"), Interface.texto(item, "start_time"), Interface.texto(item, "end_time"),
                    Interface.texto(item, "slot_status"), Interface.texto(item, "user"), Interface.texto(item, "reservation_id")});
        }
    }

    private void filtrarHorarios() {
        ordenador.setRowFilter(new javax.swing.RowFilter<DefaultTableModel, Integer>() {
            @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> linha) {
                return !LocalDate.now(Datas.RELOGIO).toString().equals(dataConsultada)
                        || !"livre".equals(linha.getStringValue(5))
                        || !DisponibilidadeUI.iniciou(dataConsultada, linha.getStringValue(3), Datas.RELOGIO);
            }
        });
        atualizarReserva();
    }
}
