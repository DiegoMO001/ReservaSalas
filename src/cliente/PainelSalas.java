package cliente;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import comum.Horarios;
import comum.Datas;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

public final class PainelSalas extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final String[] COLUNAS = {"ID", "Nome", "Capacidade", "Local", "Estado",
        "Recursos", "Horarios de funcionamento", "Disponivel"};

    private final ClienteGUI gui;
    private final JTextField data = new JTextField(9);
    private final JComboBox<String> inicio = new JComboBox<>();
    private final JComboBox<String> fim = new JComboBox<>();
    private final JTextField capacidade = new JTextField(4);
    private final DefaultTableModel modelo = Interface.modelo(COLUNAS);
    private final JTable tabela = Interface.tabela(modelo);
    private final TableRowSorter<DefaultTableModel> ordenador = ApoioUI.ordenador(modelo);
    private final JCheckBox mostrarIndisponiveis = new JCheckBox("Mostrar tambem as indisponiveis");
    record Consulta(String data, String inicio, String fim) { }
    private Consulta ultimaConsulta = new Consulta(null, null, null);
    private boolean resultadoAtual;
    private boolean carregando;
    private boolean recarregarPendente;
    private final JLabel situacao = new JLabel("Busque salas para começar.");
    private final javax.swing.JTextArea detalhes = new javax.swing.JTextArea(3, 30);
    private final JButton buscar = new JButton("Buscar salas");
    private boolean consultaComHorario;
    private long consulta;
    private final JButton nova = new JButton("Nova sala");
    private final JButton editar = new JButton("Editar");
    private final JButton excluir = new JButton("Excluir sala");
    private final JButton agenda = new JButton("Agenda do dia");
    private final JButton reservar = new JButton("Reservar");

    public PainelSalas(ClienteGUI gui) {
        super(new BorderLayout(6, 6));
        this.gui = gui;
        montar();
    }

    private void montar() {
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        inicio.addItem("");
        for (String valor : Horarios.INICIOS) {
            inicio.addItem(valor);
        }
        fim.addItem("");
        for (String valor : Horarios.FINS) {
            fim.addItem(valor);
        }

        ApoioUI.campo(capacidade, "min_capacity");
        ApoioUI.horarios(inicio, true);
        ApoioUI.horarios(fim, false);
        Formulario esquerda = new Formulario();
        esquerda.campo("Data (AAAA-MM-DD):", ApoioUI.data(data));
        esquerda.campo("Capacidade mínima:", capacidade);
        Formulario direita = new Formulario();
        direita.campo("Início:", inicio);
        direita.campo("Fim:", fim);
        JPanel campos = new JPanel(new java.awt.GridLayout(1, 2, 12, 0));
        campos.add(esquerda);
        campos.add(direita);
        JPanel filtros = new JPanel(new BorderLayout());
        filtros.add(campos, BorderLayout.CENTER);
        JPanel botoesBusca = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 5, 5));
        buscar.setMnemonic('B');
        buscar.addActionListener(evento -> recarregar());
        botoesBusca.add(buscar);
        JButton limpar = new JButton("Limpar filtros");
        limpar.setMnemonic('L');
        limpar.addActionListener(evento -> {
            data.setText("");
            inicio.setSelectedIndex(0);
            fim.setSelectedIndex(0);
            capacidade.setText("");
            mostrarIndisponiveis.setSelected(false);
            recarregar();
        });
        botoesBusca.add(limpar);
        JButton agendaTodas = new JButton("Agenda de todas as salas");
        agendaTodas.addActionListener(evento -> new DialogoAgenda(gui, null, data.getText().trim()).setVisible(true));
        botoesBusca.add(agendaTodas);
        filtros.add(botoesBusca, BorderLayout.SOUTH);
        JPanel opcoes = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 6, 2));
        mostrarIndisponiveis.setEnabled(false);
        mostrarIndisponiveis.addActionListener(evento -> filtrarDisponibilidade());
        opcoes.add(mostrarIndisponiveis);

        JPanel cabecalho = new JPanel(new BorderLayout());
        cabecalho.add(filtros, BorderLayout.NORTH);
        JPanel orientacao = new JPanel(new BorderLayout());
        orientacao.add(opcoes, BorderLayout.NORTH);
        orientacao.add(Interface.dica("Informe data, início e fim para consultar disponibilidade no período."), BorderLayout.SOUTH);
        cabecalho.add(orientacao, BorderLayout.SOUTH);
        add(cabecalho, BorderLayout.NORTH);

        tabela.setRowSorter(ordenador);
        tabela.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabela.getSelectionModel().addListSelectionListener(evento -> {
            atualizarBotoes();
            atualizarDetalhes();
        });
        int[] larguras = {40, 180, 70, 150, 70, 160, 330, 70};
        for (int i = 0; i < larguras.length; i++) {
            tabela.getColumnModel().getColumn(i).setPreferredWidth(larguras[i]);
        }
        tabela.removeColumn(tabela.getColumnModel().getColumn(6));
        tabela.removeColumn(tabela.getColumnModel().getColumn(5));
        detalhes.setEditable(false);
        detalhes.setLineWrap(true);
        detalhes.setWrapStyleWord(true);
        detalhes.setFont(tabela.getFont());
        detalhes.getAccessibleContext().setAccessibleName("Detalhes da sala selecionada");
        JPanel resultados = new JPanel(new BorderLayout(6, 6));
        resultados.add(situacao, BorderLayout.NORTH);
        JScrollPane resumo = new JScrollPane(detalhes);
        resumo.setBorder(BorderFactory.createTitledBorder("Detalhes da sala selecionada"));
        JScrollPane lista = new JScrollPane(tabela);
        lista.setMinimumSize(new java.awt.Dimension(200, 90));
        resumo.setMinimumSize(new java.awt.Dimension(200, 45));
        javax.swing.JSplitPane divisao = new javax.swing.JSplitPane(javax.swing.JSplitPane.VERTICAL_SPLIT, lista, resumo) {
            @Override public void doLayout() {
                int limite = getHeight() - getDividerSize() - resumo.getMinimumSize().height;
                if (limite > 0 && getDividerLocation() > limite) setDividerLocation(limite);
                super.doLayout();
            }
        };
        divisao.setResizeWeight(0.85);
        divisao.setDividerLocation(260);
        divisao.setContinuousLayout(true);
        divisao.setOneTouchExpandable(true);
        resultados.add(divisao, BorderLayout.CENTER);
        add(resultados, BorderLayout.CENTER);

        JPanel acoes = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 6, 2));
        nova.addActionListener(evento -> new DialogoSala(gui, null).setVisible(true));
        editar.addActionListener(evento -> {
            JsonObject sala = selecionada();
            if (sala != null) {
                new DialogoSala(gui, sala).setVisible(true);
            }
        });
        excluir.addActionListener(evento -> excluir());
        agenda.addActionListener(evento -> {
            JsonObject sala = selecionada();
            if (sala != null) {
                new DialogoAgenda(gui, sala, ultimaConsulta.data()).setVisible(true);
            }
        });
        reservar.addActionListener(evento -> {
            JsonObject sala = selecionada();
            if (sala != null && reservar.isEnabled()) {
                DialogoReserva.criar(gui, sala, ultimaConsulta.data(), ultimaConsulta.inicio(), ultimaConsulta.fim());
            }
        });
        reservar.setMnemonic('R');
        ApoioUI.enter(tabela, reservar::doClick);
        acoes.add(reservar);
        acoes.add(agenda);
        acoes.add(new JLabel("    "));
        acoes.add(nova);
        acoes.add(editar);
        acoes.add(excluir);
        acoes.add(new JLabel("  "));

        JButton atualizar = new JButton("Atualizar");
        atualizar.addActionListener(evento -> recarregar());
        acoes.add(atualizar);
        add(acoes, BorderLayout.SOUTH);
        ApoioUI.observar(data, this::invalidar);
        ApoioUI.observar(capacidade, this::invalidar);
        inicio.addActionListener(e -> invalidar());
        fim.addActionListener(e -> invalidar());
        atualizarBotoes();
    }

    private void invalidar() {
        consulta++;
        recarregarPendente = false;
        resultadoAtual = false;
        carregando = false;
        buscar.setEnabled(true);
        mostrarIndisponiveis.setEnabled(false);
        situacao.setText("Filtros alterados. Clique em Buscar salas para atualizar os resultados.");
        atualizarBotoes();
    }

    Consulta contextoReserva() { return ultimaConsulta; }

    private void atualizarDetalhes() {
        JsonObject sala = selecionada();
        detalhes.setText(sala == null ? "Selecione uma sala para ver os recursos e horários de funcionamento."
                : Interface.texto(sala, "name") + " — " + ApoioUI.estado(Interface.texto(sala, "room_status"))
                + "\nRecursos: " + Interface.celula(sala.get("resources"))
                + "\nFuncionamento: " + Interface.celula(sala.get("slots")));
        detalhes.setCaretPosition(0);
    }

    public void recarregar() {
        if (!gui.ativo()) {
            return;
        }
        if (carregando) { recarregarPendente = true; return; }
        JsonObject pedido = gui.pedido("list_rooms");
        String dataTexto = data.getText().trim();
        String inicioTexto = textoCombo(inicio);
        String fimTexto = textoCombo(fim);
        boolean temHorario = !inicioTexto.isEmpty() || !fimTexto.isEmpty();
        if (!dataTexto.isEmpty() || temHorario) {
            if (dataTexto.isEmpty() || inicioTexto.isEmpty() || fimTexto.isEmpty()) {
                situacao.setText("Para filtrar por horário, informe data, início e fim.");
                (dataTexto.isEmpty() ? data : inicioTexto.isEmpty() ? inicio : fim).requestFocusInWindow();
                return;
            }
            pedido.addProperty("date", dataTexto);
            pedido.addProperty("start_time", inicioTexto);
            pedido.addProperty("end_time", fimTexto);
        }
        if (!capacidade.getText().trim().isEmpty()) {
            pedido.addProperty("min_capacity", capacidade.getText().trim());
        }
        if (!gui.validar(pedido, this)) return;
        long consultaAtual = ++consulta;
        resultadoAtual = false;
        carregando = true;
        buscar.setEnabled(false);
        mostrarIndisponiveis.setEnabled(false);
        situacao.setText("Buscando salas…");
        atualizarBotoes();
        gui.executar(pedido, resposta -> {
            if (consultaAtual != consulta) return;
            if (recarregarPendente) {
                carregando = false;
                recarregarPendente = false;
                recarregar();
                return;
            }
            carregando = false;
            buscar.setEnabled(true);
            if (!ClienteGUI.sucesso(resposta)) {
                situacao.setText(Interface.mensagem(resposta));
                gui.tratarErro(resposta);
                return;
            }
            JsonArray salas = resposta.getAsJsonArray("rooms");
            tabela.clearSelection();
            gui.atualizarSalasCache(salas);
            Interface.preencher(modelo, salas, "room_id", "name", "capacity", "location",
                    "room_status", "resources", "slots", "available");
            consultaComHorario = pedido.has("date");
            ultimaConsulta = new Consulta(consultaComHorario ? dataTexto : null,
                    consultaComHorario ? inicioTexto : null, consultaComHorario ? fimTexto : null);
            resultadoAtual = true;
            mostrarIndisponiveis.setEnabled(consultaComHorario);
            filtrarDisponibilidade();
            atualizarDetalhes();
        }, falha -> {
            if (consultaAtual != consulta) return;
            if (recarregarPendente) {
                carregando = false;
                recarregarPendente = false;
                recarregar();
                return;
            }
            carregando = false;
            buscar.setEnabled(true);
            situacao.setText("Não foi possível atualizar as salas. Clique em Buscar salas para tentar novamente.");
            atualizarBotoes();
        });
    }

    private void filtrarDisponibilidade() {
        // list_rooms mantem as salas indisponiveis no JSON; o filtro pertence a visualizacao.
        boolean somenteDisponiveis = consultaComHorario && !mostrarIndisponiveis.isSelected();
        boolean passado = consultaComHorario && DisponibilidadeUI.iniciou(ultimaConsulta.data(), ultimaConsulta.inicio(), Datas.RELOGIO);
        ordenador.setRowFilter(somenteDisponiveis ? new RowFilter<DefaultTableModel, Integer>() {
            @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> linha) {
                return !passado && "true".equals(linha.getStringValue(7));
            }
        } : null);
        String mensagem = somenteDisponiveis
                ? "Salas disponiveis: " + tabela.getRowCount() + " de " + modelo.getRowCount()
                : "Salas carregadas: " + tabela.getRowCount();
        if (consultaComHorario) mensagem += " · " + ApoioUI.dia(ultimaConsulta.data())
                + " · " + ultimaConsulta.inicio() + "–" + ultimaConsulta.fim();
        if (tabela.getRowCount() == 0) mensagem += " · Nenhuma sala encontrada para estes filtros.";
        if (passado) mensagem += " · O horário consultado já começou; escolha um horário futuro para reservar.";
        situacao.setText(mensagem);
        gui.status(mensagem);
        atualizarBotoes();
    }

    public void limpar() {
        consulta++;
        recarregarPendente = false;
        consultaComHorario = false;
        resultadoAtual = false;
        carregando = false;
        buscar.setEnabled(true);
        ultimaConsulta = new Consulta(null, null, null);
        situacao.setText("Busque salas para começar.");
        detalhes.setText("");
        mostrarIndisponiveis.setSelected(false);
        mostrarIndisponiveis.setEnabled(false);
        ordenador.setRowFilter(null);
        modelo.setRowCount(0);
        gui.atualizarSalasCache(new JsonArray());
        atualizarBotoes();
    }

    private void excluir() {
        JsonObject sala = selecionada();
        if (sala == null) {
            return;
        }
        String nome = Interface.texto(sala, "name");
        if (!Interface.confirma(this, "Remover a sala \"" + nome + "\"?\n"
                + "So e possivel remover salas sem reservas ativas.")) {
            return;
        }
        JsonObject pedido = gui.pedido("delete_room");
        pedido.addProperty("room_id", Interface.texto(sala, "room_id"));
        gui.requisitar(pedido, resposta -> {
            Interface.info(this, Interface.texto(resposta, "message"));
            recarregar();
            gui.painelReservas().recarregarSalas();
        });
    }

    private void atualizarBotoes() {
        JsonObject sala = selecionada();
        boolean selecionada = resultadoAtual && !carregando && sala != null;
        boolean admin = gui.admin();
        nova.setEnabled(admin);
        editar.setEnabled(admin && selecionada);
        excluir.setEnabled(admin && selecionada);
        agenda.setEnabled(gui.ativo() && selecionada);
        reservar.setEnabled(gui.ativo() && selecionada && "active".equals(Interface.texto(sala, "room_status"))
                && (!consultaComHorario || ("true".equals(Interface.texto(sala, "available"))
                && !DisponibilidadeUI.iniciou(ultimaConsulta.data(), ultimaConsulta.inicio(), Datas.RELOGIO))));
    }

    JsonObject selecionada() {
        int linha = tabela.getSelectedRow();
        if (linha < 0 || linha >= tabela.getRowCount()) {
            return null;
        }
        int modeloLinha = tabela.convertRowIndexToModel(linha);
        List<JsonObject> salas = gui.salas();
        return modeloLinha >= 0 && modeloLinha < salas.size() ? salas.get(modeloLinha) : null;
    }

    private static String textoCombo(JComboBox<String> combo) {
        Object selecionado = combo.getSelectedItem();
        return selecionado == null ? "" : selecionado.toString();
    }
}
