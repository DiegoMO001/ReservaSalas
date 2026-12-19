# Reserva Salas — Entrega 3

Sistema de reservas de salas em Java, com interfaces gráficas Swing no cliente e no servidor,
comunicação TCP/JSON, Gson 2.14.0 e persistência SQLite. Implementa o protocolo **2.11.0**.

Contrato: [documentação da turma](https://pedrosalvatori.github.io/protocolo-reserva-salas/).
A cópia do YAML consultada em 30/11/2026 está em [protocolo/asyncapi.yaml](protocolo/asyncapi.yaml).
O cruzamento com a avaliação está em [Relatorios/ENTREGA3.md](Relatorios/ENTREGA3.md).

## Executar no NetBeans

1. Use **File > Open Project** e selecione `ReservaSalasSimplificada`, a pasta com `build.xml` e `nbproject`.
2. Configure um **JDK 18 ou superior** e execute **Clean and Build**.
3. Em `src/servidor`, clique com o botão direito em **ServidorMain.java > Run File**.
4. Em `src/cliente`, clique com o botão direito em **ClienteMain.java > Run File**.
5. Informe o IP e a porta do servidor. No mesmo computador, use `127.0.0.1`.

Também é possível selecionar as configurações **Servidor** e **Cliente** do projeto e usar **Run**.
Abra vários clientes para testar a concorrência. O servidor inicia na porta `12345`.
Para escolher outra porta, clique em **Parar**, altere o campo e clique em **Iniciar**.

## Executar fora do NetBeans

O ZIP já inclui o programa compilado. **Extraia o ZIP completo**, mantenha as pastas `dist` e `lib`
junto dos arquivos `.bat` e execute `servidor.bat` e `cliente.bat`, nessa ordem.
É necessário ter **Java 18 ou superior** disponível no comando `java`.
Ou, na pasta do projeto:

```bat
java -jar dist\ReservaSalasSimplificada.jar
java -cp "dist\ReservaSalasSimplificada.jar;lib\*;dist\lib\*" cliente.ClienteMain
```

As dependências estão em `lib`; o build também copia os JARs para `dist/lib`.
O ZIP contém código, testes, bibliotecas em `lib` e o programa em `dist/ReservaSalasSimplificada.jar`.
As cópias de `dist/lib` e a pasta `build` ficam fora do ZIP para mantê-lo abaixo de 20 MB.
Após alterar o código ou usar **Clean**, execute **Clean and Build** para gerar novamente o programa.

## Primeiro acesso

Quando ainda não existe administrador, o servidor cria:

```text
E-mail: admin@admin.com
Senha: admin
```

Contas criadas pelo cadastro recebem o perfil `user`. Se já existir uma conta com usuário `admin`
ou e-mail `admin@admin.com`, mas nenhum administrador, o servidor registra o conflito e segue sem
criar ou promover contas, conforme a regra 3.15.

## Salas e reservas

- **Salas:** filtre por capacidade e por data/início/fim. A busca por intervalo mostra salas disponíveis;
  **Mostrar também as indisponíveis** permite consultar as demais.
- **Agenda do dia:** selecione uma sala para ver horários, situação e quem reservou.
- **Agenda de todas as salas:** consulte uma data para todas as salas em uma única requisição.
  Horários livres de hoje que já começaram ficam ocultos. Consultas históricas continuam disponíveis.
- **Nova reserva:** informe sala, data, início, fim, assunto e participantes. Você pode começar pela
  lista de salas, pela agenda ou pela aba de reservas.
- **Minhas reservas:** consulte a lista com filtros de sala/data. Use **Detalhes** ou informe um ID
  e clique em **Consultar por ID**.
- **Editar:** o dono pode alterar sala, dia, início, fim, assunto e participantes, mantendo o ID.
  Se houver conflito, os dados anteriores são preservados. Campos mantidos são enviados como `""`.
- **Liberar parte do horário:** em **Editar**, antecipe o fim para um fim de aula ainda futuro.
  Uma reserva em andamento pode manter o início original. O trecho retirado fica disponível após a confirmação.
- **Cancelar / Liberar sala:** cancela uma reserva ativa e libera todo o intervalo, inclusive se estiver em andamento.
  Reservas encerradas não podem ser alteradas nem canceladas.

Os horários seguem a tabela UTFPR: `2M1`, por exemplo, é segunda-feira, das 07:30 às 08:20.
Cada sala tem seus próprios horários de funcionamento. O servidor verifica capacidade, estado, funcionamento
e sobreposição. A consulta de disponibilidade não garante a reserva seguinte.

Na disputa pela mesma sala e horário, apenas uma criação é aceita. A troca de sala bloqueia origem e destino
em ordem crescente de ID e grava a mudança em uma única atualização. O protocolo permite que o mesmo
usuário reserve salas diferentes no mesmo horário.

## Usuários e administração

**Minha conta** permite consultar, alterar usuário/senha e excluir o cadastro com confirmação de senha.
O e-mail é imutável. Senha incorreta na exclusão responde 403 e mantém a sessão.

O administrador gerencia usuários e salas, consulta todas as reservas e cancela reservas de terceiros.
Somente o dono altera uma reserva. A autorização usa a whitelist do servidor; alterações de perfil têm
efeito sem novo login. Permanecem as proteções do último administrador e as exclusões em cascata.

## Servidor, sessões e logs

A janela do servidor mostra **usuários logados**, atualizados automaticamente a cada segundo: usuário,
e-mail, perfil e última atividade. A lista considera sessões válidas no banco, não apenas sockets abertos.
Login, logout, expiração, alteração de cadastro e exclusão são refletidos sem atualização manual.
A consulta local não renova tokens nem envia mensagens aos clientes.

A sessão expira após 30 minutos sem uso. A conexão pode fechar após 300 segundos inativa sem invalidar
o token; o cliente reconecta e reenvia. **Encerrar sessão** só termina após a resposta do logout.
Fechar normalmente o cliente também solicita logout. Interromper o processo à força pode deixar a sessão
válida até expirar, conforme o protocolo.

As trocas aparecem na aba **Log** do cliente e no log da janela do servidor, além de `cliente-log.txt`
e `servidor-log.txt`, com senhas e tokens protegidos. O banco `sistema.db` e os logs ficam na pasta de
execução; os scripts `.bat` usam a pasta do projeto. Não substitua seu banco por um banco de testes.

## Testes

Com Java 18+ e Apache Ant, na pasta do projeto:

```bat
ant clean test
```

As suítes verificam usuários, persistência, protocolo, TCP/JSON, concorrência, reconexão, logs e fluxos Swing.
Os testes de interface precisam de ambiente gráfico, embora não exibam janelas visíveis.
Os bancos temporários ficam em `build/test-data`.

No repositório do testador oficial, contra um servidor iniciado:

```bat
node scripts/testar-servidor.mjs 127.0.0.1 12345
```

O testador usa o administrador inicial por padrão. Os resultados desta entrega estão em
`Relatorios/VALIDACAO-ENTREGA3.txt` e `Relatorios/TESTADOR-OFICIAL-ENTREGA3.txt`.

## Estrutura

- `src/cliente`: Swing, formulários, agendas, TCP e log.
- `src/servidor`: interface, conexões, serviços, permissões, locks e SQLite.
- `src/comum`: JSON, validação, mensagens, datas, horários e logs.
- `lib`: Gson e SQLite JDBC usados na compilação e execução.
- `dist/ReservaSalasSimplificada.jar`: programa compilado para os arquivos `.bat`.
- `test`: testes automatizados.
- `protocolo`: YAML usado na revisão.
- `Relatorios/ENTREGA3.md`: cobertura dos itens a–n e validação.
