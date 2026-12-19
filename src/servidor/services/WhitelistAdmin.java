package servidor.services;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whitelist de tokens de admin (regra 3.14). O role nunca vem do cliente:
 * entrar/sair da lista acontece no login, na promocao/rebaixamento, no
 * logout, na expiracao e na remocao da conta.
 */
public final class WhitelistAdmin {
    private final Map<String, Long> tokens = new ConcurrentHashMap<>();

    public void entrar(String token, long userId) {
        if (token != null) {
            tokens.put(token, userId);
        }
    }

    public void sair(String token) {
        if (token != null) {
            tokens.remove(token);
        }
    }

    public boolean contem(String token) {
        return token != null && tokens.containsKey(token);
    }

    public void removerDoUsuario(long userId) {
        tokens.entrySet().removeIf(entrada -> entrada.getValue() == userId);
    }

    public int tamanho() {
        return tokens.size();
    }
}
