package servidor.services;

import com.google.gson.JsonObject;
import comum.Datas;
import comum.ErroProtocolo;
import comum.JsonUtil;
import comum.Mensagens;
import comum.Validacao;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import servidor.Locks;
import servidor.dao.BancoDAO;
import servidor.modelo.Usuario;

public final class Aplicacao {
    public record Resultado(JsonObject resposta, String autor) {
    }

    private static final Set<String> PUBLICAS = Set.of("register", "login");
    private static final Set<String> ALTERAM_CONTAS = Set.of("register", "update_user", "delete_user",
            "admin_update_user", "admin_delete_user");
    private final Locks locks = new Locks();
    private final WhitelistAdmin whitelist = new WhitelistAdmin();
    private final ContaService contas;
    private final ReservaService reservas;
    private final Clock relogio;

    public Aplicacao(BancoDAO banco) {
        this(banco, Datas.RELOGIO);
    }

    public Aplicacao(BancoDAO banco, Clock relogio) {
        this.relogio = relogio.withZone(Datas.FUSO);
        contas = new ContaService(banco, locks, this.relogio, whitelist);
        reservas = new ReservaService(banco, locks, this.relogio);
    }

    public Resultado processar(JsonObject pedido) {
        String op = null;
        String user = null;
        try {
            op = Validacao.validar(pedido, relogio);
            Lock lock = ALTERAM_CONTAS.contains(op) ? locks.contas.writeLock() : locks.contas.readLock();
            lock.lock();
            try {
                Usuario autor = null;
                boolean admin = false;
                if (!PUBLICAS.contains(op)) {
                    String token = JsonUtil.texto(pedido, "token");
                    autor = contas.autenticar(op, token);
                    user = autor.user();
                    admin = contas.tokenAdmin(token, autor);
                    boolean exigeAdmin = Validacao.exigeAdmin(op) || (op.equals("list_reservations")
                            && pedido.has("scope") && "all".equals(JsonUtil.texto(pedido, "scope")));
                    if (exigeAdmin && !admin) {
                        throw new ErroProtocolo(op, "403", Mensagens.E403_permissao);
                    }
                }
                boolean conta = op.equals("register") || op.equals("login") || op.equals("logout")
                        || op.endsWith("_user") || op.equals("admin_list_users");
                JsonObject resposta = conta
                        ? contas.executar(op, pedido, autor)
                        : reservas.executar(op, pedido, autor, admin);
                if (op.equals("login") && JsonUtil.texto(resposta, "status").equals("200")) {
                    user = contas.userDoLogin(pedido);
                } else if (op.equals("register")) {
                    user = JsonUtil.texto(pedido, "user");
                }
                return new Resultado(resposta, user);
            } finally {
                lock.unlock();
            }
        } catch (ErroProtocolo ex) {
            return new Resultado(ex.resposta(), user);
        } catch (SQLException | RuntimeException ex) {
            return new Resultado(JsonUtil.resposta(op, "500", Mensagens.E500), user);
        }
    }
}
