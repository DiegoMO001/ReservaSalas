package cliente;

import com.google.gson.JsonObject;
import comum.JsonUtil;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

public final class DialogoLogin extends JDialog {
    private static final long serialVersionUID = 1L;

    private final ClienteGUI gui;
    private final JTextField emailLogin = new JTextField(22);
    private final JPasswordField senhaLogin = new JPasswordField(22);
    private final JTextField usuarioCadastro = new JTextField(22);
    private final JTextField emailCadastro = new JTextField(22);
    private final JPasswordField senhaCadastro = new JPasswordField(22);
    private final JLabel status = new JLabel(" ");
    private final JTabbedPane abas = new JTabbedPane();
    private final JButton entrar = new JButton("Entrar");
    private final JButton cadastrar = new JButton("Cadastrar");

    public DialogoLogin(ClienteGUI gui) {
        super(gui, "Acesso ao sistema", true);
        this.gui = gui;
        montar();
        entrar.addActionListener(evento -> login());
        cadastrar.addActionListener(evento -> cadastrar());
        senhaLogin.addActionListener(evento -> login());
        senhaCadastro.addActionListener(evento -> cadastrar());
        getRootPane().setDefaultButton(entrar);
        abas.addChangeListener(e -> {
            getRootPane().setDefaultButton(abas.getSelectedIndex() == 0 ? entrar : cadastrar);
            status.setText(" ");
        });
        entrar.setMnemonic('E');
        cadastrar.setMnemonic('C');
        status.setForeground(new Color(150, 30, 30));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        ApoioUI.dialogo(this, entrar::isEnabled);
        setLocationRelativeTo(gui);
    }

    private void montar() {
        JPanel topo = new JPanel(new BorderLayout());
        topo.setBorder(BorderFactory.createEmptyBorder(10, 14, 4, 14));
        JLabel titulo = new JLabel("Sistema de Reserva de Salas");
        titulo.setFont(titulo.getFont().deriveFont(java.awt.Font.BOLD, 14f));
        topo.add(titulo, BorderLayout.NORTH);
        topo.add(new JLabel("Entre com sua conta ou cadastre-se."), BorderLayout.SOUTH);
        add(topo, BorderLayout.NORTH);

        ApoioUI.campo(emailLogin, "email");
        ApoioUI.campo(senhaLogin, "password");
        ApoioUI.campo(usuarioCadastro, "user");
        ApoioUI.campo(emailCadastro, "email");
        ApoioUI.campo(senhaCadastro, "password");
        JPanel painelLogin = new JPanel(new BorderLayout(6, 6));
        painelLogin.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        Formulario formLogin = new Formulario();
        formLogin.campo("Email:", emailLogin);
        formLogin.campo("Senha:", senhaLogin);
        painelLogin.add(formLogin, BorderLayout.CENTER);
        JPanel botoesLogin = new JPanel(ApoioUI.fluxo(FlowLayout.RIGHT, 5, 5));
        botoesLogin.add(entrar);
        painelLogin.add(botoesLogin, BorderLayout.SOUTH);

        JPanel painelCadastro = new JPanel(new BorderLayout(6, 6));
        painelCadastro.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        Formulario formCadastro = new Formulario();
        formCadastro.campo("Usuario:", usuarioCadastro);
        formCadastro.campo("Email:", emailCadastro);
        formCadastro.campo("Senha:", senhaCadastro);
        formCadastro.componente(Interface.dica("Usuario: apenas letras minusculas. Email: ate 100 caracteres, minusculo."));
        formCadastro.componente(Interface.dica("Senha: 1 a 20 letras ou números, sem espaços ou símbolos."));
        painelCadastro.add(formCadastro, BorderLayout.CENTER);
        JPanel botoesCadastro = new JPanel(ApoioUI.fluxo(FlowLayout.RIGHT, 5, 5));
        botoesCadastro.add(cadastrar);
        painelCadastro.add(botoesCadastro, BorderLayout.SOUTH);

        abas.addTab("Entrar", painelLogin);
        abas.addTab("Cadastrar", painelCadastro);
        add(abas, BorderLayout.CENTER);

        JPanel rodape = new JPanel(new BorderLayout());
        rodape.setBorder(BorderFactory.createEmptyBorder(0, 14, 10, 14));
        rodape.add(status, BorderLayout.CENTER);
        JButton ajuda = new JButton("Ajuda");
        ajuda.addActionListener(e -> Interface.info(this,
                "Administrador inicial: admin@admin.com / admin.\nProtocolo de comunicação: 2.9.1."));
        rodape.add(ajuda, BorderLayout.SOUTH);
        add(rodape, BorderLayout.SOUTH);
    }

    private void login() {
        if (!entrar.isEnabled()) return;
        String email = normalizar(emailLogin.getText());
        String senha = new String(senhaLogin.getPassword());
        JsonObject pedido = JsonUtil.requisicao("login");
        pedido.addProperty("email", email);
        pedido.addProperty("password", senha);
        if (!gui.validar(pedido, abas.getSelectedComponent())) {
            return;
        }
        bloquear(true, "Entrando...");
        gui.executar(pedido, resposta -> {
            bloquear(false, "");
            String situacao = Interface.texto(resposta, "status");
            if (situacao.equals("200")) {
                gui.entrar(Interface.texto(resposta, "token"), Interface.texto(resposta, "role"));
                dispose();
            } else if (situacao.equals("409")) {
                status.setText(Interface.mensagem(resposta)
                        + " - faca logout no outro cliente ou aguarde 30 minutos.");
            } else {
                status.setText(Interface.mensagem(resposta));
            }
        }, falha -> {
            bloquear(false, "Falha de comunicacao: a resposta nao foi confirmada.");
            gui.erroComunicacao(falha);
        });
    }

    private void cadastrar() {
        if (!cadastrar.isEnabled()) return;
        String usuario = normalizar(usuarioCadastro.getText());
        String email = normalizar(emailCadastro.getText());
        String senha = new String(senhaCadastro.getPassword());
        JsonObject pedido = JsonUtil.requisicao("register");
        pedido.addProperty("user", usuario);
        pedido.addProperty("email", email);
        pedido.addProperty("password", senha);
        if (!gui.validar(pedido, abas.getSelectedComponent())) {
            return;
        }
        bloquear(true, "Cadastrando...");
        gui.executar(pedido, resposta -> {
            bloquear(false, "");
            String situacao = Interface.texto(resposta, "status");
            if (situacao.equals("201")) {
                emailLogin.setText(email);
                senhaLogin.setText("");
                abas.setSelectedIndex(0);
                status.setForeground(new Color(20, 110, 20));
                status.setText("Cadastro realizado. Faca login para continuar.");
                SwingUtilities.invokeLater(() -> emailLogin.requestFocusInWindow());
            } else {
                status.setForeground(new Color(150, 30, 30));
                status.setText(Interface.mensagem(resposta));
            }
        }, falha -> {
            bloquear(false, "Falha de comunicacao: a resposta nao foi confirmada.");
            gui.erroComunicacao(falha);
        });
    }

    private void bloquear(boolean bloqueado, String mensagem) {
        abas.setEnabled(!bloqueado);
        status.setForeground(new Color(150, 30, 30));
        entrar.setEnabled(!bloqueado);
        cadastrar.setEnabled(!bloqueado);
        if (!mensagem.isEmpty()) {
            status.setForeground(new Color(150, 30, 30));
            status.setText(mensagem);
        }
    }

    private static String normalizar(String texto) {
        return texto == null ? "" : texto.trim().toLowerCase(Locale.ROOT);
    }
}
