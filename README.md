# Mikael Autonomous AI

<p align="center">
  <img src="assets/logo.svg" alt="Logo do Mikael Autonomous AI" width="260" />
</p>

Aplicativo Android em desenvolvimento para um agente de IA com chat local, integração GitHub e ferramentas online em evolução.

## Interface

- Tela de conversa inspirada em padrões de usabilidade de assistentes móveis.
- Histórico local de conversas, criação de novo chat e seletor visual de modelo.
- Campo de mensagem com suporte a texto e seleção de arquivos.
- Navegação inferior: Conversar, Modelos, Tarefas, GitHub e Ajustes.
- Tema escuro com identidade visual própria.


## Instalação de modelos locais

A aba **Modelos** permite baixar e gerenciar modelos GGUF escolhidos pelo usuário:

- SmolLM2 360M Instruct Q4_K_M (aprox. 271 MB).
- Qwen2.5 0.5B Instruct Q4_K_M (aprox. 398 MB).
- Download pelo Android DownloadManager, com notificação e possibilidade de cancelar.
- Arquivos guardados na pasta privada externa do aplicativo; sem pedir acesso amplo aos arquivos.
- Verificação de espaço livre antes de iniciar e confirmação antes de remover.
- Seleção persistida do modelo preferido.

**Motor de inferência:** o chat usa o SDK Android Kotlin **Onde Inference 1.3.5**, com runtime nativo para inferência local em CPU e modelos GGUF. Além dos modelos predefinidos pelo SDK, o catálogo usa configurações GGUF personalizadas para incluir modelos compactos compatíveis com o motor. É necessário Android 8.0/API 26 ou superior.

**Importante:** os dois arquivos GGUF oferecidos no catálogo antigo continuam preservados e baixáveis, mas ainda não são carregados diretamente pelo SDK Onde. O motor gerencia seu próprio modelo. O desempenho do modelo 0.6B em celulares com pouca RAM pode ser limitado, especialmente no Galaxy A12; ainda é necessário testar no aparelho.

## Catálogo de modelos

A aba **Modelos** lista os modelos compatíveis com o SDK Onde, incluindo tamanho aproximado do download e RAM sugerida. As recomendações de RAM são estimativas conservadoras, não garantias de desempenho. O cartão mostra bytes baixados e porcentagem aproximada lendo os arquivos de cache do repositório Hugging Face; o SDK ainda pode baixar tokenizer e arquivos auxiliares além dos pesos.

Modelos incluídos:
- Qwen 3 0.6B (~0,5 GB; RAM sugerida 3 GB+).
- Qwen 3 1.7B (~1,3 GB; 6 GB+).
- Qwen 2.5 1.5B (~941 MB; 6 GB+).
- Qwen 2.5 3B (~1,93 GB; 8 GB+).
- Qwen 3 4B (~2,7 GB; 10 GB+).
- Qwen 3 8B (~5 GB; 16 GB+).
- Qwen 3 14B (~8,4 GB; 24 GB+).
- Qwen 3 32B (~19,8 GB; 32 GB+).

Os três modelos compactos são configurados diretamente como GGUF e ficam disponíveis no mesmo motor local. O modelo SmolLM2 é mais leve, mas tem foco maior em inglês; Qwen2.5 0.5B é a alternativa geral em português; Qwen2.5-Coder 0.5B é voltado a código. Modelos de 0.5B ou menos ainda podem gerar respostas simples e cometer erros em tarefas longas ou chamadas de ferramentas. Apenas um modelo fica carregado na RAM por vez. Outros modelos baixados permanecem em cache até a desinstalação do aplicativo ou limpeza dos dados. Modelos acima da RAM estimada do aparelho exibem um aviso antes de permitir a tentativa de carregamento. Os arquivos GGUF antigos do catálogo manual permanecem preservados, mas ainda não são carregados pelo motor Onde.

## Agente com ferramentas (GitHub e pesquisa web)

O chat local agora tem um protocolo de ferramentas com uma lista permitida de ações. O modelo pode solicitar uma ferramenta; o aplicativo valida os argumentos e executa a operação fora do contexto do modelo.

### Pesquisa na web
- Usa a API Exa Search para retornar páginas, trechos e URLs; cada consulta é exibida para aprovação antes de ser enviada.
- A chave Exa é inserida na aba Configurações e criptografada com Android Keystore.
- A pesquisa só funciona com Internet ativada e uma chave válida.
- A API pode consumir créditos e gerar custos depois dos créditos disponibilizados pela Exa. Confira o painel antes de habilitar qualquer plano pago.

### GitHub
Ferramentas de leitura:
- Listar repositórios da conta conectada e pesquisar repositórios.
- Consultar detalhes do repositório e listar branches.
- Listar arquivos de um diretório e ler arquivos de texto.
- Pesquisar código dentro de um repositório.
- Listar issues abertas e pull requests abertos.
- Consultar as últimas execuções e os jobs de cada execução do GitHub Actions.

Ferramentas de escrita:
- Criar repositórios na conta conectada.
- Criar branches a partir de uma branch existente.
- Criar e mesclar pull requests (merge, squash ou rebase).
- Criar issues e publicar comentários em issues/pull requests.
- Criar ou atualizar um arquivo por vez e registrar commits.
- Criar ou atualizar até 10 arquivos em um único commit atômico, com revisão integral e limite de 128 KiB por arquivo, sem force push.
- Disparar workflows por `workflow_dispatch`, reexecutar e cancelar execuções do Actions.
- Excluir arquivos e branches secundárias, sempre após confirmação; a branch padrão é protegida.
- Todas as ações de escrita, merge, execução/cancelamento de workflows e exclusões exibem uma confirmação com os detalhes antes da chamada à API.
- Não há ferramenta para excluir repositórios, fazer force push ou alterar permissões do GitHub.

### Permissões do token GitHub
Prefira um fine-grained PAT limitado aos repositórios que a IA precisa acessar:
- Metadata: read.
- Contents: read para consultar arquivos; Contents: read and write para commits.
- Issues: write para criar issues.
- Actions: read para consultar execuções; Actions: write para disparar, reexecutar ou cancelar workflows.
- Pull requests: write para criar e mesclar PRs.
- Repository creation: permissão compatível com a criação de repositórios na conta (pode depender do tipo de token e das políticas da conta).
- Workflows: write adicionalmente, caso queira alterar arquivos em `.github/workflows`.

O token e a chave Exa são lidos somente pelos clientes de ferramenta e nunca são inseridos no prompt do modelo. Não cole segredos na conversa.

### Limites atuais
- O agente processa no máximo quatro chamadas de ferramentas por mensagem.
- Pesquisa web depende de uma chave Exa; o serviço pode ter limites e custos. GitHub depende de um PAT com permissões compatíveis.
- O modelo local precisa emitir chamadas no protocolo do app; modelos pequenos podem falhar ao montar JSON válido.
- O modelo local Qwen 3 0.6B precisa produzir uma chamada no formato JSON definido pelo aplicativo. Por ser um modelo pequeno, ele pode não seguir o protocolo corretamente em todas as solicitações; nesses casos, reformule a tarefa ou escolha um modelo local maior se o aparelho suportar.
- Arquivos para gravação têm limite de 128 KiB cada e devem ser revisados antes da confirmação; o lote aceita até 10 arquivos.
- O conteúdo de anexos ainda não é lido automaticamente pelo modelo.
- Ainda não há execução de código arbitrário dentro do Android nem suporte a todas as operações administrativas do GitHub (por exemplo, excluir repositórios, alterar permissões, administrar colaboradores ou configurar secrets).

## Estado atual

- Estrutura Android nativa em Kotlin.
- Histórico e mensagens salvos localmente no dispositivo.
- O chat usa o motor local Onde Inference. O modelo é carregado quando o usuário ativa o motor ou envia a primeira mensagem.
- A seleção de arquivos mostra o nome do anexo, mas o conteúdo ainda não é transmitido a um modelo.
- Compatibilidade mínima: Android 8.0 (API 26); inclui Android 12.
- Testes unitários para validar os limites de navegação.
- O GitHub Actions executa testes unitários em pull requests e pushes para `main`.
- APKs só são gerados após solicitação explícita: mensagem de commit com `[build-apk]` ou `[publish-apk]`, ou opção marcada na execução manual.

## Gerar e baixar o APK

O workflow **Android APK** executa testes em pull requests e pushes para `main`, mas esses eventos, por si só, não compilam APK. Para pedir um artefato sem publicar release, inclua `[build-apk]` na mensagem do commit enviado à `main`, ou inicie **Actions → Android APK → Run workflow** na `main` e marque `build_apk`.

Quando uma compilação solicitada terminar, abra a execução correspondente e baixe o artefato `Mikael-Autonomous-AI-debug-<commit>-run-<id>-attempt-<tentativa>` na seção **Artifacts**. O resultado é um APK Debug, não uma versão assinada para distribuição.

## Publicar uma release

A publicação também exige solicitação explícita: use `[publish-apk]` na mensagem de commit enviada à `main`, ou marque `publish_apk` na execução manual do workflow. A publicação roda em um job separado, com permissão `contents: write`; testes e build têm somente leitura. Cada release recebe uma tag inédita derivada da versão, commit, ID da execução e tentativa. Se a tag ou release já existir, o job falha em vez de editar ou substituir qualquer release ou asset anterior. A publicação cria uma release como rascunho, envia e verifica o APK e só então a publica. Pull requests não recebem permissões de escrita nem segredos de publicação.

## Compilação local

Requer JDK 17, Android SDK API 35, Build Tools 35.0.0 e Gradle 8.9:

    gradle :app:assembleDebug

Para executar os testes unitários:

    gradle :app:testDebugUnitTest

O repositório ainda não inclui Gradle Wrapper; por isso, a compilação local requer Gradle instalado. O workflow do GitHub instala Gradle 8.9 automaticamente.


## Configurações, GitHub e Internet

Na aba **Configurações**:
- O usuário pode salvar um GitHub Personal Access Token (PAT).
- O token é criptografado com AES-GCM e uma chave não exportável do Android Keystore; não é salvo em texto puro nas preferências.
- É possível testar a autenticação com `GET https://api.github.com/user` e remover o token localmente. Remover do app não revoga o token no GitHub.
- A opção **Permitir acesso à Internet** registra a preferência para os recursos online do agente. O app declara a permissão Android `INTERNET` e usa a conexão Wi-Fi/dados móveis do dispositivo.

**Limitação atual:** o agente executa as operações explicitamente listadas quando Internet, token e escopos adequados estão configurados. Anexos ainda não são lidos pelo modelo. Não há execução de código arbitrário no aparelho, exclusão de repositórios, alteração de permissões, administração de colaboradores ou configuração de secrets. Crie um PAT com o menor conjunto de permissões necessário e nunca cole o token em conversas ou issues públicas.
