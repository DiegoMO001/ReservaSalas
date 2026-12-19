package cliente;

import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

public final class PainelConta extends JPanel {
    private static final long serialVersionUID = 1L;

    private final ClienteGUI gui;
    private final JLabel usuario = new JLabel("-");
    private final JLabel email = new JLabel("-");
    private final JLabel perfil = new JLabel("-");
    private final JLabel criadoEm = new JLabel("-");
    private final JTextField novoUsuario = new JTextField(20);
    private final JPasswordField novaSenha = new JPasswordField(20);
    private final JPasswordField confirmacao = new JPasswordField(20);

    private final JButton salvar = new JButton("Salvar alterações");

    public PainelConta(ClienteGUI gui) {
        super(new BorderLayout(6, 6));
        this.gui = gui;
        montar();
    }

    private void montar() {
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        Formulario dados = new Formulario();
        dados.campo("Usuario:", usuario);
        dados.campo("Email:", email);
        dados.campo("Perfil:", perfil);
        dados.campo("Cadastro criado em:", criadoEm);
        dados.componente(Interface.dica("O email nao pode ser alterado depois do cadastro."));
        add(dados, BorderLayout.NORTH);

        ApoioUI.campo(novoUsuario, "user");
        ApoioUI.campo(novaSenha, "password");
        Formulario alteracao = new Formulario();
        alteracao.componente(new JLabel("Alterar cadastro (deixe em branco o que nao deve mudar):"));
        alteracao.campo("Novo usuario:", novoUsuario);
        alteracao.campo("Nova senha:", novaSenha);
        alteracao.campo("Confirmar senha:", confirmacao);
        alteracao.componente(Interface.dica("Usuario: so letras minusculas. Senha: letras e numeros, ate 20."));
        add(alteracao, BorderLayout.CENTER);

        JPanel acoes = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 6, 4));

        salvar.addActionListener(evento -> salvar());
        JButton excluir = new JButton("Excluir minha conta");
        excluir.addActionListener(evento -> excluir());
        acoes.add(salvar);
        acoes.add(excluir);
        add(acoes, BorderLayout.SOUTH);
    }

    public void atualizar() {
        usuario.setText(gui.usuario().isEmpty() ? "-" : gui.usuario());
        email.setText(gui.email().isEmpty() ? "-" : gui.email());
        perfil.setText(gui.perfil().isEmpty() ? "-" : ApoioUI.estado(gui.perfil()));
        criadoEm.setText(gui.criadoEm().isEmpty() ? "-" : gui.criadoEm());
        if (!gui.ativo()) {
            salvar.setEnabled(true);
            novoUsuario.setText("");
            novaSenha.setText("");
            confirmacao.setText("");
        }
    }

    private void salvar() {
        if (!gui.ativo() || !salvar.isEnabled()) {
            return;
        }
        String nome = novoUsuario.getText().trim();
        String senha = new String(novaSenha.getPassword());
        String confere = new String(confirmacao.getPassword());
        if (nome.isEmpty() && senha.isEmpty()) {
            Interface.info(this, "Informe um novo usuario ou uma nova senha.\n"
                    + "Campos em branco mantem o valor atual.");
            return;
        }
        if (!senha.equals(confere)) {
            ApoioUI.erroCampo(confirmacao, "A confirmação da senha não confere.");
            confirmacao.requestFocusInWindow();
            return;
        }
        JsonObject pedido = gui.pedido("update_user");
        pedido.addProperty("user", nome.toLowerCase(java.util.Locale.ROOT));
        pedido.addProperty("password", senha);
        if (!gui.validar(pedido, this)) return;
        salvar.setEnabled(false);
        gui.executar(pedido, resposta -> {
            salvar.setEnabled(true);
            if (!ClienteGUI.sucesso(resposta)) {
                gui.tratarErro(resposta);
                return;
            }
            Interface.info(this, Interface.texto(resposta, "message"));
            novoUsuario.setText("");
            novaSenha.setText("");
            confirmacao.setText("");
            gui.carregarPerfil();
        }, falha -> {
            salvar.setEnabled(true);
            gui.erroComunicacao(falha);
        });
    }

    private void excluir() {
        if (!gui.ativo()) {
            return;
        }
        String senha = ClienteGUI.pedirSenha(this, "Excluir conta",
                "Confirme a senha atual para excluir a conta:");
        if (senha == null) {
            return;
        }
        if (!Interface.confirma(this, "Excluir a conta definitivamente?\n"
                + "Todas as suas reservas (passadas e futuras) serao apagadas.")) {
            return;
        }
        JsonObject pedido = gui.pedido("delete_user");
        pedido.addProperty("password", senha);
        gui.requisitar(pedido, resposta -> {
            Interface.info(this, Interface.texto(resposta, "message"));
            gui.encerrarSessao();
        });
    }
}
