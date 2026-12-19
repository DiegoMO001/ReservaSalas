package cliente;

import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

public final class Formulario extends JPanel {
    private static final long serialVersionUID = 1L;
    private int linha;

    public Formulario() {
        setLayout(new GridBagLayout());
        setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8));
    }

    public Formulario campo(String rotulo, JComponent componente) {
        GridBagConstraints rotuloRestricao = restricao(0, 0);
        rotuloRestricao.anchor = GridBagConstraints.WEST;
        JComponent entrada = ApoioUI.entrada(componente);
        add(ApoioUI.rotulo(rotulo, entrada), rotuloRestricao);
        GridBagConstraints campoRestricao = restricao(1, 1);
        campoRestricao.fill = GridBagConstraints.HORIZONTAL;
        JPanel grupo = new JPanel(new java.awt.BorderLayout(0, 2));
        JLabel aviso = new JLabel();
        aviso.setForeground(new java.awt.Color(150, 30, 30));
        aviso.setVisible(false);
        entrada.putClientProperty("avisoCampo", aviso);
        if (entrada instanceof javax.swing.JTextField texto) {
            ApoioUI.observar(texto, () -> { aviso.setVisible(false); grupo.revalidate(); });
        }
        grupo.add(componente, java.awt.BorderLayout.CENTER);
        grupo.add(aviso, java.awt.BorderLayout.SOUTH);
        add(grupo, campoRestricao);
        linha++;
        return this;
    }

    public Formulario largura(JComponent componente) {
        GridBagConstraints restricao = restricao(0, 1);
        restricao.gridwidth = 2;
        restricao.fill = GridBagConstraints.BOTH;
        add(componente, restricao);
        linha++;
        return this;
    }

    public Formulario componente(Component componente) {
        GridBagConstraints restricao = restricao(0, 1);
        restricao.gridwidth = 2;
        restricao.fill = GridBagConstraints.HORIZONTAL;
        add(componente, restricao);
        linha++;
        return this;
    }

    private GridBagConstraints restricao(int coluna, double peso) {
        GridBagConstraints restricao = new GridBagConstraints();
        restricao.gridx = coluna;
        restricao.gridy = linha;
        restricao.weightx = peso;
        restricao.insets = new Insets(3, 4, 3, 4);
        restricao.anchor = GridBagConstraints.WEST;
        return restricao;
    }
}
