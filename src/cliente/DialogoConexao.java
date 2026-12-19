package cliente;

import java.awt.Component;
import javax.swing.JOptionPane;
import javax.swing.JTextField;

public final class DialogoConexao {
    private DialogoConexao() {
    }

    /** @return {ip, porta} ou null quando o usuario cancela */
    public static String[] abrir(Component pai) {
        JTextField ip = new JTextField("127.0.0.1", 16);
        JTextField porta = new JTextField("12345", 6);
        Formulario formulario = new Formulario();
        formulario.campo("IP do servidor:", ip);
        formulario.campo("Porta:", porta);
        while (true) {
            int opcao = JOptionPane.showConfirmDialog(pai, formulario, "Conectar ao servidor",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (opcao != JOptionPane.OK_OPTION) {
                return null;
            }
            String endereco = ip.getText() == null ? "" : ip.getText().trim();
            if (endereco.isEmpty()) {
                Interface.erro(pai, "Conexao", "Informe o IP (ou o nome) do servidor.");
                continue;
            }
            int numero;
            try {
                numero = Integer.parseInt(porta.getText().trim());
                if (numero < 1024 || numero > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException ex) {
                Interface.erro(pai, "Conexao", "Porta invalida. Use um valor entre 1024 e 65535.");
                continue;
            }
            return new String[]{endereco, Integer.toString(numero)};
        }
    }
}
