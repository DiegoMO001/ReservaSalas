package comum;

public final class Mensagens {
    public static final String E400_requisicao = "Requisicao invalida";
    public static final String E400_operacao = "Operacao desconhecida";
    public static final String E400_tamanho = "Mensagem excede o tamanho maximo";
    public static final String E400_cadastro = "Dados de cadastro em formato invalido";
    public static final String E400_credenciais = "Email ou senha em formato invalido";
    public static final String E400_token = "Token em formato invalido";
    public static final String E400_dados = "Dados em formato invalido";
    public static final String E400_senha = "Senha em formato invalido";
    public static final String E400_nada_para_atualizar = "Nenhum dado para atualizar";
    public static final String E400_sala = "Dados da sala em formato invalido";
    public static final String E400_reserva = "Dados da reserva em formato invalido";
    public static final String E400_filtros = "Filtros em formato invalido";
    public static final String E401_credenciais = "Email ou senha incorretos";
    public static final String E401_token = "Token invalido ou expirado";
    public static final String E403_senha_incorreta = "Senha incorreta";
    public static final String E403_permissao = "Permissao insuficiente";
    public static final String E403_ultimo_admin = "Nao e possivel remover o ultimo administrador";
    public static final String E404_usuario = "Usuario nao encontrado";
    public static final String E404_sala = "Sala nao encontrada";
    public static final String E404_reserva = "Reserva nao encontrada";
    public static final String E409_cadastrado = "Usuario ou email ja cadastrado";
    public static final String E409_sessao_ativa = "Usuario ja possui sessao ativa";
    public static final String E409_usuario_em_uso = "Usuario ja esta em uso";
    public static final String E409_sala_cadastrada = "Sala ja cadastrada";
    public static final String E409_capacidade = "Capacidade menor que participantes de reservas ativas";
    public static final String E409_reservas_ativas = "Sala possui reservas ativas";
    public static final String E409_fora_funcionamento = "Horario fora do funcionamento da sala";
    public static final String E409_periodo = "Sala ja reservada no periodo solicitado";
    public static final String E409_sala_indisponivel = "Sala indisponivel para reserva";
    public static final String E409_encerrada = "Reserva ja encerrada";
    public static final String E500 = "Erro interno do servidor";
    public static final String CADASTRO = "Usuario cadastrado com sucesso";
    public static final String LOGIN = "Login realizado com sucesso";
    public static final String LOGOUT = "Logout realizado com sucesso";
    public static final String CONSULTA = "Consulta realizada com sucesso";
    public static final String USUARIO_ATUALIZADO = "Dados atualizados com sucesso";
    public static final String USUARIO_REMOVIDO = "Usuario removido com sucesso";
    public static final String SALA_CRIADA = "Sala cadastrada com sucesso";
    public static final String SALA_ATUALIZADA = "Sala atualizada com sucesso";
    public static final String SALA_REMOVIDA = "Sala removida com sucesso";
    public static final String RESERVA_CRIADA = "Reserva realizada com sucesso";
    public static final String RESERVA_ATUALIZADA = "Reserva atualizada com sucesso";
    public static final String RESERVA_REMOVIDA = "Reserva cancelada com sucesso";
    public static final String ADMIN_INICIAL =
            "Admin inicial criado: user=admin senha=admin (altere apos o primeiro login)";
    public static final String ADMIN_INICIAL_CONFLITO =
            "Admin inicial nao criado: user 'admin' ou email 'admin@admin.com' ja existe; ajuste o banco";

    private Mensagens() {
    }
}
