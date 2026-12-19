package servidor;

import cliente.Comunicacao;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import comum.Datas;
import comum.JsonUtil;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

public final class Ferramentas {
    public static int verificacoes;

    private Ferramentas() {
    }

    public static JsonObject pedido(String op, String token, String... campos) {
        JsonObject objeto = JsonUtil.requisicao(op);
        if (token != null) {
            objeto.addProperty("token", token);
        }
        for (int i = 0; i < campos.length; i += 2) {
            objeto.addProperty(campos[i], campos[i + 1]);
        }
        return objeto;
    }

    public static JsonArray array(String... valores) {
        JsonArray array = new JsonArray();
        for (String valor : valores) {
            array.add(valor);
        }
        return array;
    }

    public static JsonObject esperar(Comunicacao cliente, JsonObject pedido, String status, String mensagem)
            throws Exception {
        JsonObject resposta = cliente.enviar(pedido);
        String prefixo = JsonUtil.texto(pedido, "op") + " esperado " + status + "/" + mensagem + " recebido ";
        check(JsonUtil.texto(resposta, "status").equals(status), prefixo + resposta);
        if (mensagem != null) {
            check(JsonUtil.texto(resposta, "message").equals(mensagem), prefixo + resposta);
        }
        check(JsonUtil.texto(resposta, "op").equals(JsonUtil.texto(pedido, "op") + "_response"),
                "nome da resposta: " + resposta);
        strings(resposta);
        return resposta;
    }

    public static Comunicacao cliente(int porta) throws Exception {
        Comunicacao cliente = new Comunicacao("127.0.0.1", porta, linha -> {
        });
        cliente.conectar();
        return cliente;
    }

    public static void strings(JsonElement elemento) {
        if (elemento == null) {
            return;
        }
        if (elemento.isJsonObject()) {
            elemento.getAsJsonObject().entrySet().forEach(entrada -> strings(entrada.getValue()));
        } else if (elemento.isJsonArray()) {
            elemento.getAsJsonArray().forEach(Ferramentas::strings);
        } else {
            check(JsonUtil.ehString(elemento), "valor escalar do protocolo deve ser string: " + elemento);
        }
    }

    public static String texto(JsonObject objeto, String campo) {
        return JsonUtil.texto(objeto, campo);
    }

    public static void check(boolean condicao, String mensagem) {
        if (!condicao) {
            throw new AssertionError(mensagem);
        }
        verificacoes++;
    }

    /** Renderiza os componentes sem abrir uma janela no desktop durante os testes. */
    public static void renderizar(javax.swing.JComponent painel, int largura, int altura, java.nio.file.Path arquivo)
            throws java.io.IOException {
        painel.setSize(largura, altura);
        layout(painel);
        var imagem = new java.awt.image.BufferedImage(largura, altura, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g = imagem.createGraphics();
        g.setClip(0, 0, largura, altura);
        painel.paint(g);
        g.dispose();
        javax.imageio.ImageIO.write(imagem, "png", arquivo.toFile());
    }

    private static void layout(java.awt.Container componente) {
        componente.doLayout();
        for (var filho : componente.getComponents()) if (filho instanceof java.awt.Container c) layout(c);
    }

    /** Relogio fixo e avancavel, no fuso America/Sao_Paulo. */
    public static final class Relogio extends Clock {
        private final AtomicReference<Instant> instante;

        public Relogio(Instant instante) {
            this.instante = new AtomicReference<>(instante);
        }

        public void avancar(long segundos) {
            instante.updateAndGet(valor -> valor.plusSeconds(segundos));
        }

        @Override
        public ZoneId getZone() {
            return Datas.FUSO;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }

        @Override
        public Instant instant() {
            return instante.get();
        }
    }
}
