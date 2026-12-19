package cliente;

import com.google.gson.JsonObject;
import comum.Horarios;
import comum.Validacao;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

public final class ApoioUI {
    private static final Locale PT = Locale.forLanguageTag("pt-BR");
    private ApoioUI() { }

    public static java.awt.FlowLayout fluxo(int alinhamento, int horizontal, int vertical) {
        return new java.awt.FlowLayout(alinhamento, horizontal, vertical) {
            @Override public java.awt.Dimension preferredLayoutSize(Container painel) {
                int largura = painel.getWidth();
                if (largura <= 0) return super.preferredLayoutSize(painel);
                var margem = painel.getInsets();
                int disponivel = Math.max(1, largura - margem.left - margem.right - 2 * getHgap());
                int linha = 0, alturaLinha = 0, altura = 0, maior = 0;
                for (Component componente : painel.getComponents()) {
                    if (!componente.isVisible()) continue;
                    var tamanho = componente.getPreferredSize();
                    int espaco = linha == 0 ? 0 : getHgap();
                    if (linha > 0 && linha + espaco + tamanho.width > disponivel) {
                        maior = Math.max(maior, linha);
                        altura += alturaLinha + getVgap();
                        linha = 0;
                        alturaLinha = 0;
                        espaco = 0;
                    }
                    linha += espaco + tamanho.width;
                    alturaLinha = Math.max(alturaLinha, tamanho.height);
                }
                return new java.awt.Dimension(Math.max(maior, linha) + margem.left + margem.right + 2 * getHgap(),
                        altura + alturaLinha + margem.top + margem.bottom + 2 * getVgap());
            }
        };
    }

    public static void observar(JTextField campo, Runnable acao) {
        campo.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { acao.run(); }
            public void removeUpdate(DocumentEvent e) { acao.run(); }
            public void changedUpdate(DocumentEvent e) { acao.run(); }
        });
    }

    public static JLabel rotulo(String texto, JComponent campo) {
        JLabel rotulo = new JLabel(texto);
        rotulo.setLabelFor(campo);
        campo.getAccessibleContext().setAccessibleName(texto.replace(":", ""));
        return rotulo;
    }

    public static void campo(JComponent campo, String chave) {
        campo.putClientProperty("campoProtocolo", chave);
        String ajuda = ajuda(chave);
        campo.setToolTipText(ajuda);
        campo.getAccessibleContext().setAccessibleDescription(ajuda);
    }

    public static String ajuda(String chave) {
        return switch (chave) {
            case "name" -> "Nome: 1 a 30 caracteres, letras sem acentos, números, espaços ou hífen.";
            case "capacity", "min_capacity" -> "Capacidade: informe um número inteiro entre 1 e 9999.";
            case "participants" -> "Participantes: informe um número inteiro entre 1 e 9999.";
            case "user", "target_user" -> "Usuário: 1 a 30 letras minúsculas, sem espaços, números ou acentos.";
            case "email" -> "E-mail: informe um endereço válido em minúsculas, com até 100 caracteres.";
            case "password" -> "Senha: 1 a 20 letras ou números, sem espaços ou símbolos.";
            case "location", "topic" -> "Use 1 a 60 caracteres: letras sem acentos, números, espaços, vírgula, ponto ou hífen.";
            case "date" -> "Data: use AAAA-MM-DD ou o seletor; informe uma data existente.";
            case "start_time" -> "Selecione o início de uma aula da tabela UTFPR.";
            case "end_time" -> "Selecione o fim de uma aula, posterior ao início.";
            case "resources" -> "Separe por vírgulas. Cada recurso: 1 a 30 letras sem acentos, números, espaços ou hífen; não use 0.";
            case "slots" -> "Selecione os dias e as aulas de funcionamento.";
            default -> "Confira o valor informado.";
        };
    }

    public static boolean indicarErro(Container pai, JsonObject pedido, String mensagem) {
        boolean encontrou = false;
        for (Component item : pai.getComponents()) {
            if (item instanceof JComponent componente && componente.isVisible()) {
                Object chave = componente.getClientProperty("campoProtocolo");
                if (chave instanceof String nome && pedido.has(nome)) {
                    var valor = pedido.get(nome);
                    boolean atualizacao = Interface.texto(pedido, "op").contains("update_");
                    boolean invalido = nome.equals("resources") ? !Validacao.recursos(valor, atualizacao)
                            : nome.equals("slots") ? !Validacao.slots(valor, atualizacao)
                            : !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isString()
                            || !Validacao.campo(nome, valor.getAsString(), atualizacao);
                    if (!invalido && nome.equals("end_time") && pedido.has("start_time")) {
                        String inicio = Interface.texto(pedido, "start_time");
                        String fim = Interface.texto(pedido, "end_time");
                        invalido = !atualizacao && !inicio.isEmpty() && !fim.isEmpty() && fim.compareTo(inicio) <= 0;
                    }
                    if (invalido) {
                        erroCampo(componente, ajuda(nome));
                        componente.requestFocusInWindow();
                        return true;
                    }
                }
                encontrou = indicarErro(componente, pedido, mensagem);
                if (encontrou) return true;
            }
        }
        return false;
    }

    public static void erroCampo(JComponent campo, String texto) {
        Object aviso = campo.getClientProperty("avisoCampo");
        if (aviso instanceof JLabel rotulo) {
            rotulo.setText("<html><body style='width:300px'>" + escapar(texto) + "</body></html>");
            rotulo.setVisible(true);
        }
        campo.getAccessibleContext().setAccessibleDescription(texto);
        campo.setToolTipText(texto);
        campo.revalidate();
    }

    public static JComponent entrada(JComponent componente) {
        if (componente instanceof JTextField || componente instanceof JComboBox<?>) return componente;
        for (Component filho : componente.getComponents()) {
            if (filho instanceof JComponent c) {
                JComponent entrada = entrada(c);
                if (entrada instanceof JTextField || entrada instanceof JComboBox<?>) return entrada;
            }
        }
        return componente;
    }

    public static String escapar(String texto) {
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public static String dia(String texto) {
        try {
            return LocalDate.parse(texto).format(DateTimeFormatter.ofPattern("EEEE, dd/MM/uuuu", PT));
        } catch (RuntimeException ex) { return texto.isBlank() ? "Sem data" : "Confira a data"; }
    }

    public static JPanel data(JTextField campo) {
        campo(campo, "date");
        JPanel painel = new JPanel(new BorderLayout(4, 2));
        JButton escolher = new JButton("Data…");
        escolher.setEnabled(campo.isEnabled());
        escolher.getAccessibleContext().setAccessibleName("Escolher data");
        JLabel dia = Interface.dica(dia(campo.getText().trim()));
        observar(campo, () -> dia.setText(dia(campo.getText().trim())));
        escolher.addActionListener(e -> {
            Date inicial = new Date();
            try { inicial = Date.from(LocalDate.parse(campo.getText().trim()).atStartOfDay(ZoneId.systemDefault()).toInstant()); }
            catch (RuntimeException ex) { }
            JSpinner seletor = new JSpinner(new SpinnerDateModel(inicial, null, null, java.util.Calendar.DAY_OF_MONTH));
            JSpinner.DateEditor editor = new JSpinner.DateEditor(seletor, "dd/MM/yyyy");
            editor.getFormat().setLenient(false);
            seletor.setEditor(editor);
            seletor.getAccessibleContext().setAccessibleName("Data, dia mês e ano");
            if (JOptionPane.showConfirmDialog(painel, seletor, "Escolher data",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
                try {
                    seletor.commitEdit();
                    campo.setText(((Date) seletor.getValue()).toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toString());
                } catch (java.text.ParseException ex) { erroCampo(campo, "Informe uma data existente."); }
            }
        });
        campo.addPropertyChangeListener("enabled", e -> escolher.setEnabled(campo.isEnabled()));
        painel.add(campo, BorderLayout.CENTER);
        painel.add(escolher, BorderLayout.EAST);
        painel.add(dia, BorderLayout.SOUTH);
        return painel;
    }

    public static void horarios(JComboBox<String> combo, boolean inicio) {
        campo(combo, inicio ? "start_time" : "end_time");
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> lista, Object valor, int indice, boolean selecionado, boolean foco) {
                super.getListCellRendererComponent(lista, valor, indice, selecionado, foco);
                String hora = valor == null ? "" : valor.toString();
                setText(Horarios.TABELA.stream().filter(a -> hora.equals(inicio ? a.inicio() : a.fim()))
                        .map(a -> a.periodo() + " · " + hora).findFirst().orElse(hora.isEmpty() ? "—" : hora));
                return this;
            }
        });
    }

    public static String estado(String valor) {
        return switch (valor) {
            case "active" -> "Ativa";
            case "inactive" -> "Inativa";
            case "true", "livre" -> "Disponível";
            case "false", "indisponivel" -> "Indisponível";
            case "admin" -> "Administrador";
            case "user" -> "Usuário";
            default -> valor;
        };
    }

    public static void estados(JComboBox<String> combo) {
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> lista, Object valor, int indice, boolean selecionado, boolean foco) {
                super.getListCellRendererComponent(lista, valor, indice, selecionado, foco);
                setText(estado(valor == null ? "" : valor.toString()));
                return this;
            }
        });
    }

    public static TableRowSorter<DefaultTableModel> ordenador(DefaultTableModel modelo) {
        TableRowSorter<DefaultTableModel> ordenador = new TableRowSorter<>(modelo);
        for (int i = 0; i < modelo.getColumnCount(); i++) {
            if (Set.of("ID", "ID sala", "Capacidade", "Participantes", "Reserva").contains(modelo.getColumnName(i))) {
                ordenador.setComparator(i, (a, b) -> {
                    String primeiro = a.toString(), segundo = b.toString();
                    if (primeiro.isEmpty() || segundo.isEmpty()) return primeiro.compareTo(segundo);
                    try { return Long.compare(Long.parseLong(primeiro), Long.parseLong(segundo)); }
                    catch (NumberFormatException ex) { return primeiro.compareTo(segundo); }
                });
            }
        }
        return ordenador;
    }

    public static void renderizarEstados(JTable tabela) {
        for (int i = 0; i < tabela.getColumnCount(); i++) {
            if (Set.of("Estado", "Disponivel", "Disponível", "Situacao", "Situação", "Perfil").contains(tabela.getColumnName(i))) {
                tabela.getColumnModel().getColumn(i).setCellRenderer(new DefaultTableCellRenderer() {
                    @Override protected void setValue(Object valor) { super.setValue(estado(valor == null ? "" : valor.toString())); }
                });
            }
        }
    }

    public static void dialogo(JDialog janela, BooleanSupplier podeFechar) {
        janela.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        janela.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) {
                if (podeFechar.getAsBoolean()) janela.dispose();
            }
        });
        janela.getRootPane().registerKeyboardAction(e -> { if (podeFechar.getAsBoolean()) janela.dispose(); },
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        Rectangle tela = janela.getGraphicsConfiguration().getBounds();
        var margens = janela.getToolkit().getScreenInsets(janela.getGraphicsConfiguration());
        janela.setSize(Math.min(janela.getWidth(), tela.width - margens.left - margens.right - 24),
                Math.min(janela.getHeight(), tela.height - margens.top - margens.bottom - 24));
    }

    public static void enter(JTable tabela, Runnable acao) {
        tabela.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "acaoPrincipal");
        tabela.getActionMap().put("acaoPrincipal", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { acao.run(); }
        });
    }
}
