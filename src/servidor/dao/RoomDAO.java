package servidor.dao;

import comum.JsonUtil;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import servidor.modelo.Sala;

public final class RoomDAO {
    private final BancoDAO banco;

    public RoomDAO(BancoDAO banco) {
        this.banco = banco;
    }

    public long criar(String name, int capacity, String location, List<String> resources,
            List<String> slots) throws SQLException {
        try (Connection conexao = banco.abrir(); PreparedStatement comando = conexao.prepareStatement("""
                INSERT INTO rooms(name, capacity, location, resources, room_status, slots)
                VALUES (?, ?, ?, ?, 'active', ?) RETURNING id
                """)) {
            comando.setString(1, name);
            comando.setInt(2, capacity);
            comando.setString(3, location);
            comando.setString(4, JsonUtil.escrever(JsonUtil.array(resources)));
            comando.setString(5, JsonUtil.escrever(JsonUtil.array(slots)));
            try (ResultSet resultado = comando.executeQuery()) {
                if (!resultado.next()) {
                    throw new SQLException("Sala nao inserida");
                }
                return resultado.getLong("id");
            }
        }
    }

    public Optional<Sala> buscarPorId(long id) throws SQLException {
        try (Connection conexao = banco.abrir();
                PreparedStatement comando = conexao.prepareStatement("SELECT * FROM rooms WHERE id = ?")) {
            comando.setLong(1, id);
            try (ResultSet resultado = comando.executeQuery()) {
                return resultado.next() ? Optional.of(mapear(resultado)) : Optional.empty();
            }
        }
    }

    public boolean nomeEmUso(String name, long excetoId) throws SQLException {
        try (Connection conexao = banco.abrir();
                PreparedStatement comando = conexao.prepareStatement("SELECT 1 FROM rooms WHERE name = ? AND id <> ? LIMIT 1")) {
            comando.setString(1, name);
            comando.setLong(2, excetoId);
            try (ResultSet resultado = comando.executeQuery()) {
                return resultado.next();
            }
        }
    }

    public List<Sala> listar(Integer capacidadeMinima) throws SQLException {
        try (Connection conexao = banco.abrir();
                PreparedStatement comando = conexao.prepareStatement("SELECT * FROM rooms WHERE capacity >= ? ORDER BY id")) {
            comando.setInt(1, capacidadeMinima == null ? 1 : capacidadeMinima);
            try (ResultSet resultado = comando.executeQuery()) {
                List<Sala> salas = new ArrayList<>();
                while (resultado.next()) {
                    salas.add(mapear(resultado));
                }
                return salas;
            }
        }
    }

    public boolean atualizar(Sala sala) throws SQLException {
        try (Connection conexao = banco.abrir(); PreparedStatement comando = conexao.prepareStatement("""
                UPDATE rooms SET name = ?, capacity = ?, location = ?, resources = ?, room_status = ?, slots = ?
                WHERE id = ?
                """)) {
            comando.setString(1, sala.name());
            comando.setInt(2, sala.capacity());
            comando.setString(3, sala.location());
            comando.setString(4, JsonUtil.escrever(JsonUtil.array(sala.resources())));
            comando.setString(5, sala.roomStatus());
            comando.setString(6, JsonUtil.escrever(JsonUtil.array(sala.slots())));
            comando.setLong(7, sala.id());
            return comando.executeUpdate() == 1;
        }
    }

    public boolean remover(long id) throws SQLException {
        try (Connection conexao = banco.abrir();
                PreparedStatement comando = conexao.prepareStatement("DELETE FROM rooms WHERE id = ?")) {
            comando.setLong(1, id);
            return comando.executeUpdate() == 1;
        }
    }

    private static Sala mapear(ResultSet resultado) throws SQLException {
        return new Sala(resultado.getLong("id"), resultado.getString("name"), resultado.getInt("capacity"),
                resultado.getString("location"), lerLista(resultado.getString("resources")),
                resultado.getString("room_status"), lerLista(resultado.getString("slots")));
    }

    private static List<String> lerLista(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        return JsonUtil.lerStrings(json);
    }
}
