package servidor.modelo;

import com.google.gson.JsonObject;
import comum.Datas;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public record Reserva(long id, long roomId, String name, long userId, String user,
        LocalDate date, LocalTime startTime, LocalTime endTime, String topic,
        int participants, LocalDateTime createdAt) {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    public boolean encerrada(LocalDateTime agora) {
        return !LocalDateTime.of(date, endTime).isAfter(agora);
    }

    public JsonObject publico(boolean detalhado) {
        JsonObject objeto = new JsonObject();
        objeto.addProperty("reservation_id", Long.toString(id));
        objeto.addProperty("room_id", Long.toString(roomId));
        objeto.addProperty("name", name);
        objeto.addProperty("user", user);
        objeto.addProperty("date", date.toString());
        objeto.addProperty("start_time", startTime.format(HORA));
        objeto.addProperty("end_time", endTime.format(HORA));
        objeto.addProperty("topic", topic);
        objeto.addProperty("participants", Integer.toString(participants));
        if (detalhado) {
            objeto.addProperty("created_at", Datas.formatar(createdAt));
        }
        return objeto;
    }
}
