package cliente;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

public final class DialogoSala extends JDialog {
    private static final long serialVersionUID = 1L;

    private final ClienteGUI gui;
    private final JsonObject sala;
    private final JTextField nome = new JTextField(24);
    private final JTextField capacidade = new JTextField(6);
    private final JTextField local = new JTextField(24);
    private final JTextField recursos = new JTextField(24);
    private final javax.swing.JCheckBox removerRecursos = new javax.swing.JCheckBox("Remover todos os recursos");
    private final JComboBox<String> estado = new JComboBox<>(new String[]{"active", "inactive"});
    private final PainelGradeHorarios grade = new PainelGradeHorarios();
    private final JLabel situacao = new JLabel(" ");
    private final JButton salvar = new JButton("Salvar");
    private final JButton cancelar = new JButton("Cancelar");

    public DialogoSala(ClienteGUI gui, JsonObject sala) {
        super(gui, sala == null ? "Nova sala" : "Editar sala", true);
        this.gui = gui;
        this.sala = sala;
        montar();
        if (sala == null) {
            estado.setSelectedItem("active");
            estado.setEnabled(false);
        } else {
            nome.setText(Interface.texto(sala, "name"));
            capacidade.setText(Interface.texto(sala, "capacity"));
            local.setText(Interface.texto(sala, "location"));
            recursos.setText(Interface.celula(sala.get("resources")));
            String status = Interface.texto(sala, "room_status");
            estado.setSelectedItem(status.isEmpty() ? "active" : status);
            grade.selecionar(lerSlots(sala));
        }
        salvar.addActionListener(evento -> salvar());
        cancelar.addActionListener(evento -> { if (salvar.isEnabled()) dispose(); });
        getRootPane().setDefaultButton(salvar);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        ApoioUI.dialogo(this, salvar::isEnabled);
        setLocationRelativeTo(gui);
    }

    private void montar() {
        setLayout(new BorderLayout(6, 6));
        ApoioUI.campo(nome, "name");
        ApoioUI.campo(capacidade, "capacity");
        ApoioUI.campo(local, "location");
        ApoioUI.campo(recursos, "resources");
        ApoioUI.campo(grade, "slots");
        grade.putClientProperty("avisoCampo", situacao);
        ApoioUI.estados(estado);
        Formulario form = new Formulario();
        form.campo("Nome:", nome);
        form.campo("Capacidade:", capacidade);
        form.campo("Local:", local);
        form.campo("Recursos (separados por virgula):", recursos);
        form.campo("Estado:", estado);
        if (sala == null) {
            form.componente(Interface.dica("A sala é criada como ativa. Recursos vazios significam nenhum recurso."));
        } else {
            removerRecursos.addActionListener(e -> recursos.setEnabled(!removerRecursos.isSelected()));
            form.componente(removerRecursos);
            form.componente(Interface.dica("<html>Recursos em branco e grade vazia mantêm os valores atuais.<br>Para substituir horários, marque a nova grade completa.</html>"));
        }
        JPanel conteudo = new JPanel(new BorderLayout(6, 6));
        conteudo.add(form, BorderLayout.NORTH);
        JPanel horarios = new JPanel(new BorderLayout(4, 4));
        horarios.add(grade.controles(), BorderLayout.NORTH);
        horarios.add(grade, BorderLayout.CENTER);
        conteudo.add(horarios, BorderLayout.CENTER);
        add(new javax.swing.JScrollPane(conteudo), BorderLayout.CENTER);

        JPanel rodape = new JPanel(new BorderLayout());
        JPanel botoes = new JPanel(ApoioUI.fluxo(FlowLayout.RIGHT, 5, 5));
        botoes.add(salvar);
        botoes.add(cancelar);
        rodape.add(botoes, BorderLayout.SOUTH);
        situacao.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        rodape.add(situacao, BorderLayout.NORTH);
        add(rodape, BorderLayout.SOUTH);
    }

    private void salvar() {
        if (!salvar.isEnabled()) return;
        JsonObject pedido = gui.pedido(sala == null ? "create_room" : "update_room");
        if (sala != null) {
            pedido.addProperty("room_id", Interface.texto(sala, "room_id"));
        }
        pedido.addProperty("name", nome.getText().trim());
        pedido.addProperty("capacity", capacidade.getText().trim());
        pedido.addProperty("location", local.getText().trim());
        pedido.add("resources", recursosJson());
        if (sala != null) {
            pedido.addProperty("room_status", (String) estado.getSelectedItem());
        }
        pedido.add("slots", grade.selecionadosJson());
        if (!gui.validar(pedido, this)) {
            return;
        }
        if (sala == null && grade.selecionados().isEmpty()) {
            situacao.setText("Marque pelo menos um horario de funcionamento.");
            return;
        }
        salvar.setEnabled(false);
        situacao.setText("Salvando...");
        gui.executar(pedido, resposta -> {
            salvar.setEnabled(true);
            String status = Interface.texto(resposta, "status");
            if (status.equals("200") || status.equals("201")) {
                gui.status(sala == null ? "Sala cadastrada." : "Sala atualizada.");
                gui.painelSalas().recarregar();
                gui.painelReservas().recarregarSalas();
                dispose();
            } else if (status.equals("401")) {
                dispose();
                gui.encerrarSessao();
            } else {
                situacao.setText(Interface.mensagem(resposta));
            }
        }, falha -> {
            salvar.setEnabled(true);
            situacao.setText("Resposta não confirmada. Consulte a sala antes de repetir a alteração.");
        });
    }

    private JsonArray recursosJson() {
        String texto = recursos.getText() == null ? "" : recursos.getText().trim();
        JsonArray array = new JsonArray();
        if (sala != null && removerRecursos.isSelected()) {
            array.add("0");
            return array;
        }
        if (texto.isEmpty()) return array;
        for (String item : texto.split(",")) {
            String valor = item.trim();
            if (!valor.isEmpty()) {
                array.add(valor);
            }
        }
        return array;
    }

    private static List<String> lerSlots(JsonObject sala) {
        return lerLista(sala, "slots");
    }

    private static List<String> lerLista(JsonObject objeto, String campo) {
        List<String> valores = new ArrayList<>();
        JsonElement elemento = objeto.get(campo);
        if (elemento != null && elemento.isJsonArray()) {
            for (JsonElement item : elemento.getAsJsonArray()) {
                if (item.isJsonPrimitive()) {
                    valores.add(item.getAsString());
                }
            }
        }
        return valores;
    }
}
