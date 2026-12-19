package cliente;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.DefaultTableModel;

public final class Interface {
    private Interface() {
    }

    public static void info(Component pai, String mensagem) {
        JOptionPane.showMessageDialog(pai, mensagem, "Informacao", JOptionPane.INFORMATION_MESSAGE);
    }

    public static void erro(Component pai, String titulo, String mensagem) {
        JOptionPane.showMessageDialog(pai, mensagem, titulo, JOptionPane.ERROR_MESSAGE);
    }

    public static boolean confirma(Component pai, String mensagem) {
        return JOptionPane.showConfirmDialog(pai, mensagem, "Confirmacao",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
    }

    public static String texto(JsonObject objeto, String campo) {
        if (objeto == null || !objeto.has(campo) || objeto.get(campo).isJsonNull()) {
            return "";
        }
        JsonElement valor = objeto.get(campo);
        return valor.isJsonPrimitive() ? valor.getAsString() : "";
    }

    public static String celula(JsonElement valor) {
        if (valor == null || valor.isJsonNull()) {
            return "";
        }
        if (valor.isJsonArray()) {
            List<String> itens = new ArrayList<>();
            for (JsonElement item : valor.getAsJsonArray()) {
                itens.add(celula(item));
            }
            return String.join(", ", itens);
        }
        return valor.isJsonPrimitive() ? valor.getAsString() : "";
    }

    public static DefaultTableModel modelo(String... colunas) {
        return new DefaultTableModel(colunas, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int linha, int coluna) {
                return false;
            }
        };
    }

    public static JTable tabela(DefaultTableModel modelo) {
        JTable tabela = new JTable(modelo);
        tabela.setRowSorter(ApoioUI.ordenador(modelo));
        ApoioUI.renderizarEstados(tabela);
        tabela.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        tabela.setFillsViewportHeight(true);
        tabela.setRowHeight(Math.max(26, tabela.getFontMetrics(tabela.getFont()).getHeight() + 10));
        tabela.getTableHeader().setReorderingAllowed(false);
        return tabela;
    }

    public static JScrollPane rolagem(Component componente) {
        JScrollPane rolagem = new JScrollPane(componente);
        rolagem.setBorder(javax.swing.BorderFactory.createEtchedBorder());
        return rolagem;
    }

    public static void preencher(DefaultTableModel modelo, JsonArray itens, String... campos) {
        List<java.util.Vector<Object>> linhas = new ArrayList<>();
        if (itens != null) {
            for (JsonElement item : itens) {
                if (!item.isJsonObject()) continue;
                JsonObject objeto = item.getAsJsonObject();
                java.util.Vector<Object> linha = new java.util.Vector<>();
                for (String campo : campos) linha.add(celula(objeto.get(campo)));
                linhas.add(linha);
            }
        }
        // Uma notificacao preserva a ordenacao sem expor linhas parciais aos listeners.
        modelo.getDataVector().clear();
        modelo.getDataVector().addAll(linhas);
        modelo.fireTableDataChanged();
    }

    public static JTextArea areaTexto() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
        area.setLineWrap(false);
        return area;
    }

    public static JLabel dica(String texto) {
        JLabel rotulo = new JLabel(texto);
        rotulo.setForeground(new java.awt.Color(90, 90, 90));
        return rotulo;
    }

    public static String mensagem(JsonObject resposta) {
        return texto(resposta, "status") + " - " + texto(resposta, "message");
    }
}
