package comum;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.function.Consumer;

public final class RegistroMensagens implements Consumer<String> {
    private static final Set<String> CAMPOS = Set.of("op", "status", "message", "user", "email",
            "target_user", "role", "created_at", "count", "room_id", "reservation_id", "name",
            "capacity", "location", "room_status", "date", "start_time", "end_time", "topic",
            "participants", "available", "slot", "slot_status");
    private static final Set<String> LISTAS_TEXTO = Set.of("resources", "slots");
    private static final Set<String> LISTAS_OBJETOS = Set.of("users", "rooms", "reservations", "agenda");
    private final Path arquivo;
    private final PrintStream console;
    private final String origem;
    private boolean avisouFalha;

    public RegistroMensagens(Path arquivo, PrintStream console, String origem) {
        this.arquivo = arquivo.toAbsolutePath();
        this.console = console;
        this.origem = origem + " pid=" + ProcessHandle.current().pid();
        accept("LOG iniciado em " + this.arquivo);
    }

    @Override
    public synchronized void accept(String evento) {
        String linha = Datas.formatar(Datas.agora()) + " [" + origem + "] " + evento.replace('\r', ' ').replace('\n', ' ');
        console.println(linha);
        try {
            Files.writeString(arquivo, linha + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | SecurityException ex) {
            if (!avisouFalha) {
                console.println("Nao foi possivel gravar o log em " + arquivo + ". As mensagens continuam no console.");
                avisouFalha = true;
            }
        }
    }

    public static String mensagem(JsonObject objeto) {
        return objeto == null ? "[mensagem invalida; conteudo omitido]" : JsonUtil.escrever(filtrar(objeto));
    }

    private static JsonObject filtrar(JsonObject objeto) {
        JsonObject seguro = new JsonObject();
        for (var campo : objeto.entrySet()) {
            String nome = campo.getKey();
            JsonElement valor = campo.getValue();
            if (nome.equals("password") || nome.equals("password_hash") || nome.equals("salt")) {
                seguro.addProperty(nome, "[oculto]");
            } else if (nome.equals("token")) {
                String token = JsonUtil.ehString(valor) ? valor.getAsString() : "";
                seguro.addProperty(nome, token.matches("[a-f0-9]{64}") ? token.substring(0, 8) + "..." : "[oculto]");
            } else if (CAMPOS.contains(nome)) {
                seguro.add(nome, valor.isJsonPrimitive() || valor.isJsonNull() ? valor : new com.google.gson.JsonPrimitive("[tipo invalido]"));
            } else if (valor.isJsonArray() && (LISTAS_TEXTO.contains(nome)
                    || LISTAS_OBJETOS.contains(nome))) {
                JsonArray itens = new JsonArray();
                for (JsonElement item : valor.getAsJsonArray()) {
                    if (item.isJsonObject() && LISTAS_OBJETOS.contains(nome)) {
                        itens.add(filtrar(item.getAsJsonObject()));
                    } else if (item.isJsonPrimitive() && LISTAS_TEXTO.contains(nome)) {
                        itens.add(item);
                    }
                }
                seguro.add(nome, itens);
            }
        }
        return seguro;
    }
}
