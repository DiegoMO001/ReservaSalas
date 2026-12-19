package servidor.dao;

import comum.Datas;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import servidor.modelo.Reserva;

public final class ReservationDAO {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final String CONSULTA = """
            SELECT r.*, s.name, u.user FROM reservations r
            JOIN rooms s ON s.id = r.room_id JOIN users u ON u.id = r.user_id
            """;
    private final BancoDAO banco;

    public ReservationDAO(BancoDAO banco) {
        this.banco = banco;
    }

    public long criar(long roomId, long userId, LocalDate date, LocalTime startTime,
            LocalTime endTime, String topic, int participants, LocalDateTime agora) throws SQLException {
        try (Connection conexao = banco.abrir(); PreparedStatement comando = conexao.prepareStatement("""
                INSERT INTO reservations(room_id, user_id, date, start_time, end_time, topic, participants, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """)) {
            comando.setLong(1, roomId);
            comando.setLong(2, userId);
            comando.setString(3, date.toString());
            comando.setString(4, startTime.format(HORA));
            comando.setString(5, endTime.format(HORA));
            comando.setString(6, topic);
            comando.setInt(7, participants);
            comando.setString(8, Datas.formatar(agora));
            try (ResultSet resultado = comando.executeQuery()) {
                if (!resultado.next()) {
                    throw new SQLException("Reserva nao inserida");
                }
                return resultado.getLong("id");
            }
        }
    }

    public Optional<Reserva> buscarPorId(long id) throws SQLException {
        try (Connection conexao = banco.abrir();
                PreparedStatement comando = conexao.prepareStatement(CONSULTA + " WHERE r.id = ?")) {
            comando.setLong(1, id);
            try (ResultSet resultado = comando.executeQuery()) {
                return resultado.next() ? Optional.of(mapear(resultado)) : Optional.empty();
            }
        }
    }

    public List<Reserva> listar(Long userId, LocalDate date, Long roomId) throws SQLException {
        StringBuilder sql = new StringBuilder(CONSULTA).append(" WHERE 1 = 1");
        List<Object> parametros = new ArrayList<>();
        if (userId != null) {
            sql.append(" AND r.user_id = ?");
            parametros.add(userId);
        }
        if (date != null) {
            sql.append(" AND r.date = ?");
            parametros.add(date.toString());
        }
        if (roomId != null) {
            sql.append(" AND r.room_id = ?");
            parametros.add(roomId);
        }
        sql.append(" ORDER BY r.date, r.start_time, r.id");
        try (Connection conexao = banco.abrir(); PreparedStatement comando = conexao.prepareStatement(sql.toString())) {
            for (int i = 0; i < parametros.size(); i++) {
                comando.setObject(i + 1, parametros.get(i));
            }
            try (ResultSet resultado = comando.executeQuery()) {
                List<Reserva> reservas = new ArrayList<>();
                while (resultado.next()) {
                    reservas.add(mapear(resultado));
                }
                return reservas;
            }
        }
    }

    public List<Reserva> listarDaSalaNaData(long roomId, LocalDate date) throws SQLException {
        try (Connection conexao = banco.abrir(); PreparedStatement comando =
                conexao.prepareStatement(CONSULTA + " WHERE r.room_id = ? AND r.date = ? ORDER BY r.start_time")) {
            comando.setLong(1, roomId);
            comando.setString(2, date.toString());
            try (ResultSet resultado = comando.executeQuery()) {
                List<Reserva> reservas = new ArrayList<>();
                while (resultado.next()) {
                    reservas.add(mapear(resultado));
                }
                return reservas;
            }
        }
    }

    /** Conflito: novo_inicio < fim_existente e novo_fim > inicio_existente (regra 5.4). */
    public boolean existeSobreposicao(long roomId, LocalDate date, LocalTime startTime,
            LocalTime endTime, long ignorarId) throws SQLException {
        try (Connection conexao = banco.abrir(); PreparedStatement comando = conexao.prepareStatement("""
                SELECT 1 FROM reservations
                WHERE room_id = ? AND date = ? AND start_time < ? AND end_time > ? AND id <> ? LIMIT 1
                """)) {
            comando.setLong(1, roomId);
            comando.setString(2, date.toString());
            comando.setString(3, endTime.format(HORA));
            comando.setString(4, startTime.format(HORA));
            comando.setLong(5, ignorarId);
            try (ResultSet resultado = comando.executeQuery()) {
                return resultado.next();
            }
        }
    }

    public int maiorParticipacaoAtiva(long roomId, LocalDateTime agora) throws SQLException {
        try (Connection conexao = banco.abrir(); PreparedStatement comando = conexao.prepareStatement("""
                SELECT COALESCE(MAX(participants), 0) FROM reservations
                WHERE room_id = ? AND (date || ' ' || end_time || ':00') > ?
                """)) {
            comando.setLong(1, roomId);
            comando.setString(2, agora.format(DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSSSSSSSS")));
            try (ResultSet resultado = comando.executeQuery()) {
                resultado.next();
                return resultado.getInt(1);
            }
        }
    }

    public boolean possuiAtivas(long roomId, LocalDateTime agora) throws SQLException {
        try (Connection conexao = banco.abrir(); PreparedStatement comando = conexao.prepareStatement("""
                SELECT 1 FROM reservations
                WHERE room_id = ? AND (date || ' ' || end_time || ':00') > ? LIMIT 1
                """)) {
            comando.setLong(1, roomId);
            comando.setString(2, agora.format(DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSSSSSSSS")));
            try (ResultSet resultado = comando.executeQuery()) {
                return resultado.next();
            }
        }
    }

    public boolean atualizar(long id, long roomId, LocalDate date, LocalTime inicio, LocalTime fim,
            String topic, int participants) throws SQLException {
        try (Connection conexao = banco.abrir(); PreparedStatement comando = conexao.prepareStatement("""
                UPDATE reservations SET start_time = ?, end_time = ?, topic = ?, participants = ?,
                    room_id = ?, date = ? WHERE id = ?
                """)) {
            comando.setString(1, inicio.format(HORA));
            comando.setString(2, fim.format(HORA));
            comando.setString(3, topic);
            comando.setInt(4, participants);
            comando.setLong(5, roomId);
            comando.setString(6, date.toString());
            comando.setLong(7, id);
            return comando.executeUpdate() == 1;
        }
    }

    public boolean remover(long id) throws SQLException {
        try (Connection conexao = banco.abrir();
                PreparedStatement comando = conexao.prepareStatement("DELETE FROM reservations WHERE id = ?")) {
            comando.setLong(1, id);
            return comando.executeUpdate() == 1;
        }
    }

    private static Reserva mapear(ResultSet resultado) throws SQLException {
        return new Reserva(resultado.getLong("id"), resultado.getLong("room_id"), resultado.getString("name"),
                resultado.getLong("user_id"), resultado.getString("user"), LocalDate.parse(resultado.getString("date")),
                LocalTime.parse(resultado.getString("start_time")), LocalTime.parse(resultado.getString("end_time")),
                resultado.getString("topic"), resultado.getInt("participants"),
                LocalDateTime.parse(resultado.getString("created_at"), Datas.DATA_HORA));
    }
}
