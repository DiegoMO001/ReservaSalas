package servidor;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class ServidorMain {
    private ServidorMain() {
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ex) {
            // Mantem o look and feel padrao.
        }
        SwingUtilities.invokeLater(() -> new ServidorGUI().setVisible(true));
    }
}
