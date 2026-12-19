package servidor;

import java.lang.reflect.Field;
import java.net.ServerSocket;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;
import javax.swing.JButton;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import static servidor.Ferramentas.check;

public final class TestesInterfaceServidor {
    public static void main(String[] args) throws Exception {
        int porta;
        try (ServerSocket livre = new ServerSocket(0)) { porta = livre.getLocalPort(); }
        ServidorGUI gui = edt(() -> {
            ServidorGUI janela = new ServidorGUI();
            janela.addNotify();
            ((JTextField) campo(janela, "campoPorta")).setText(Integer.toString(porta));
            return janela;
        });
        try {
            aguardar(() -> !((Boolean) campo(gui, "ocupado")) && campo(gui, "servidor") != null, "Iniciar servidor");
            check(((ServidorTCP) campo(gui, "servidor")).porta() == porta, "Porta escolhida deve ser mantida");
            String token;
            try (var cliente = Ferramentas.cliente(porta)) {
                token = Ferramentas.texto(Ferramentas.esperar(cliente, Ferramentas.pedido("login", null,
                        "email", "admin@admin.com", "password", "admin"), "200", comum.Mensagens.LOGIN), "token");
            }
            aguardar(() -> ((javax.swing.table.DefaultTableModel) campo(gui, "modeloLogados")).getRowCount() == 1,
                    "Login deve aparecer automaticamente, mesmo depois de fechar o socket");
            edt(() -> {
                var modelo = (javax.swing.table.DefaultTableModel) campo(gui, "modeloLogados");
                check(modelo.getValueAt(0, 0).equals("admin") && modelo.getColumnCount() == 4,
                        "Lista exibe usuario, email, perfil e atividade, sem token ou senha");
                gui.setSize(1000, 660);
                gui.validate();
                Ferramentas.renderizar((javax.swing.JComponent) gui.getContentPane(), 1000, 660,
                        Path.of("servidor-interface.png"));
                return null;
            });
            try (var cliente = Ferramentas.cliente(porta)) {
                Ferramentas.esperar(cliente, Ferramentas.pedido("logout", token), "200", comum.Mensagens.LOGOUT);
            }
            aguardar(() -> ((javax.swing.table.DefaultTableModel) campo(gui, "modeloLogados")).getRowCount() == 0,
                    "Logout deve sair da lista automaticamente");
            edt(() -> {
                ((JButton) campo(gui, "botaoParar")).doClick();
                check((Boolean) campo(gui, "ocupado"), "Parada deve retornar à interface antes de concluir I/O");
                return null;
            });
            aguardar(() -> !((Boolean) campo(gui, "ocupado")), "Parar servidor");
            check(campo(gui, "servidor") == null, "Parada deve liberar o servidor");
            try (FileChannel canal = FileChannel.open(Path.of("sistema.db.lock"), StandardOpenOption.WRITE);
                    var trava = canal.tryLock()) {
                check(trava != null, "Parada deve liberar a trava do banco");
            }
            edt(() -> {
                ((JButton) campo(gui, "botaoIniciar")).doClick();
                check((Boolean) campo(gui, "ocupado"), "Início deve executar em segundo plano");
                gui.dispatchEvent(new java.awt.event.WindowEvent(gui, java.awt.event.WindowEvent.WINDOW_CLOSING));
                return null;
            });
            aguardar(() -> !gui.isDisplayable() && !((Boolean) campo(gui, "ocupado")), "Fechar durante inicialização");
            check(campo(gui, "servidor") == null && campo(gui, "trava") == null,
                    "Fechar durante início deve aguardar e liberar os recursos");
        } finally {
            edt(() -> { gui.dispatchEvent(new java.awt.event.WindowEvent(gui, java.awt.event.WindowEvent.WINDOW_CLOSING)); return null; });
            aguardar(() -> !((Boolean) campo(gui, "ocupado")), "Encerramento de teste");
        }
        System.out.println("Interface servidor: " + Ferramentas.verificacoes + " verificacoes aprovadas.");
    }
    private static Object campo(Object alvo, String nome) {
        try {
            Field f = alvo.getClass().getDeclaredField(nome);
            f.setAccessible(true);
            return f.get(alvo);
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
    private static <T> T edt(Callable<T> acao) throws Exception {
        FutureTask<T> tarefa = new FutureTask<>(acao);
        SwingUtilities.invokeAndWait(tarefa);
        return tarefa.get();
    }
    private static void aguardar(BooleanSupplier condicao, String mensagem) throws Exception {
        long limite = System.nanoTime() + 30_000_000_000L;
        while (!edt(condicao::getAsBoolean)) {
            if (System.nanoTime() > limite) throw new AssertionError("Tempo esgotado: " + mensagem);
            Thread.sleep(20);
        }
    }
}
