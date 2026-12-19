package cliente;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import comum.Horarios;
import comum.Datas;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

public final class DialogoReserva extends JDialog {
    private static final long serialVersionUID = 1L;

    private final ClienteGUI gui;
    private final JsonObject reserva;
    private final JsonObject salaFixa;
    private final List<JsonObject> salas = new ArrayList<>();
    private final JComboBox<String> sala = new JComboBox<>();
    private final JTextField data = new JTextField(10);
    private final JComboBox<String> inicio = new JComboBox<>();
    private final JComboBox<String> fim = new JComboBox<>();
    private final JTextField assunto = new JTextField(24);
    private final JTextField participantes = new JTextField(5);
    private final JLabel dica = Interface.dica(" ");
    private final JLabel situacao = new JLabel(" ");
    private final JButton salvar = new JButton("Salvar");
    private boolean ajustando;

    private DialogoReserva(ClienteGUI gui, JsonObject salaFixa, JsonObject reserva,
            String dataSugerida, String inicioSugerido, String fimSugerido) {
        super(gui, reserva == null ? "Nova reserva" : "Editar reserva", true);
        this.gui = gui;
        this.salaFixa = salaFixa;
        this.reserva = reserva;
        montar();
        carregarSalas();
        if (reserva != null) {
            preencherEdicao();
        } else {
            data.setText(dataSugerida == null || dataSugerida.isBlank()
                    ? LocalDate.now(Datas.RELOGIO).toString() : dataSugerida);
            inicio.setSelectedItem(inicioSugerido == null ? "13:00" : inicioSugerido);
            atualizarFins();
            if (fimSugerido != null) {
                fim.setSelectedItem(fimSugerido);
            }
        }
        ApoioUI.observar(data, this::atualizarInicios);
        atualizarInicios();
        atualizarDica();
        salvar.addActionListener(evento -> salvar());
        getRootPane().setDefaultButton(salvar);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        ApoioUI.dialogo(this, salvar::isEnabled);
        setLocationRelativeTo(gui);
        if (reserva != null || salaFixa == null) consultarSalas();
    }

    public static void criar(ClienteGUI gui, JsonObject sala, String data, String inicio, String fim) {
        new DialogoReserva(gui, sala, null, data, inicio, fim).setVisible(true);
    }

    public static void editar(ClienteGUI gui, JsonObject reserva) {
        new DialogoReserva(gui, null, reserva, null, null, null).setVisible(true);
    }

    private void montar() {
        setLayout(new BorderLayout(6, 6));
        ApoioUI.campo(assunto, "topic");
        ApoioUI.campo(participantes, "participants");
        ApoioUI.horarios(inicio, true);
        ApoioUI.horarios(fim, false);
        Formulario form = new Formulario();
        form.campo("Sala:", sala);
        form.campo("Data (AAAA-MM-DD):", ApoioUI.data(data));
        form.campo("Inicio:", inicio);
        form.campo("Fim:", fim);
        form.campo("Assunto:", assunto);
        form.campo("Participantes:", participantes);
        form.largura(dica);
        if (reserva != null) {
            form.componente(Interface.dica("<html>Deixe um campo como estava para não alterá-lo.<br>"
                    + "Você pode trocar a sala e o dia.<br>Para liberar parte do horário, antecipe o fim.</html>"));
        }
        add(new javax.swing.JScrollPane(form), BorderLayout.CENTER);

        JPanel rodape = new JPanel(new BorderLayout());
        JPanel botoes = new JPanel(ApoioUI.fluxo(FlowLayout.RIGHT, 5, 5));
        botoes.add(salvar);
        JButton cancelar = new JButton("Cancelar");
        cancelar.addActionListener(evento -> { if (salvar.isEnabled()) dispose(); });
        botoes.add(cancelar);
        rodape.add(botoes, BorderLayout.SOUTH);
        situacao.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        rodape.add(situacao, BorderLayout.NORTH);
        add(rodape, BorderLayout.SOUTH);

        for (String valor : Horarios.INICIOS) {
            inicio.addItem(valor);
        }
        inicio.addActionListener(evento -> {
            if (!ajustando) {
                atualizarFins();
                atualizarDica();
            }
        });
        sala.addActionListener(evento -> atualizarDica());
    }

    private void carregarSalas() {
        if (reserva != null) {
            data.setText(Interface.texto(reserva, "date"));
        }
        if (salaFixa != null) {
            salas.add(salaFixa);
            sala.addItem(Interface.texto(salaFixa, "room_id") + " - " + Interface.texto(salaFixa, "name"));
            sala.setEnabled(false);
            return;
        }
        for (JsonObject item : gui.salas()) {
            salas.add(item);
            sala.addItem(Interface.texto(item, "room_id") + " - " + Interface.texto(item, "name"));
        }
        if (reserva != null) selecionarSala(Interface.texto(reserva, "room_id"));
    }

    private void selecionarSala(String id) {
        for (int i = 0; i < salas.size(); i++) {
            if (id.equals(Interface.texto(salas.get(i), "room_id"))) { sala.setSelectedIndex(i); return; }
        }
        if (reserva != null && id.equals(Interface.texto(reserva, "room_id"))) {
            salas.add(reserva);
            sala.addItem(id + " - " + Interface.texto(reserva, "name"));
            sala.setSelectedIndex(salas.size() - 1);
        }
    }

    private void consultarSalas() {
        salvar.setEnabled(false);
        situacao.setText("Carregando salas…");
        gui.executar(gui.pedido("read_room"), resposta -> {
            if (!isDisplayable()) return;
            salvar.setEnabled(true);
            if (!ClienteGUI.sucesso(resposta)) {
                situacao.setText(Interface.mensagem(resposta));
                gui.tratarErro(resposta);
                return;
            }
            String selecionada = idSalaSelecionada();
            salas.clear();
            sala.removeAllItems();
            for (JsonElement elemento : resposta.getAsJsonArray("rooms")) {
                JsonObject item = elemento.getAsJsonObject();
                salas.add(item);
                sala.addItem(Interface.texto(item, "room_id") + " - " + Interface.texto(item, "name"));
            }
            if (selecionada != null) selecionarSala(selecionada);
            situacao.setText(salas.isEmpty() ? "Nenhuma sala cadastrada." : " ");
            atualizarDica();
        }, falha -> {
            salvar.setEnabled(true);
            situacao.setText("Não foi possível atualizar as salas. Confira a conexão antes de salvar.");
        });
    }

    private void atualizarInicios() {
        Object anterior = inicio.getSelectedItem();
        ajustando = true;
        inicio.removeAllItems();
        String dia = data.getText().trim();
        for (String horario : Horarios.INICIOS) {
            boolean inicioOriginal = reserva != null && dia.equals(Interface.texto(reserva, "date"))
                    && horario.equals(Interface.texto(reserva, "start_time"));
            if (inicioOriginal || !DisponibilidadeUI.iniciou(dia, horario, Datas.RELOGIO)) inicio.addItem(horario);
        }
        if (anterior != null) {
            for (int i = 0; i < inicio.getItemCount(); i++) {
                if (anterior.equals(inicio.getItemAt(i))) { inicio.setSelectedIndex(i); break; }
            }
        }
        ajustando = false;
        atualizarFins();
        atualizarDica();
    }

    private void preencherEdicao() {
        assunto.setText(Interface.texto(reserva, "topic"));
        participantes.setText(Interface.texto(reserva, "participants"));
        ajustando = true;
        inicio.setSelectedItem(Interface.texto(reserva, "start_time"));
        atualizarFins();
        fim.setSelectedItem(Interface.texto(reserva, "end_time"));
        ajustando = false;
    }

    private void atualizarFins() {
        Object anterior = fim.getSelectedItem();
        Object inicioSelecionado = inicio.getSelectedItem();
        ajustando = true;
        fim.removeAllItems();
        if (inicioSelecionado != null) {
            for (String possivel : Horarios.FINS) {
                if (!Horarios.periodosEntre(inicioSelecionado.toString(), possivel).isEmpty()) {
                    fim.addItem(possivel);
                }
            }
            if (anterior != null && fim.getItemCount() > 0) {
                for (int i = 0; i < fim.getItemCount(); i++) {
                    if (fim.getItemAt(i).equals(anterior)) {
                        fim.setSelectedIndex(i);
                        ajustando = false;
                        return;
                    }
                }
            }
            if (fim.getItemCount() > 0) {
                int escolhido = Math.min(1, fim.getItemCount() - 1);
                fim.setSelectedIndex(escolhido);
            }
        }
        ajustando = false;
    }

    private void atualizarDica() {
        JsonObject selecionada = salaSelecionada();
        if (selecionada == null) {
            dica.setText("Selecione uma sala.");
            return;
        }
        List<String> slots = slotsDaSala(Interface.texto(selecionada, "room_id"));
        dica.setText(slots.isEmpty() ? "Esta sala nao tem horarios de funcionamento definidos."
                : "<html><body style='width:340px'>Funcionamento da sala: " + ApoioUI.escapar(String.join(" ", slots)) + "</body></html>");
    }

    private void salvar() {
        if (!salvar.isEnabled()) return;
        JsonObject pedido = gui.pedido(reserva == null ? "create_reservation" : "update_reservation");
        String salaId = idSalaSelecionada();
        String horaInicio = textoCombo(inicio);
        String horaFim = textoCombo(fim);
        String assuntoTexto = assunto.getText() == null ? "" : assunto.getText().trim();
        String participantesTexto = participantes.getText() == null ? "" : participantes.getText().trim();
        if (reserva == null) {
            if (salaId == null) {
                situacao.setText("Selecione a sala.");
                return;
            }
            pedido.addProperty("room_id", salaId);
            pedido.addProperty("date", data.getText().trim());
            pedido.addProperty("start_time", horaInicio);
            pedido.addProperty("end_time", horaFim);
            pedido.addProperty("topic", assuntoTexto);
            pedido.addProperty("participants", participantesTexto);
        } else {
            pedido.addProperty("reservation_id", Interface.texto(reserva, "reservation_id"));
            pedido.addProperty("room_id", salaId == null || salaId.equals(Interface.texto(reserva, "room_id")) ? "" : salaId);
            String dia = data.getText().trim();
            pedido.addProperty("date", dia.equals(Interface.texto(reserva, "date")) ? "" : dia);
            pedido.addProperty("start_time", horaInicio.equals(Interface.texto(reserva, "start_time")) ? "" : horaInicio);
            pedido.addProperty("end_time", horaFim.equals(Interface.texto(reserva, "end_time")) ? "" : horaFim);
            pedido.addProperty("topic", assuntoTexto.equals(Interface.texto(reserva, "topic")) ? "" : assuntoTexto);
            pedido.addProperty("participants",
                    participantesTexto.equals(Interface.texto(reserva, "participants")) ? "" : participantesTexto);
        }
        if (!gui.validar(pedido, this)) {
            return;
        }
        salvar.setEnabled(false);
        situacao.setText("Salvando...");
        gui.executar(pedido, resposta -> {
            salvar.setEnabled(true);
            String status = Interface.texto(resposta, "status");
            if (status.equals("200") || status.equals("201")) {
                gui.status(reserva == null ? "Reserva criada." : "Reserva atualizada.");
                gui.painelReservas().recarregar();
                gui.painelSalas().recarregar();
                dispose();
            } else if (status.equals("401")) {
                dispose();
                gui.encerrarSessao();
            } else {
                situacao.setText(Interface.mensagem(resposta));
            }
        }, falha -> {
            salvar.setEnabled(true);
            situacao.setText("Resposta não confirmada. Consulte suas reservas antes de tentar novamente.");
        });
    }

    private JsonObject salaSelecionada() {
        int indice = sala.getSelectedIndex();
        return indice >= 0 && indice < salas.size() ? salas.get(indice) : null;
    }

    private String idSalaSelecionada() {
        JsonObject item = salaSelecionada();
        return item == null ? null : Interface.texto(item, "room_id");
    }

    private List<String> slotsDaSala(String roomId) {
        List<String> slots = new ArrayList<>();
        for (JsonObject item : salas) {
            if (roomId.equals(Interface.texto(item, "room_id"))) {
                JsonElement elemento = item.get("slots");
                if (elemento != null && elemento.isJsonArray()) {
                    JsonArray array = elemento.getAsJsonArray();
                    for (JsonElement slot : array) {
                        if (slot.isJsonPrimitive()) {
                            slots.add(slot.getAsString());
                        }
                    }
                }
            }
        }
        if (slots.isEmpty() && salaFixa != null && roomId.equals(Interface.texto(salaFixa, "room_id"))) {
            JsonElement elemento = salaFixa.get("slots");
            if (elemento != null && elemento.isJsonArray()) {
                for (JsonElement slot : elemento.getAsJsonArray()) {
                    if (slot.isJsonPrimitive()) {
                        slots.add(slot.getAsString());
                    }
                }
            }
        }
        return slots;
    }

    private static String textoCombo(JComboBox<String> combo) {
        Object selecionado = combo.getSelectedItem();
        return selecionado == null ? "" : selecionado.toString();
    }
}
