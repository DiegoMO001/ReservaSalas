package cliente;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

public final class PainelLog extends JPanel {
    private static final long serialVersionUID = 1L;

    public PainelLog(JTextArea area) {
        super(new BorderLayout(6, 6));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        area.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
        JScrollPane rolagem = new JScrollPane(area);
        rolagem.setBorder(BorderFactory.createTitledBorder("Trocas de mensagens (senhas e tokens protegidos)"));
        add(rolagem, BorderLayout.CENTER);

        JPanel acoes = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 6, 2));
        JButton limpar = new JButton("Limpar tela");
        limpar.addActionListener(evento -> area.setText(""));
        acoes.add(limpar);
        acoes.add(new JLabel("O arquivo cliente-log.txt e gravado na pasta de execucao."));
        add(acoes, BorderLayout.SOUTH);
    }
}
