package cliente;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

public final class PainelAdmin extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final String[] COLUNAS = {"Usuario", "Email", "Perfil"};

    private final ClienteGUI gui;
    private final DefaultTableModel modelo = Interface.modelo(COLUNAS);
    private final JTable tabela = Interface.tabela(modelo);
    private final List<JsonObject> lista = new ArrayList<>();
    private final JButton editar = new JButton("Editar usuario");
    private final JButton excluir = new JButton("Excluir usuario");

    private final javax.swing.JLabel situacao = new javax.swing.JLabel("Atualize a lista de usuários.");
    private final JButton atualizar = new JButton("Atualizar lista");
    private final JButton detalhes = new JButton("Detalhes");
    private long consulta;
    private boolean resultadoAtual;
    private boolean carregando;
    private boolean recarregarPendente;

    public PainelAdmin(ClienteGUI gui) {
        super(new BorderLayout(6, 6));
        this.gui = gui;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        tabela.getSelectionModel().addListSelectionListener(evento -> atualizarBotoes());
        int[] larguras = {160, 280, 90};
        for (int i = 0; i < larguras.length; i++) {
            tabela.getColumnModel().getColumn(i).setPreferredWidth(larguras[i]);
        }
        add(new JScrollPane(tabela), BorderLayout.CENTER);
        add(situacao, BorderLayout.NORTH);

        JPanel acoes = new JPanel(ApoioUI.fluxo(FlowLayout.LEFT, 6, 2));

        detalhes.addActionListener(evento -> detalhes());
        editar.addActionListener(evento -> {
            JsonObject usuario = selecionado();
            if (usuario != null) {
                new DialogoUsuario(gui, usuario).setVisible(true);
            }
        });
        excluir.addActionListener(evento -> excluir());
        acoes.add(detalhes);
        acoes.add(editar);
        acoes.add(excluir);

        atualizar.addActionListener(evento -> recarregar());
        acoes.add(atualizar);
        JPanel rodape = new JPanel(new BorderLayout());
        rodape.add(Interface.dica("O último administrador não pode ser removido nem rebaixado."), BorderLayout.NORTH);
        rodape.add(acoes, BorderLayout.SOUTH);
        add(rodape, BorderLayout.SOUTH);
        atualizarBotoes();
    }

    public void recarregar() {
        if (!gui.admin()) {
            limpar();
            return;
        }
        if (carregando) { recarregarPendente = true; return; }
        long atual = ++consulta;
        carregando = true;
        resultadoAtual = false;
        atualizar.setEnabled(false);
        situacao.setText("Carregando usuários…");
        atualizarBotoes();
        gui.executar(gui.pedido("admin_list_users"), resposta -> {
            if (atual != consulta) return;
            if (recarregarPendente) {
                carregando = false;
                recarregarPendente = false;
                recarregar();
                return;
            }
            carregando = false;
            atualizar.setEnabled(true);
            if (!ClienteGUI.sucesso(resposta)) {
                situacao.setText(Interface.mensagem(resposta));
                gui.tratarErro(resposta);
                return;
            }
            tabela.clearSelection();
            lista.clear();
            JsonArray usuarios = resposta.getAsJsonArray("users");
            for (var item : usuarios) {
                lista.add(item.getAsJsonObject());
            }
            Interface.preencher(modelo, usuarios, "user", "email", "role");
            resultadoAtual = true;
            situacao.setText("Usuários carregados: " + Interface.texto(resposta, "count"));
            gui.status(situacao.getText());
            atualizarBotoes();
        }, falha -> {
            if (atual != consulta) return;
            if (recarregarPendente) {
                carregando = false;
                recarregarPendente = false;
                recarregar();
                return;
            }
            carregando = false;
            atualizar.setEnabled(true);
            situacao.setText("Não foi possível carregar. Clique em Atualizar lista para tentar novamente.");
        });
    }

    public void limpar() {
        consulta++;
        recarregarPendente = false;
        carregando = false;
        resultadoAtual = false;
        atualizar.setEnabled(true);
        lista.clear();
        modelo.setRowCount(0);
        atualizarBotoes();
    }

    private void detalhes() {
        JsonObject usuario = selecionado();
        if (usuario == null) {
            return;
        }
        JsonObject pedido = gui.pedido("admin_read_user");
        pedido.addProperty("target_user", Interface.texto(usuario, "user"));
        gui.requisitar(pedido, resposta -> Interface.info(this,
                "Usuario: " + Interface.texto(resposta, "user") + "\n"
                        + "Email: " + Interface.texto(resposta, "email") + "\n"
                        + "Perfil: " + ApoioUI.estado(Interface.texto(resposta, "role")) + "\n"
                        + "Criado em: " + Interface.texto(resposta, "created_at")));
    }

    private void excluir() {
        JsonObject usuario = selecionado();
        if (usuario == null) {
            return;
        }
        String alvo = Interface.texto(usuario, "user");
        if (!Interface.confirma(this, "Remover o usuario \"" + alvo + "\"?\n"
                + "O cadastro, a sessao e todas as reservas dele serao apagados.")) {
            return;
        }
        JsonObject pedido = gui.pedido("admin_delete_user");
        pedido.addProperty("target_user", alvo);
        gui.requisitar(pedido, resposta -> {
            Interface.info(this, Interface.texto(resposta, "message"));
            if (alvo.equals(gui.usuario())) {
                gui.encerrarSessao();
            } else {
                recarregar();
            }
        });
    }

    private void atualizarBotoes() {
        boolean selecionado = resultadoAtual && !carregando && selecionado() != null;
        detalhes.setEnabled(gui.admin() && selecionado);
        editar.setEnabled(gui.admin() && selecionado);
        excluir.setEnabled(gui.admin() && selecionado);
    }

    private JsonObject selecionado() {
        int linha = tabela.getSelectedRow();
        if (linha < 0 || linha >= tabela.getRowCount()) {
            return null;
        }
        int modeloLinha = tabela.convertRowIndexToModel(linha);
        return modeloLinha >= 0 && modeloLinha < lista.size() ? lista.get(modeloLinha) : null;
    }
}
