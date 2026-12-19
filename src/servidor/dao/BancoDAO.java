package servidor.dao;

import comum.Mensagens;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;
import java.util.Properties;

public final class BancoDAO {
    private final String url;

    public BancoDAO() {
        this("jdbc:sqlite:sistema.db");
    }

    public BancoDAO(String url) {
        if (!url.startsWith("jdbc:sqlite:")) {
            throw new IllegalArgumentException("URL SQLite invalida");
        }
        this.url = url;
    }

    Connection abrir() throws SQLException {
        Properties propriedades = new Properties();
        propriedades.setProperty("transaction_mode", "IMMEDIATE");
        Connection conexao = DriverManager.getConnection(url, propriedades);
        try (Statement comando = conexao.createStatement()) {
            comando.execute("PRAGMA busy_timeout=5000");
            comando.execute("PRAGMA foreign_keys=ON");
            comando.execute("PRAGMA journal_mode=WAL");
            return conexao;
        } catch (SQLException ex) {
            try {
                conexao.close();
            } catch (SQLException fechamento) {
                ex.addSuppressed(fechamento);
            }
            throw ex;
        }
    }

    /**
     * Cria/atualiza o esquema e garante o admin inicial (regra 3.15).
     *
     * @return aviso para o log do servidor: admin criado, conflito na criacao
     *         do admin inicial, ou vazio quando ja havia admin
     */
    public Optional<String> inicializar() throws SQLException {
        try (Connection conexao = abrir()) {
            conexao.setAutoCommit(false);
            try (Statement comando = conexao.createStatement()) {
                comando.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS users (
                            id INTEGER PRIMARY KEY AUTOINCREMENT CHECK(id <= 9999999999),
                            user TEXT NOT NULL COLLATE NOCASE UNIQUE,
                            email TEXT NOT NULL COLLATE NOCASE UNIQUE,
                            password_hash TEXT NOT NULL CHECK(length(password_hash) = 64),
                            salt TEXT NOT NULL CHECK(length(salt) = 64),
                            role TEXT NOT NULL CHECK(role IN ('user', 'admin')),
                            created_at TEXT NOT NULL
                        )
                        """);
                comando.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS rooms (
                            id INTEGER PRIMARY KEY AUTOINCREMENT CHECK(id <= 9999999999),
                            name TEXT NOT NULL COLLATE NOCASE UNIQUE,
                            capacity INTEGER NOT NULL CHECK(capacity BETWEEN 1 AND 9999),
                            location TEXT NOT NULL,
                            resources TEXT NOT NULL CHECK(json_valid(resources) AND json_type(resources) = 'array'),
                            room_status TEXT NOT NULL CHECK(room_status IN ('active', 'inactive')),
                            slots TEXT NOT NULL DEFAULT '[]' CHECK(json_valid(slots) AND json_type(slots) = 'array')
                        )
                        """);
                comando.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS reservations (
                            id INTEGER PRIMARY KEY AUTOINCREMENT CHECK(id <= 9999999999),
                            room_id INTEGER NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
                            user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                            date TEXT NOT NULL,
                            start_time TEXT NOT NULL,
                            end_time TEXT NOT NULL CHECK(end_time > start_time),
                            topic TEXT NOT NULL,
                            participants INTEGER NOT NULL CHECK(participants BETWEEN 1 AND 9999),
                            created_at TEXT NOT NULL
                        )
                        """);
                comando.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS sessions (
                            token TEXT PRIMARY KEY NOT NULL CHECK(length(token) = 64),
                            user_id INTEGER REFERENCES users(id) ON DELETE SET NULL,
                            last_used INTEGER NOT NULL,
                            invalidated INTEGER NOT NULL DEFAULT 0 CHECK(invalidated IN (0, 1)),
                            CHECK(user_id IS NOT NULL OR invalidated = 1)
                        )
                        """);
                migrarSlots(conexao);
                comando.executeUpdate("CREATE INDEX IF NOT EXISTS idx_reservations_room_date ON reservations(room_id, date, start_time, end_time)");
                comando.executeUpdate("CREATE INDEX IF NOT EXISTS idx_reservations_user ON reservations(user_id)");
                comando.executeUpdate("CREATE UNIQUE INDEX IF NOT EXISTS idx_sessions_active_user ON sessions(user_id) WHERE invalidated = 0");
                comando.executeUpdate("CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions(user_id)");
                comando.executeUpdate("DROP TRIGGER IF EXISTS invalidate_user_sessions");
                comando.executeUpdate("""
                        CREATE TRIGGER IF NOT EXISTS invalidate_user_sessions
                        BEFORE DELETE ON users
                        BEGIN
                            DELETE FROM sessions WHERE user_id = OLD.id;
                        END
                        """);
                comando.executeUpdate("DELETE FROM sessions WHERE user_id IS NULL");
                conexao.setAutoCommit(true);
            } catch (SQLException ex) {
                rollback(conexao, ex);
                throw ex;
            }
        }
        return new UserDAO(this).criarAdminInicial();
    }

    /** Bancos da 2.6.0 nao tem slots; a coluna entra vazia e pode ser preenchida no update_room. */
    private static void migrarSlots(Connection conexao) throws SQLException {
        boolean existe = false;
        try (Statement comando = conexao.createStatement();
                ResultSet resultado = comando.executeQuery("PRAGMA table_info(rooms)")) {
            while (resultado.next()) {
                if ("slots".equalsIgnoreCase(resultado.getString("name"))) {
                    existe = true;
                    break;
                }
            }
        }
        if (!existe) {
            try (Statement comando = conexao.createStatement()) {
                comando.executeUpdate("ALTER TABLE rooms ADD COLUMN slots TEXT NOT NULL DEFAULT '[]'");
            }
        }
    }

    static void rollback(Connection conexao, Throwable causa) {
        try {
            conexao.rollback();
        } catch (SQLException ex) {
            causa.addSuppressed(ex);
        }
    }

    public static boolean violacaoUnicidade(SQLException ex) {
        for (SQLException atual = ex; atual != null; atual = atual.getNextException()) {
            int codigo = atual.getErrorCode();
            String texto = atual.getMessage();
            if (codigo == 1555 || codigo == 2067 || (codigo == 19 && texto != null
                    && (texto.contains("SQLITE_CONSTRAINT_UNIQUE") || texto.contains("SQLITE_CONSTRAINT_PRIMARYKEY")))) {
                return true;
            }
        }
        return false;
    }

    static String textoOuVazio(String valor) {
        return valor == null ? "" : valor;
    }
}
