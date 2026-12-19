package cliente;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import comum.ErroProtocolo;
import comum.JsonUtil;
import comum.RegistroMensagens;
import comum.Validacao;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import comum.AreaTexto;

public final class ClienteGUI extends JFrame {
    private static final long serialVersionUID = 1L;

    private final String ip;
    private final int porta;
    private final Comunicacao comunicacao;
    private final RegistroMensagens log;
    private final JTextArea areaLog;
    private final JLabel rotuloSessao = new JLabel("Nao autenticado");
    private final JLabel rotuloConexao = new JLabel();
    private final JLabel barraStatus = new JLabel("Pronto");
    private final JTabbedPane abas = new JTabbedPane();
    private final PainelSalas painelSalas;
    private final PainelReservas painelReservas;
    private final PainelConta painelConta;
    private final PainelAdmin painelAdmin;
    private final PainelLog painelLog;
    private final List<JsonObject> salaCache = new ArrayList<>();

    private long sessao;
    private boolean encerrada;
    private String token;
    private String usuario;
    private String email;
    private String perfil;
    private String criadoEm;

    public ClienteGUI(String ip, int porta) {
        super("Reserva de Salas");
        this.ip = ip;
        this.porta = porta;
        this.areaLog = AreaTexto.area();
        this.log = new RegistroMensagens(Path.of("cliente-log.txt"), AreaTexto.stream(areaLog), "CLIENTE");
        this.comunicacao = new Comunicacao(ip, porta, linha -> {
            log.accept(linha);
            String estado = linha.startsWith("CONEXAO aberta") || linha.startsWith("RECEBIDO") ? "conectado"
                    : linha.startsWith("SEM RESPOSTA") ? "reconectando…"
                    : linha.startsWith("FALHA") ? "resposta não confirmada" : null;
            if (estado != null) javax.swing.SwingUtilities.invokeLater(
                    () -> rotuloConexao.setText(ip + ":" + porta + " · " + estado));
        });
        this.painelSalas = new PainelSalas(this);
        this.painelReservas = new PainelReservas(this);
        this.painelConta = new PainelConta(this);
        this.painelAdmin = new PainelAdmin(this);
        this.painelLog = new PainelLog(areaLog);
        montar();
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent evento) {
                sairDoPrograma();
            }

            @Override
            public void windowClosed(WindowEvent evento) {
                encerrada = true;
                new SwingWorker<Void, Void>() {
                    @Override protected Void doInBackground() { comunicacao.close(); return null; }
                }.execute();
            }
        });
        setMinimumSize(new Dimension(900, 640));
        setSize(1180, 720);
        setLocationRelativeTo(null);
    }

    private void montar() {
        setJMenuBar(menu());

        JPanel cabecalho = new JPanel(new BorderLayout());
        cabecalho.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JPanel titulo = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 10, 0));
        JLabel nome = new JLabel("Sistema Inteligente de Reserva de Salas");
        nome.setFont(nome.getFont().deriveFont(Font.BOLD, 16f));
        titulo.add(nome);
        titulo.add(rotuloConexao);
        cabecalho.add(titulo, BorderLayout.NORTH);

        JPanel sessao = new JPanel(ApoioUI.fluxo(FlowLayout.RIGHT, 8, 0));
        sessao.add(rotuloSessao);
        JButton atualizar = new JButton("Atualizar perfil");
        atualizar.addActionListener(evento -> atualizarPerfil());
        sessao.add(atualizar);
        JButton sair = new JButton("Sair");
        sair.addActionListener(evento -> sairDoPrograma());
        sessao.add(sair);
        cabecalho.add(sessao, BorderLayout.SOUTH);
        add(cabecalho, BorderLayout.NORTH);

        abas.addTab("Salas", painelSalas);
        abas.addTab("Reservas", painelReservas);
        abas.addTab("Minha conta", painelConta);
        abas.addTab("Administracao", painelAdmin);
        abas.addTab("Log", painelLog);
        abas.remove(painelAdmin);
        add(abas, BorderLayout.CENTER);

        barraStatus.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        barraStatus.setForeground(new Color(60, 60, 60));
        add(barraStatus, BorderLayout.SOUTH);

        rotuloConexao.setText(ip + ":" + porta);
        rotuloConexao.setForeground(new Color(90, 90, 90));
    }

    private JMenuBar menu() {
        JMenuBar barra = new JMenuBar();
        JMenu sessao = new JMenu("Sessao");
        JMenuItem atualizar = new JMenuItem("Atualizar perfil");
        atualizar.addActionListener(evento -> atualizarPerfil());
        sessao.add(atualizar);
        JMenuItem logout = new JMenuItem("Encerrar sessão");
        logout.addActionListener(evento -> logout(false));
        sessao.add(logout);
        sessao.addSeparator();
        JMenuItem sair = new JMenuItem("Sair do programa");
        sair.addActionListener(evento -> sairDoPrograma());
        sessao.add(sair);
        barra.add(sessao);

        JMenu ajuda = new JMenu("Ajuda");
        JMenuItem sobre = new JMenuItem("Sobre");
        sobre.addActionListener(evento -> Interface.info(this,
                "Cliente Swing do protocolo de reserva de salas 2.11.0.\n"
                        + "Transporte TCP, mensagens JSON em uma linha terminada por LF.\n"
                        + "Horarios no codigo da UTFPR (dia + turno + aula)."));
        ajuda.add(sobre);
        barra.add(ajuda);
        return barra;
    }

    public void conectar(Consumer<Boolean> concluido) {
        rotuloConexao.setText(ip + ":" + porta + " · conectando…");
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws IOException {
                comunicacao.conectar();
                return null;
            }
            @Override protected void done() {
                if (!isDisplayable()) return;
                try {
                    get();
                    concluido.accept(true);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    concluido.accept(false);
                } catch (ExecutionException ex) {
                    rotuloConexao.setText(ip + ":" + porta + " · sem conexão");
                    Interface.erro(ClienteGUI.this, "Conexão",
                            "Não foi possível conectar. Confira o IP, a porta e se o servidor está em execução.");
                    concluido.accept(false);
                }
            }
        }.execute();
    }

    public void abrirLogin() {
        limparSessao();
        DialogoLogin dialogo = new DialogoLogin(this);
        dialogo.setVisible(true);
        if (token == null) {
            dispose();
            return;
        }
        atualizarRotuloSessao();
        carregarPerfil();
    }

    void entrar(String token, String perfil) {
        this.token = token;
        this.perfil = perfil;
        log.accept("Login confirmado; perfil informado pelo servidor: " + perfil);
    }

    void carregarPerfil() {
        executar(pedido("read_user"), resposta -> {
            if (sucesso(resposta)) {
                usuario = Interface.texto(resposta, "user");
                email = Interface.texto(resposta, "email");
                perfil = Interface.texto(resposta, "role");
                criadoEm = Interface.texto(resposta, "created_at");
                atualizarRotuloSessao();
                atualizarAdministracao();
                painelConta.atualizar();
                painelSalas.recarregar();
                painelReservas.recarregarSalas();
                painelReservas.recarregar();
                if (admin()) {
                    painelAdmin.recarregar();
                }
            } else {
                tratarErro(resposta);
            }
        }, this::erroComunicacao);
    }

    void atualizarPerfil() {
        if (token == null) {
            return;
        }
        executar(pedido("read_user"), resposta -> {
            if (!sucesso(resposta)) {
                tratarErro(resposta);
                return;
            }
            usuario = Interface.texto(resposta, "user");
            email = Interface.texto(resposta, "email");
            perfil = Interface.texto(resposta, "role");
            criadoEm = Interface.texto(resposta, "created_at");
            atualizarRotuloSessao();
            atualizarAdministracao();
            painelConta.atualizar();
            barraStatus.setText("Perfil atualizado.");
        }, this::erroComunicacao);
    }

    private void atualizarRotuloSessao() {
        if (token == null) {
            rotuloSessao.setText("Nao autenticado");
            return;
        }
        if (usuario == null) {
            rotuloSessao.setText("Conectado; carregando perfil...   ");
            return;
        }
        rotuloSessao.setText("Usuario: " + usuario + " (" + ApoioUI.estado(perfil) + ")   ");
    }

    private void atualizarAdministracao() {
        int indice = abas.indexOfComponent(painelAdmin);
        if (admin() && indice < 0) {
            int indiceLog = abas.indexOfComponent(painelLog);
            abas.insertTab("Administracao", null, painelAdmin, null,
                    indiceLog < 0 ? abas.getTabCount() : indiceLog);
        } else if (!admin() && indice >= 0) {
            abas.remove(painelAdmin);
        }
    }

    public boolean admin() {
        return "admin".equals(perfil) && token != null;
    }

    public boolean ativo() {
        return token != null;
    }

    public String usuario() {
        return usuario == null ? "" : usuario;
    }

    public String email() {
        return email == null ? "" : email;
    }

    public String perfil() {
        return perfil == null ? "" : perfil;
    }

    public String criadoEm() {
        return criadoEm == null ? "" : criadoEm;
    }

    public JsonObject pedido(String op) {
        JsonObject pedido = JsonUtil.requisicao(op);
        if (token != null && !op.equals("register") && !op.equals("login")) {
            pedido.addProperty("token", token);
        }
        return pedido;
    }

    /**
     * Valida no cliente apenas o que a secao 4 permite decidir sem o servidor.
     * O servidor continua sendo a autoridade final.
     */
    public boolean validar(JsonObject pedido, Component pai) {
        try {
            Validacao.validar(pedido);
            return true;
        } catch (ErroProtocolo ex) {
            if (!(pai instanceof java.awt.Container container)
                    || !ApoioUI.indicarErro(container, pedido, ex.getMessage())) {
                Interface.erro(pai, "Dados invalidos", ex.getMessage());
            }
            return false;
        }
    }

    public void executar(JsonObject pedido, Consumer<JsonObject> resposta, Consumer<Throwable> falha) {
        long sessaoAtual = sessao;
        new SwingWorker<JsonObject, Void>() {
            @Override
            protected JsonObject doInBackground() throws Exception {
                return comunicacao.enviar(pedido);
            }

            @Override
            protected void done() {
                if (encerrada || sessaoAtual != sessao) return;
                try {
                    resposta.accept(get());
                } catch (ExecutionException ex) {
                    falha.accept(ex.getCause() == null ? ex : ex.getCause());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    falha.accept(ex);
                }
            }
        }.execute();
    }

    public void requisitar(JsonObject pedido, Consumer<JsonObject> sucesso) {
        requisitar(pedido, sucesso, null);
    }

    public void requisitar(JsonObject pedido, Consumer<JsonObject> sucesso, Consumer<JsonObject> erro) {
        if (!validar(pedido, this)) {
            return;
        }
        executar(pedido, resposta -> {
            if (sucesso(resposta)) {
                sucesso.accept(resposta);
            } else {
                tratarErro(resposta);
                if (erro != null) {
                    erro.accept(resposta);
                }
            }
        }, this::erroComunicacao);
    }

    public static boolean sucesso(JsonObject resposta) {
        String status = Interface.texto(resposta, "status");
        return status.equals("200") || status.equals("201");
    }

    void tratarErro(JsonObject resposta) {
        String status = Interface.texto(resposta, "status");
        String mensagem = Interface.mensagem(resposta);
        if (status.equals("401")) {
            Interface.erro(this, "Sessao encerrada", mensagem);
            encerrarSessao();
            return;
        }
        Interface.erro(this, "Operacao recusada", mensagem);
        if (status.equals("403")) {
            atualizarPerfil();
        } else if (status.equals("404")) {
            recarregarTudo();
        }
    }

    public void erroComunicacao(Throwable falha) {
        Interface.erro(this, "Falha de comunicacao",
                "A resposta nao foi confirmada.\n" + (falha == null ? "" : falha.getMessage())
                        + "\n\nConfira os dados no sistema antes de repetir uma alteração.");
    }

    void encerrarSessao() {
        if (token == null) {
            return;
        }
        log.accept("Token descartado; voltando ao login.");
        limparSessao();
        atualizarRotuloSessao();
        atualizarAdministracao();
        painelSalas.limpar();
        painelReservas.limpar();
        painelAdmin.limpar();
        painelConta.atualizar();
        abrirLogin();
    }

    private void limparSessao() {
        sessao++;
        token = null;
        usuario = null;
        email = null;
        perfil = null;
        criadoEm = null;
    }

    void recarregarTudo() {
        if (token == null) {
            return;
        }
        painelSalas.recarregar();
        painelReservas.recarregar();
        if (admin()) {
            painelAdmin.recarregar();
        }
    }

    void atualizarSalasCache(JsonArray salas) {
        salaCache.clear();
        for (JsonElement sala : salas) {
            if (sala.isJsonObject()) {
                salaCache.add(sala.getAsJsonObject());
            }
        }
        painelReservas.atualizarSalas(salaCache);
    }

    public List<JsonObject> salas() {
        return List.copyOf(salaCache);
    }

    public PainelSalas painelSalas() {
        return painelSalas;
    }

    public PainelReservas painelReservas() {
        return painelReservas;
    }

    public PainelAdmin painelAdmin() {
        return painelAdmin;
    }

    public void status(String mensagem) {
        barraStatus.setText(mensagem);
    }

    public JFrame janela() {
        return this;
    }

    /**
     * Logout do menu: so descarta o token depois do logout_response (200 ou
     * 401); se a conexao cair, mantem a sessao e avisa (regras 3.10 e 1.11).
     */
    void logout(boolean fecharDepois) {
        if (token == null) {
            if (fecharDepois) {
                dispose();
            }
            return;
        }
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        executar(pedido("logout"), resposta -> {
            setCursor(java.awt.Cursor.getDefaultCursor());
            String status = Interface.texto(resposta, "status");
            if (status.equals("200") || status.equals("401")) {
                log.accept("Logout confirmado (" + status + "); token descartado.");
                if (fecharDepois) {
                    limparSessao();
                    dispose();
                } else {
                    encerrarSessao();
                }
            } else {
                setCursor(java.awt.Cursor.getDefaultCursor());
                Interface.erro(this, "Logout nao confirmado",
                        Interface.mensagem(resposta) + "\nA sessao continua ativa; tente novamente.");
            }
        }, falha -> {
            setCursor(java.awt.Cursor.getDefaultCursor());
            if (fecharDepois) {
                boolean sair = Interface.confirma(this, "Nao foi possivel confirmar o logout.\n"
                        + "A sessao continuara ativa por ate 30 minutos. Fechar mesmo assim?");
                if (sair) {
                    dispose();
                }
            } else {
                erroComunicacao(falha);
            }
        });
    }

    private void sairDoPrograma() {
        if (token == null) {
            dispose();
            return;
        }
        int opcao = JOptionPane.showConfirmDialog(this,
                "Deseja encerrar a sessao e sair?", "Sair",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (opcao == JOptionPane.YES_OPTION) {
            logout(true);
        }
    }

    static String pedirSenha(Component pai, String titulo, String mensagem) {
        JPasswordField campo = new JPasswordField(15);
        JPanel painel = new JPanel(new BorderLayout(4, 4));
        painel.add(ApoioUI.rotulo(mensagem, campo), BorderLayout.NORTH);
        painel.add(campo, BorderLayout.CENTER);
        int opcao = JOptionPane.showConfirmDialog(pai, painel, titulo,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (opcao != JOptionPane.OK_OPTION) {
            return null;
        }
        return new String(campo.getPassword());
    }
}
