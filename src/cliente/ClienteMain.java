package cliente;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class ClienteMain {
    private ClienteMain() {
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ex) {
            // Mantem o look and feel padrao.
        }
        SwingUtilities.invokeLater(ClienteMain::abrirConexao);
    }

    private static void abrirConexao() {
        String[] configuracao = DialogoConexao.abrir(null);
        if (configuracao == null) return;
        ClienteGUI gui;
        try {
            gui = new ClienteGUI(configuracao[0], Integer.parseInt(configuracao[1]));
        } catch (RuntimeException ex) {
            Interface.erro(null, "Cliente", "Não foi possível criar a janela: " + ex.getMessage());
            return;
        }
        gui.setVisible(true);
        gui.conectar(conectado -> {
            if (conectado) {
                gui.abrirLogin();
            } else {
                gui.dispose();
                SwingUtilities.invokeLater(ClienteMain::abrirConexao);
            }
        });
    }
}
