package servidor;

import comum.AreaTexto;
import comum.Datas;
import comum.RegistroMensagens;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import servidor.dao.BancoDAO;
import servidor.dao.SessionDAO;
import java.util.List;
import javax.swing.JTable;
import javax.swing.Timer;
import javax.swing.table.DefaultTableModel;
import servidor.services.Aplicacao;

public final class ServidorGUI extends JFrame {
    private static final long serialVersionUID = 1L;

    private final JTextField campoPorta = new JTextField("12345", 7);
    private final JButton botaoIniciar = new JButton("Iniciar");
    private final JButton botaoParar = new JButton("Parar");
    private final JLabel situacao = new JLabel("Parado");
    private final JTextArea area = AreaTexto.area();
    private final RegistroMensagens log;
    private final DefaultTableModel modeloLogados = new DefaultTableModel(
            new String[]{"Usuário", "E-mail", "Perfil", "Última atividade"}, 0) {
        @Override public boolean isCellEditable(int linha, int coluna) { return false; }
    };
    private final JLabel totalLogados = new JLabel("Servidor parado");
    private final Timer atualizacaoLogados = new Timer(1000, evento -> atualizarLogados());
    private SessionDAO sessoes;
    private boolean consultandoLogados;

    private ServidorTCP servidor;
    private FileChannel canal;
    private FileLock trava;
    private boolean ocupado;
    private boolean fecharDepois;

    public ServidorGUI() {
        super("Servidor de Reservas de Salas - protocolo 2.11.0");
        this.log = new RegistroMensagens(Path.of("servidor-log.txt"), AreaTexto.stream(area), "SERVIDOR");
        montar();
        botaoIniciar.addActionListener(evento -> iniciar());
        botaoParar.addActionListener(evento -> parar());
        botaoParar.setEnabled(false);
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent evento) {
                fecharDepois = true;
                if (!ocupado) parar();
            }
        });
        setMinimumSize(new Dimension(760, 460));
        setLocationRelativeTo(null);
        SwingUtilities.invokeLater(this::iniciar);
    }

    private void montar() {
        JPanel topo = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        JLabel rotuloPorta = new JLabel("Porta de escuta:");
        rotuloPorta.setLabelFor(campoPorta);
        topo.add(rotuloPorta);
        topo.add(campoPorta);
        topo.add(botaoIniciar);
        topo.add(botaoParar);
        topo.add(situacao);
        add(topo, BorderLayout.NORTH);

        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane rolagem = new JScrollPane(area);
        rolagem.setBorder(javax.swing.BorderFactory.createTitledBorder("Log do servidor"));
        JTable tabelaLogados = new JTable(modeloLogados);
        tabelaLogados.setAutoCreateRowSorter(true);
        tabelaLogados.setFillsViewportHeight(true);
        JPanel painelLogados = new JPanel(new BorderLayout(4, 4));
        painelLogados.setBorder(javax.swing.BorderFactory.createTitledBorder("Usuários logados"));
        painelLogados.add(totalLogados, BorderLayout.NORTH);
        painelLogados.add(new JScrollPane(tabelaLogados), BorderLayout.CENTER);
        painelLogados.add(new JLabel(" Atualização automática a cada segundo. A sessão permanece após desconectar."),
                BorderLayout.SOUTH);
        javax.swing.JSplitPane divisao = new javax.swing.JSplitPane(
                javax.swing.JSplitPane.VERTICAL_SPLIT, painelLogados, rolagem);
        divisao.setResizeWeight(0.35);
        divisao.setDividerLocation(180);
        add(divisao, BorderLayout.CENTER);

        JLabel rodape = new JLabel(" Banco: sistema.db   |   Timeout de inatividade: 300 s   |   "
                + "Uma thread por conexao   |   Log: servidor-log.txt");
        rodape.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(rodape, BorderLayout.SOUTH);
    }

    private void iniciar() {
        if (ocupado || servidor != null || fecharDepois) {
            return;
        }
        int porta;
        try {
            porta = Integer.parseInt(campoPorta.getText().trim());
            if (porta < 1024 || porta > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException ex) {
            InterfaceServidor.erro(this, "Porta invalida. Use um valor entre 1024 e 65535.");
            return;
        }
        ocupar("Iniciando…");
        new javax.swing.SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                try {
                    canal = FileChannel.open(Path.of("sistema.db.lock"),
                            StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                    trava = canal.tryLock();
                    if (trava == null) throw new IOException("Banco em uso por outro servidor");
                    BancoDAO banco = new BancoDAO();
                    banco.inicializar().ifPresent(log);
                    sessoes = new SessionDAO(banco);
                    servidor = new ServidorTCP(porta, new Aplicacao(banco), 300_000, log);
                    servidor.iniciar();
                    return null;
                } catch (Exception ex) {
                    fecharServidor();
                    fecharTrava();
                    throw ex;
                }
            }
            @Override protected void done() {
                ocupado = false;
                try {
                    get();
                    situacao.setText("Escutando na porta " + servidor.porta());
                    botaoParar.setEnabled(true);
                    log.accept("Servidor iniciado na porta " + servidor.porta() + ". Clientes ja podem conectar.");
                    atualizacaoLogados.start();
                    atualizarLogados();
                } catch (Exception ex) {
                    if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                    situacao.setText("Não foi possível iniciar");
                    botaoIniciar.setEnabled(true);
                    campoPorta.setEnabled(true);
                    Throwable causa = ex.getCause() == null ? ex : ex.getCause();
                    log.accept("Nao foi possivel iniciar o servidor: " + causa.getClass().getSimpleName());
                    if (!fecharDepois) InterfaceServidor.erro(ServidorGUI.this,
                            "Não foi possível iniciar o servidor. Confira a porta e se o banco já está em uso.\n"
                            + causa.getClass().getSimpleName() + ".");
                }
                if (fecharDepois) parar();
            }
        }.execute();
    }

    private void ocupar(String mensagem) {
        ocupado = true;
        situacao.setText(mensagem);
        botaoIniciar.setEnabled(false);
        botaoParar.setEnabled(false);
        campoPorta.setEnabled(false);
    }

    private void parar() {
        if (ocupado) return;
        atualizacaoLogados.stop();
        ocupar("Encerrando…");
        log.accept("Encerrando o servidor...");
        new javax.swing.SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() {
                fecharServidor();
                fecharTrava();
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    situacao.setText("Parado");
                    log.accept("Servidor encerrado.");
                } catch (Exception ex) {
                    if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                    situacao.setText("Falha ao encerrar; confira o log.");
                    log.accept("Falha ao encerrar: " + ex.getClass().getSimpleName());
                }
                ocupado = false;
                botaoIniciar.setEnabled(!fecharDepois);
                botaoParar.setEnabled(false);
                campoPorta.setEnabled(!fecharDepois);
                modeloLogados.setRowCount(0);
                totalLogados.setText("Servidor parado");
                if (fecharDepois) dispose();
            }
        }.execute();
    }

    private void atualizarLogados() {
        if (ocupado || servidor == null || consultandoLogados) return;
        ServidorTCP servidorConsultado = servidor;
        SessionDAO consulta = sessoes;
        consultandoLogados = true;
        new javax.swing.SwingWorker<List<SessionDAO.UsuarioLogado>, Void>() {
            @Override protected List<SessionDAO.UsuarioLogado> doInBackground() throws Exception {
                return consulta.listarLogados(Datas.RELOGIO.instant());
            }
            @Override protected void done() {
                consultandoLogados = false;
                if (ocupado || servidor != servidorConsultado) return;
                try {
                    List<SessionDAO.UsuarioLogado> usuarios = get();
                    modeloLogados.setRowCount(0);
                    for (SessionDAO.UsuarioLogado usuario : usuarios) {
                        modeloLogados.addRow(new Object[]{usuario.user(), usuario.email(), usuario.role(),
                                Datas.formatar(java.time.LocalDateTime.ofInstant(usuario.ultimoUso(), Datas.FUSO))});
                    }
                    totalLogados.setText("Sessões ativas: " + usuarios.size());
                } catch (Exception ex) {
                    if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                    totalLogados.setText("Não foi possível atualizar a lista. Tentando novamente…");
                }
            }
        }.execute();
    }

    private void fecharServidor() {
        if (servidor != null) {
            servidor.close();
            servidor = null;
        }
    }

    private void fecharTrava() {
        try {
            if (trava != null && trava.isValid()) {
                trava.release();
            }
        } catch (IOException ex) {
        }
        try {
            if (canal != null) {
                canal.close();
            }
        } catch (IOException ex) {
        }
        trava = null;
        canal = null;
    }

    private static final class InterfaceServidor {
        private InterfaceServidor() {
        }

        static void erro(java.awt.Component pai, String mensagem) {
            javax.swing.JOptionPane.showMessageDialog(pai, mensagem, "Servidor",
                    javax.swing.JOptionPane.ERROR_MESSAGE);
        }
    }
}
