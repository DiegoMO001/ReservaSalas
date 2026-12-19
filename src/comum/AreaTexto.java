package comum;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.awt.Font;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

public final class AreaTexto {
    private AreaTexto() {
    }

    public static JTextArea area() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setLineWrap(false);
        return area;
    }

    public static PrintStream stream(JTextArea area) {
        return new PrintStream(new Fluxo(area), true, StandardCharsets.UTF_8);
    }

    private static final class Fluxo extends OutputStream {
        private final JTextArea area;
        private final ByteArrayOutputStream linha = new ByteArrayOutputStream();

        private Fluxo(JTextArea area) {
            this.area = area;
        }

        @Override
        public synchronized void write(int valor) {
            if (valor == '\n') {
                String texto = linha.toString(StandardCharsets.UTF_8);
                linha.reset();
                SwingUtilities.invokeLater(() -> {
                    area.append(texto + "\n");
                    area.setCaretPosition(area.getDocument().getLength());
                });
            } else {
                linha.write(valor);
            }
        }

        @Override
        public synchronized void write(byte[] bytes, int inicio, int tamanho) {
            for (int i = inicio; i < inicio + tamanho; i++) {
                write(bytes[i] & 0xFF);
            }
        }
    }
}
