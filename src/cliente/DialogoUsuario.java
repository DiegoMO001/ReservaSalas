package cliente;

import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

public final class DialogoUsuario extends JDialog {
    private static final long serialVersionUID = 1L;

    private final ClienteGUI gui;
    private final JsonObject alvo;
    private final JTextField usuario = new JTextField(20);
    private final JPasswordField senha = new JPasswordField(20);
    private final JComboBox<String> perfil = new JComboBox<>(new String[]{"user", "admin"});
    private final JLabel situacao = new JLabel(" ");
    private final JButton salvar = new JButton("Salvar");

    public DialogoUsuario(ClienteGUI gui, JsonObject alvo) {
        super(gui, "Editar usuario", true);
        this.gui = gui;
        this.alvo = alvo;
        montar();
        usuario.setText(Interface.texto(alvo, "user"));
        perfil.setSelectedItem(Interface.texto(alvo, "role"));
        salvar.addActionListener(evento -> salvar());
        getRootPane().setDefaultButton(salvar);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        ApoioUI.dialogo(this, salvar::isEnabled);
        setLocationRelativeTo(gui);
    }

    private void montar() {
        setLayout(new BorderLayout(6, 6));
        ApoioUI.campo(usuario, "user");
        ApoioUI.campo(senha, "password");
        ApoioUI.estados(perfil);
        Formulario form = new Formulario();
        form.campo("Usuario alvo:", new JLabel(Interface.texto(alvo, "user")
                + "  (" + Interface.texto(alvo, "email") + ")"));
        form.campo("Novo usuario:", usuario);
        form.campo("Nova senha:", senha);
        form.campo("Perfil:", perfil);
        form.componente(Interface.dica("Deixe como esta para nao alterar. O ultimo admin nao pode ser rebaixado."));
        add(form, BorderLayout.CENTER);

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
    }

    private void salvar() {
        if (!salvar.isEnabled()) return;
        String originalUsuario = Interface.texto(alvo, "user");
        String originalPerfil = Interface.texto(alvo, "role");
        String novoUsuario = usuario.getText() == null ? ""
                : usuario.getText().trim().toLowerCase(Locale.ROOT);
        String novaSenha = new String(senha.getPassword());
        String novoPerfil = (String) perfil.getSelectedItem();
        JsonObject pedido = gui.pedido("admin_update_user");
        pedido.addProperty("target_user", originalUsuario);
        pedido.addProperty("user", novoUsuario.equals(originalUsuario) ? "" : novoUsuario);
        pedido.addProperty("password", novaSenha);
        pedido.addProperty("role", novoPerfil.equals(originalPerfil) ? "" : novoPerfil);
        if (!gui.validar(pedido, this)) {
            return;
        }
        salvar.setEnabled(false);
        situacao.setText("Salvando...");
        gui.executar(pedido, resposta -> {
            salvar.setEnabled(true);
            String status = Interface.texto(resposta, "status");
            if (status.equals("200")) {
                gui.carregarPerfil();
                dispose();
            } else if (status.equals("401")) {
                dispose();
                gui.encerrarSessao();
            } else {
                situacao.setText(Interface.mensagem(resposta));
            }
        }, falha -> {
            salvar.setEnabled(true);
            situacao.setText("Falha de comunicacao; tente novamente.");
        });
    }
}
