package cliente;

import com.google.gson.JsonArray;
import comum.Horarios;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

public final class PainelGradeHorarios extends JScrollPane {
    private static final long serialVersionUID = 1L;
    private static final String[] COLUNAS = {"Aula", "Seg", "Ter", "Qua", "Qui", "Sex", "Sab"};

    private final DefaultTableModel modelo;
    private final JTable tabela;
    private final Map<String, Integer> linhaPorPeriodo = new LinkedHashMap<>();

    public PainelGradeHorarios() {
        modelo = new DefaultTableModel(COLUNAS, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public Class<?> getColumnClass(int coluna) {
                return coluna == 0 ? String.class : Boolean.class;
            }

            @Override
            public boolean isCellEditable(int linha, int coluna) {
                return coluna > 0;
            }
        };
        int linha = 0;
        for (Horarios.Aula aula : Horarios.TABELA) {
            modelo.addRow(new Object[]{aula.rotulo(), false, false, false, false, false, false});
            linhaPorPeriodo.put(aula.periodo(), linha++);
        }
        tabela = new JTable(modelo);
        tabela.setRowHeight(Math.max(26, tabela.getFontMetrics(tabela.getFont()).getHeight() + 10));
        tabela.setCellSelectionEnabled(true);
        tabela.getAccessibleContext().setAccessibleName("Grade de funcionamento: dias da semana e aulas");
        tabela.setToolTipText("Use Tab ou as setas para navegar; Espaço marca ou desmarca um horário.");
        tabela.getInputMap().put(javax.swing.KeyStroke.getKeyStroke("SPACE"), "alternarHorario");
        tabela.getActionMap().put("alternarHorario", new javax.swing.AbstractAction() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                int linha = tabela.getSelectedRow(), coluna = tabela.getSelectedColumn();
                if (linha >= 0 && coluna > 0) {
                    if (tabela.isEditing()) tabela.getCellEditor().stopCellEditing();
                    modelo.setValueAt(!Boolean.TRUE.equals(modelo.getValueAt(linha, coluna)), linha, coluna);
                }
            }
        });

        tabela.getTableHeader().setReorderingAllowed(false);
        tabela.getColumnModel().getColumn(0).setPreferredWidth(230);
        for (int i = 1; i < COLUNAS.length; i++) {
            tabela.getColumnModel().getColumn(i).setPreferredWidth(60);

        }
        tabela.getColumnModel().getColumn(0).setCellRenderer(new javax.swing.table.DefaultTableCellRenderer() {
            @Override public java.awt.Component getTableCellRendererComponent(JTable t, Object valor,
                    boolean selecionado, boolean foco, int linha, int coluna) {
                super.getTableCellRendererComponent(t, valor, selecionado, foco, linha, coluna);
                String turno = linha < 6 ? "Manhã" : linha < 12 ? "Tarde" : "Noite";
                setText(turno + " · " + valor);
                return this;
            }
        });
        setViewportView(tabela);
        setPreferredSize(new Dimension(630, 430));
        setBorder(javax.swing.BorderFactory.createTitledBorder("Horarios de funcionamento (codigo UTFPR)"));
    }

    public javax.swing.JPanel controles() {
        javax.swing.JPanel painel = new javax.swing.JPanel(new java.awt.BorderLayout(4, 4));
        javax.swing.JPanel selecao = new javax.swing.JPanel(ApoioUI.fluxo(java.awt.FlowLayout.LEFT, 4, 2));
        javax.swing.JComboBox<String> dia = new javax.swing.JComboBox<>(new String[]{"Todos os dias", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb"});
        javax.swing.JComboBox<String> turno = new javax.swing.JComboBox<>(new String[]{"Todos os turnos", "Manhã", "Tarde", "Noite"});
        selecao.add(ApoioUI.rotulo("Dia:", dia));
        selecao.add(dia);
        selecao.add(ApoioUI.rotulo("Turno:", turno));
        selecao.add(turno);
        javax.swing.JButton marcar = new javax.swing.JButton("Marcar");
        javax.swing.JButton limpar = new javax.swing.JButton("Desmarcar");
        marcar.addActionListener(e -> selecionarGrupo(dia.getSelectedIndex(), turno.getSelectedIndex(), true));
        limpar.addActionListener(e -> selecionarGrupo(dia.getSelectedIndex(), turno.getSelectedIndex(), false));
        selecao.add(marcar);
        selecao.add(limpar);
        javax.swing.JLabel quantidade = new javax.swing.JLabel();
        Runnable atualizar = () -> quantidade.setText(selecionados().size() + " horários selecionados · Espaço alterna a célula.");
        modelo.addTableModelListener(e -> atualizar.run());
        atualizar.run();
        painel.add(selecao, java.awt.BorderLayout.NORTH);
        painel.add(quantidade, java.awt.BorderLayout.SOUTH);
        return painel;
    }

    void selecionarGrupo(int dia, int turno, boolean marcado) {
        if (tabela.isEditing()) tabela.getCellEditor().stopCellEditing();
        for (int linha = 0; linha < modelo.getRowCount(); linha++) {
            int turnoLinha = linha < 6 ? 1 : linha < 12 ? 2 : 3;
            if (turno != 0 && turno != turnoLinha) continue;
            for (int coluna = 1; coluna < modelo.getColumnCount(); coluna++) {
                if (dia == 0 || coluna == dia) modelo.setValueAt(marcado, linha, coluna);
            }
        }
    }

    public List<String> selecionados() {
        List<String> slots = new ArrayList<>();
        for (int linha = 0; linha < modelo.getRowCount(); linha++) {
            for (int coluna = 1; coluna < modelo.getColumnCount(); coluna++) {
                if (Boolean.TRUE.equals(modelo.getValueAt(linha, coluna))) {
                    int dia = coluna + 1;
                    String periodo = Horarios.TABELA.get(linha).periodo();
                    slots.add(Horarios.codigo(dia, periodo));
                }
            }
        }
        return slots;
    }

    public JsonArray selecionadosJson() {
        JsonArray array = new JsonArray();
        selecionados().forEach(array::add);
        return array;
    }

    public void selecionar(List<String> slots) {
        limpar();
        for (String slot : slots) {
            if (!Horarios.slotValido(slot)) {
                continue;
            }
            int dia = slot.charAt(0) - '0';
            Integer linha = linhaPorPeriodo.get(slot.substring(1));
            if (linha != null && dia >= 2 && dia <= 7) {
                modelo.setValueAt(Boolean.TRUE, linha, dia - 1);
            }
        }
    }

    public void limpar() {
        for (int linha = 0; linha < modelo.getRowCount(); linha++) {
            for (int coluna = 1; coluna < modelo.getColumnCount(); coluna++) {
                modelo.setValueAt(Boolean.FALSE, linha, coluna);
            }
        }
    }
}
