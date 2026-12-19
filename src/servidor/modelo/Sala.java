package servidor.modelo;

import com.google.gson.JsonObject;
import comum.JsonUtil;
import java.util.List;

public record Sala(long id, String name, int capacity, String location,
        List<String> resources, String roomStatus, List<String> slots) {

    public Sala {
        resources = List.copyOf(resources);
        slots = List.copyOf(slots);
    }

    public boolean ativa() {
        return roomStatus.equals("active");
    }

    public JsonObject publico() {
        JsonObject objeto = new JsonObject();
        objeto.addProperty("room_id", Long.toString(id));
        objeto.addProperty("name", name);
        objeto.addProperty("capacity", Integer.toString(capacity));
        objeto.addProperty("location", location);
        objeto.add("resources", JsonUtil.array(resources));
        objeto.addProperty("room_status", roomStatus);
        objeto.add("slots", JsonUtil.array(slots));
        return objeto;
    }
}
