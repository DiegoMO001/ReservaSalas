package cliente;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

public final class PainelReservas extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final String[] COLUNAS = {"ID", "Sala", "Usuario", "Data", "Inicio", "Fim",
        "Assunto", "Participantes"};

    private final ClienteGUI gui;
    private final JComboBox<String> escopo = new JComboBox<>(new String[]{"Minhas reservas", "Todas as reservas"});
    private final JTextField data = new JTextField(9);
    private final JTextField reservaId = new JTextField(9);
    private final JComboBox<String> sala = new JComboBox<>();
    private final DefaultTableModel modelo = Interface.modelo(COLUNAS);
    private final JTable tabela = Interface.tabela(modelo);
    private final List<JsonObject> lista = new ArrayList<>();
    private final JButton editar = new JButton("Editar");
    private final JButton cancelar = new JButton("Cancelar / Liberar sala");

    private final JButton buscar = new JButton("Buscar");
    private final JButton detalhes = new JButton("Detalhes");
    private final JLabel situacao = new JLabel("Busque suas reservas.");
    private long consulta;
    private boolean resultadoAtual;
    private boolean carregando;
    private boolean recarregarPendente;
    private boolean atualizandoSalas;

    public PainelReservas(ClienteGUI gui) {
        super(new BorderLayout(6, 6));
        this.gui = gui;
        montar();
    }

    private void montar() {
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        sala.addItem("Todas as salas");

        Formulario campos = new Formulario();
        campos.campo("Escopo:", escopo);
        campos.campo("Sala:", sala);
        Formulario periodo = new Formulario();
        periodo.campo("Data (AAAA-MM-DD):", ApoioUI.data(data));
        ApoioUI.campo(reservaId, "reservation_id");
        periodo.campo("ID da reserva:", reservaId);
        JPanel linhas = new JPanel(new java.awt.GridLayout(1, 2, 12, 0));
        linhas.add(campos);
        linhas.add(periodo);
        JPanel filtros = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 6, 2));
        buscar.addActionListener(evento -> recarregar());
        filtros.add(buscar);
        JButton consultarId = new JButton("Consultar por ID");
        consultarId.addActionListener(evento -> consultarId(reservaId.getText().trim()));
        reservaId.addActionListener(evento -> consultarId.doClick());
        filtros.add(consultarId);
        JButton limpar = new JButton("Limpar filtros");
        limpar.addActionListener(evento -> {
            escopo.setSelectedIndex(0);
            data.setText("");
            if (sala.getItemCount() > 0) {
                sala.setSelectedIndex(0);
            }
            recarregar();
        });
        filtros.add(limpar);
        filtros.add(Interface.dica("Sem data nem sala: lista todas as reservas do escopo."));
        JPanel cabecalho = new JPanel(new BorderLayout());
        cabecalho.add(linhas, BorderLayout.CENTER);
        cabecalho.add(filtros, BorderLayout.SOUTH);
        add(cabecalho, BorderLayout.NORTH);

        tabela.getSelectionModel().addListSelectionListener(evento -> atualizarBotoes());
        int[] larguras = {40, 170, 90, 90, 60, 60, 230, 80};
        for (int i = 0; i < larguras.length; i++) {
            tabela.getColumnModel().getColumn(i).setPreferredWidth(larguras[i]);
        }
        JPanel resultados = new JPanel(new BorderLayout(4, 4));
        resultados.add(situacao, BorderLayout.NORTH);
        resultados.add(new JScrollPane(tabela), BorderLayout.CENTER);
        add(resultados, BorderLayout.CENTER);

        JPanel acoes = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 6, 2));
        JButton nova = new JButton("Nova reserva");
        nova.addActionListener(evento -> DialogoReserva.criar(gui, salaFiltrada(), data.getText().trim(), null, null));

        detalhes.addActionListener(evento -> detalhes());
        editar.addActionListener(evento -> {
            JsonObject reserva = selecionada();
            if (reserva != null) {
                DialogoReserva.editar(gui, reserva);
            }
        });
        cancelar.addActionListener(evento -> cancelar());
        acoes.add(nova);
        acoes.add(detalhes);
        acoes.add(editar);
        acoes.add(cancelar);
        JButton atualizar = new JButton("Atualizar");
        atualizar.addActionListener(evento -> recarregar());
        acoes.add(atualizar);
        add(acoes, BorderLayout.SOUTH);
        ApoioUI.observar(data, this::invalidar);
        escopo.addActionListener(e -> invalidar());
        sala.addActionListener(e -> { if (!atualizandoSalas) invalidar(); });
        ApoioUI.enter(tabela, detalhes::doClick);
        atualizarBotoes();
    }

    private void invalidar() {
        consulta++;
        recarregarPendente = false;
        resultadoAtual = false;
        carregando = false;
        buscar.setEnabled(true);
        situacao.setText("Filtros alterados. Busque para atualizar as reservas.");
        atualizarBotoes();
    }

    public void recarregarSalas() {
        atualizandoSalas = true;
        String anterior = idSalaSelecionada();
        sala.removeAllItems();
        sala.addItem("Todas as salas");
        for (JsonObject item : gui.salas()) {
            sala.addItem(Interface.texto(item, "room_id") + " - " + Interface.texto(item, "name"));
        }
        if (anterior != null) {
            for (int i = 1; i < sala.getItemCount(); i++) {
                if (sala.getItemAt(i).startsWith(anterior + " - ")) {
                    sala.setSelectedIndex(i);
                    atualizandoSalas = false;
                    return;
                }
            }
        }
        if (sala.getItemCount() > 0) {
            sala.setSelectedIndex(0);
        }
        atualizandoSalas = false;
        if (anterior != null) invalidar();
    }

    public void atualizarSalas(List<JsonObject> salas) {
        recarregarSalas();
    }

    public void recarregar() {
        if (!gui.ativo()) {
            return;
        }
        if (carregando) { recarregarPendente = true; return; }
        JsonObject pedido = gui.pedido("list_reservations");
        boolean todas = gui.admin() && escopo.getSelectedIndex() == 1;
        pedido.addProperty("scope", todas ? "all" : "mine");
        if (!data.getText().trim().isEmpty()) {
            pedido.addProperty("date", data.getText().trim());
        }
        String salaId = idSalaSelecionada();
        if (salaId != null) {
            pedido.addProperty("room_id", salaId);
        }
        if (!gui.validar(pedido, this)) return;
        long atual = ++consulta;
        carregando = true;
        resultadoAtual = false;
        buscar.setEnabled(false);
        situacao.setText("Buscando reservas…");
        atualizarBotoes();
        gui.executar(pedido, resposta -> {
            if (atual != consulta) return;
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
            tabela.clearSelection();
            lista.clear();
            JsonArray reservas = resposta.getAsJsonArray("reservations");
            for (var item : reservas) {
                lista.add(item.getAsJsonObject());
            }
            Interface.preencher(modelo, reservas, "reservation_id", "name", "user", "date",
                    "start_time", "end_time", "topic", "participants");
            resultadoAtual = true;
            situacao.setText(lista.isEmpty() ? "Nenhuma reserva encontrada para estes filtros."
                    : "Reservas carregadas: " + Interface.texto(resposta, "count"));
            gui.status(situacao.getText());
            atualizarBotoes();
        }, falha -> {
            if (atual != consulta) return;
            if (recarregarPendente) {
                carregando = false;
                recarregarPendente = false;
                recarregar();
                return;
            }
            carregando = false;
            buscar.setEnabled(true);
            situacao.setText("Não foi possível atualizar. Clique em Buscar para tentar novamente.");
        });
    }

    public void limpar() {
        invalidar();
        lista.clear();
        modelo.setRowCount(0);
        escopo.setSelectedIndex(0);
        data.setText("");
        atualizarBotoes();
    }

    private void detalhes() {
        JsonObject reserva = selecionada();
        if (reserva == null) {
            return;
        }
        consultarId(Interface.texto(reserva, "reservation_id"));
    }

    private void consultarId(String id) {
        JsonObject pedido = gui.pedido("read_reservation");
        pedido.addProperty("reservation_id", id);
        if (!gui.validar(pedido, this)) return;
        gui.requisitar(pedido, resposta -> Interface.info(this,
                "Reserva " + Interface.texto(resposta, "reservation_id") + "\n"
                        + "Sala: " + Interface.texto(resposta, "name")
                        + " (id " + Interface.texto(resposta, "room_id") + ")\n"
                        + "Usuario: " + Interface.texto(resposta, "user") + "\n"
                        + "Data: " + Interface.texto(resposta, "date") + "\n"
                        + "Horario: " + Interface.texto(resposta, "start_time") + " - "
                        + Interface.texto(resposta, "end_time") + "\n"
                        + "Assunto: " + Interface.texto(resposta, "topic") + "\n"
                        + "Participantes: " + Interface.texto(resposta, "participants") + "\n"
                        + "Criada em: " + Interface.texto(resposta, "created_at")));
    }

    private void cancelar() {
        JsonObject reserva = selecionada();
        if (reserva == null) {
            return;
        }
        if (!Interface.confirma(this, "Cancelar a reserva " + Interface.texto(reserva, "reservation_id")
                + " de " + Interface.texto(reserva, "date") + " (" + Interface.texto(reserva, "start_time")
                + " - " + Interface.texto(reserva, "end_time") + ")?")) {
            return;
        }
        JsonObject pedido = gui.pedido("delete_reservation");
        pedido.addProperty("reservation_id", Interface.texto(reserva, "reservation_id"));
        gui.requisitar(pedido, resposta -> {
            Interface.info(this, Interface.texto(resposta, "message"));
            recarregar();
            gui.painelSalas().recarregar();
        });
    }

    private void atualizarBotoes() {
        JsonObject reserva = selecionada();
        boolean selecionada = resultadoAtual && !carregando && reserva != null;
        boolean dono = selecionada && gui.usuario().equals(Interface.texto(reserva, "user"));
        boolean admin = gui.admin();
        editar.setEnabled(dono);
        cancelar.setEnabled(selecionada && (dono || admin));
        detalhes.setEnabled(selecionada);
        if (escopo.getItemCount() > 1) {
            escopo.setEnabled(gui.admin());
        }
    }

    private JsonObject selecionada() {
        int linha = tabela.getSelectedRow();
        if (linha < 0 || linha >= tabela.getRowCount()) {
            return null;
        }
        int modeloLinha = tabela.convertRowIndexToModel(linha);
        return modeloLinha >= 0 && modeloLinha < lista.size() ? lista.get(modeloLinha) : null;
    }

    private JsonObject salaFiltrada() {
        String id = idSalaSelecionada();
        if (id == null) {
            return null;
        }
        for (JsonObject item : gui.salas()) {
            if (id.equals(Interface.texto(item, "room_id"))) {
                return item;
            }
        }
        return null;
    }

    private String idSalaSelecionada() {
        Object item = sala.getSelectedItem();
        if (item == null || sala.getSelectedIndex() <= 0) {
            return null;
        }
        String texto = item.toString();
        int separador = texto.indexOf(" - ");
        return separador < 0 ? null : texto.substring(0, separador);
    }
}
